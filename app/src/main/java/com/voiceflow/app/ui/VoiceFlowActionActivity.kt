package com.voiceflow.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.provider.ArticleTextExtractor
import com.voiceflow.app.provider.PhraseRewriteService
import kotlinx.coroutines.launch

/**
 * Translucent smoked-glass bottom sheet invoked natively by Android with ZERO AccessibilityService:
 * - `ACTION_PROCESS_TEXT`: highlight text in any app -> tap "VoiceFlow" to Summarize / Polish / Pro / Casual / Pin Clip
 *   (and natively Replace editable selections via `setResult(RESULT_OK, ...)`).
 * - `ACTION_SEND` (`text/plain`): Share any browser/Reddit/Medium/Substack article -> "Summarize with VoiceFlow"
 *   fetches the full article via `ArticleTextExtractor` (including scrolled-off content) and displays TL;DR + bullets.
 */
class VoiceFlowActionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val action = intent?.action
        val isProcessText = action == Intent.ACTION_PROCESS_TEXT
        val isSend = action == Intent.ACTION_SEND

        val rawText = when {
            isProcessText -> intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
            isSend -> intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            else -> ""
        }.trim()
        val subject = intent?.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val isReadOnly = if (isProcessText) {
            intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true) ?: true
        } else {
            true
        }
        val sharedUrl = if (isSend) extractSharedHttpsUrl(rawText) else null

        if (rawText.isEmpty() && sharedUrl == null) {
            Toast.makeText(this, "No readable text provided to VoiceFlow.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val initialSourceLabel = when {
            sharedUrl != null -> "Full Article"
            isSend -> "Shared"
            else -> "Selection"
        }

        setContent {
            val appConfig by VoiceFlowApp.instance.settings.config.collectAsState()
            VoiceFlowTheme(themeMode = appConfig.appThemeMode) {
                ActionSheetScreen(
                    rawInputText = rawText,
                    subject = subject,
                    sharedUrl = sharedUrl,
                    initialSourceLabel = initialSourceLabel,
                    canReplaceInPlace = isProcessText && !isReadOnly,
                    onCopy = { text, pinned, source ->
                        copyToSystemClipboard(text)
                        VoiceFlowApp.instance.clipboardVault.saveClip(text, pinned = pinned, source = source)
                        Toast.makeText(
                            this,
                            if (pinned) "Pinned to Clipboard Vault" else "Copied & saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onReplace = { replacement ->
                        val data = Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, replacement)
                        setResult(RESULT_OK, data)
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    private fun copyToSystemClipboard(text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText("VoiceFlow", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
    }

    companion object {
        private val URL_REGEX = Regex("https://\\S+")

        fun extractSharedHttpsUrl(sharedText: String): String? {
            val match = URL_REGEX.find(sharedText) ?: return null
            val candidate = match.value.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
            return ArticleTextExtractor.normalizeBrowserUrl(candidate)
        }
    }
}

@Composable
private fun ActionSheetScreen(
    rawInputText: String,
    subject: String,
    sharedUrl: String?,
    initialSourceLabel: String,
    canReplaceInPlace: Boolean,
    onCopy: (text: String, pinned: Boolean, source: String) -> Unit,
    onReplace: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val palette = LocalVoiceFlowPalette.current
    var activeStyle by remember { mutableStateOf(RefinementStyle.SUMMARIZE) }
    var sourceLabel by remember { mutableStateOf(initialSourceLabel) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var resultText by remember { mutableStateOf("") }

    fun runStyle(style: RefinementStyle) {
        activeStyle = style
        isLoading = true
        errorMessage = null
        resultText = ""

        scope.launch {
            val app = VoiceFlowApp.instance
            val cfg = app.settings.current
            val provider = cfg.activeRewriteProvider()
            val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
            val apiKey = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
            val modelId = cfg.activeRewriteModelId

            if (provider == null || modelId.isBlank() || (!isLocal && apiKey.isBlank())) {
                isLoading = false
                errorMessage = "Configure a rewrite model & API key (or download a local model) in VoiceFlow Models."
                return@launch
            }
            if (isLocal && !app.localModels.isDownloaded(modelId)) {
                isLoading = false
                errorMessage = "Download your local rewrite model in VoiceFlow Models first."
                return@launch
            }

            val fetched = if (sharedUrl != null && style == RefinementStyle.SUMMARIZE) {
                ArticleTextExtractor.fetchArticleText(sharedUrl)
            } else {
                null
            }
            val maxChars = if (isLocal) 3_200 else ArticleTextExtractor.MAX_ARTICLE_CHARS
            val fallback = if (subject.isNotBlank() && !rawInputText.startsWith(subject)) {
                "$subject\n\n$rawInputText"
            } else {
                rawInputText
            }
            val inputToSend = (fetched ?: fallback).trim().take(maxChars)
            sourceLabel = if (!fetched.isNullOrBlank()) "Full Article" else initialSourceLabel

            if (inputToSend.isBlank()) {
                isLoading = false
                errorMessage = "Could not extract readable text."
                return@launch
            }

            val rewriter = PhraseRewriteService(app.httpClient)
            val outcome = rewriter.rewriteWithUsage(
                provider = provider,
                apiKey = apiKey,
                modelId = modelId,
                inputText = inputToSend,
                style = style,
                customVocabulary = cfg.customVocabulary,
                effort = cfg.rewriteThinkingEffort
            )

            outcome.onSuccess { res ->
                app.usageStats.recordCall(
                    callType = UsageCallType.REWRITE,
                    modelId = modelId,
                    inputTokens = res.usage.inputTokens,
                    outputTokens = res.usage.outputTokens,
                    audioSeconds = 0.0,
                    usdToInrRate = cfg.usdToInrRate
                )
                val clean = res.text.trim()
                if (clean.isEmpty()) {
                    errorMessage = "Empty response returned."
                } else {
                    resultText = clean
                }
            }.onFailure { err ->
                errorMessage = err.message ?: "Request failed."
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        runStyle(RefinementStyle.SUMMARIZE)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .navigationBarsPadding()
                .shadow(24.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(
                    when (palette.mode) {
                        AppThemeMode.PITCH_BLACK -> Brush.linearGradient(
                            colors = listOf(Color(0xF8060608), Color(0xF80B0B0F), Color(0xF8040406))
                        )
                        AppThemeMode.TITANIUM_GLASS -> Brush.linearGradient(
                            colors = listOf(Color(0xEE232B3A), Color(0xEE1A212E), Color(0xEE151B26))
                        )
                        AppThemeMode.GRAPHITE -> Brush.linearGradient(
                            colors = listOf(Color(0xF726221E), Color(0xF71A1714), Color(0xF7100E0C))
                        )
                    }
                )
                .border(
                    1.dp,
                    if (palette.mode == AppThemeMode.GRAPHITE) {
                        Brush.verticalGradient(listOf(Color(0x58FFFBF2), Color(0x1EF2E8D8), Color(0x70060504)))
                    } else {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f)))
                    },
                    RoundedCornerShape(22.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeStyle == RefinementStyle.SUMMARIZE) "VoiceFlow Summary" else "VoiceFlow · ${activeStyle.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = sourceLabel,
                        fontSize = 11.sp,
                        color = VoiceFlowTokens.WarmAmberGlow
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = VoiceFlowTokens.SilverMuted)
                }
            }

            // 5 Muted Outline-Free Action Pills
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionGlareChip("Summarize", listOf(Color(0xFF201A11), Color(0xFF433620), Color(0xFF564628)), activeStyle == RefinementStyle.SUMMARIZE) {
                    runStyle(RefinementStyle.SUMMARIZE)
                }
                ActionGlareChip("Polish", listOf(Color(0xFF151D2B), Color(0xFF253650), Color(0xFF304666)), activeStyle == RefinementStyle.POLISH) {
                    runStyle(RefinementStyle.POLISH)
                }
                ActionGlareChip("Pro", listOf(Color(0xFF1B1726), Color(0xFF342C49), Color(0xFF443A5E)), activeStyle == RefinementStyle.PROFESSIONAL) {
                    runStyle(RefinementStyle.PROFESSIONAL)
                }
                ActionGlareChip("Casual", listOf(Color(0xFF131F19), Color(0xFF233C30), Color(0xFF2E4E3E)), activeStyle == RefinementStyle.CASUAL) {
                    runStyle(RefinementStyle.CASUAL)
                }
                ActionGlareChip("Pin Clip", listOf(Color(0xFF211517), Color(0xFF45292E), Color(0xFF58343B)), false) {
                    onCopy(rawInputText, true, "Selection")
                    onDismiss()
                }
            }

            // Body Content
            when {
                isLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = VoiceFlowTokens.WarmAmberGlow
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (sharedUrl != null && activeStyle == RefinementStyle.SUMMARIZE) {
                                "Fetching full article & summarizing..."
                            } else {
                                "Working..."
                            },
                            fontSize = 13.sp,
                            color = VoiceFlowTokens.SilverMuted
                        )
                    }
                }
                errorMessage != null -> {
                    Text(
                        text = errorMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
                resultText.isNotEmpty() -> {
                    val lines = resultText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val tldr = lines.firstOrNull { it.startsWith("TL;DR", ignoreCase = true) }
                    val bullets = lines.filterNot { it == tldr }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (tldr != null && activeStyle == RefinementStyle.SUMMARIZE) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x3D83735E))
                                    .border(1.dp, Color(0x38F2E8D8), RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = tldr,
                                    color = VoiceFlowTokens.OnSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (activeStyle == RefinementStyle.SUMMARIZE && bullets.isNotEmpty()) {
                            bullets.forEach { raw ->
                                val clean = raw.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim()
                                if (clean.isNotEmpty()) {
                                    Text(
                                        text = "•  $clean",
                                        color = VoiceFlowTokens.OnSurface,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = resultText,
                                color = VoiceFlowTokens.OnSurface,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp
                            )
                        }
                    }

                    // Bottom Action Buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ActionGlareChip("Copy", listOf(Color(0xFF151D2B), Color(0xFF253650), Color(0xFF304666)), true) {
                            onCopy(resultText, false, if (activeStyle == RefinementStyle.SUMMARIZE) "Summary" else activeStyle.label)
                            onDismiss()
                        }
                        ActionGlareChip("Pin Clip", listOf(Color(0xFF201A11), Color(0xFF433620), Color(0xFF564628)), true) {
                            onCopy(resultText, true, if (activeStyle == RefinementStyle.SUMMARIZE) "Summary" else activeStyle.label)
                            onDismiss()
                        }
                        if (canReplaceInPlace) {
                            ActionGlareChip("Replace", listOf(Color(0xFF131F19), Color(0xFF233C30), Color(0xFF2E4E3E)), true) {
                                onReplace(resultText)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionGlareChip(
    label: String,
    gradientColors: List<Color>,
    emphasized: Boolean,
    onClick: () -> Unit
) {
    val bgBrush = if (emphasized) {
        Brush.verticalGradient(listOf(Color(0xFFF4EEE2), Color(0xFFD8D0C1)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF302B26), Color(0xFF1B1815)))
    }
    val rimBrush = if (emphasized) {
        Brush.verticalGradient(listOf(Color(0xCCFFFFFF), Color(0x40FFFFFF)))
    } else {
        Brush.verticalGradient(listOf(Color(0x48FFFBF2), Color(0x18F2E8D8), Color(0x66060504)))
    }
    Box(
        modifier = Modifier
            .shadow(if (emphasized) 10.dp else 5.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(18.dp))
            .background(bgBrush)
            .border(1.dp, rimBrush, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (emphasized) VoiceFlowTokens.EspressoInk else Color(0xFFEDE6DA),
            fontSize = 12.sp,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.SemiBold
        )
    }
}
