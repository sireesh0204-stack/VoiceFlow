package com.voiceflow.app

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.ModelPricingCatalog
import com.voiceflow.app.data.ThinkingEffort
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.UsageCallRecord
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.data.UsageStatsReducer
import com.voiceflow.app.data.UsageTimeFilter
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.LiveServerEvent
import com.voiceflow.app.local.LocalLlmRewriteEngine
import com.voiceflow.app.provider.PhraseRewriteService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PricingAndUsageStatsTest {

    @Test
    fun formattersNeverEmitUsdSymbol() {
        val rewriteSubtitle = ModelPricingCatalog.formatModelPickerSubtitle("gemini-3.5-flash-lite", 86f)
        val voiceSubtitle = ModelPricingCatalog.formatModelPickerSubtitle("gemini-transcribe-live-1", 86f, isVoiceModel = true)
        val glanceRewrite = ModelPricingCatalog.formatGlanceBadge("gemini-3.1-flash-lite", 86f)
        val glanceVoice = ModelPricingCatalog.formatGlanceBadge("gemini-transcribe-live-1", 86f, isVoiceModel = true)

        assertFalse(rewriteSubtitle.contains("$"))
        assertFalse(voiceSubtitle.contains("$"))
        assertFalse(glanceRewrite.contains("$"))
        assertFalse(glanceVoice.contains("$"))
        assertTrue(rewriteSubtitle.contains("₹"))
        assertTrue(voiceSubtitle.contains("₹"))
    }

    @Test
    fun modelPricingCostOrderingMatchesOfficialTiers() {
        val lite31 = ModelPricingCatalog.computeCallCostInr("gemini-3.1-flash-lite", 1000, 500, 0.0, 86f)
        val lite35 = ModelPricingCatalog.computeCallCostInr("gemini-3.5-flash-lite", 1000, 500, 0.0, 86f)
        val helium = ModelPricingCatalog.computeCallCostInr("gemini-helium", 1000, 500, 0.0, 86f)
        val carbon = ModelPricingCatalog.computeCallCostInr("gemini-4-carbon", 1000, 500, 0.0, 86f)

        assertTrue(lite31 < lite35)
        assertTrue(lite35 < helium)
        assertTrue(helium < carbon)
    }

    @Test
    fun resolveGeminiThinkingLevelClampsUnsupportedMinimalToLow() {
        assertEquals("MINIMAL", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-3.5-flash-lite", ThinkingEffort.AUTO))
        assertEquals("MINIMAL", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-3.1-flash-lite", ThinkingEffort.MINIMAL))
        assertEquals("LOW", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-helium", ThinkingEffort.AUTO))
        assertEquals("LOW", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-helium", ThinkingEffort.MINIMAL))
        assertEquals("LOW", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-4-hydrogen", ThinkingEffort.MINIMAL))
        assertEquals("HIGH", PhraseRewriteService.resolveGeminiThinkingLevel("gemini-3.8-flash", ThinkingEffort.HIGH))
        assertNull(PhraseRewriteService.resolveGeminiThinkingLevel("gemini-2.5-flash", ThinkingEffort.LOW))
    }

    @Test
    fun geminiLiveProtocolInjectsThinkingConfigOnlyForNonDedicatedModels() {
        val dedicated = GeminiLiveProtocol.buildSetupJson(
            modelId = "gemini-transcribe-live-1",
            mode = TranscriptionMode.SMART,
            thinkingEffort = ThinkingEffort.HIGH
        )
        assertFalse(dedicated.contains("thinkingConfig"))

        val conversational = GeminiLiveProtocol.buildSetupJson(
            modelId = "gemini-4-live",
            mode = TranscriptionMode.SMART,
            thinkingEffort = ThinkingEffort.LOW
        )
        assertTrue(conversational.contains("thinkingConfig"))
        assertTrue(conversational.contains("\"LOW\""))
    }

    @Test
    fun geminiLiveProtocolParsesUsageMetadataEvent() {
        val payload = """{"usageMetadata":{"promptTokenCount":120,"responseTokenCount":30,"thoughtsTokenCount":5}}"""
        val events = GeminiLiveProtocol.parseServerMessage(payload)
        val usage = events.filterIsInstance<LiveServerEvent.UsageMetadata>().firstOrNull()
        assertEquals(120L, usage?.inputTokens)
        assertEquals(35L, usage?.outputTokens)
    }

    @Test
    fun usageStatsReducerTracksRupeeMilestonesAndTimeFilters() {
        val now = 1_797_900_000_000L
        val records = listOf(
            UsageCallRecord(now - 3_600_000L * 40, UsageCallType.DICTATION, "gemini-transcribe-live-1", 0, 0, 60.0, 0.70),
            UsageCallRecord(now - 1_000L, UsageCallType.REWRITE, "gemini-3.5-flash-lite", 500, 200, 0.0, 0.50),
            UsageCallRecord(now, UsageCallType.REWRITE, "gemini-3.5-flash-lite", 400, 100, 0.0, 0.25)
        )

        val allTime = UsageStatsReducer.computeSnapshot(records, UsageTimeFilter.ALL_TIME, nowEpochMs = now)
        assertEquals(1, allTime.milestones.size)
        assertEquals(1, allTime.milestones.first().rupeeIndex)
        assertEquals(2, allTime.currentBucket.rupeeIndex)
        assertEquals(0.45, allTime.currentBucket.spendInCurrentRupeeInr, 0.001)
        assertEquals(3, allTime.filtered.callCount)

        val today = UsageStatsReducer.computeSnapshot(records, UsageTimeFilter.TODAY, nowEpochMs = now)
        assertEquals(2, today.filtered.callCount)
        assertEquals(0.75, today.filtered.totalInr, 0.001)
    }

    @Test
    fun builtInProvidersFilterVoiceAndRewriteCapabilities() {
        val providers = ApiProviderProfile.defaultBuiltInProviders()
        val ids = providers.map { it.id }.toSet()
        assertTrue(ApiProviderProfile.DEFAULT_GEMINI_ID in ids)
        assertTrue(ApiProviderProfile.DEFAULT_OPENAI_ID in ids)
        assertTrue(ApiProviderProfile.DEFAULT_ANTHROPIC_ID in ids)
        assertTrue(ApiProviderProfile.DEFAULT_OPENROUTER_ID in ids)
        assertTrue(ApiProviderProfile.DEFAULT_NVIDIA_ID in ids)
        assertTrue(ApiProviderProfile.LOCAL_PROVIDER_ID in ids)

        val anthropic = providers.first { it.id == ApiProviderProfile.DEFAULT_ANTHROPIC_ID }
        assertTrue(anthropic.voiceModels.isEmpty())
        assertTrue(anthropic.rewriteModels.isNotEmpty())
    }

    @Test
    fun localModelCatalogSpecsAreValidAndFreeInInr() {
        assertTrue(LocalModelCatalog.VOICE_MODELS.isNotEmpty())
        assertTrue(LocalModelCatalog.REWRITE_MODELS.isNotEmpty())
        for (spec in LocalModelCatalog.ALL_MODELS) {
            assertTrue(spec.downloadUrl.startsWith("https://"))
            assertTrue(spec.ramMb > 0)
            assertTrue(spec.storageMb > 0)
            assertTrue(spec.ratingOutOf5 in 1.0f..5.0f)
            val subtitle = ModelPricingCatalog.formatModelPickerSubtitle(spec.id, 86f)
            assertTrue(subtitle.contains("₹0"))
            assertFalse(subtitle.contains("$"))
        }
        assertEquals("Clean text.", LocalLlmRewriteEngine.stripThinkTags("<think>hmm</think>\nClean text."))
    }
}
