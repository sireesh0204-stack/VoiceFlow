package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ClipboardClip(
    val id: String,
    val text: String,
    val timestampEpochMs: Long,
    val pinned: Boolean = false,
    val source: String = "Clipboard"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("ts", timestampEpochMs)
        put("pinned", pinned)
        put("source", source)
    }

    companion object {
        fun fromJson(obj: JSONObject): ClipboardClip? {
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) return null
            return ClipboardClip(
                id = obj.optString("id", UUID.randomUUID().toString()),
                text = text,
                timestampEpochMs = obj.optLong("ts", 0L),
                pinned = obj.optBoolean("pinned", false),
                source = obj.optString("source", "Clipboard").ifBlank { "Clipboard" }
            )
        }
    }
}

/**
 * Pure JVM-testable reducer for VoiceFlow's scrollable Clipboard Vault.
 * Keeps pinned clips at the top and preserves up to MAX_UNPINNED recent clips.
 */
object ClipboardVaultReducer {
    const val MAX_UNPINNED = 30
    const val MAX_CLIP_CHARS = 8000

    fun save(
        existing: List<ClipboardClip>,
        rawText: String,
        pinned: Boolean = false,
        source: String = "Clipboard",
        nowEpochMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): List<ClipboardClip> {
        val clean = rawText.trim().take(MAX_CLIP_CHARS)
        if (clean.isEmpty()) return existing

        val prevMatch = existing.firstOrNull { it.text == clean }
        val effectivePinned = pinned || (prevMatch?.pinned == true)
        val remaining = existing.filterNot { it.text == clean }
        val updatedEntry = ClipboardClip(
            id = prevMatch?.id ?: idFactory(),
            text = clean,
            timestampEpochMs = nowEpochMs,
            pinned = effectivePinned,
            source = source
        )
        return normalize(listOf(updatedEntry) + remaining)
    }

    fun togglePin(existing: List<ClipboardClip>, id: String): List<ClipboardClip> {
        val updated = existing.map { clip ->
            if (clip.id == id) clip.copy(pinned = !clip.pinned) else clip
        }
        return normalize(updated)
    }

    fun delete(existing: List<ClipboardClip>, id: String): List<ClipboardClip> =
        existing.filterNot { it.id == id }

    fun clearUnpinned(existing: List<ClipboardClip>): List<ClipboardClip> =
        existing.filter { it.pinned }

    private fun normalize(items: List<ClipboardClip>): List<ClipboardClip> {
        val pinned = items.filter { it.pinned }.sortedByDescending { it.timestampEpochMs }
        val unpinned = items.filterNot { it.pinned }
            .sortedByDescending { it.timestampEpochMs }
            .take(MAX_UNPINNED)
        return pinned + unpinned
    }
}

/**
 * Encrypted on-device Clipboard Vault (AES-256-GCM via Android Keystore).
 * Zero data leaves the device.
 */
class ClipboardVaultStore(
    context: Context,
    private val keyStore: SecureKeyStore = SecureKeyStore(context)
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _clips = MutableStateFlow(load())
    val clips: StateFlow<List<ClipboardClip>> = _clips.asStateFlow()

    @Synchronized
    fun saveClip(text: String, pinned: Boolean = false, source: String = "Clipboard") {
        val updated = ClipboardVaultReducer.save(
            existing = _clips.value,
            rawText = text,
            pinned = pinned,
            source = source
        )
        _clips.value = updated
        persist(updated)
    }

    @Synchronized
    fun togglePin(id: String) {
        val updated = ClipboardVaultReducer.togglePin(_clips.value, id)
        _clips.value = updated
        persist(updated)
    }

    @Synchronized
    fun delete(id: String) {
        val updated = ClipboardVaultReducer.delete(_clips.value, id)
        _clips.value = updated
        persist(updated)
    }

    @Synchronized
    fun clearUnpinned() {
        val updated = ClipboardVaultReducer.clearUnpinned(_clips.value)
        _clips.value = updated
        persist(updated)
    }

    @Synchronized
    fun mergeClips(incoming: List<ClipboardClip>) {
        if (incoming.isEmpty()) return
        var current = _clips.value
        incoming.forEach { clip ->
            current = ClipboardVaultReducer.save(
                existing = current,
                rawText = clip.text,
                pinned = clip.pinned,
                source = clip.source,
                nowEpochMs = clip.timestampEpochMs,
                idFactory = { clip.id }
            )
        }
        _clips.value = current
        persist(current)
    }

    private fun load(): List<ClipboardClip> {
        val encrypted = prefs.getString(KEY_CLIPS_ENC, null) ?: return emptyList()
        val decrypted = keyStore.decryptString(encrypted) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(decrypted)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { ClipboardClip.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(items: List<ClipboardClip>) {
        val arr = JSONArray(items.map { it.toJson() })
        val encrypted = keyStore.encryptString(arr.toString()) ?: return
        prefs.edit().putString(KEY_CLIPS_ENC, encrypted).apply()
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_clipboard_vault"
        private const val KEY_CLIPS_ENC = "clips_enc"
    }
}
