package com.voiceflow.app.sync

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ParsedVoiceFlowBackup
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Real-time 100% offline local folder / Obsidian Vault Markdown sync via SAF (`DocumentFile`),
 * plus zero-setup JSON Backup Export/Import (works natively with Android's Google Drive picker too!).
 */
object LocalFolderSyncManager {

    suspend fun syncScratchpadNow(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val uriString = app.settings.current.localSyncFolderUri.trim()
            if (uriString.isEmpty()) {
                error("No sync folder selected.")
            }
            val treeUri = Uri.parse(uriString)
            val folder = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Cannot access selected sync folder.")
            if (!folder.canWrite()) {
                error("Sync folder permission expired. Please choose the folder again.")
            }

            val fileName = VoiceFlowBackupSerializer.SCRATCHPAD_MD_FILENAME
            val target = folder.findFile(fileName)
                ?: folder.createFile("text/markdown", fileName)
                ?: error("Could not create $fileName in folder.")

            val markdown = VoiceFlowBackupSerializer.renderScratchpadMarkdown(app.scratchpad.notes.value)
            val out = context.contentResolver.openOutputStream(target.uri, "wt")
                ?: error("Could not open $fileName for writing.")
            out.use { stream ->
                stream.write(markdown.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            val now = System.currentTimeMillis()
            app.settings.setLastLocalSyncEpochMs(now)
            "Synced ${app.scratchpad.notes.value.size} note(s) to $fileName"
        }
    }

    /**
     * Zero-setup live Markdown sync to a single linked file URI (works natively with Google Drive,
     * OneDrive, or any local/Obsidian folder via Android's Storage Access Framework).
     */
    suspend fun syncScratchpadToLinkedFile(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val uriString = app.settings.current.liveSyncFileUri.trim()
            if (uriString.isEmpty()) {
                error("No live sync file linked.")
            }
            val fileUri = Uri.parse(uriString)
            val markdown = VoiceFlowBackupSerializer.renderScratchpadMarkdown(app.scratchpad.notes.value)
            val out = context.contentResolver.openOutputStream(fileUri, "wt")
                ?: error("Cannot write to linked file. Please re-link it in Settings.")
            out.use { stream ->
                stream.write(markdown.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            val now = System.currentTimeMillis()
            app.settings.setLastDriveSyncEpochMs(now)
            val label = app.settings.current.liveSyncFileLabel.ifBlank { VoiceFlowBackupSerializer.SCRATCHPAD_MD_FILENAME }
            "Synced ${app.scratchpad.notes.value.size} note(s) to $label"
        }
    }

    suspend fun exportNotesBackupToUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val notes = app.scratchpad.notes.value
            val json = VoiceFlowBackupSerializer.serializeNotesBackupJson(notes)
            val out = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not open destination file for backup.")
            out.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            app.settings.setLastDriveBackupEpochMs(System.currentTimeMillis())
            "Backed up ${notes.size} note(s) to Drive"
        }
    }

    suspend fun importNotesBackupFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open backup file.")
            val raw = input.use { it.bufferedReader(Charsets.UTF_8).readText() }
            val notes = VoiceFlowBackupSerializer.parseNotesBackupJson(raw).getOrThrow()
            VoiceFlowApp.instance.scratchpad.mergeNotes(notes)
            "Restored ${notes.size} note(s)"
        }
    }

    suspend fun exportBackupToUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val json = VoiceFlowBackupSerializer.serializeFullBackupJson(
                config = app.settings.current,
                notes = app.scratchpad.notes.value,
                snippets = app.snippets.snippets.value,
                clips = app.clipboardVault.clips.value
            )
            val out = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not open destination file for backup.")
            out.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            app.settings.setLastDriveBackupEpochMs(System.currentTimeMillis())
            "Backup exported (no API keys included)"
        }
    }

    suspend fun importBackupFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open backup file.")
            val raw = input.use { it.bufferedReader(Charsets.UTF_8).readText() }
            val parsed = VoiceFlowBackupSerializer.parseFullBackupJson(raw).getOrThrow()
            applyParsedBackup(VoiceFlowApp.instance, parsed)
        }
    }

    fun applyParsedBackup(app: VoiceFlowApp, backup: ParsedVoiceFlowBackup): String {
        app.scratchpad.mergeNotes(backup.notes)
        app.snippets.mergeSnippets(backup.snippets)
        app.clipboardVault.mergeClips(backup.clips)
        if (backup.customVocabulary.isNotEmpty()) {
            app.settings.setCustomVocabulary(
                (app.settings.current.customVocabulary + backup.customVocabulary).distinct()
            )
        }
        if (backup.languageCodes.isNotEmpty()) {
            app.settings.setLanguageCodes(
                (app.settings.current.languageCodes + backup.languageCodes).distinct()
            )
        }
        app.settings.setAppThemeMode(backup.appThemeMode)
        app.settings.setKeyboardHeightMode(backup.keyboardHeightMode)
        app.settings.setTranslateTargetLanguage(backup.translateTargetLanguage)
        app.settings.setTopBarPillOrder(backup.topBarPillOrder)
        app.settings.setUsdToInrRate(backup.usdToInrRate)
        return "Restored ${backup.notes.size} notes, ${backup.snippets.size} snippets & ${backup.clips.size} clips"
    }
}
