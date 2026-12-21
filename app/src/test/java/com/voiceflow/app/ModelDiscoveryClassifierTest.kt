package com.voiceflow.app

import com.voiceflow.app.data.VoiceTransport
import com.voiceflow.app.provider.ModelClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDiscoveryClassifierTest {

    @Test
    fun `extracts and ranks Gemini Live voice models and Flash rewrite models`() {
        val sample = """
            {
              "models": [
                {
                  "name": "models/gemini-4-live",
                  "displayName": "Gemini 4 Live",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-transcribe-live-1",
                  "displayName": "Gemini Transcribe Live 1",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Embedding",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/imagen-3.0-generate-002",
                  "displayName": "Imagen 3",
                  "supportedGenerationMethods": ["predict"]
                }
              ],
              "nextPageToken": "page-2"
            }
        """.trimIndent()

        val (parsed, nextToken) = ModelClassifier.parseGeminiModelsJson(sample)
        assertEquals("page-2", nextToken)

        val result = ModelClassifier.buildDiscoveryResult(parsed)
        // Voice list must strictly contain transcribe models only (excludes general gemini-4-live)
        assertEquals(1, result.voiceModels.size)
        assertEquals("gemini-transcribe-live-1", result.voiceModels[0].id)
        assertEquals(VoiceTransport.GEMINI_LIVE_WS, result.voiceModels[0].voiceTransport)

        assertEquals(1, result.rewriteModels.size)
        assertEquals("gemini-2.5-flash", result.rewriteModels[0].id)

        assertTrue(result.voiceModels.none { it.id == "gemini-4-live" || it.id.contains("embedding") || it.id.contains("imagen") })
    }

    @Test
    fun `extracts OpenAI Realtime and Groq Whisper voice models cleanly`() {
        val openaiJson = """
            {
              "data": [
                {"id": "gpt-4o-mini"},
                {"id": "gpt-4o-transcribe"},
                {"id": "whisper-1"},
                {"id": "tts-1"},
                {"id": "text-embedding-3-small"}
              ]
            }
        """.trimIndent()

        val openaiModels = ModelClassifier.parseOpenAiModelsJson(openaiJson, "https://api.openai.com/v1")
        val openaiResult = ModelClassifier.buildDiscoveryResult(openaiModels)
        assertEquals(listOf("gpt-4o-transcribe", "whisper-1"), openaiResult.voiceModels.map { it.id })
        assertEquals(VoiceTransport.OPENAI_REALTIME_WS, openaiResult.voiceModels[0].voiceTransport)
        assertEquals(VoiceTransport.OPENAI_AUDIO_REST, openaiResult.voiceModels[1].voiceTransport)
        assertEquals(listOf("gpt-4o-mini"), openaiResult.rewriteModels.map { it.id })

        val groqJson = """
            {
              "data": [
                {"id": "whisper-large-v3-turbo"},
                {"id": "llama-3.3-70b-versatile"}
              ]
            }
        """.trimIndent()
        val groqModels = ModelClassifier.parseOpenAiModelsJson(groqJson, "https://api.groq.com/openai/v1")
        val groqResult = ModelClassifier.buildDiscoveryResult(groqModels)
        assertEquals(listOf("whisper-large-v3-turbo"), groqResult.voiceModels.map { it.id })
        assertEquals(VoiceTransport.OPENAI_AUDIO_REST, groqResult.voiceModels[0].voiceTransport)
        assertFalse(groqResult.rewriteModels.isEmpty())
    }

    @Test
    fun `ranks gemini-helium first, restricts rewrite to flash-hydrogen-helium, and supports keyword search`() {
        val sample = """
            {
              "models": [
                {
                  "name": "models/gemini-4-hydrogen",
                  "displayName": "Gemini 4 Hydrogen",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-helium",
                  "displayName": "Gemini Helium",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-3.8-flash",
                  "displayName": "Gemini 3.8 Flash",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-4-neon",
                  "displayName": "Gemini 4 Neon",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-4-carbon",
                  "displayName": "Gemini 4 Carbon",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemini-transcribe-live-1",
                  "displayName": "Gemini Transcribe Live 1",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                },
                {
                  "name": "models/gemini-4-live",
                  "displayName": "Gemini 4 Live",
                  "supportedGenerationMethods": ["bidiGenerateContent"]
                }
              ]
            }
        """.trimIndent()
        val (parsed, _) = ModelClassifier.parseGeminiModelsJson(sample)
        val result = ModelClassifier.buildDiscoveryResult(parsed)

        // Voice: transcribe models only
        assertEquals(listOf("gemini-transcribe-live-1"), result.voiceModels.map { it.id })

        // Rewrite: fast flash / hydrogen / helium models only (excludes carbon & neon)
        assertEquals(
            listOf("gemini-helium", "gemini-4-hydrogen", "gemini-3.8-flash"),
            result.rewriteModels.map { it.id }
        )
        assertEquals("gemini-helium", com.voiceflow.app.data.VoiceFlowConfig().activeRewriteModelId)
        assertTrue(com.voiceflow.app.provider.PhraseRewriteService.supportsThinkingLevel("gemini-helium"))

        // Verify dropdown helper filters strictly, pins default on top, and filters by keyword
        val profile = com.voiceflow.app.data.ApiProviderProfile(
            id = "google_ai_studio",
            name = "Google AI Studio",
            type = com.voiceflow.app.data.ApiProviderType.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com",
            voiceModels = result.voiceModels,
            rewriteModels = result.rewriteModels.reversed(),
            allModels = result.allModels
        )
        val voiceDropdown = com.voiceflow.app.ui.ModelDropdownHelper.buildVoiceTranscribeModels(
            provider = profile,
            defaultModelId = "gemini-transcribe-live-1"
        )
        assertEquals(listOf("gemini-transcribe-live-1"), voiceDropdown.map { it.id })

        val rewriteDropdown = com.voiceflow.app.ui.ModelDropdownHelper.buildFastRewriteModels(
            provider = profile,
            defaultModelId = "gemini-helium"
        )
        assertEquals("gemini-helium", rewriteDropdown.first().id)
        assertEquals(3, rewriteDropdown.size)
        assertTrue(rewriteDropdown.none { it.id.contains("carbon") || it.id.contains("neon") })

        // Keyword search
        val heliumSearch = com.voiceflow.app.ui.ModelDropdownHelper.filterByKeyword(rewriteDropdown, "heli")
        assertEquals(listOf("gemini-helium"), heliumSearch.map { it.id })

        val flashSearch = com.voiceflow.app.ui.ModelDropdownHelper.filterByKeyword(rewriteDropdown, "flash")
        assertEquals(listOf("gemini-3.8-flash"), flashSearch.map { it.id })
    }
}
