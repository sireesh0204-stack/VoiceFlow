package com.voiceflow.app.local

import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.provider.PhraseRewriteService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 100% offline on-device phrase rewriter powered by Google's MediaPipe Tasks GenAI
 * (`com.google.mediapipe:tasks-genai`), running downloaded `.task` models locally on device.
 */
object LocalLlmRewriteEngine {

    private val lock = Any()
    private var cachedModelId: String? = null
    private var cachedInference: LlmInference? = null

    suspend fun rewrite(
        modelId: String,
        inputText: String,
        style: RefinementStyle,
        customVocabulary: List<String>
    ): String = withContext(Dispatchers.IO) {
        val spec = LocalModelCatalog.findById(modelId)
            ?: throw IllegalStateException("Unknown local rewrite model: $modelId")
        val modelFile = VoiceFlowApp.instance.localModels.getLiteRtModelFile(modelId)
            ?: throw IllegalStateException("Download ${spec.displayName} first in Models → Local")

        val llm = getOrLoadInference(modelId, modelFile.absolutePath)
        val systemPrompt = PhraseRewriteService.buildSystemPrompt(style, customVocabulary)
        val prompt = buildString {
            append("<|im_start|>system\n")
            append(systemPrompt)
            append("<|im_end|>\n<|im_start|>user\n")
            append(inputText)
            append("<|im_end|>\n<|im_start|>assistant\n")
        }
        val raw = llm.generateResponse(prompt).orEmpty()
        stripThinkTags(raw).trim()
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

    fun release() {
        synchronized(lock) {
            runCatching { cachedInference?.close() }
            cachedInference = null
            cachedModelId = null
        }
    }

    internal fun stripThinkTags(raw: String): String {
        return raw.replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }
}
