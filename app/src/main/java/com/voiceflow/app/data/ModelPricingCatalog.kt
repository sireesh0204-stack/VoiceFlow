package com.voiceflow.app.data

import java.util.Locale
import kotlin.math.roundToInt

data class ModelPricing(
    val inputUsdPer1M: Double,
    val outputUsdPer1M: Double,
    val perMinuteUsd: Double? = null,
    val isVoiceModel: Boolean = false,
    val badgeTag: String? = null
)

/**
 * Offline verified model pricing catalog (Standard Paid Tier, USD per 1M tokens)
 * displayed exclusively in INR (₹) using the user's editable offline USD->INR rate.
 * Zero network calls are ever made for currency conversion or pricing lookup.
 */
object ModelPricingCatalog {

    const val DEFAULT_USD_TO_INR = 86.0f
    const val JAN_1_2027_EPOCH_MS = 1798761600000L

    // Typical rewrite call size used for "~X rewrites/₹1" estimate.
    private const val AVG_REWRITE_INPUT_TOKENS = 200.0
    private const val AVG_REWRITE_OUTPUT_TOKENS = 80.0

    fun lookup(
        modelId: String,
        isVoiceHint: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ModelPricing? {
        val id = modelId.trim().lowercase(Locale.ROOT)
        if (id.isEmpty()) return null

        // Local on-device models are 100% free (₹0)
        if (id.startsWith("local-")) {
            return ModelPricing(
                inputUsdPer1M = 0.0,
                outputUsdPer1M = 0.0,
                perMinuteUsd = if (isVoiceHint) 0.0 else null,
                isVoiceModel = isVoiceHint,
                badgeTag = "Free ₹0"
            )
        }

        val is2027OrLater = nowEpochMs >= JAN_1_2027_EPOCH_MS

        // Dedicated voice / transcription models
        if (id.contains("gpt-4o-mini-transcribe")) {
            return ModelPricing(1.25, 5.00, perMinuteUsd = 0.003, isVoiceModel = true, badgeTag = "Low cost")
        }
        if (id.contains("gpt-4o-transcribe")) {
            return ModelPricing(2.50, 10.00, perMinuteUsd = 0.006, isVoiceModel = true, badgeTag = "Live")
        }
        if (id.contains("whisper-large-v3-turbo")) {
            return ModelPricing(0.0, 0.0, perMinuteUsd = 0.00067, isVoiceModel = true, badgeTag = "Lowest cost")
        }
        if (id.contains("whisper-large-v3")) {
            return ModelPricing(0.0, 0.0, perMinuteUsd = 0.00185, isVoiceModel = true)
        }
        if (id == "whisper-1") {
            return ModelPricing(0.0, 0.0, perMinuteUsd = 0.006, isVoiceModel = true)
        }
        if (id.contains("voxtral-mini")) {
            return ModelPricing(0.0, 0.0, perMinuteUsd = 0.001, isVoiceModel = true, badgeTag = "Lowest cost")
        }
        if (id.contains("transcribe-live")) {
            return ModelPricing(
                inputUsdPer1M = 3.50,
                outputUsdPer1M = 21.00,
                perMinuteUsd = 0.009,
                isVoiceModel = true,
                badgeTag = "Live"
            )
        }
        if (id.contains("transcribe")) {
            return ModelPricing(
                inputUsdPer1M = 2.00,
                outputUsdPer1M = 12.00,
                perMinuteUsd = 0.005,
                isVoiceModel = true,
                badgeTag = "Lowest cost"
            )
        }

        // Gemini text / rewrite models
        return when {
            id.contains("gemini-3.1-flash-lite") -> ModelPricing(
                inputUsdPer1M = 0.25,
                outputUsdPer1M = 1.50,
                isVoiceModel = isVoiceHint,
                badgeTag = "Lowest cost"
            )
            id.contains("gemini-3.5-flash-lite") -> ModelPricing(
                inputUsdPer1M = 0.30,
                outputUsdPer1M = 2.50,
                isVoiceModel = isVoiceHint,
                badgeTag = "Best value"
            )
            id.contains("gemini-2.5-flash-lite") -> ModelPricing(
                inputUsdPer1M = 0.10,
                outputUsdPer1M = 0.40,
                isVoiceModel = isVoiceHint,
                badgeTag = "Lowest cost"
            )
            id.contains("gemini-2.5-flash") -> ModelPricing(
                inputUsdPer1M = 0.30,
                outputUsdPer1M = 2.50,
                isVoiceModel = isVoiceHint,
                badgeTag = "Best value"
            )
            id.contains("gemini-3.8-flash") || id.contains("gemini-3.6-flash") -> {
                val input = if (is2027OrLater) 1.50 else 0.75
                val output = if (is2027OrLater) 7.50 else 3.75
                ModelPricing(
                    inputUsdPer1M = input,
                    outputUsdPer1M = output,
                    isVoiceModel = isVoiceHint
                )
            }
            id.contains("gemini-4-hydrogen") || id.contains("gemini-helium") -> ModelPricing(
                inputUsdPer1M = 1.50,
                outputUsdPer1M = 7.50,
                isVoiceModel = isVoiceHint
            )
            id.contains("gemini-4-neon") || id.contains("gemini-4-argon") -> ModelPricing(
                inputUsdPer1M = 3.00,
                outputUsdPer1M = 15.00,
                isVoiceModel = isVoiceHint
            )
            id.contains("gemini-4-carbon") -> ModelPricing(
                inputUsdPer1M = 4.00,
                outputUsdPer1M = 20.00,
                isVoiceModel = isVoiceHint
            )
            // OpenAI rewrite models
            id.contains("gpt-4.1-nano") -> ModelPricing(0.10, 0.40, isVoiceModel = isVoiceHint, badgeTag = "Lowest cost")
            id.contains("gpt-4o-mini") -> ModelPricing(0.15, 0.60, isVoiceModel = isVoiceHint, badgeTag = "Best value")
            id.contains("gpt-4.1-mini") -> ModelPricing(0.40, 1.60, isVoiceModel = isVoiceHint)
            id.contains("o4-mini") -> ModelPricing(1.10, 4.40, isVoiceModel = isVoiceHint)
            // Anthropic rewrite models
            id.contains("claude-3-5-haiku") || id.contains("claude-3.5-haiku") -> ModelPricing(0.80, 4.00, isVoiceModel = isVoiceHint, badgeTag = "Best value")
            id.contains("claude-haiku-4-5") -> ModelPricing(1.00, 5.00, isVoiceModel = isVoiceHint)
            id.contains("claude-sonnet-4") -> ModelPricing(3.00, 15.00, isVoiceModel = isVoiceHint)
            // Groq / Mistral / Llama rewrite models
            id.contains("llama-3.1-8b-instant") -> ModelPricing(0.05, 0.08, isVoiceModel = isVoiceHint, badgeTag = "Lowest cost")
            id.contains("llama-3.3-70b") -> ModelPricing(0.59, 0.79, isVoiceModel = isVoiceHint, badgeTag = "Best value")
            id.contains("ministral-8b") -> ModelPricing(0.10, 0.10, isVoiceModel = isVoiceHint, badgeTag = "Lowest cost")
            id.contains("mistral-small") -> ModelPricing(0.10, 0.30, isVoiceModel = isVoiceHint, badgeTag = "Best value")
            else -> null
        }
    }

    fun computeCallCostInr(
        modelId: String,
        inputTokens: Long,
        outputTokens: Long,
        audioSeconds: Double,
        usdToInrRate: Float,
        isVoiceHint: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Double {
        val pricing = lookup(modelId, isVoiceHint = isVoiceHint, nowEpochMs = nowEpochMs) ?: return 0.0
        val rate = usdToInrRate.toDouble().coerceAtLeast(1.0)
        val hasTokens = inputTokens > 0L || outputTokens > 0L
        val usdCost = if (hasTokens) {
            (inputTokens.coerceAtLeast(0L) / 1_000_000.0) * pricing.inputUsdPer1M +
                (outputTokens.coerceAtLeast(0L) / 1_000_000.0) * pricing.outputUsdPer1M
        } else if (pricing.perMinuteUsd != null && audioSeconds > 0.0) {
            (audioSeconds / 60.0) * pricing.perMinuteUsd
        } else {
            0.0
        }
        return (usdCost * rate).coerceAtLeast(0.0)
    }

    fun formatInr(amountInr: Double): String {
        val safe = amountInr.coerceAtLeast(0.0)
        return when {
            safe == 0.0 -> "₹0.00"
            safe < 0.01 -> String.format(Locale.US, "₹%.4f", safe)
            safe < 1.0 -> String.format(Locale.US, "₹%.3f", safe)
            else -> String.format(Locale.US, "₹%.2f", safe)
        }
    }

    fun formatInrPer1M(usdPer1M: Double, usdToInrRate: Float): String {
        val inr = usdPer1M * usdToInrRate.toDouble().coerceAtLeast(1.0)
        return "₹${inr.roundToInt()}"
    }

    fun formatModelPickerSubtitle(
        modelId: String,
        usdToInrRate: Float,
        isVoiceModel: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val pricing = lookup(modelId, isVoiceHint = isVoiceModel, nowEpochMs = nowEpochMs)
            ?: return "Custom pricing"
        if (pricing.inputUsdPer1M == 0.0 && pricing.outputUsdPer1M == 0.0 && (pricing.perMinuteUsd ?: 0.0) == 0.0) {
            return "Free ₹0 · Runs offline on device"
        }
        val rate = usdToInrRate.toDouble().coerceAtLeast(1.0)
        return if (pricing.isVoiceModel && pricing.perMinuteUsd != null) {
            val perMinInr = pricing.perMinuteUsd * rate
            val minPerRe = if (perMinInr > 0.0) 1.0 / perMinInr else 0.0
            String.format(Locale.US, "~₹%.2f/min · ~%.1f min/₹1", perMinInr, minPerRe)
        } else {
            val inInr = pricing.inputUsdPer1M * rate
            val outInr = pricing.outputUsdPer1M * rate
            val avgCostUsd = (AVG_REWRITE_INPUT_TOKENS / 1_000_000.0) * pricing.inputUsdPer1M +
                (AVG_REWRITE_OUTPUT_TOKENS / 1_000_000.0) * pricing.outputUsdPer1M
            val avgCostInr = avgCostUsd * rate
            val rewritesPerRe = if (avgCostInr > 0.0) (1.0 / avgCostInr).roundToInt() else 0
            String.format(
                Locale.US,
                "In ₹%d · Out ₹%d /1M · ~%d rewrites/₹1",
                inInr.roundToInt(),
                outInr.roundToInt(),
                rewritesPerRe
            )
        }
    }

    fun formatGlanceBadge(
        modelId: String,
        usdToInrRate: Float,
        isVoiceModel: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val pricing = lookup(modelId, isVoiceHint = isVoiceModel, nowEpochMs = nowEpochMs)
            ?: return "Custom rate"
        if (pricing.inputUsdPer1M == 0.0 && pricing.outputUsdPer1M == 0.0 && (pricing.perMinuteUsd ?: 0.0) == 0.0) {
            return "Free ₹0 · Local"
        }
        val rate = usdToInrRate.toDouble().coerceAtLeast(1.0)
        return if (pricing.isVoiceModel && pricing.perMinuteUsd != null) {
            val perMinInr = pricing.perMinuteUsd * rate
            String.format(Locale.US, "~₹%.2f/min", perMinInr)
        } else {
            val avgCostUsd = (AVG_REWRITE_INPUT_TOKENS / 1_000_000.0) * pricing.inputUsdPer1M +
                (AVG_REWRITE_OUTPUT_TOKENS / 1_000_000.0) * pricing.outputUsdPer1M
            val avgCostInr = avgCostUsd * rate
            val rewritesPerRe = if (avgCostInr > 0.0) (1.0 / avgCostInr).roundToInt() else 0
            "~$rewritesPerRe/₹1"
        }
    }
}
