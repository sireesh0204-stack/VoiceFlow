package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ScratchpadNote(
    val id: String,
    val text: String,
    val createdEpochMs: Long,
    val starred: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("ts", createdEpochMs)
        put("starred", starred)
    }

    companion object {
        fun fromJson(obj: JSONObject): ScratchpadNote? {
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) return null
            return ScratchpadNote(
                id = obj.optString("id", UUID.randomUUID().toString()),
                text = text,
                createdEpochMs = obj.optLong("ts", 0L),
                starred = obj.optBoolean("starred", false)
            )
        }
    }
}

/**
 * Pure JVM-testable reducer for VoiceFlow's offline Scratchpad voice-notes vault.
 */
object ScratchpadReducer {
    const val MAX_NOTES = 40
    const val MAX_NOTE_CHARS = 6000

    fun add(
        existing: List<ScratchpadNote>,
        rawText: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): List<ScratchpadNote> {
        val clean = rawText.trim().take(MAX_NOTE_CHARS)
        if (clean.isEmpty()) return existing
        val note = ScratchpadNote(
            id = idFactory(),
            text = clean,
            createdEpochMs = nowEpochMs
        )
        return (listOf(note) + existing)
            .sortedByDescending { it.createdEpochMs }
            .take(MAX_NOTES)
    }

    fun updateText(
        existing: List<ScratchpadNote>,
        id: String,
        newText: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<ScratchpadNote> {
        val clean = newText.trim().take(MAX_NOTE_CHARS)
        if (clean.isEmpty()) return existing
        return existing.map { note ->
            if (note.id == id) note.copy(text = clean, createdEpochMs = nowEpochMs) else note
        }.sortedByDescending { it.createdEpochMs }
    }

    fun toggleStar(existing: List<ScratchpadNote>, id: String): List<ScratchpadNote> =
        existing.map { note ->
            if (note.id == id) note.copy(starred = !note.starred) else note
        }

    fun delete(existing: List<ScratchpadNote>, id: String): List<ScratchpadNote> =
        existing.filterNot { it.id == id }

    fun restore(
        existing: List<ScratchpadNote>,
        note: ScratchpadNote
    ): List<ScratchpadNote> {
        if (note.text.isBlank()) return existing
        return (listOf(note) + existing.filterNot { it.id == note.id })
            .sortedByDescending { it.createdEpochMs }
            .take(MAX_NOTES)
    }

    fun clearAll(): List<ScratchpadNote> = emptyList()
}

/**
 * Encrypted on-device Scratchpad Vault (AES-256-GCM via Android Keystore).
 * Zero data leaves the device.
 */
class ScratchpadStore(
    context: Context,
    private val keyStore: SecureKeyStore = SecureKeyStore(context)
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _notes = MutableStateFlow(load())
    val notes: StateFlow<List<ScratchpadNote>> = _notes.asStateFlow()

    @Synchronized
    fun addNote(text: String) {
        val updated = ScratchpadReducer.add(_notes.value, text)
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun updateNote(id: String, newText: String) {
        val updated = ScratchpadReducer.updateText(_notes.value, id, newText)
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun toggleStar(id: String) {
        val updated = ScratchpadReducer.toggleStar(_notes.value, id)
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun delete(id: String) {
        val updated = ScratchpadReducer.delete(_notes.value, id)
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun restoreNote(note: ScratchpadNote) {
        val updated = ScratchpadReducer.restore(_notes.value, note)
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun clearAll() {
        val updated = ScratchpadReducer.clearAll()
        _notes.value = updated
        persist(updated)
    }

    @Synchronized
    fun mergeNotes(incoming: List<ScratchpadNote>) {
        if (incoming.isEmpty()) return
        val mergedById = linkedMapOf<String, ScratchpadNote>()
        (_notes.value + incoming).forEach { note ->
            val prev = mergedById[note.id]
            if (prev == null) {
                mergedById[note.id] = note
            } else {
                val newer = if (note.createdEpochMs >= prev.createdEpochMs) note else prev
                mergedById[note.id] = newer.copy(starred = prev.starred || note.starred)
            }
        }
        val deduped = mergedById.values
            .distinctBy { it.text.trim() }
            .sortedByDescending { it.createdEpochMs }
            .take(ScratchpadReducer.MAX_NOTES)
        _notes.value = deduped
        persist(deduped)
    }

    private fun load(): List<ScratchpadNote> {
        val encrypted = prefs.getString(KEY_NOTES_ENC, null) ?: return emptyList()
        val decrypted = keyStore.decryptString(encrypted) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(decrypted)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { ScratchpadNote.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(items: List<ScratchpadNote>) {
        val arr = JSONArray(items.map { it.toJson() })
        val encrypted = keyStore.encryptString(arr.toString()) ?: return
        prefs.edit().putString(KEY_NOTES_ENC, encrypted).apply()
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_scratchpad_vault"
        private const val KEY_NOTES_ENC = "notes_enc"
    }
}
