package com.voiceflow.app.data

/**
 * Pure JVM-testable Obsidian `[[Project Name]]` wikilink formatter & validator for Notes.
 *
 * - Wraps spoken project introductions (e.g., "The project is Windes Tax AI. ...",
 *   "This is for VoiceFlow, ...", "For the Second Brain project, ...", "Project X: ...")
 *   as `[[Project Name]]\n<Note Body>`.
 * - Never invents a project name when none was spoken so missing links can be flagged with `!`.
 */
object ObsidianProjectLinkFormatter {

    private val leadingWikilinkRegex = Regex("""^\s*\[\[([^\]\r\n]+?)\]\]\s*([\s\S]*)$""")

    private val projectIntroRegex = Regex(
        """^(?:(?:this\s+(?:note\s+)?is\s+for)|(?:the\s+)?project\s+name\s+is|(?:the\s+)?project\s+is|for\s+the\s+project|for\s+project|for|project)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    // Delimiters that cleanly end a spoken project name before the note body
    private val explicitDelimiterRegex = Regex("""[.,:;!?\-\n]+""")

    // Common spoken clause starters when Whisper/Gemini omits punctuation after the project name
    private val bodyStarterRegex = Regex(
        """\s+(?=(?:we\s+(?:need|should|will|have|can|want)|i\s+(?:need|want|should|have|will|just|also)|remind\s+|note\s+that|make\s+sure|don't\s+forget|please\s+|also\s+|let's\s+|remember\s+to|add\s+|update\s+|fix\s+|check\s+|create\s+|build\s+|send\s+|call\s+|buy\s+|need\s+to|today\s+|tomorrow\s+))""",
        RegexOption.IGNORE_CASE
    )

    fun extractProjectName(text: String): String? {
        val match = leadingWikilinkRegex.matchEntire(text) ?: return null
        val name = match.groupValues[1].trim()
        return name.ifEmpty { null }
    }

    fun hasProjectWikilink(text: String): Boolean = extractProjectName(text) != null

    fun splitProjectAndBody(text: String): Pair<String?, String> {
        val match = leadingWikilinkRegex.matchEntire(text) ?: return null to text.trim()
        val project = match.groupValues[1].trim().ifEmpty { return null to text.trim() }
        val body = match.groupValues[2]
            .trimStart('\r', '\n', ' ', '\t', ':', '-', '—', '–', ',', '.')
            .trim()
        return project to body
    }

    fun prependProjectLink(text: String, projectName: String): String {
        val cleanProject = cleanProjectName(projectName)
        if (cleanProject.isEmpty()) return text.trim()
        val (_, existingBody) = splitProjectAndBody(text)
        return if (existingBody.isEmpty()) {
            "[[$cleanProject]]"
        } else {
            "[[$cleanProject]]\n$existingBody"
        }
    }

    fun collectKnownProjects(notes: List<ScratchpadNote>, maxItems: Int = 12): List<String> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        for (note in notes) {
            val proj = extractProjectName(note.text) ?: continue
            val key = proj.lowercase()
            if (seen.add(key)) {
                result.add(proj)
                if (result.size >= maxItems) break
            }
        }
        return result
    }

    fun formatNote(rawText: String): String {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return ""

        // Normalize existing leading [[Project]] link cleanly onto its own header line
        val existingMatch = leadingWikilinkRegex.matchEntire(trimmed)
        if (existingMatch != null) {
            val existingProj = cleanProjectName(existingMatch.groupValues[1])
            val body = existingMatch.groupValues[2]
                .trimStart('\r', '\n', ' ', '\t', ':', '-', '—', '–', ',', '.')
                .trim()
            return if (existingProj.isEmpty()) {
                body
            } else if (body.isEmpty()) {
                "[[$existingProj]]"
            } else {
                "[[$existingProj]]\n$body"
            }
        }

        val introMatch = projectIntroRegex.matchEntire(trimmed) ?: return trimmed
        val lowerPrefix = trimmed.substring(0, trimmed.length - introMatch.groupValues[1].length).lowercase()
        val isBareFor = lowerPrefix.trim() == "for"
        val isBareProject = lowerPrefix.trim() == "project"
        val remainder = introMatch.groupValues[1].trim()

        // Guard bare "for ..." / "project ..." against normal sentences ("For lunch buy milk")
        if (isBareFor) {
            val hasProjectSuffix = Regex("""^([^.,:;!?\-\n]{1,48}?)\s+project\b\s*[,.:;\-\s]*([\s\S]*)$""", RegexOption.IGNORE_CASE)
                .matchEntire(remainder) ?: return trimmed
            val proj = cleanProjectName(hasProjectSuffix.groupValues[1])
            val body = normalizeBody(hasProjectSuffix.groupValues[2])
            return if (proj.isEmpty()) trimmed else formatPair(proj, body)
        }

        if (isBareProject) {
            // Require explicit delimiter like "Project SpotLight: check latency" or "Project VoiceFlow, ..."
            val delimMatch = Regex("""^([^.,:;!?\-\n]{1,48}?)\s*[:.,;\-\n]\s*([\s\S]*)$""")
                .matchEntire(remainder) ?: return trimmed
            val proj = cleanProjectName(delimMatch.groupValues[1])
            val body = normalizeBody(delimMatch.groupValues[2])
            return if (proj.isEmpty() || proj.split(Regex("\\s+")).size > 6) trimmed else formatPair(proj, body)
        }

        // Standard explicit intro: "the project is X", "project is X", "this is for X", "for project X", etc.
        val delimResult = explicitDelimiterRegex.find(remainder)
        val starterResult = bodyStarterRegex.find(remainder)

        val splitIndex = listOfNotNull(
            delimResult?.range?.first,
            starterResult?.range?.first
        ).minOrNull()

        val (rawProject, rawBody) = if (splitIndex != null) {
            val left = remainder.substring(0, splitIndex).trim()
            val afterIdx = if (delimResult != null && delimResult.range.first == splitIndex) {
                delimResult.range.last + 1
            } else {
                splitIndex
            }
            left to remainder.substring(afterIdx)
        } else {
            // Only the project name was spoken (no body yet)
            val words = remainder.split(Regex("\\s+"))
            if (words.size <= 6) remainder to "" else return trimmed
        }

        val cleanProj = cleanProjectName(rawProject)
        if (cleanProj.isEmpty() || cleanProj.split(Regex("\\s+")).size > 6) return trimmed
        val body = normalizeBody(rawBody)
        return formatPair(cleanProj, body)
    }

    private fun cleanProjectName(raw: String): String {
        var name = raw.trim()
            .replace("[", "")
            .replace("]", "")
            .trim()
            .replace(Regex("""^(?:the\s+)?project\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^the\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+project$""", RegexOption.IGNORE_CASE), "")
            .trim(' ', '.', ',', ':', ';', '-', '—', '–', '"', '\'')
        if (name.isEmpty()) return ""
        // Title-case only if the speaker/STT produced all lowercase words
        if (name == name.lowercase()) {
            name = name.split(Regex("\\s+")).joinToString(" ") { word ->
                word.replaceFirstChar { ch -> ch.titlecase() }
            }
        }
        return name
    }

    private fun normalizeBody(raw: String): String {
        val cleaned = raw.trimStart(' ', '\t', '\r', '\n', '.', ',', ':', ';', '-', '—', '–').trim()
        if (cleaned.isEmpty()) return ""
        return cleaned.replaceFirstChar { ch -> ch.titlecase() }
    }

    private fun formatPair(project: String, body: String): String =
        if (body.isEmpty()) "[[$project]]" else "[[$project]]\n$body"
}
