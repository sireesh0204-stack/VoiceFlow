package com.voiceflow.app

import com.voiceflow.app.accessibility.InputScopeSnapshot
import com.voiceflow.app.accessibility.InputScopeTracker
import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.data.ClipboardClip
import com.voiceflow.app.data.ClipboardVaultReducer
import com.voiceflow.app.data.KeyboardHeightMode
import com.voiceflow.app.data.KeyboardPillId
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.ModelPricingCatalog
import com.voiceflow.app.data.OfflineMacroExpander
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.SavedSnippet
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.ScratchpadReducer
import com.voiceflow.app.data.SnippetsReducer
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import com.voiceflow.app.data.VoiceFlowConfig
import com.voiceflow.app.data.ThinkingEffort
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.UsageCallRecord
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.data.UsageStatsReducer
import com.voiceflow.app.data.UsageTimeFilter
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.LiveServerEvent
import com.voiceflow.app.local.LocalLlmRewriteEngine
import com.voiceflow.app.provider.ArticleTextExtractor
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.ui.VoiceFlowActionActivity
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

    @Test
    fun orbitStylesContainPolishProCasualSummarizeClipboard() {
        assertEquals(
            listOf(
                RefinementStyle.POLISH,
                RefinementStyle.PROFESSIONAL,
                RefinementStyle.CASUAL,
                RefinementStyle.SUMMARIZE,
                RefinementStyle.CLIPBOARD
            ),
            RefinementStyle.ORBIT_STYLES
        )
    }

    @Test
    fun clipboardVaultReducerPinsAndPreservesPinnedOnClear() {
        var list = ClipboardVaultReducer.save(emptyList(), "First clip", pinned = false, source = "Selection", nowEpochMs = 100L)
        list = ClipboardVaultReducer.save(list, "Second clip", pinned = true, source = "Summary", nowEpochMs = 200L)
        list = ClipboardVaultReducer.save(list, "Third clip", pinned = false, source = "Clipboard", nowEpochMs = 300L)

        // Pinned clip stays at index 0 ahead of newer unpinned clips
        assertEquals("Second clip", list.first().text)
        assertTrue(list.first().pinned)

        // Clear unpinned preserves pinned clips only
        val afterClear = ClipboardVaultReducer.clearUnpinned(list)
        assertEquals(1, afterClear.size)
        assertEquals("Second clip", afterClear.first().text)
    }

    @Test
    fun inputScopeTrackerActivatesOnSelectionAndBrowsersButHidesOnPasswords() {
        val onSelection = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = false,
                imeTopPx = null,
                editableFocused = false,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = false,
                hasTextSelection = true
            )
        )
        assertTrue(onSelection.visible)

        val onBrowser = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = false,
                imeTopPx = null,
                editableFocused = false,
                isPasswordFocused = false,
                isSuppressedField = false,
                isDictationOrOrbitActive = false,
                isBrowserReadingActive = true
            )
        )
        assertTrue(onBrowser.visible)
        assertTrue(InputScopeTracker.isKnownBrowserPackage("com.android.chrome"))
        assertTrue(InputScopeTracker.isKnownBrowserPackage("com.brave.browser"))

        val onPassword = InputScopeTracker.evaluate(
            InputScopeSnapshot(
                masterEnabled = true,
                imeVisible = true,
                imeTopPx = 1200,
                editableFocused = true,
                isPasswordFocused = true,
                isSuppressedField = false,
                isDictationOrOrbitActive = false,
                hasTextSelection = true,
                isBrowserReadingActive = true
            )
        )
        assertFalse(onPassword.visible)
    }

    @Test
    fun articleTextExtractorNormalizesUrlsAndCleansHtml() {
        assertEquals("https://medium.com/some-post", ArticleTextExtractor.normalizeBrowserUrl("medium.com/some-post"))
        assertEquals("https://www.reddit.com/r/android/comments/123", ArticleTextExtractor.normalizeBrowserUrl("https://www.reddit.com/r/android/comments/123"))
        assertNull(ArticleTextExtractor.normalizeBrowserUrl("chrome://settings"))
        assertNull(ArticleTextExtractor.normalizeBrowserUrl("http://insecure.example.com"))
        assertNull(ArticleTextExtractor.normalizeBrowserUrl("search query with spaces"))
        assertNull(ArticleTextExtractor.normalizeBrowserUrl("localhost:8080"))

        val html = """
            <html><head><title>Deep Dive &amp; Guide</title><style>body{color:red}</style></head>
            <body>
              <nav>Home Login Sign Up</nav>
              <article>
                <h1>Deep Dive &amp; Guide</h1>
                <p>First paragraph of the article that explains the main architecture in clear detail for readers.</p>
                <p>Second paragraph below the fold with additional context, benchmarks, and real numbers so the summary covers the entire topic from top to bottom cleanly and thoroughly.</p>
                <p>Third concluding paragraph summarizing key recommendations and trade-offs for mobile engineers.</p>
              </article>
              <script>console.log('ignore me')</script>
              <footer>Copyright 2026</footer>
            </body></html>
        """.trimIndent()
        val cleaned = ArticleTextExtractor.extractCleanArticleFromHtml(html)
        assertTrue(cleaned.contains("Deep Dive & Guide"))
        assertTrue(cleaned.contains("below the fold"))
        assertFalse(cleaned.contains("console.log"))
        assertFalse(cleaned.contains("Copyright 2026"))
        assertTrue(InputScopeTracker.isKnownReadingOrBrowserPackage("com.reddit.frontpage"))
        assertTrue(InputScopeTracker.isKnownReadingOrBrowserPackage("com.medium.reader"))
    }

    @Test
    fun actionActivityExtractsSharedHttpsUrl() {
        assertEquals(
            "https://medium.com/post-1",
            VoiceFlowActionActivity.extractSharedHttpsUrl("Check this out https://medium.com/post-1.")
        )
        assertEquals(
            "https://www.reddit.com/r/android/comments/abc123",
            VoiceFlowActionActivity.extractSharedHttpsUrl("https://www.reddit.com/r/android/comments/abc123")
        )
        assertNull(VoiceFlowActionActivity.extractSharedHttpsUrl("Just plain text with no link"))
        assertNull(VoiceFlowActionActivity.extractSharedHttpsUrl("http://insecure.example.com/a"))
    }

    @Test
    fun snippetsAndScratchpadReducersManageItemsCleanly() {
        var snippets = SnippetsReducer.upsert(
            existing = emptyList(),
            id = "s1",
            title = "Work Email",
            trigger = "my email",
            body = "hello@example.com",
            nowEpochMs = 100L
        )
        assertEquals(1, snippets.size)
        assertEquals("Work Email", snippets.first().title)

        snippets = SnippetsReducer.upsert(
            existing = snippets,
            id = "s1",
            title = "Updated Email",
            trigger = "work mail",
            body = "team@example.com",
            nowEpochMs = 200L
        )
        assertEquals(1, snippets.size)
        assertEquals("team@example.com", snippets.first().body)
        assertEquals(0, SnippetsReducer.delete(snippets, "s1").size)

        var notes = ScratchpadReducer.add(emptyList(), "Buy milk", nowEpochMs = 100L, idFactory = { "n1" })
        notes = ScratchpadReducer.updateText(notes, "n1", "☐ Buy milk", nowEpochMs = 200L)
        assertEquals("☐ Buy milk", notes.first().text)
        assertEquals(0, ScratchpadReducer.delete(notes, "n1").size)
        assertTrue(ScratchpadReducer.clearAll().isEmpty())
    }

    @Test
    fun offlineMacroExpanderHandlesTriggersAndProtectsNaturalSentences() {
        val snippets = listOf(
            SavedSnippet(id = "1", title = "Email", trigger = "my email", body = "sireesh@example.com", updatedEpochMs = 1L)
        )
        assertEquals("sireesh@example.com", OfflineMacroExpander.expand("My email.", snippets, "23 Dec 2026"))
        assertEquals("\n", OfflineMacroExpander.expand("new line", snippets, "23 Dec 2026"))
        assertEquals("\n\n", OfflineMacroExpander.expand("new paragraph", snippets, "23 Dec 2026"))
        assertEquals("Meeting on 23 Dec 2026", OfflineMacroExpander.expand("Meeting on today's date", snippets, "23 Dec 2026"))
        assertEquals("Hello.\nNext line", OfflineMacroExpander.expand("Hello. new line Next line", snippets, "23 Dec 2026"))
        // Natural phrase must NOT be split
        assertEquals("Please draw a new line on the chart", OfflineMacroExpander.expand("Please draw a new line on the chart", snippets, "23 Dec 2026"))
    }

    @Test
    fun phraseRewriteParsesFiveTonesJsonAndSmartReplies() {
        val fiveJson = """
            ```json
            {
              "polish": "Hi — can we meet tomorrow?",
              "professional": "Hello, would you be available to meet tomorrow?",
              "compact": "Meet tomorrow?",
              "elaborate": "Hi there, I wanted to check if you have time to meet tomorrow.",
              "casual": "Hey, free to catch up tomorrow?"
            }
            ```
        """.trimIndent()
        val parsedTones = PhraseRewriteService.parseFiveTonesJson(fiveJson)
        assertEquals(5, parsedTones.size)
        assertFalse(parsedTones[RefinementStyle.POLISH].orEmpty().contains("—"))
        assertEquals("Meet tomorrow?", parsedTones[RefinementStyle.COMPACT])

        val replyJson = """{"accept":"Sounds great!","decline":"Sorry, can't make it.","followup":"What time works?"}"""
        val jsonReplies = PhraseRewriteService.parseSmartRepliesJson(replyJson)
        assertEquals(3, jsonReplies.size)
        assertEquals("Accept", jsonReplies[0].label)

        val fallbackRaw = """
            1. Accept: Yes, I'll be there.
            2. Decline: Thanks, I have to pass today.
            3. Follow-up: Should we move this to Friday?
        """.trimIndent()
        val fallbackReplies = PhraseRewriteService.parseSmartRepliesFallback(fallbackRaw)
        assertEquals(3, fallbackReplies.size)
        assertEquals("Polite Decline", fallbackReplies[1].label)
    }

    @Test
    fun themesAndKeyboardHeightOrderingAreValid() {
        assertEquals(3, AppThemeMode.entries.size)
        assertTrue(KeyboardHeightMode.COMPACT.centerHeightDp < KeyboardHeightMode.STANDARD.centerHeightDp)
        assertTrue(KeyboardHeightMode.STANDARD.centerHeightDp < KeyboardHeightMode.TALL.centerHeightDp)
        assertEquals(
            listOf(
                RefinementStyle.POLISH,
                RefinementStyle.PROFESSIONAL,
                RefinementStyle.COMPACT,
                RefinementStyle.ELABORATE,
                RefinementStyle.CASUAL
            ),
            RefinementStyle.TONE_STACK_STYLES
        )
    }

    @Test
    fun keyboardPillOrderNormalizeAndMoveWorkSafely() {
        val partial = listOf(KeyboardPillId.REPLY, KeyboardPillId.TONES, KeyboardPillId.REPLY)
        val normalized = KeyboardPillId.normalizeOrder(partial)
        assertEquals(KeyboardPillId.DEFAULT_ORDER.size, normalized.size)
        assertEquals(KeyboardPillId.REPLY, normalized[0])
        assertEquals(KeyboardPillId.TONES, normalized[1])

        val moved = KeyboardPillId.move(KeyboardPillId.DEFAULT_ORDER, fromIndex = 4, toIndex = 0)
        assertEquals(KeyboardPillId.SNIPPETS, moved[0])
        assertEquals(KeyboardPillId.TONES, moved[1])
        assertEquals(KeyboardPillId.DEFAULT_ORDER.size, moved.size)

        // Out-of-bounds indices return unchanged normalized order
        assertEquals(
            KeyboardPillId.DEFAULT_ORDER,
            KeyboardPillId.move(KeyboardPillId.DEFAULT_ORDER, fromIndex = -1, toIndex = 2)
        )
    }

    @Test
    fun backupSerializerRendersMarkdownAndRoundTripsWithoutSecrets() {
        val notes = listOf(
            ScratchpadNote("n1", "☐ Buy groceries\n☐ Call Mom", 1_798_000_000_000L),
            ScratchpadNote("n2", "Quick idea about Windows app", 1_798_000_100_000L)
        )
        val md = VoiceFlowBackupSerializer.renderScratchpadMarkdown(notes) { "23 Dec 2026" }
        assertTrue(md.startsWith("# VoiceFlow Scratchpad"))
        assertTrue(md.contains("☐ Buy groceries"))
        assertTrue(md.contains("Quick idea about Windows app"))

        val snippets = listOf(
            SavedSnippet("s1", "Home Address", "my address", "42 MG Road, Hyderabad", 1_798_000_000_000L)
        )
        val clips = listOf(
            ClipboardClip("c1", "Pinned link https://example.com", 1_798_000_000_000L, pinned = true, source = "Selection")
        )
        val cfg = VoiceFlowConfig(
            appThemeMode = AppThemeMode.TITANIUM_GLASS,
            keyboardHeightMode = KeyboardHeightMode.TALL,
            translateTargetLanguage = "Telugu",
            customVocabulary = listOf("VoiceFlow", "HyperOS"),
            topBarPillOrder = KeyboardPillId.move(KeyboardPillId.DEFAULT_ORDER, 3, 0),
            usdToInrRate = 87.5f
        )

        val json = VoiceFlowBackupSerializer.serializeFullBackupJson(cfg, notes, snippets, clips, 1_798_000_200_000L)
        // Security check: backup must NEVER contain API keys or OAuth tokens
        assertFalse(json.contains("apiKey", ignoreCase = true))
        assertFalse(json.contains("AIza"))
        assertFalse(json.contains("sk-"))
        assertFalse(json.contains("accessToken", ignoreCase = true))

        val parsed = VoiceFlowBackupSerializer.parseFullBackupJson(json).getOrThrow()
        assertEquals(2, parsed.notes.size)
        assertEquals(1, parsed.snippets.size)
        assertEquals("Home Address", parsed.snippets.first().title)
        assertEquals(1, parsed.clips.size)
        assertTrue(parsed.clips.first().pinned)
        assertEquals(AppThemeMode.TITANIUM_GLASS, parsed.appThemeMode)
        assertEquals(KeyboardHeightMode.TALL, parsed.keyboardHeightMode)
        assertEquals("Telugu", parsed.translateTargetLanguage)
        assertEquals(KeyboardPillId.CLIPBOARD, parsed.topBarPillOrder.first())
        assertEquals(87.5f, parsed.usdToInrRate, 0.001f)
    }

    @Test
    fun scratchpadStarToggleAndPersistenceRoundTrip() {
        val initial = listOf(
            ScratchpadNote("n1", "Remember to review design", 1_798_000_000_000L),
            ScratchpadNote("n2", "Follow up with team", 1_798_000_100_000L, starred = true)
        )
        val toggled = com.voiceflow.app.data.ScratchpadReducer.toggleStar(initial, "n1")
        assertTrue(toggled.first { it.id == "n1" }.starred)
        assertEquals(1_798_000_000_000L, toggled.first { it.id == "n1" }.createdEpochMs)
        assertTrue(toggled.first { it.id == "n2" }.starred)

        val unstarred = com.voiceflow.app.data.ScratchpadReducer.toggleStar(toggled, "n2")
        assertFalse(unstarred.first { it.id == "n2" }.starred)

        // JSON backup round-trip preserves starred
        val json = VoiceFlowBackupSerializer.serializeNotesBackupJson(toggled, 1_798_000_200_000L)
        val restored = VoiceFlowBackupSerializer.parseNotesBackupJson(json).getOrThrow()
        assertTrue(restored.first { it.id == "n1" }.starred)
        assertTrue(restored.first { it.id == "n2" }.starred)

        // Legacy note JSON without "starred" field defaults to false
        val legacy = org.json.JSONObject()
            .put("id", "old-1")
            .put("text", "Old note")
            .put("ts", 1_798_000_000_000L)
        assertFalse(ScratchpadNote.fromJson(legacy)!!.starred)
    }
}
