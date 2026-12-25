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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Work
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voiceflow.app.BuildConfig
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.provider.ArticleTextExtractor
import com.voiceflow.app.provider.PhraseRewriteService
import kotlinx.coroutines.delay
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
        if (!BuildConfig.DEBUG) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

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
    var sheetVisible by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (sheetVisible) 0.44f else 0f,
        animationSpec = tween(220),
        label = "action_sheet_scrim"
    )

    fun dismissSmoothly() {
        if (isDismissing) return
        isDismissing = true
        sheetVisible = false
        scope.launch {
            delay(160L)
            onDismiss()
        }
    }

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
        sheetVisible = true
        runStyle(RefinementStyle.SUMMARIZE)
    }

    val sheetShape = RoundedCornerShape(26.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::dismissSmoothly
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = sheetVisible,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) { it / 2 } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(150)) { it / 2 } + fadeOut(tween(130))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .navigationBarsPadding()
                    .shadow(28.dp, sheetShape)
                    .clip(sheetShape)
                    .border(1.dp, palette.glassRimBrush, sheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                LiquidAmbientBackdrop(
                    enabled = true,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            when (palette.mode) {
                                AppThemeMode.PITCH_BLACK -> Color(0xC9040406)
                                AppThemeMode.TITANIUM_GLASS -> Color(0x88141B26)
                                AppThemeMode.GRAPHITE -> Color(0x9C080B12)
                            }
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Subtle top drag handle indicator
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f))
                    )

                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (activeStyle == RefinementStyle.SUMMARIZE) "VoiceFlow Summary"
                                else "VoiceFlow · ${if (activeStyle == RefinementStyle.PROFESSIONAL) "Pro" else activeStyle.label}",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Row(
                                modifier = Modifier
                                    .clip(VoiceFlowTokens.PillShape)
                                    .background(Color(0xFFFBBC05).copy(alpha = 0.16f))
                                    .border(
                                        0.8.dp,
                                        Color(0xFFFBBC05).copy(alpha = 0.36f),
                                        VoiceFlowTokens.PillShape
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sourceLabel,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFCD34D),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .vfPressScaleClickable(onClick = ::dismissSmoothly)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // 5 Crisp Jewel-Tinted Action Chips (soft right-edge fade when scrollable)
                    val chipScrollState = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                if (chipScrollState.canScrollForward) {
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0.84f to Color.Black,
                                            1f to Color.Transparent
                                        ),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                            .horizontalScroll(chipScrollState),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ActionGlareChip(
                            label = "Summarize",
                            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            gradientColors = listOf(Color(0xFF282012), Color(0xFF4D3C20), Color(0xFF5E4A28)),
                            emphasized = activeStyle == RefinementStyle.SUMMARIZE,
                            accentRim = Color(0xFFFBBF24)
                        ) { runStyle(RefinementStyle.SUMMARIZE) }
                        ActionGlareChip(
                            label = "Polish",
                            icon = Icons.Rounded.AutoFixHigh,
                            gradientColors = listOf(Color(0xFF162135), Color(0xFF253C63), Color(0xFF2E4B7A)),
                            emphasized = activeStyle == RefinementStyle.POLISH,
                            accentRim = Color(0xFF60A5FA)
                        ) { runStyle(RefinementStyle.POLISH) }
                        ActionGlareChip(
                            label = "Pro",
                            icon = Icons.Rounded.Work,
                            gradientColors = listOf(Color(0xFF1E1930), Color(0xFF392E5C), Color(0xFF483A73)),
                            emphasized = activeStyle == RefinementStyle.PROFESSIONAL,
                            accentRim = Color(0xFFA78BFA)
                        ) { runStyle(RefinementStyle.PROFESSIONAL) }
                        ActionGlareChip(
                            label = "Casual",
                            icon = Icons.Rounded.ChatBubble,
                            gradientColors = listOf(Color(0xFF13251E), Color(0xFF204234), Color(0xFF295443)),
                            emphasized = activeStyle == RefinementStyle.CASUAL,
                            accentRim = Color(0xFF34D399)
                        ) { runStyle(RefinementStyle.CASUAL) }
                        ActionGlareChip(
                            label = "Pin Clip",
                            icon = Icons.Rounded.PushPin,
                            gradientColors = listOf(Color(0xFF26161A), Color(0xFF4A2830), Color(0xFF5C323C)),
                            emphasized = false,
                            accentRim = Color(0xFFFB7185)
                        ) {
                            onCopy(rawInputText, true, "Selection")
                            dismissSmoothly()
                        }
                    }

                    // Body Content
                    when {
                        isLoading -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.045f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                    .padding(vertical = 22.dp, horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = Color(0xFFFBBF24)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = if (sharedUrl != null && activeStyle == RefinementStyle.SUMMARIZE) {
                                        "Fetching full article & summarizing..."
                                    } else {
                                        "Refining with ${if (activeStyle == RefinementStyle.PROFESSIONAL) "Pro" else activeStyle.label}..."
                                    },
                                    fontSize = 13.sp,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                        }
                        errorMessage != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VoiceFlowTokens.ErrorContainer)
                                    .border(
                                        0.8.dp,
                                        VoiceFlowTokens.ErrorLight.copy(alpha = 0.38f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = Color(0xFFFECACA)
                                )
                            }
                        }
                        resultText.isNotEmpty() -> {
                            val lines = resultText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            val tldr = lines.firstOrNull { it.startsWith("TL;DR", ignoreCase = true) }
                            val bullets = lines.filterNot { it == tldr }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.045f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (tldr != null && activeStyle == RefinementStyle.SUMMARIZE) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.24f))
                                            .border(
                                                0.8.dp,
                                                VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.32f),
                                                RoundedCornerShape(10.dp)
                                            )
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = tldr,
                                            color = Color(0xFFE0F2FE),
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                if (activeStyle == RefinementStyle.SUMMARIZE && bullets.isNotEmpty()) {
                                    bullets.forEach { raw ->
                                        val clean = raw.removePrefix("- ").removePrefix("* ").removePrefix("• ").trim()
                                        if (clean.isNotEmpty()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    text = "•",
                                                    color = Color(0xFFFBBF24),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = clean,
                                                    color = Color(0xFFF1F5F9),
                                                    fontSize = 13.sp,
                                                    lineHeight = 19.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = resultText,
                                        color = Color(0xFFF1F5F9),
                                        fontSize = 13.5.sp,
                                        lineHeight = 20.sp
                                    )
                                }
                            }

                            // Bottom Action Buttons
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionGlareChip(
                                    label = "Copy",
                                    icon = Icons.Rounded.ContentCopy,
                                    gradientColors = listOf(Color(0xFF1A4B9C), Color(0xFF1A73E8), Color(0xFF2563EB)),
                                    emphasized = true,
                                    accentRim = VoiceFlowTokens.PrimaryLightBlue
                                ) {
                                    onCopy(resultText, false, if (activeStyle == RefinementStyle.SUMMARIZE) "Summary" else activeStyle.label)
                                    dismissSmoothly()
                                }
                                ActionGlareChip(
                                    label = "Pin Clip",
                                    icon = Icons.Rounded.PushPin,
                                    gradientColors = listOf(Color(0xFF282012), Color(0xFF4D3C20), Color(0xFF5E4A28)),
                                    emphasized = false,
                                    accentRim = Color(0xFFFBBF24)
                                ) {
                                    onCopy(resultText, true, if (activeStyle == RefinementStyle.SUMMARIZE) "Summary" else activeStyle.label)
                                    dismissSmoothly()
                                }
                                if (canReplaceInPlace) {
                                    ActionGlareChip(
                                        label = "Replace",
                                        icon = Icons.Rounded.Check,
                                        gradientColors = listOf(Color(0xFF13251E), Color(0xFF204234), Color(0xFF295443)),
                                        emphasized = true,
                                        accentRim = Color(0xFF34D399)
                                    ) {
                                        onReplace(resultText)
                                    }
                                }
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
    icon: ImageVector,
    gradientColors: List<Color>,
    emphasized: Boolean,
    accentRim: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .vfPressScaleClickable(pressedScale = 0.94f, onClick = onClick)
            .shadow(if (emphasized) 10.dp else 4.dp, VoiceFlowTokens.PillShape)
            .clip(VoiceFlowTokens.PillShape)
            .background(Brush.linearGradient(gradientColors))
            .border(
                width = if (emphasized) 1.dp else 0.7.dp,
                color = if (emphasized) accentRim.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                shape = VoiceFlowTokens.PillShape
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (emphasized) Color.White else accentRim.copy(alpha = 0.88f),
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            color = if (emphasized) Color.White else Color(0xFFE2E8F0),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
