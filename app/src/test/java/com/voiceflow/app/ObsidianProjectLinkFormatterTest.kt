package com.voiceflow.app

import com.voiceflow.app.data.ObsidianProjectLinkFormatter
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.provider.PhraseRewriteService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsidianProjectLinkFormatterTest {

    @Test
    fun formatNote_wrapsSpokenProjectIntrosInDoubleBrackets() {
        assertEquals(
            "[[Windes Tax AI]]\nShow average hours versus Python script speed.",
            ObsidianProjectLinkFormatter.formatNote(
                "The project is Windes Tax AI. Show average hours versus Python script speed."
            )
        )
        assertEquals(
            "[[VoiceFlow]]\nAdd screen dim toggle.",
            ObsidianProjectLinkFormatter.formatNote(
                "This is for VoiceFlow, add screen dim toggle."
            )
        )
        assertEquals(
            "[[Second Brain]]\nUpdate daily template.",
            ObsidianProjectLinkFormatter.formatNote(
                "For the Second Brain project, update daily template."
            )
        )
        assertEquals(
            "[[SpotLight]]\nCheck latency",
            ObsidianProjectLinkFormatter.formatNote(
                "Project SpotLight: check latency"
            )
        )
        assertEquals(
            "[[VoiceFlow]]\nWe need to fix the rewrite trigger.",
            ObsidianProjectLinkFormatter.formatNote(
                "the project is VoiceFlow we need to fix the rewrite trigger."
            )
        )
    }

    @Test
    fun formatNote_doesNotInventProjectWhenMissing() {
        val plain = "Buy oat milk and espresso beans tomorrow morning."
        val formatted = ObsidianProjectLinkFormatter.formatNote(plain)
        assertEquals(plain, formatted)
        assertFalse(ObsidianProjectLinkFormatter.hasProjectWikilink(formatted))

        val normalFor = "For lunch call Priya at 1 PM."
        assertEquals(normalFor, ObsidianProjectLinkFormatter.formatNote(normalFor))
        assertFalse(ObsidianProjectLinkFormatter.hasProjectWikilink(normalFor))
    }

    @Test
    fun prependProjectLink_addsWikilinkAndClearsMissingState() {
        val updated = ObsidianProjectLinkFormatter.prependProjectLink(
            "Remind Arjun about Friday invoice.",
            "Windes Tax AI"
        )
        assertEquals("[[Windes Tax AI]]\nRemind Arjun about Friday invoice.", updated)
        assertTrue(ObsidianProjectLinkFormatter.hasProjectWikilink(updated))

        val (proj, body) = ObsidianProjectLinkFormatter.splitProjectAndBody(updated)
        assertEquals("Windes Tax AI", proj)
        assertEquals("Remind Arjun about Friday invoice.", body)
    }

    @Test
    fun collectKnownProjects_deduplicatesMostRecentFirst() {
        val notes = listOf(
            ScratchpadNote("1", "[[VoiceFlow]]\nFix dim veil", 3000L),
            ScratchpadNote("2", "Plain note without link", 2500L),
            ScratchpadNote("3", "[[voiceflow]]\nOld note", 2000L),
            ScratchpadNote("4", "[[Second Brain]]\nSync inbox", 1000L)
        )
        assertEquals(
            listOf("VoiceFlow", "Second Brain"),
            ObsidianProjectLinkFormatter.collectKnownProjects(notes)
        )
    }

    @Test
    fun buildSystemPrompt_includesObsidianRuleOnlyWhenEnabled() {
        val withObsidian = PhraseRewriteService.buildSystemPrompt(
            style = RefinementStyle.NONE,
            customVocabulary = emptyList(),
            obsidianProjectLinkMode = true
        )
        val withoutObsidian = PhraseRewriteService.buildSystemPrompt(
            style = RefinementStyle.NONE,
            customVocabulary = emptyList(),
            obsidianProjectLinkMode = false
        )
        assertTrue(withObsidian.contains("[[Project Name]]"))
        assertFalse(withoutObsidian.contains("[[Project Name]]"))
    }
}
