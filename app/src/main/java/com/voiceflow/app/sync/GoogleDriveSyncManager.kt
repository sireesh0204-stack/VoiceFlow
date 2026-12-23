package com.voiceflow.app.sync

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Direct opt-in Google Drive REST v3 sync & backup manager using Google Play Services
 * `Identity.getAuthorizationClient()` with the strictly minimal `drive.file` scope.
 *
 * - Zero hardcoded client secret in the APK.
 * - Zero developer servers (talks directly from the user's phone to their own Google Drive).
 * - Only accesses the `VoiceFlow/` files created by VoiceFlow itself (`drive.file`).
 * - Backups explicitly exclude all API keys and OAuth tokens.
 */
object GoogleDriveSyncManager {

    private const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val DRIVE_FOLDER_NAME = "VoiceFlow"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private const val FILES_ENDPOINT = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files"

    fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

    suspend fun authorize(context: Context): Result<AuthorizationResult> = runCatching {
        suspendCancellableCoroutine { cont ->
            Identity.getAuthorizationClient(context)
                .authorize(buildAuthorizationRequest())
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
        }
    }

    suspend fun silentAccessToken(context: Context): Result<String> {
        return authorize(context).mapCatching { result ->
            if (result.hasResolution()) {
                error("Google Drive sign-in needs confirmation. Open Settings → Sync & Backup → Connect.")
            }
            result.accessToken?.takeIf { it.isNotBlank() }
                ?: error("Could not obtain Google Drive access token.")
        }
    }

    suspend fun silentSyncScratchpad(context: Context): Result<String> {
        val token = silentAccessToken(context).getOrElse { return Result.failure(it) }
        return syncScratchpadToDrive(token)
    }

    suspend fun syncScratchpadToDrive(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val folderId = getOrCreateVoiceFlowFolder(app, accessToken)
            val markdown = VoiceFlowBackupSerializer.renderScratchpadMarkdown(app.scratchpad.notes.value)
            upsertFileInFolder(
                app = app,
                accessToken = accessToken,
                folderId = folderId,
                fileName = VoiceFlowBackupSerializer.NOTES_MD_FILENAME,
                mimeType = "text/markdown",
                contentBytes = markdown.toByteArray(Charsets.UTF_8)
            )
            app.settings.setLastDriveSyncEpochMs(System.currentTimeMillis())
            "Synced ${app.scratchpad.notes.value.size} note(s) to Drive"
        }
    }

    suspend fun backupNotesToDrive(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val notes = app.scratchpad.notes.value
            val folderId = getOrCreateVoiceFlowFolder(app, accessToken)
            val json = VoiceFlowBackupSerializer.serializeNotesBackupJson(notes)
            upsertFileInFolder(
                app = app,
                accessToken = accessToken,
                folderId = folderId,
                fileName = VoiceFlowBackupSerializer.NOTES_BACKUP_JSON_FILENAME,
                mimeType = "application/json",
                contentBytes = json.toByteArray(Charsets.UTF_8)
            )
            val markdown = VoiceFlowBackupSerializer.renderScratchpadMarkdown(notes)
            upsertFileInFolder(
                app = app,
                accessToken = accessToken,
                folderId = folderId,
                fileName = VoiceFlowBackupSerializer.NOTES_MD_FILENAME,
                mimeType = "text/markdown",
                contentBytes = markdown.toByteArray(Charsets.UTF_8)
            )
            val now = System.currentTimeMillis()
            app.settings.setLastDriveSyncEpochMs(now)
            app.settings.setLastDriveBackupEpochMs(now)
            "Backed up ${notes.size} note(s) to Google Drive"
        }
    }

    suspend fun restoreNotesFromDrive(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val folderId = findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '$DRIVE_FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false"
            ) ?: error("No VoiceFlow backup folder found on Google Drive.")

            val fileId = findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '${VoiceFlowBackupSerializer.NOTES_BACKUP_JSON_FILENAME}' and '$folderId' in parents and trashed = false"
            ) ?: findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '${VoiceFlowBackupSerializer.NOTES_MD_FILENAME}' and '$folderId' in parents and trashed = false"
            ) ?: findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '${VoiceFlowBackupSerializer.FULL_BACKUP_JSON_FILENAME}' and '$folderId' in parents and trashed = false"
            ) ?: error("No notes backup found in Drive/VoiceFlow.")

            val downloadUrl = "$FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("alt", "media")
                .build()
            val req = Request.Builder()
                .url(downloadUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            val raw = app.httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Drive download failed (HTTP ${resp.code}).")
                }
                body
            }
            val notes = VoiceFlowBackupSerializer.parseNotesBackupJson(raw).getOrThrow()
            app.scratchpad.mergeNotes(notes)
            "Restored ${notes.size} note(s) from Google Drive"
        }
    }

    fun friendlyAuthError(err: Throwable): String {
        val raw = err.message.orEmpty()
        return if (raw.contains("10:") || raw.contains("DEVELOPER_ERROR", ignoreCase = true) || raw.trim() == "10") {
            "Google Drive OAuth needs 1-time Google Cloud Android Client ID setup (Error 10)."
        } else {
            raw.ifBlank { "Google Drive sign-in failed." }
        }
    }

    suspend fun backupAllToDrive(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val folderId = getOrCreateVoiceFlowFolder(app, accessToken)
            val json = VoiceFlowBackupSerializer.serializeFullBackupJson(
                config = app.settings.current,
                notes = app.scratchpad.notes.value,
                snippets = app.snippets.snippets.value,
                clips = app.clipboardVault.clips.value
            )
            upsertFileInFolder(
                app = app,
                accessToken = accessToken,
                folderId = folderId,
                fileName = VoiceFlowBackupSerializer.FULL_BACKUP_JSON_FILENAME,
                mimeType = "application/json",
                contentBytes = json.toByteArray(Charsets.UTF_8)
            )
            val markdown = VoiceFlowBackupSerializer.renderScratchpadMarkdown(app.scratchpad.notes.value)
            upsertFileInFolder(
                app = app,
                accessToken = accessToken,
                folderId = folderId,
                fileName = VoiceFlowBackupSerializer.SCRATCHPAD_MD_FILENAME,
                mimeType = "text/markdown",
                contentBytes = markdown.toByteArray(Charsets.UTF_8)
            )
            val now = System.currentTimeMillis()
            app.settings.setLastDriveSyncEpochMs(now)
            app.settings.setLastDriveBackupEpochMs(now)
            "Backed up notes, snippets & clips to Drive/VoiceFlow"
        }
    }

    suspend fun restoreAllFromDrive(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val app = VoiceFlowApp.instance
            val folderId = findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '$DRIVE_FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false"
            ) ?: error("No VoiceFlow backup folder found on Google Drive.")

            val fileId = findFileId(
                app = app,
                accessToken = accessToken,
                query = "name = '${VoiceFlowBackupSerializer.FULL_BACKUP_JSON_FILENAME}' and '$folderId' in parents and trashed = false"
            ) ?: error("No ${VoiceFlowBackupSerializer.FULL_BACKUP_JSON_FILENAME} found in Drive/VoiceFlow.")

            val downloadUrl = "$FILES_ENDPOINT/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("alt", "media")
                .build()
            val req = Request.Builder()
                .url(downloadUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            val raw = app.httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("Drive download failed (HTTP ${resp.code}).")
                }
                body
            }
            val parsed = VoiceFlowBackupSerializer.parseFullBackupJson(raw).getOrThrow()
            LocalFolderSyncManager.applyParsedBackup(app, parsed)
        }
    }

    private fun getOrCreateVoiceFlowFolder(app: VoiceFlowApp, accessToken: String): String {
        val existing = findFileId(
            app = app,
            accessToken = accessToken,
            query = "name = '$DRIVE_FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false"
        )
        if (existing != null) return existing

        val meta = JSONObject()
            .put("name", DRIVE_FOLDER_NAME)
            .put("mimeType", FOLDER_MIME)
        val req = Request.Builder()
            .url(FILES_ENDPOINT)
            .header("Authorization", "Bearer $accessToken")
            .post(meta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return app.httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Failed to create Drive/VoiceFlow folder (HTTP ${resp.code}).")
            JSONObject(body).getString("id")
        }
    }

    private fun findFileId(app: VoiceFlowApp, accessToken: String, query: String): String? {
        val url = FILES_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("pageSize", "1")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return app.httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            val files = JSONObject(body).optJSONArray("files") ?: return@use null
            if (files.length() == 0) null else files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
        }
    }

    private fun upsertFileInFolder(
        app: VoiceFlowApp,
        accessToken: String,
        folderId: String,
        fileName: String,
        mimeType: String,
        contentBytes: ByteArray
    ) {
        val existingId = findFileId(
            app = app,
            accessToken = accessToken,
            query = "name = '$fileName' and '$folderId' in parents and trashed = false"
        )
        if (existingId != null) {
            val url = "$UPLOAD_ENDPOINT/$existingId".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "media")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .patch(contentBytes.toRequestBody(mimeType.toMediaType()))
                .build()
            app.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Failed to update $fileName on Drive (HTTP ${resp.code}).")
                }
            }
        } else {
            val meta = JSONObject()
                .put("name", fileName)
                .put("parents", JSONArray().put(folderId))
            val url = UPLOAD_ENDPOINT.toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "multipart")
                .build()
            val multipart = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(meta.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .addPart(contentBytes.toRequestBody(mimeType.toMediaType()))
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .post(multipart)
                .build()
            app.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Failed to upload $fileName to Drive (HTTP ${resp.code}).")
                }
            }
        }
    }
}
