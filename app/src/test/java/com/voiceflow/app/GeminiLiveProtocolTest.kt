package com.voiceflow.app

import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.LiveServerEvent
import com.voiceflow.app.live.TranscriptReducer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiLiveProtocolTest {

    @Test
    fun `builds v1beta WebSocket URL and SMART setup payload for gemini-transcribe-live-1`() {
        val url = GeminiLiveProtocol.buildWebSocketUrl("https://generativelanguage.googleapis.com/")
        assertEquals(
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent",
            url
        )

        val setupJson = JSONObject(
            GeminiLiveProtocol.buildSetupJson(
                modelId = "gemini-transcribe-live-1",
                mode = TranscriptionMode.SMART,
                customVocabulary = listOf("VoiceFlow", "HyperOS"),
                languageCodes = listOf("en-US")
            )
        ).getJSONObject("setup")

        assertEquals("models/gemini-transcribe-live-1", setupJson.getString("model"))
        assertEquals("TEXT", setupJson.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0))
        val iat = setupJson.getJSONObject("inputAudioTranscription")
        assertEquals("SMART", iat.getString("mode"))
        assertEquals("VoiceFlow", iat.getJSONArray("customVocabulary").getString(0))
        assertEquals("en-US", iat.getJSONArray("languageCodes").getString(0))
    }

    @Test
    fun `parses multi-part serverContent and applies replace-not-append SMART reducer rules`() {
        val payload = """
            {
              "serverContent": {
                "interimInputTranscription": { "text": "um hey meet tomorrow" },
                "inputTranscription": { "text": "Hey, can we meet tomorrow?", "languageCode": "en" },
                "turnComplete": true
              }
            }
        """.trimIndent()

        val events = GeminiLiveProtocol.parseServerMessage(payload)
        assertEquals(3, events.size)
        assertTrue(events[0] is LiveServerEvent.InterimTranscript)
        assertTrue(events[1] is LiveServerEvent.FinalTranscript)
        assertTrue(events[2] is LiveServerEvent.TurnComplete)

        val reducer = TranscriptReducer(replaceOnFinal = true)
        reducer.onInterim("um hey")
        assertEquals("um hey", reducer.liveDisplayText())

        reducer.onFinal("Hey, can we meet tomorrow?")
        assertEquals("Hey, can we meet tomorrow?", reducer.bestFinalText())

        // Cumulative replacement (NOT append)
        reducer.onFinal("Hey, can we meet tomorrow at 5 PM?")
        assertEquals("Hey, can we meet tomorrow at 5 PM?", reducer.bestFinalText())

        // Unset text in inputTranscription clears document buffer to ""
        val clearEvents = GeminiLiveProtocol.parseServerMessage("""{"serverContent":{"inputTranscription":{}}}""")
        val clearEvt = clearEvents.first() as LiveServerEvent.FinalTranscript
        assertEquals("", clearEvt.text)
        reducer.onFinal(clearEvt.text)
        assertEquals("", reducer.bestFinalText())
    }
}
