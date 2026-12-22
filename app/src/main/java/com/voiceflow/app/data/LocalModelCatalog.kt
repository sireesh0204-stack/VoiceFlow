package com.voiceflow.app.data

enum class LocalModelKind {
    VOICE_STT,
    REWRITE_LLM
}

enum class LocalModelArch {
    ONLINE_TRANSDUCER,
    OFFLINE_MOONSHINE,
    OFFLINE_PARAKEET_TDT,
    OFFLINE_WHISPER,
    LITERT_LM
}

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val kind: LocalModelKind,
    val arch: LocalModelArch,
    val ratingOutOf5: Float,
    val ramMb: Int,
    val storageMb: Int,
    val languages: String,
    val badge: String,
    val description: String,
    val downloadUrl: String,
    val isTarBz2: Boolean,
    val fileName: String
) {
    fun formatRam(): String = if (ramMb >= 1000) {
        String.format(java.util.Locale.US, "%.1f GB RAM", ramMb / 1024f)
    } else {
        "~$ramMb MB RAM"
    }

    fun formatStorage(): String = if (storageMb >= 1000) {
        String.format(java.util.Locale.US, "%.2f GB", storageMb / 1024f)
    } else {
        "$storageMb MB"
    }

    fun toDiscoveredModel(): DiscoveredModel = DiscoveredModel(
        id = id,
        displayName = displayName,
        isVoiceCapable = kind == LocalModelKind.VOICE_STT,
        isRewriteCapable = kind == LocalModelKind.REWRITE_LLM,
        voiceTransport = if (kind == LocalModelKind.VOICE_STT) VoiceTransport.LOCAL_ON_DEVICE else null,
        supportedMethods = listOf("local")
    )
}

/**
 * Curated catalog of real, ungated, mobile-compatible on-device models for Android (arm64-v8a).
 * All URLs are direct public downloads (GitHub k2-fsa/sherpa-onnx & HuggingFace litert-community).
 */
object LocalModelCatalog {

    val VOICE_MODELS: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "local-zipformer-en",
            displayName = "Zipformer Live EN",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.ONLINE_TRANSDUCER,
            ratingOutOf5 = 4.5f,
            ramMb = 160,
            storageMb = 55,
            languages = "English",
            badge = "True Live",
            description = "Instant word-by-word live streaming on CPU",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06.tar.bz2"
        ),
        LocalModelSpec(
            id = "local-moonshine-tiny-en",
            displayName = "Moonshine Tiny EN",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.OFFLINE_MOONSHINE,
            ratingOutOf5 = 4.3f,
            ramMb = 120,
            storageMb = 29,
            languages = "English",
            badge = "Ultra-Light",
            description = "Smallest & fastest offline English dictation",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27.tar.bz2"
        ),
        LocalModelSpec(
            id = "local-moonshine-base-en",
            displayName = "Moonshine Base EN",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.OFFLINE_MOONSHINE,
            ratingOutOf5 = 4.7f,
            ramMb = 260,
            storageMb = 106,
            languages = "English",
            badge = "Best Balance",
            description = "Crisp accuracy & fast response on mobile",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-base-en-quantized-2026-02-27.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-moonshine-base-en-quantized-2026-02-27.tar.bz2"
        ),
        LocalModelSpec(
            id = "local-parakeet-tdt-0.6b",
            displayName = "NVIDIA Parakeet TDT 0.6B",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.OFFLINE_PARAKEET_TDT,
            ratingOutOf5 = 4.9f,
            ramMb = 720,
            storageMb = 466,
            languages = "English + 25 EU",
            badge = "Top Accuracy",
            description = "Flagship near-cloud accuracy (INT8 quantized)",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2"
        ),
        LocalModelSpec(
            id = "local-whisper-base-multi",
            displayName = "Whisper Base Multilingual",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.OFFLINE_WHISPER,
            ratingOutOf5 = 4.4f,
            ramMb = 380,
            storageMb = 198,
            languages = "99 Languages",
            badge = "Multilingual",
            description = "Supports English, Hindi, Telugu & Hinglish",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-whisper-base.tar.bz2"
        ),
        LocalModelSpec(
            id = "local-whisper-small-multi",
            displayName = "Whisper Small Multilingual",
            kind = LocalModelKind.VOICE_STT,
            arch = LocalModelArch.OFFLINE_WHISPER,
            ratingOutOf5 = 4.7f,
            ramMb = 780,
            storageMb = 610,
            languages = "99 Languages",
            badge = "Best Hinglish",
            description = "High accuracy across Indian accents & languages",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            isTarBz2 = true,
            fileName = "sherpa-onnx-whisper-small.tar.bz2"
        )
    )

    val REWRITE_MODELS: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "local-smollm-135m",
            displayName = "SmolLM 135M Instruct",
            kind = LocalModelKind.REWRITE_LLM,
            arch = LocalModelArch.LITERT_LM,
            ratingOutOf5 = 3.8f,
            ramMb = 280,
            storageMb = 159,
            languages = "English",
            badge = "Ultra-Tiny",
            description = "Lightest on-device cleanup for quick punctuation",
            downloadUrl = "https://huggingface.co/litert-community/SmolLM-135M-Instruct/resolve/main/SmolLM-135M-Instruct_multi-prefill-seq_q8_ekv1280.task",
            isTarBz2 = false,
            fileName = "SmolLM-135M-Instruct_multi-prefill-seq_q8_ekv1280.task"
        ),
        LocalModelSpec(
            id = "local-qwen2.5-0.5b",
            displayName = "Qwen2.5 0.5B Instruct",
            kind = LocalModelKind.REWRITE_LLM,
            arch = LocalModelArch.LITERT_LM,
            ratingOutOf5 = 4.4f,
            ramMb = 750,
            storageMb = 521,
            languages = "Multilingual",
            badge = "Best Compact",
            description = "Fast on-device grammar, Polish & 5-tone rewriting",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            isTarBz2 = false,
            fileName = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        ),
        LocalModelSpec(
            id = "local-tinyllama-1.1b",
            displayName = "TinyLlama 1.1B Chat",
            kind = LocalModelKind.REWRITE_LLM,
            arch = LocalModelArch.LITERT_LM,
            ratingOutOf5 = 4.2f,
            ramMb = 1400,
            storageMb = 1095,
            languages = "English",
            badge = "Fast English",
            description = "Balanced 1.1B local editor for everyday messages",
            downloadUrl = "https://huggingface.co/litert-community/TinyLlama-1.1B-Chat-v1.0/resolve/main/TinyLlama-1.1B-Chat-v1.0_multi-prefill-seq_q8_ekv1280.task",
            isTarBz2 = false,
            fileName = "TinyLlama-1.1B-Chat-v1.0_multi-prefill-seq_q8_ekv1280.task"
        ),
        LocalModelSpec(
            id = "local-qwen2.5-1.5b",
            displayName = "Qwen2.5 1.5B Instruct",
            kind = LocalModelKind.REWRITE_LLM,
            arch = LocalModelArch.LITERT_LM,
            ratingOutOf5 = 4.8f,
            ramMb = 2000,
            storageMb = 1524,
            languages = "Multilingual",
            badge = "Top Quality",
            description = "Flagship offline 5-tone & Hinglish editor",
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            isTarBz2 = false,
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        )
    )

    val ALL_MODELS: List<LocalModelSpec> = VOICE_MODELS + REWRITE_MODELS

    fun findById(id: String): LocalModelSpec? = ALL_MODELS.firstOrNull { it.id == id }
}
