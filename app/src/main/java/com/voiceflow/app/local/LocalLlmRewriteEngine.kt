package com.voiceflow.app.local

import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.provider.PhraseRewriteService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * 100% offline on-device phrase rewriter powered by Google's MediaPipe Tasks GenAI
 * (`com.google.mediapipe:tasks-genai`), running downloaded `.task` models locally on device.
 * Automatically unloads cached weights after 60s of inactivity to keep phone RAM free.
 */
object LocalLlmRewriteEngine {

    private const val MAX_USER_CHARS = 2_400
    private const val IDLE_UNLOAD_SECONDS = 60L

    private val lock = Any()
    private var cachedModelId: String? = null
    private var cachedInference: LlmInference? = null
    private var pendingUnload: ScheduledFuture<*>? = null
    private val idleExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "VoiceFlow-LlmIdle").apply { isDaemon = true }
    }

    suspend fun rewrite(
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String>
    ): String {
        val systemPrompt = PhraseRewriteService.buildSystemPrompt(style, customVocabulary)
        return generateRaw(modelId = modelId, systemPrompt = systemPrompt, userText = inputText)
    }

    suspend fun generateRaw(
        modelId: String,
        systemPrompt: String,
        userText: String
    ): String = withContext(Dispatchers.IO) {
        val spec = LocalModelCatalog.findById(modelId)
            ?: throw IllegalStateException("Unknown local rewrite model: $modelId")
        val modelFile = VoiceFlowApp.instance.localModels.getLiteRtModelFile(modelId)
            ?: throw IllegalStateException("Download ${spec.displayName} first in Models → Local")

        cancelScheduledUnload()
        try {
            val llm = getOrLoadInference(modelId, modelFile.absolutePath)
            val safeUserText = userText.trim().take(MAX_USER_CHARS)
            val prompt = buildString {
                append("<|im_start|>system\n")
                append(systemPrompt)
                append("<|im_end|>\n<|im_start|>user\n")
                append(safeUserText)
                append("<|im_end|>\n<|im_start|>assistant\n")
            }
            val raw = llm.generateResponse(prompt).orEmpty()
            stripThinkTags(raw).trim()
        } finally {
            scheduleIdleUnload()
        }
    }

    private fun getOrLoadInference(modelId: String, modelPath: String): LlmInference = synchronized(lock) {
        if (cachedModelId == modelId && cachedInference != null) {
            return cachedInference!!
        }
        runCatching { cachedInference?.close() }
        cachedInference = null
        cachedModelId = null

        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(1024)
            .build()
        val created = LlmInference.createFromOptions(VoiceFlowApp.instance, options)
        cachedInference = created
        cachedModelId = modelId
        created
    }

    private fun cancelScheduledUnload() {
        synchronized(lock) {
            pendingUnload?.cancel(false)
            pendingUnload = null
        }
    }

    private fun scheduleIdleUnload() {
        synchronized(lock) {
            pendingUnload?.cancel(false)
            pendingUnload = idleExecutor.schedule({
                release()
            }, IDLE_UNLOAD_SECONDS, TimeUnit.SECONDS)
        }
    }

    fun release() {
        synchronized(lock) {
            pendingUnload?.cancel(false)
            pendingUnload = null
            runCatching { cachedInference?.close() }
            cachedInference = null
            cachedModelId = null
        }
    }

    internal fun stripThinkTags(raw: String): String {
        return raw.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }
}
