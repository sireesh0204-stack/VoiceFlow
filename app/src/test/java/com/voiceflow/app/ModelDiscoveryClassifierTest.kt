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
        assertEquals(2, result.voiceModels.size)
        assertEquals("gemini-transcribe-live-1", result.voiceModels[0].id)
        assertEquals(VoiceTransport.GEMINI_LIVE_WS, result.voiceModels[0].voiceTransport)
        assertEquals("gemini-4-live", result.voiceModels[1].id)

        assertEquals(1, result.rewriteModels.size)
        assertEquals("gemini-2.5-flash", result.rewriteModels[0].id)

        assertTrue(result.voiceModels.none { it.id.contains("embedding") || it.id.contains("imagen") })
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
    fun `ranks gemini-helium first for rewrite and enables LOW thinking level`() {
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
                  "name": "models/gemini-4-neon",
                  "displayName": "Gemini 4 Neon",
                  "supportedGenerationMethods": ["generateContent"]
                }
              ]
            }
        """.trimIndent()
        val (parsed, _) = ModelClassifier.parseGeminiModelsJson(sample)
        val result = ModelClassifier.buildDiscoveryResult(parsed)
        assertEquals("gemini-helium", result.rewriteModels.first().id)
        assertEquals("gemini-helium", com.voiceflow.app.data.VoiceFlowConfig().activeRewriteModelId)
        assertTrue(com.voiceflow.app.provider.PhraseRewriteService.supportsThinkingLevel("gemini-helium"))

        // Verify dropdown helper always pins default model on top with zero duplicates
        val ordered = com.voiceflow.app.ui.ModelDropdownHelper.buildOrderedModels(
            primaryModels = result.rewriteModels.reversed(),
            allModels = result.allModels,
            defaultModelId = "gemini-helium"
        )
        assertEquals("gemini-helium", ordered.first().id)
        assertEquals(ordered.size, ordered.map { it.id }.distinct().size)
    }
}
