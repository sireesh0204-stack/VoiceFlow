package com.voiceflow.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ParsedVoiceFlowBackup(
    val schemaVersion: Int,
    val exportedAtEpochMs: Long,
    val notes: List<ScratchpadNote>,
    val snippets: List<SavedSnippet>,
    val clips: List<ClipboardClip>,
    val customVocabulary: List<String>,
    val languageCodes: List<String>,
    val appThemeMode: AppThemeMode,
    val keyboardHeightMode: KeyboardHeightMode,
    val translateTargetLanguage: String,
    val topBarPillOrder: List<KeyboardPillId>,
    val usdToInrRate: Float
)

/**
 * Pure JVM-testable serializer for:
 * - Obsidian-friendly `VoiceFlow_Scratchpad.md` Markdown sync
 * - Full `VoiceFlow_Backup.json` backup/restore (explicitly excludes all API keys & OAuth tokens!)
 */
object VoiceFlowBackupSerializer {

    const val SCHEMA_VERSION = 1
    const val SCRATCHPAD_MD_FILENAME = "VoiceFlow_Scratchpad.md"
    const val FULL_BACKUP_JSON_FILENAME = "VoiceFlow_Backup.json"

    fun renderScratchpadMarkdown(
        notes: List<ScratchpadNote>,
        headerDateFormatter: (Long) -> String = ::formatNoteHeadingDate
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# VoiceFlow Scratchpad")
        sb.appendLine()
        if (notes.isEmpty()) {
            sb.appendLine("_No notes yet._")
            return sb.toString()
        }
        val sorted = notes.sortedByDescending { it.createdEpochMs }
        sorted.forEachIndexed { index, note ->
            val heading = if (note.createdEpochMs > 0L) {
                headerDateFormatter(note.createdEpochMs)
            } else {
                "Note ${index + 1}"
            }
            sb.appendLine("## $heading")
            sb.appendLine()
            sb.appendLine(note.text.trim())
            sb.appendLine()
            if (index < sorted.lastIndex) {
                sb.appendLine("---")
                sb.appendLine()
            }
        }
        return sb.toString()
    }

    fun serializeFullBackupJson(
        config: VoiceFlowConfig,
        notes: List<ScratchpadNote>,
        snippets: List<SavedSnippet>,
        clips: List<ClipboardClip>,
        exportedAtEpochMs: Long = System.currentTimeMillis()
    ): String {
        // NOTE: API keys, OAuth tokens, and provider secrets are NEVER included in backups.
        val root = JSONObject().apply {
            put("app", "VoiceFlow")
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAtEpochMs", exportedAtEpochMs)
            put("notes", JSONArray(notes.map { it.toJson() }))
            put("snippets", JSONArray(snippets.map { it.toJson() }))
            put("clips", JSONArray(clips.map { it.toJson() }))
            put(
                "preferences",
                JSONObject().apply {
                    put("customVocabulary", JSONArray(config.customVocabulary))
                    put("languageCodes", JSONArray(config.languageCodes))
                    put("appThemeMode", config.appThemeMode.name)
                    put("keyboardHeightMode", config.keyboardHeightMode.name)
                    put("translateTargetLanguage", config.translateTargetLanguage)
                    put("topBarPillOrder", JSONArray(config.topBarPillOrder.map { it.name }))
                    put("usdToInrRate", config.usdToInrRate.toDouble())
                }
            )
        }
        return root.toString(2)
    }

    fun parseFullBackupJson(rawJson: String): Result<ParsedVoiceFlowBackup> = runCatching {
        val root = JSONObject(rawJson.trim())
        val schemaVersion = root.optInt("schemaVersion", 1)
        val exportedAt = root.optLong("exportedAtEpochMs", 0L)

        val notes = buildList {
            val arr = root.optJSONArray("notes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { ScratchpadNote.fromJson(it)?.let(::add) }
                }
            }
        }

        val snippets = buildList {
            val arr = root.optJSONArray("snippets")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { SavedSnippet.fromJson(it)?.let(::add) }
                }
            }
        }

        val clips = buildList {
            val arr = root.optJSONArray("clips")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { ClipboardClip.fromJson(it)?.let(::add) }
                }
            }
        }

        val prefs = root.optJSONObject("preferences") ?: JSONObject()
        val vocab = parseStringList(prefs.optJSONArray("customVocabulary"))
        val langs = parseStringList(prefs.optJSONArray("languageCodes"))
        val themeMode = runCatching {
            AppThemeMode.valueOf(prefs.optString("appThemeMode", AppThemeMode.GRAPHITE.name))
        }.getOrDefault(AppThemeMode.GRAPHITE)
        val heightMode = runCatching {
            KeyboardHeightMode.valueOf(prefs.optString("keyboardHeightMode", KeyboardHeightMode.STANDARD.name))
        }.getOrDefault(KeyboardHeightMode.STANDARD)
        val translateLang = prefs.optString("translateTargetLanguage", "English")
            .trim().ifBlank { "English" }
        val pillOrder = KeyboardPillId.normalizeOrder(
            parseStringList(prefs.optJSONArray("topBarPillOrder")).mapNotNull { name ->
                runCatching { KeyboardPillId.valueOf(name) }.getOrNull()
            }
        )
        val fxRate = prefs.optDouble("usdToInrRate", ModelPricingCatalog.DEFAULT_USD_TO_INR.toDouble())
            .toFloat()
            .coerceIn(1f, 500f)

        ParsedVoiceFlowBackup(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = exportedAt,
            notes = notes,
            snippets = snippets,
            clips = clips,
            customVocabulary = vocab,
            languageCodes = langs,
            appThemeMode = themeMode,
            keyboardHeightMode = heightMode,
            translateTargetLanguage = translateLang,
            topBarPillOrder = pillOrder,
            usdToInrRate = fxRate
        )
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) add(s)
            }
        }
    }

    private fun formatNoteHeadingDate(epochMs: Long): String =
        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).format(Date(epochMs))
}
