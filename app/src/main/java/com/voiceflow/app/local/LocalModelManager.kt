package com.voiceflow.app.local

import android.content.Context
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.LocalModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed class LocalDownloadState {
    data object NotDownloaded : LocalDownloadState()
    data class Downloading(
        val progress: Float,
        val downloadedMb: Float,
        val totalMb: Float
    ) : LocalDownloadState()
    data object Extracting : LocalDownloadState()
    data class Downloaded(val sizeBytes: Long) : LocalDownloadState()
    data class Failed(val message: String) : LocalDownloadState()
}

/**
 * Manages on-device downloads, extraction (`.tar.bz2`), cancellation, and deletion of
 * local voice (sherpa-onnx) and rewrite (LiteRT-LM) models inside app-private storage.
 */
class LocalModelManager(context: Context) {

    private val rootDir = File(context.filesDir, "local_models").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val downloadClient = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val _states = MutableStateFlow<Map<String, LocalDownloadState>>(scanInstalledStates())
    val states: StateFlow<Map<String, LocalDownloadState>> = _states.asStateFlow()

    fun getModelDir(modelId: String): File = File(rootDir, sanitizeId(modelId))

    fun getReadyMarker(modelId: String): File = File(getModelDir(modelId), ".ready")

    fun isDownloaded(modelId: String): Boolean =
        _states.value[modelId] is LocalDownloadState.Downloaded || getReadyMarker(modelId).exists()

    fun getLiteRtModelFile(modelId: String): File? {
        val spec = LocalModelCatalog.findById(modelId) ?: return null
        val file = File(getModelDir(modelId), spec.fileName)
        return file.takeIf { it.exists() && it.length() > 1024L }
    }

    fun startDownload(spec: LocalModelSpec) {
        if (activeJobs[spec.id]?.isActive == true) return
        if (!spec.downloadUrl.startsWith("https://")) {
            setState(spec.id, LocalDownloadState.Failed("Only HTTPS downloads are allowed"))
            return
        }

        val job = scope.launch {
            val targetDir = getModelDir(spec.id)
            val tmpFile = File(rootDir, "${sanitizeId(spec.id)}.download.tmp")
            try {
                setState(spec.id, LocalDownloadState.Downloading(0f, 0f, spec.storageMb.toFloat()))
                targetDir.mkdirs()

                val request = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "VoiceFlow-Android/1.0")
                    .build()

                downloadClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty download body")
                    val totalBytes = body.contentLength().takeIf { it > 0L }
                        ?: (spec.storageMb.toLong() * 1024L * 1024L)
                    var downloaded = 0L
                    var lastEmitMs = 0L
                    val buf = ByteArray(32 * 1024)

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            while (isActive) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 160L) {
                                    lastEmitMs = now
                                    val progress = (downloaded.toDouble() / totalBytes.toDouble())
                                        .toFloat()
                                        .coerceIn(0f, 0.99f)
                                    setState(
                                        spec.id,
                                        LocalDownloadState.Downloading(
                                            progress = progress,
                                            downloadedMb = downloaded / (1024f * 1024f),
                                            totalMb = totalBytes / (1024f * 1024f)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isActive) throw CancellationException("Download cancelled")

                // Clear previous files in targetDir before placing new files
                targetDir.listFiles()?.forEach { it.deleteRecursively() }

                if (spec.isTarBz2) {
                    setState(spec.id, LocalDownloadState.Extracting)
                    extractTarBz2(tmpFile, targetDir)
                    tmpFile.delete()
                } else {
                    val destFile = File(targetDir, spec.fileName)
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                }

                getReadyMarker(spec.id).writeText("ok")
                val finalSize = computeDirSize(targetDir)
                setState(spec.id, LocalDownloadState.Downloaded(finalSize))
            } catch (e: CancellationException) {
                tmpFile.delete()
                if (!getReadyMarker(spec.id).exists()) {
                    targetDir.deleteRecursively()
                    setState(spec.id, LocalDownloadState.NotDownloaded)
                }
            } catch (e: Exception) {
                tmpFile.delete()
                targetDir.deleteRecursively()
                setState(spec.id, LocalDownloadState.Failed(e.message ?: "Download failed"))
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun cancelDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        getModelDir(modelId).deleteRecursively()
        File(rootDir, "${sanitizeId(modelId)}.download.tmp").delete()
        setState(modelId, LocalDownloadState.NotDownloaded)
    }

    private fun extractTarBz2(archiveFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        val buf = ByteArray(32 * 1024)
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val outFile = File(destDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalDest + File.separator)) {
                                throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val len = tis.read(buf)
                                        if (len <= 0) break
                                        fos.write(buf, 0, len)
                                    }
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun scanInstalledStates(): Map<String, LocalDownloadState> {
        return LocalModelCatalog.ALL_MODELS.associate { spec ->
            val dir = getModelDir(spec.id)
            val state = if (getReadyMarker(spec.id).exists()) {
                LocalDownloadState.Downloaded(computeDirSize(dir))
            } else {
                LocalDownloadState.NotDownloaded
            }
            spec.id to state
        }
    }

    private fun computeDirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { computeDirSize(it) } ?: 0L
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun setState(modelId: String, state: LocalDownloadState) {
        _states.update { it + (modelId to state) }
    }
}
