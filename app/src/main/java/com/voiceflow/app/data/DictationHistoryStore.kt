package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class HistoryEntry(
    val id: String,
    val text: String,
    val originalText: String?,
    val style: RefinementStyle,
    val timestampEpochMs: Long,
    val wasRewrite: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        if (originalText != null) put("originalText", originalText)
        put("style", style.name)
        put("timestampEpochMs", timestampEpochMs)
        put("wasRewrite", wasRewrite)
    }

    companion object {
        fun fromJson(obj: JSONObject): HistoryEntry? {
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) return null
            val style = runCatching {
                RefinementStyle.valueOf(obj.optString("style", RefinementStyle.NONE.name))
            }.getOrDefault(RefinementStyle.NONE)
            return HistoryEntry(
                id = obj.optString("id", UUID.randomUUID().toString()),
                text = text,
                originalText = obj.optString("originalText", "").ifBlank { null },
                style = style,
                timestampEpochMs = obj.optLong("timestampEpochMs", 0L),
                wasRewrite = obj.optBoolean("wasRewrite", false)
            )
        }
    }
}

/**
 * Pure JVM-testable list reducer for VoiceFlow's recent dictation/rewrite history.
 */
object HistoryReducer {
    const val MAX_ITEMS = 20

    fun prepend(existing: List<HistoryEntry>, entry: HistoryEntry): List<HistoryEntry> {
        val clean = entry.text.trim()
        if (clean.isEmpty()) return existing
        val normalized = entry.copy(text = clean)
        // Avoid back-to-back duplicate clutter if identical text + style recorded consecutively
        val filtered = if (existing.firstOrNull()?.let { it.text == clean && it.style == entry.style } == true) {
            existing.drop(1)
        } else {
            existing
        }
        return (listOf(normalized) + filtered).take(MAX_ITEMS)
    }
}

/**
 * Persists the last 20 dictations and tone rewrites locally on-device (private SharedPreferences)
 * with 1-tap Copy and Clear All from the Home tab.
 */
class DictationHistoryStore(
    context: Context,
    private val keyStore: SecureKeyStore = SecureKeyStore(context)
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    fun record(
        text: String,
        style: RefinementStyle,
        wasRewrite: Boolean,
        originalText: String? = null
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            text = clean,
            originalText = originalText?.trim()?.takeIf { it.isNotEmpty() && it != clean },
            style = style,
            timestampEpochMs = System.currentTimeMillis(),
            wasRewrite = wasRewrite
        )
        val updated = HistoryReducer.prepend(_entries.value, entry)
        _entries.value = updated
        save(updated)
    }

    fun delete(id: String) {
        val updated = _entries.value.filterNot { it.id == id }
        _entries.value = updated
        save(updated)
    }

    fun clearAll() {
        _entries.value = emptyList()
        prefs.edit()
            .remove(KEY_HISTORY_ENC)
            .remove(KEY_HISTORY_LEGACY)
            .apply()
    }

    private fun load(): List<HistoryEntry> {
        val encrypted = prefs.getString(KEY_HISTORY_ENC, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = keyStore.decryptString(encrypted) ?: return emptyList()
            return parseEntriesJson(decrypted)
        }

        // One-time migration from legacy plaintext storage to AES-256-GCM encrypted storage
        val legacyRaw = prefs.getString(KEY_HISTORY_LEGACY, null) ?: return emptyList()
        val migrated = parseEntriesJson(legacyRaw)
        if (migrated.isNotEmpty()) {
            save(migrated)
        }
        prefs.edit().remove(KEY_HISTORY_LEGACY).apply()
        return migrated
    }

    private fun parseEntriesJson(raw: String): List<HistoryEntry> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { HistoryEntry.fromJson(it)?.let(::add) }
                }
            }.take(HistoryReducer.MAX_ITEMS)
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<HistoryEntry>) {
        val arr = JSONArray(list.map { it.toJson() }).toString()
        runCatching {
            val enc = keyStore.encryptString(arr)
            prefs.edit()
                .putString(KEY_HISTORY_ENC, enc)
                .remove(KEY_HISTORY_LEGACY)
                .apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_history"
        private const val KEY_HISTORY_ENC = "entries_enc"
        private const val KEY_HISTORY_LEGACY = "entries_json"
    }
}
