package com.voiceflow.app.accessibility

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Pure JVM-testable helper for cursor-aware text splicing with smart spacing.
 */
object TextSpliceHelper {

    data class SpliceResult(
        val newText: String,
        val newCursorPos: Int
    )

    fun splice(
        existingText: String,
        selectionStart: Int,
        selectionEnd: Int,
        insertion: String,
        replaceWholeField: Boolean
    ): SpliceResult {
        val cleanInsert = insertion.trim()
        if (replaceWholeField || existingText.isEmpty()) {
            return SpliceResult(cleanInsert, cleanInsert.length)
        }
        if (cleanInsert.isEmpty()) {
            val cursor = selectionEnd.coerceIn(0, existingText.length)
            return SpliceResult(existingText, cursor)
        }

        val start = if (selectionStart in 0..existingText.length) selectionStart else existingText.length
        val end = if (selectionEnd in start..existingText.length) selectionEnd else start

        val before = existingText.substring(0, start)
        val after = existingText.substring(end)

        val needsLeadingSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            !before.endsWith("(") &&
            !before.endsWith("[") &&
            !before.endsWith("\"") &&
            cleanInsert.first() !in listOf('.', ',', '!', '?', ';', ':', ')', ']')

        val needsTrailingSpace = after.isNotEmpty() &&
            !after.first().isWhitespace() &&
            after.first() !in listOf('.', ',', '!', '?', ';', ':', ')', ']')

        val piece = buildString {
            if (needsLeadingSpace) append(' ')
            append(cleanInsert)
            if (needsTrailingSpace) append(' ')
        }

        val combined = before + piece + after
        return SpliceResult(combined, before.length + piece.length)
    }
}

enum class InjectionOutcome {
    DIRECT_SET_TEXT,
    CLIPBOARD_PASTE,
    COPIED_ONLY_FALLBACK
}

/**
 * Direct-into-box live streaming + 3-tier final text injector:
 * 1. Live direct ACTION_SET_TEXT while speaking (zero clipboard side effects)
 * 2. Final cursor-aware ACTION_SET_TEXT or ACTION_FOCUS + Clipboard + ACTION_PASTE (with 350ms restore)
 * 3. Safe clipboard fallback if no editable node exists
 */
class TextInjector(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    fun isPasswordField(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isPassword) return true
        val inputType = node.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (cls == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    fun isEditableTextTarget(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || isPasswordField(node)) return false
        if (node.isEditable) return true
        val cls = node.className?.toString().orEmpty()
        if (cls.contains("EditText", ignoreCase = true) || cls.contains("AutoComplete", ignoreCase = true)) {
            return true
        }
        return node.actionList.any { action ->
            action.id == AccessibilityNodeInfo.ACTION_SET_TEXT ||
                action.id == AccessibilityNodeInfo.ACTION_PASTE
        }
    }

    fun readNodeText(node: AccessibilityNodeInfo?): String {
        if (node == null) return ""
        val raw = node.text?.toString().orEmpty()
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString().orEmpty()
        } else {
            ""
        }
        return if (raw.isNotEmpty() && raw == hint && node.textSelectionStart <= 0 && node.textSelectionEnd <= 0) {
            ""
        } else {
            raw
        }
    }

    /**
     * Fast direct in-box write used during live streaming dictation and cancel rollback.
     * Never touches the system clipboard.
     */
    fun setTextDirect(
        targetNode: AccessibilityNodeInfo?,
        fullText: String,
        cursorPos: Int
    ): Boolean {
        val node = targetNode ?: return false
        node.refresh()
        if (!isEditableTextTarget(node)) return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, fullText)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            val clamped = cursorPos.coerceIn(0, fullText.length)
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, clamped)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, clamped)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
        }
        return ok
    }

    /**
     * Commits finalized text into [targetNode] (either spliced against a captured baseline
     * or pasted cleanly at cursor if ACTION_SET_TEXT is unsupported by the target app).
     */
    fun commitFinal(
        targetNode: AccessibilityNodeInfo?,
        baselineText: String?,
        baselineSelStart: Int,
        baselineSelEnd: Int,
        text: String,
        replaceWholeField: Boolean
    ): InjectionOutcome {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return InjectionOutcome.DIRECT_SET_TEXT

        val node = targetNode?.also { it.refresh() }
        if (node != null && isEditableTextTarget(node)) {
            val baseText = baselineText ?: readNodeText(node)
            val selStart = if (baselineText != null) baselineSelStart else node.textSelectionStart
            val selEnd = if (baselineText != null) baselineSelEnd else node.textSelectionEnd

            val spliced = TextSpliceHelper.splice(
                existingText = baseText,
                selectionStart = selStart,
                selectionEnd = selEnd,
                insertion = cleanText,
                replaceWholeField = replaceWholeField
            )

            // Tier 1: Direct ACTION_SET_TEXT
            if (setTextDirect(node, spliced.newText, spliced.newCursorPos)) {
                return InjectionOutcome.DIRECT_SET_TEXT
            }

            // Tier 2: Ensure focus -> Clipboard -> ACTION_PASTE -> Restore clipboard
            if (!node.isFocused) {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val previousClip = runCatching { clipboard.primaryClip }.getOrNull()

            val currentText = readNodeText(node)
            if (replaceWholeField && currentText.isNotEmpty()) {
                val selectAllArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, currentText.length)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectAllArgs)
            }

            val pastePayload = if (!replaceWholeField && currentText.isNotEmpty() && !currentText.endsWith(" ")) {
                " $cleanText"
            } else {
                cleanText
            }
            clipboard.setPrimaryClip(buildSensitiveClip(pastePayload))
            if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                if (previousClip != null) {
                    mainHandler.postDelayed({
                        runCatching { clipboard.setPrimaryClip(previousClip) }
                    }, 350L)
                }
                return InjectionOutcome.CLIPBOARD_PASTE
            }

            clipboard.setPrimaryClip(buildSensitiveClip(cleanText))
            return InjectionOutcome.COPIED_ONLY_FALLBACK
        }

        // Tier 3: Zero-loss clipboard fallback
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(buildSensitiveClip(cleanText))
        return InjectionOutcome.COPIED_ONLY_FALLBACK
    }

    private fun buildSensitiveClip(text: String): ClipData {
        val clip = ClipData.newPlainText("VoiceFlow", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        return clip
    }
}
