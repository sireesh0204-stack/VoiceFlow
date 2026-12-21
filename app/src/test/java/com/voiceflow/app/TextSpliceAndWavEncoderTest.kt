package com.voiceflow.app

import com.voiceflow.app.accessibility.TextSpliceHelper
import com.voiceflow.app.audio.WavEncoder
import com.voiceflow.app.provider.PhraseRewriteService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSpliceAndWavEncoderTest {

    @Test
    fun `splices text cleanly at cursor, appends with smart space, and replaces whole field`() {
        val empty = TextSpliceHelper.splice("", 0, 0, "Hello world", replaceWholeField = false)
        assertEquals("Hello world", empty.newText)
        assertEquals(11, empty.newCursorPos)

        val append = TextSpliceHelper.splice("Hello", 5, 5, "there!", replaceWholeField = false)
        assertEquals("Hello there!", append.newText)
        assertEquals(12, append.newCursorPos)

        val middle = TextSpliceHelper.splice("Hello world", 5, 5, "beautiful", replaceWholeField = false)
        assertEquals("Hello beautiful world", middle.newText)

        val replaceSel = TextSpliceHelper.splice("Meet at 3 PM", 8, 12, "5 PM", replaceWholeField = false)
        assertEquals("Meet at 5 PM", replaceSel.newText)

        val wholeReplace = TextSpliceHelper.splice("hey bro send doc", 0, 0, "Could you please share the document?", replaceWholeField = true)
        assertEquals("Could you please share the document?", wholeReplace.newText)
    }

    @Test
    fun `encodes valid 16kHz WAV header and upsamples 16kHz to 24kHz PCM`() {
        val pcm = ByteArray(3200) { (it % 127).toByte() }
        val wav = WavEncoder.encodePcm16MonoToWav(pcm, 16000)
        assertEquals(44 + 3200, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val pcm24k = WavEncoder.upsample16kTo24kPcm16(pcm, pcm.size)
        assertEquals(4800, pcm24k.size)

        val rms = WavEncoder.calculateNormalizedRms(pcm, pcm.size)
        assertTrue(rms in 0f..1f)

        assertEquals("Hello there.", PhraseRewriteService.stripWrappingQuotes("\"Hello there.\""))
        assertEquals(
            "Let's meet tomorrow, around 5 PM, to review the plan.",
            PhraseRewriteService.cleanOutput("Let's meet tomorrow — around 5 PM — to review the plan.")
        )
        assertEquals(
            "Sounds good, I will send it soon.",
            PhraseRewriteService.cleanOutput("Sounds good–I will send it soon.")
        )
        assertEquals(
            "Quick update, the build is ready.",
            PhraseRewriteService.cleanOutput("Quick update -- the build is ready.")
        )
        assertEquals(
            "No unspaced, dashes either.",
            PhraseRewriteService.cleanOutput("No unspaced--dashes either.")
        )
        assertEquals(
            "Leading dash removed.",
            PhraseRewriteService.cleanOutput("— Leading dash removed.")
        )
        assertTrue(PhraseRewriteService.supportsThinkingLevel("gemini-4-hydrogen"))
        assertTrue(PhraseRewriteService.supportsThinkingLevel("gemini-4-helium"))
        assertTrue(!PhraseRewriteService.supportsThinkingLevel("gemini-2.5-flash"))

        val withThoughtJson = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "Internal reasoning...", "thought": true},
                    {"text": "Polished message."}
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals("Polished message.", com.voiceflow.app.live.GeminiAudioRestEngine.extractGeminiResponseText(withThoughtJson))
    }
}
