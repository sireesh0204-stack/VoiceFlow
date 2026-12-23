package com.voiceflow.app.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure JVM-testable 0ms offline macro & snippet-trigger expander.
 * Runs locally with zero network calls before committing final dictated text.
 */
object OfflineMacroExpander {

    private val TODAY_DATE_REGEX = Regex("(?i)\\btoday'?s date\\b")
    private val INLINE_NEW_PARAGRAPH_REGEX = Regex("(?i)(^|[.!?])\\s*\\bnew paragraph\\b[,\\s]*")
    private val INLINE_NEW_LINE_REGEX = Regex("(?i)(^|[.!?])\\s*\\bnew line\\b[,\\s]*")

    fun expand(
        text: String,
        snippets: List<SavedSnippet>,
        todayFormatted: String = defaultDateString()
    ): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return text

        val normalizedKey = trimmed.trimEnd('.', '!', '?', ',').trim().lowercase(Locale.US)

        // 1. Exact snippet trigger match (e.g. "my email" -> saved email template)
        val matchedSnippet = snippets.firstOrNull { snippet ->
            val trig = snippet.trigger.trim().trimEnd('.', '!', '?', ',').trim().lowercase(Locale.US)
            trig.isNotEmpty() && trig == normalizedKey
        }
        if (matchedSnippet != null) {
            return matchedSnippet.body
        }

        // 2. Exact whole-string formatting macros
        when (normalizedKey) {
            "new line" -> return "\n"
            "new paragraph" -> return "\n\n"
        }

        var result = trimmed
        // 3. Inline "today's date" -> formatted local date
        result = TODAY_DATE_REGEX.replace(result, todayFormatted)

        // 4. Inline "new paragraph" / "new line" ONLY after start of text or sentence punctuation
        //    so natural sentences like "draw a new line on the chart" stay untouched.
        result = INLINE_NEW_PARAGRAPH_REGEX.replace(result) { match ->
            val lead = match.groupValues[1]
            if (lead.isEmpty()) "\n\n" else "$lead\n\n"
        }
        result = INLINE_NEW_LINE_REGEX.replace(result) { match ->
            val lead = match.groupValues[1]
            if (lead.isEmpty()) "\n" else "$lead\n"
        }

        return result
    }

    fun defaultDateString(): String =
        SimpleDateFormat("d MMM yyyy", Locale.US).format(Date())
}
