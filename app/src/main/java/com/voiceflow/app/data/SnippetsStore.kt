package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedSnippet(
    val id: String,
    val title: String,
    val trigger: String = "",
    val body: String,
    val updatedEpochMs: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("trigger", trigger)
        put("body", body)
        put("ts", updatedEpochMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): SavedSnippet? {
            val body = obj.optString("body", "").trim()
            if (body.isEmpty()) return null
            val title = obj.optString("title", "").trim().ifEmpty {
                body.lineSequence().firstOrNull()?.take(28)?.trim().orEmpty().ifEmpty { "Snippet" }
            }
            return SavedSnippet(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = title,
                trigger = obj.optString("trigger", "").trim(),
                body = body,
                updatedEpochMs = obj.optLong("ts", 0L)
            )
        }
    }
}

/**
 * Pure JVM-testable reducer for VoiceFlow's 0ms offline Snippets Vault.
 */
object SnippetsReducer {
    const val MAX_SNIPPETS = 60
    const val MAX_BODY_CHARS = 4000
    const val MAX_TITLE_CHARS = 60
    const val MAX_TRIGGER_CHARS = 48

    fun upsert(
        existing: List<SavedSnippet>,
        id: String? = null,
        title: String,
        trigger: String = "",
        body: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): List<SavedSnippet> {
        val cleanBody = body.trim().take(MAX_BODY_CHARS)
        if (cleanBody.isEmpty()) return existing

        val cleanTitle = title.trim().take(MAX_TITLE_CHARS).ifEmpty {
            cleanBody.lineSequence().firstOrNull()?.take(28)?.trim().orEmpty().ifEmpty { "Snippet" }
        }
        val cleanTrigger = trigger.trim().take(MAX_TRIGGER_CHARS)

        val resolvedId = id?.takeIf { it.isNotBlank() } ?: idFactory()
        val remaining = existing.filterNot { it.id == resolvedId }
        val entry = SavedSnippet(
            id = resolvedId,
            title = cleanTitle,
            trigger = cleanTrigger,
            body = cleanBody,
            updatedEpochMs = nowEpochMs
        )
        return (listOf(entry) + remaining)
            .sortedByDescending { it.updatedEpochMs }
            .take(MAX_SNIPPETS)
    }

    fun delete(existing: List<SavedSnippet>, id: String): List<SavedSnippet> =
        existing.filterNot { it.id == id }
}

/**
 * Encrypted on-device Snippets Vault (AES-256-GCM via Android Keystore).
 * Zero data leaves the device.
 */
class SnippetsStore(
    context: Context,
    private val keyStore: SecureKeyStore = SecureKeyStore(context)
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _snippets = MutableStateFlow(load())
    val snippets: StateFlow<List<SavedSnippet>> = _snippets.asStateFlow()

    @Synchronized
    fun saveSnippet(
        title: String,
        body: String,
        trigger: String = "",
        id: String? = null
    ) {
        val updated = SnippetsReducer.upsert(
            existing = _snippets.value,
            id = id,
            title = title,
            trigger = trigger,
            body = body
        )
        _snippets.value = updated
        persist(updated)
    }

    @Synchronized
    fun delete(id: String) {
        val updated = SnippetsReducer.delete(_snippets.value, id)
        _snippets.value = updated
        persist(updated)
    }

    @Synchronized
    fun mergeSnippets(incoming: List<SavedSnippet>) {
        if (incoming.isEmpty()) return
        val mergedById = linkedMapOf<String, SavedSnippet>()
        (_snippets.value + incoming).forEach { snippet ->
            val prev = mergedById[snippet.id]
            if (prev == null || snippet.updatedEpochMs >= prev.updatedEpochMs) {
                mergedById[snippet.id] = snippet
            }
        }
        val finalList = mergedById.values
            .sortedByDescending { it.updatedEpochMs }
            .take(SnippetsReducer.MAX_SNIPPETS)
        _snippets.value = finalList
        persist(finalList)
    }

    private fun load(): List<SavedSnippet> {
        val encrypted = prefs.getString(KEY_SNIPPETS_ENC, null) ?: return emptyList()
        val decrypted = keyStore.decryptString(encrypted) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(decrypted)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { SavedSnippet.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(items: List<SavedSnippet>) {
        val arr = JSONArray(items.map { it.toJson() })
        val encrypted = keyStore.encryptString(arr.toString()) ?: return
        prefs.edit().putString(KEY_SNIPPETS_ENC, encrypted).apply()
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_snippets_vault"
        private const val KEY_SNIPPETS_ENC = "snippets_enc"
    }
}
