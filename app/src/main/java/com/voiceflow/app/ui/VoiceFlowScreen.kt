package com.voiceflow.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.accessibility.VoiceFlowAccessibilityService
import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.AppThemeMode
import com.voiceflow.app.data.DiscoveredModel
import com.voiceflow.app.data.HistoryEntry
import com.voiceflow.app.data.KeyboardHeightMode
import com.voiceflow.app.data.KeyboardPillId
import com.voiceflow.app.data.LocalModelCatalog
import com.voiceflow.app.data.LocalModelSpec
import com.voiceflow.app.data.ModelPricingCatalog
import com.voiceflow.app.data.ProviderPreset
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ThinkingEffort
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.UsageSnapshot
import com.voiceflow.app.data.UsageStatsReducer
import com.voiceflow.app.data.UsageTimeFilter
import com.voiceflow.app.data.VoiceFlowSettings
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.GeminiLiveTranscribeEngine
import com.voiceflow.app.local.LocalDownloadState
import com.voiceflow.app.provider.ModelClassifier
import com.voiceflow.app.provider.ModelDiscoveryService
import com.voiceflow.app.provider.PhraseRewriteService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class VoiceFlowTab(
    val label: String,
    val icon: ImageVector
) {
    HOME("Home", Icons.Rounded.Home),
    MODELS("Models", Icons.Rounded.Hub),
    USAGE("Usage", Icons.Rounded.BarChart),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceFlowScreen(
    app: VoiceFlowApp,
    permissions: PermissionStatusSnapshot,
    initialTabRequest: String? = null,
    onConsumeTabRequest: () -> Unit = {},
    onRequestMic: () -> Unit,
    onRequestKeyboard: () -> Unit,
    onSwitchKeyboard: () -> Unit = {},
    onRequestNotifications: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    syncStatusFeedback: Pair<String, Boolean>? = null,
    onConsumeSyncFeedback: () -> Unit = {},
    onOpenQuickScratchpad: () -> Unit = {},
    onPinScratchpadShortcut: () -> Unit = {},
    onPickLocalSyncFolder: () -> Unit = {},
    onSyncLocalFolderNow: () -> Unit = {},
    onExportBackupFile: () -> Unit = {},
    onImportBackupFile: () -> Unit = {},
    onLinkLiveSyncFile: () -> Unit = {},
    onSyncLiveFileNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val config by app.settings.config.collectAsState()
    val historyEntries by app.history.entries.collectAsState()
    val usageRecords by app.usageStats.records.collectAsState()
    val localDownloadStates by app.localModels.states.collectAsState()
    val savedSnippets by app.snippets.snippets.collectAsState()
    val scratchpadNotes by app.scratchpad.notes.collectAsState()
    val totalNotesCount = scratchpadNotes.size
    val starredNotesCount = remember(scratchpadNotes) { scratchpadNotes.count { it.starred } }
    val scope = rememberCoroutineScope()
    val discoveryService = remember { ModelDiscoveryService(app.httpClient) }

    var selectedTab by remember { mutableStateOf(VoiceFlowTab.HOME) }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ApiProviderProfile?>(null) }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busyProviderId by remember { mutableStateOf<String?>(null) }
    var showCustomVoiceInput by remember { mutableStateOf(false) }
    var showCustomRewriteInput by remember { mutableStateOf(false) }
    var keyVersion by remember { mutableStateOf(0) }
    val providerHasKeyMap = remember(config.providers, keyVersion) {
        config.providers.associate { it.id to app.keyStore.hasApiKey(it.id) }
    }

    var previewOrbitStyle by remember { mutableStateOf(RefinementStyle.PROFESSIONAL) }
    var vocabText by remember(config.customVocabulary) {
        mutableStateOf(config.customVocabulary.joinToString(", "))
    }
    var languageText by remember(config.languageCodes) {
        mutableStateOf(config.languageCodes.joinToString(", "))
    }
    var customVoiceModelInput by remember(config.activeVoiceModelId) {
        mutableStateOf(config.activeVoiceModelId)
    }
    var customRewriteModelInput by remember(config.activeRewriteModelId) {
        mutableStateOf(config.activeRewriteModelId)
    }

    var sandboxMessage by remember { mutableStateOf("") }
    var sandboxSearch by remember { mutableStateOf("") }
    var copiedHistoryId by remember { mutableStateOf<String?>(null) }

    val homeScrollState = rememberScrollState()
    val modelsScrollState = rememberScrollState()
    val usageScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()
    var usageFilter by remember { mutableStateOf(UsageTimeFilter.ALL_TIME) }
    var fxRateInput by remember(config.usdToInrRate) {
        mutableStateOf(String.format(Locale.US, "%.2f", config.usdToInrRate).trimEnd('0').trimEnd('.'))
    }
    var showResetUsageDialog by remember { mutableStateOf(false) }
    var newSnippetTitle by remember { mutableStateOf("") }
    var newSnippetTrigger by remember { mutableStateOf("") }
    var newSnippetBody by remember { mutableStateOf("") }

    LaunchedEffect(statusBanner) {
        val current = statusBanner ?: return@LaunchedEffect
        if (!current.second) {
            delay(3200L)
            if (statusBanner == current) statusBanner = null
        }
    }

    LaunchedEffect(syncStatusFeedback) {
        val incoming = syncStatusFeedback ?: return@LaunchedEffect
        statusBanner = incoming
        onConsumeSyncFeedback()
    }

    LaunchedEffect(copiedHistoryId) {
        if (copiedHistoryId != null) {
            delay(1600L)
            copiedHistoryId = null
        }
    }

    LaunchedEffect(initialTabRequest) {
        if (initialTabRequest == MainActivity.TAB_SETTINGS_SNIPPETS) {
            selectedTab = VoiceFlowTab.SETTINGS
            delay(120L)
            settingsScrollState.animateScrollTo(720)
            onConsumeTabRequest()
        }
    }

    var expandedVoiceProviderId by remember { mutableStateOf<String?>(config.activeVoiceProviderId) }
    var expandedRewriteProviderId by remember { mutableStateOf<String?>(config.activeRewriteProviderId) }
    val activeVoiceProvider = config.activeVoiceProvider()
    val activeVoiceHasKey = when {
        activeVoiceProvider == null -> false
        activeVoiceProvider.type == ApiProviderType.LOCAL_ON_DEVICE ->
            localDownloadStates[config.activeVoiceModelId] is LocalDownloadState.Downloaded
        else -> providerHasKeyMap[activeVoiceProvider.id] == true
    }
    val isFullyReady = permissions.allCoreGranted && activeVoiceHasKey
    val voiceTransportBadge = config.activeVoiceModel()?.voiceTransport?.badge ?: "Live WS"

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    Box(modifier = Modifier.fillMaxSize()) {
        // Stitch #1 "Prismatic Smoked Graphite" multi-point ambient monochrome glass mesh
        LiquidAmbientBackdrop(enabled = config.masterEnabled)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            // Shared Top Header matching HomePrismaticGraphite.html
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "VoiceFlow",
                            style = MaterialTheme.typography.headlineMedium,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            color = VoiceFlowTokens.OnSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val dotColor by animateColorAsState(
                                targetValue = when {
                                    !config.masterEnabled -> VoiceFlowTokens.SilverSubtle
                                    isFullyReady -> VoiceFlowTokens.Success
                                    else -> VoiceFlowTokens.Warning
                                },
                                animationSpec = tween(220),
                                label = "status_dot"
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = when {
                                    !config.masterEnabled -> "Paused · Toggle on or use Quick Tile"
                                    isFullyReady -> "Ready · Keyboard, Notes & Share Sheet"
                                    !permissions.allCoreGranted -> "Permissions needed"
                                    else -> "Add a key or local model"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VoiceFlowTokens.SilverMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = config.masterEnabled,
                    onCheckedChange = { app.settings.setMasterEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VoiceFlowTokens.GeminiBlueDeep,
                        uncheckedThumbColor = VoiceFlowTokens.SilverMuted,
                        uncheckedTrackColor = VoiceFlowTokens.SurfaceCardHighest,
                        uncheckedBorderColor = VoiceFlowTokens.OutlineVariant
                    )
                )
            }

            // Dismissible Status Feedback Banner
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium)),
                exit = fadeOut(tween(140)) + shrinkVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium))
            ) {
                statusBanner?.let { (message, isError) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                            .background(if (isError) VoiceFlowTokens.ErrorContainer else VoiceFlowTokens.SuccessContainer)
                            .border(
                                1.dp,
                                if (isError) VoiceFlowTokens.ErrorLight.copy(alpha = 0.45f)
                                else VoiceFlowTokens.LiveWsMint.copy(alpha = 0.40f),
                                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                            )
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = message,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) VoiceFlowTokens.ErrorLight else VoiceFlowTokens.LiveWsMint
                        )
                        IconButton(
                            onClick = { statusBanner = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 4-Tab Body with directional 20.dp horizontal slide + fade & preserved per-tab scroll state
            val tabSlidePx = with(density) { 20.dp.roundToPx() }
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val enterX = if (forward) tabSlidePx else -tabSlidePx
                    val exitX = if (forward) -tabSlidePx else tabSlidePx
                    (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { enterX }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { exitX })
                },
                modifier = Modifier.weight(1f),
                label = "main_tab_content"
            ) { tab ->
                val tabScroll = when (tab) {
                    VoiceFlowTab.HOME -> homeScrollState
                    VoiceFlowTab.MODELS -> modelsScrollState
                    VoiceFlowTab.USAGE -> usageScrollState
                    VoiceFlowTab.SETTINGS -> settingsScrollState
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(tabScroll)
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (tab) {
                        VoiceFlowTab.HOME -> {
                            AnimatedVisibility(
                                visible = !isFullyReady,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                SetupAlertCard(
                                    permissionsReady = permissions.allCoreGranted,
                                    apiKeyReady = activeVoiceHasKey,
                                    onFixPermissions = { selectedTab = VoiceFlowTab.SETTINGS },
                                    onAddApiKey = {
                                        if (activeVoiceProvider != null) {
                                            editingProvider = activeVoiceProvider
                                        } else {
                                            selectedTab = VoiceFlowTab.MODELS
                                        }
                                    }
                                )
                            }

                            // 1-Tap Quick Actions Row (Switch Keyboard + Open Notes with live counts)
                            HomeQuickActionsRow(
                                keyboardEnabled = permissions.hasImeEnabled,
                                totalNotes = totalNotesCount,
                                starredNotes = starredNotesCount,
                                onSwitchKeyboard = {
                                    if (permissions.hasImeEnabled) onSwitchKeyboard() else onRequestKeyboard()
                                },
                                onOpenNotes = onOpenQuickScratchpad
                            )

                            // Active Models 2-Column Glance Row (exact Stitch structure)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActiveModelGlanceCard(
                                    label = "Voice model",
                                    icon = Icons.Rounded.GraphicEq,
                                    modelId = config.activeVoiceModelId.ifBlank { "Not set" },
                                    priceBadge = if (config.activeVoiceModelId.isNotBlank()) {
                                        ModelPricingCatalog.formatGlanceBadge(
                                            modelId = config.activeVoiceModelId,
                                            usdToInrRate = config.usdToInrRate,
                                            isVoiceModel = true
                                        )
                                    } else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onClick = { selectedTab = VoiceFlowTab.MODELS }
                                )
                                ActiveModelGlanceCard(
                                    label = "Rewrite model",
                                    icon = Icons.Rounded.AutoFixHigh,
                                    modelId = config.activeRewriteModelId.ifBlank { "Not set" },
                                    priceBadge = if (config.activeRewriteModelId.isNotBlank()) {
                                        ModelPricingCatalog.formatGlanceBadge(
                                            modelId = config.activeRewriteModelId,
                                            usdToInrRate = config.usdToInrRate,
                                            isVoiceModel = false
                                        )
                                    } else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    onClick = { selectedTab = VoiceFlowTab.MODELS }
                                )
                            }

                            // 2x2 Minimal Smoked-Glass Entry-Point Legend Grid
                            GestureLegendGrid()

                            // Live Sandbox Card
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Live Sandbox",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = VoiceFlowTokens.OnSurface
                                        )
                                        Text(
                                            text = "Tap a box and switch to VoiceFlow Keyboard",
                                            fontSize = 11.sp,
                                            color = VoiceFlowTokens.SilverSubtle
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .clip(VoiceFlowTokens.PillShape)
                                            .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.14f))
                                            .border(
                                                0.8.dp,
                                                VoiceFlowTokens.LiveWsMint.copy(alpha = 0.35f),
                                                VoiceFlowTokens.PillShape
                                            )
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(VoiceFlowTokens.LiveWsMint)
                                        )
                                        Text(
                                            text = voiceTransportBadge,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = VoiceFlowTokens.LiveWsMint
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))

                                Text(
                                    text = "Message Box",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = sandboxMessage,
                                    onValueChange = { sandboxMessage = it },
                                    placeholder = { Text("Switch to VoiceFlow Keyboard to dictate or rewrite...") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = smokedInputColors(),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Search Box",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = sandboxSearch,
                                    onValueChange = { sandboxSearch = it },
                                    placeholder = { Text("Try VoiceFlow Keyboard voice search...") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = VoiceFlowTokens.SilverMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = smokedInputColors(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            // Recent History Card
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Recent",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = VoiceFlowTokens.OnSurface
                                        )
                                        if (historyEntries.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(VoiceFlowTokens.PillShape)
                                                    .background(LocalVoiceFlowPalette.current.glassSubFill)
                                                    .border(
                                                        0.8.dp,
                                                        VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                                                        VoiceFlowTokens.PillShape
                                                    )
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "${historyEntries.size}",
                                                    style = VoiceFlowTokens.MonoXs,
                                                    fontSize = 10.5.sp,
                                                    color = VoiceFlowTokens.SilverMuted
                                                )
                                            }
                                        }
                                    }
                                    if (historyEntries.isNotEmpty()) {
                                        Text(
                                            text = "Clear all",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoiceFlowTokens.SilverAccent,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .vfPressScaleClickable {
                                                    app.history.clearAll()
                                                    statusBanner = "History cleared" to false
                                                }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))

                                if (historyEntries.isEmpty()) {
                                    SmokedGlassSubBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = VoiceFlowTokens.RadiusMd
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.History,
                                                contentDescription = null,
                                                tint = VoiceFlowTokens.SilverSubtle,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "No recordings yet. Your last 20 dictations and rewrites appear here for 1-tap copy.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = VoiceFlowTokens.SilverMuted
                                            )
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        historyEntries.forEach { entry ->
                                            HistoryEntryRow(
                                                entry = entry,
                                                copied = copiedHistoryId == entry.id,
                                                onCopy = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("VoiceFlow", entry.text))
                                                    copiedHistoryId = entry.id
                                                },
                                                onDelete = { app.history.delete(entry.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        VoiceFlowTab.MODELS -> {
                            val voiceProviders = remember(config.providers) {
                                config.providers.filter { p ->
                                    p.type == ApiProviderType.LOCAL_ON_DEVICE ||
                                        p.voiceModels.isNotEmpty() ||
                                        !ApiProviderProfile.isBuiltInId(p.id)
                                }
                            }
                            val rewriteProviders = remember(config.providers) {
                                config.providers.filter { p ->
                                    p.type == ApiProviderType.LOCAL_ON_DEVICE ||
                                        p.rewriteModels.isNotEmpty() ||
                                        !ApiProviderProfile.isBuiltInId(p.id)
                                }
                            }

                            val saveAndFetchKey: (ApiProviderProfile, String, Boolean) -> Unit = { profile, rawKey, forVoice ->
                                val trimmedKey = rawKey.trim()
                                if (trimmedKey.isNotEmpty()) {
                                    app.keyStore.saveApiKey(profile.id, trimmedKey)
                                    keyVersion++
                                }
                                val keyToUse = trimmedKey.ifEmpty { app.keyStore.getApiKey(profile.id).orEmpty() }
                                if (keyToUse.isBlank()) {
                                    statusBanner = "Enter an API key for ${profile.name} first." to true
                                } else {
                                    busyProviderId = profile.id
                                    scope.launch {
                                        val result = discoveryService.discoverModels(profile, keyToUse)
                                        busyProviderId = null
                                        result.onSuccess { discovered ->
                                            val mergedVoice = discovered.voiceModels.ifEmpty { profile.voiceModels }
                                            val mergedRewrite = discovered.rewriteModels.ifEmpty { profile.rewriteModels }
                                            val updated = profile.copy(
                                                voiceModels = mergedVoice,
                                                rewriteModels = mergedRewrite,
                                                allModels = discovered.allModels.ifEmpty { profile.allModels },
                                                lastFetchedEpochMs = System.currentTimeMillis()
                                            )
                                            app.settings.upsertProvider(updated, selectAsActive = false)
                                            if (forVoice && mergedVoice.isNotEmpty() &&
                                                (config.activeVoiceProviderId != profile.id || mergedVoice.none { it.id == config.activeVoiceModelId })
                                            ) {
                                                app.settings.selectActiveVoiceModel(profile.id, mergedVoice.first().id)
                                            }
                                            if (!forVoice && mergedRewrite.isNotEmpty() &&
                                                (config.activeRewriteProviderId != profile.id || mergedRewrite.none { it.id == config.activeRewriteModelId })
                                            ) {
                                                app.settings.selectActiveRewriteModel(profile.id, mergedRewrite.first().id)
                                            }
                                            statusBanner = "${profile.name}: Key saved · ${mergedVoice.size} voice & ${mergedRewrite.size} rewrite models ready." to false
                                        }.onFailure { err ->
                                            statusBanner = "${profile.name}: ${err.message}" to true
                                        }
                                    }
                                }
                            }

                            // SECTION 1: Live Transcribe Providers (Expandable Accordion)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Live Transcribe Providers",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = VoiceFlowTokens.OnSurface
                                        )
                                        Text(
                                            text = "Tap a provider to set its API key or download a free local model",
                                            fontSize = 11.sp,
                                            color = VoiceFlowTokens.SilverMuted
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = { showAddProviderDialog = true },
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        border = BorderStroke(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = VoiceFlowTokens.PrimaryLightBlue)
                                        Spacer(Modifier.width(3.dp))
                                        Text("Custom", fontSize = 11.sp, color = VoiceFlowTokens.PrimaryLightBlue)
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    voiceProviders.forEach { profile ->
                                        val isActive = config.activeVoiceProviderId == profile.id
                                        val isExpanded = expandedVoiceProviderId == profile.id
                                        val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
                                        val hasKey = providerHasKeyMap[profile.id] == true
                                        val isBusy = busyProviderId == profile.id

                                        ProviderAccordionCard(
                                            profile = profile,
                                            isActive = isActive,
                                            isExpanded = isExpanded,
                                            hasKey = hasKey,
                                            isBusy = isBusy,
                                            subtitle = if (isLocal) {
                                                val dlCount = LocalModelCatalog.VOICE_MODELS.count {
                                                    localDownloadStates[it.id] is LocalDownloadState.Downloaded
                                                }
                                                "Free ₹0 · Offline ($dlCount/${LocalModelCatalog.VOICE_MODELS.size} downloaded)"
                                            } else {
                                                "${profile.voiceModels.size} transcribe ${if (profile.voiceModels.size == 1) "model" else "models"}"
                                            },
                                            canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                            onToggleExpand = {
                                                expandedVoiceProviderId = if (isExpanded) null else profile.id
                                                if (!isActive) {
                                                    val firstModel = if (isLocal) {
                                                        LocalModelCatalog.VOICE_MODELS.firstOrNull {
                                                            localDownloadStates[it.id] is LocalDownloadState.Downloaded
                                                        }?.id ?: LocalModelCatalog.VOICE_MODELS.first().id
                                                    } else {
                                                        profile.voiceModels.firstOrNull()?.id ?: config.activeVoiceModelId
                                                    }
                                                    app.settings.selectActiveVoiceModel(profile.id, firstModel)
                                                }
                                            },
                                            onDelete = {
                                                app.keyStore.removeApiKey(profile.id)
                                                keyVersion++
                                                app.settings.removeProvider(profile.id)
                                            }
                                        ) {
                                            if (isLocal) {
                                                LocalModelCatalogList(
                                                    models = LocalModelCatalog.VOICE_MODELS,
                                                    downloadStates = localDownloadStates,
                                                    activeModelId = if (isActive) config.activeVoiceModelId else "",
                                                    onDownload = { app.localModels.startDownload(it) },
                                                    onCancel = { app.localModels.cancelDownload(it.id) },
                                                    onDelete = { app.localModels.deleteModel(it.id) },
                                                    onSelect = { spec ->
                                                        app.settings.selectActiveVoiceModel(profile.id, spec.id)
                                                        statusBanner = "Active voice model: ${spec.displayName}" to false
                                                    }
                                                )
                                            } else {
                                                InlineCloudProviderConfig(
                                                    profile = profile,
                                                    hasKey = hasKey,
                                                    isBusy = isBusy,
                                                    onSaveAndFetch = { enteredKey -> saveAndFetchKey(profile, enteredKey, true) },
                                                    onEditEndpoint = { editingProvider = profile },
                                                    onTestLiveWs = if (profile.type == ApiProviderType.GEMINI) {
                                                        {
                                                            val key = app.keyStore.getApiKey(profile.id).orEmpty()
                                                            val testModel = if (isActive && config.activeVoiceModelId.isNotBlank() &&
                                                                GeminiLiveProtocol.isDedicatedTranscribeModel(config.activeVoiceModelId)
                                                            ) config.activeVoiceModelId else "gemini-transcribe-live-1"
                                                            if (key.isBlank()) {
                                                                statusBanner = "Save your Google AI Studio API key first." to true
                                                            } else {
                                                                busyProviderId = profile.id
                                                                scope.launch {
                                                                    val res = GeminiLiveTranscribeEngine.testLiveHandshake(
                                                                        client = app.httpClient,
                                                                        baseUrl = profile.normalizedBaseUrl(),
                                                                        apiKey = key,
                                                                        modelId = testModel
                                                                    )
                                                                    busyProviderId = null
                                                                    res.onSuccess { statusBanner = it to false }
                                                                        .onFailure { statusBanner = (it.message ?: "Handshake failed") to true }
                                                                }
                                                            }
                                                        }
                                                    } else null
                                                )

                                                Spacer(Modifier.height(10.dp))
                                                val defaultVoiceId = if (profile.type == ApiProviderType.GEMINI) {
                                                    "gemini-transcribe-live-1"
                                                } else {
                                                    profile.voiceModels.firstOrNull()?.id.orEmpty()
                                                }
                                                val orderedVoiceModels = remember(profile, defaultVoiceId) {
                                                    ModelDropdownHelper.buildVoiceTranscribeModels(
                                                        provider = profile,
                                                        defaultModelId = defaultVoiceId
                                                    )
                                                }
                                                ModelDropdownPicker(
                                                    pickerTitle = "${profile.name} Transcribe Models",
                                                    searchPlaceholder = "Search transcribe models...",
                                                    selectedModelId = if (isActive) config.activeVoiceModelId else defaultVoiceId,
                                                    defaultModelId = defaultVoiceId,
                                                    models = orderedVoiceModels,
                                                    showTransportBadge = true,
                                                    isVoiceModel = true,
                                                    usdToInrRate = config.usdToInrRate,
                                                    emptyHint = "Save key & fetch models",
                                                    onSelectModel = { modelId ->
                                                        app.settings.selectActiveVoiceModel(profile.id, modelId)
                                                    }
                                                )

                                                Spacer(Modifier.height(10.dp))
                                                ThinkingEffortSelector(
                                                    selectedEffort = config.voiceThinkingEffort,
                                                    caption = PhraseRewriteService.describeEffectiveEffort(
                                                        modelId = if (isActive) config.activeVoiceModelId else defaultVoiceId,
                                                        effort = config.voiceThinkingEffort,
                                                        isVoiceModel = true
                                                    ),
                                                    onSelect = { app.settings.setVoiceThinkingEffort(it) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // SECTION 2: Phrase Rewrite & 5-Tone Providers
                            val activeRewriteProvider = config.activeRewriteProvider()
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Phrase Rewrite & 5-Tone",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(6.dp))

                                // Checkbox: Use a different provider for Rewrite
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                        .background(LocalVoiceFlowPalette.current.glassSubFill)
                                        .clickable {
                                            val next = !config.useDifferentRewriteProvider
                                            app.settings.setUseDifferentRewriteProvider(next)
                                            if (next) expandedRewriteProviderId = config.activeRewriteProviderId
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = config.useDifferentRewriteProvider,
                                        onCheckedChange = { checked ->
                                            app.settings.setUseDifferentRewriteProvider(checked)
                                            if (checked) expandedRewriteProviderId = config.activeRewriteProviderId
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = VoiceFlowTokens.GeminiBlueDeep,
                                            uncheckedColor = VoiceFlowTokens.SilverMuted,
                                            checkmarkColor = Color.White
                                        )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Use a different provider for Rewrite",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = VoiceFlowTokens.OnSurface
                                        )
                                        Text(
                                            text = if (config.useDifferentRewriteProvider) {
                                                "Pick any provider below with its own API key"
                                            } else {
                                                "Reusing ${activeVoiceProvider?.name ?: "Voice"} provider & key"
                                            },
                                            fontSize = 11.sp,
                                            color = VoiceFlowTokens.SilverMuted
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                if (!config.useDifferentRewriteProvider) {
                                    val sharedProvider = activeVoiceProvider ?: activeRewriteProvider
                                    if (sharedProvider != null) {
                                        if (sharedProvider.type == ApiProviderType.LOCAL_ON_DEVICE) {
                                            LocalModelCatalogList(
                                                models = LocalModelCatalog.REWRITE_MODELS,
                                                downloadStates = localDownloadStates,
                                                activeModelId = if (config.activeRewriteProviderId == sharedProvider.id) config.activeRewriteModelId else "",
                                                onDownload = { app.localModels.startDownload(it) },
                                                onCancel = { app.localModels.cancelDownload(it.id) },
                                                onDelete = { app.localModels.deleteModel(it.id) },
                                                onSelect = { spec ->
                                                    app.settings.selectActiveRewriteModel(sharedProvider.id, spec.id)
                                                    statusBanner = "Active rewrite model: ${spec.displayName}" to false
                                                }
                                            )
                                        } else {
                                            val defaultRewriteId = if (sharedProvider.type == ApiProviderType.GEMINI) {
                                                VoiceFlowSettings.DEFAULT_REWRITE_MODEL_ID
                                            } else {
                                                sharedProvider.rewriteModels.firstOrNull()?.id.orEmpty()
                                            }
                                            val orderedRewriteModels = remember(sharedProvider, defaultRewriteId) {
                                                ModelDropdownHelper.buildFastRewriteModels(
                                                    provider = sharedProvider,
                                                    defaultModelId = defaultRewriteId
                                                )
                                            }
                                            ModelDropdownPicker(
                                                pickerTitle = "${sharedProvider.name} Rewrite Models",
                                                searchPlaceholder = "Search rewrite models...",
                                                selectedModelId = config.activeRewriteModelId,
                                                defaultModelId = defaultRewriteId,
                                                models = orderedRewriteModels,
                                                showTransportBadge = false,
                                                isVoiceModel = false,
                                                usdToInrRate = config.usdToInrRate,
                                                emptyHint = "No rewrite models on ${sharedProvider.name}",
                                                onSelectModel = { modelId ->
                                                    app.settings.selectActiveRewriteModel(sharedProvider.id, modelId)
                                                }
                                            )
                                            Spacer(Modifier.height(10.dp))
                                            ThinkingEffortSelector(
                                                selectedEffort = config.rewriteThinkingEffort,
                                                caption = PhraseRewriteService.describeEffectiveEffort(
                                                    modelId = config.activeRewriteModelId,
                                                    effort = config.rewriteThinkingEffort,
                                                    isVoiceModel = false
                                                ),
                                                onSelect = { app.settings.setRewriteThinkingEffort(it) }
                                            )
                                        }
                                    }
                                } else {
                                    // Separate Rewrite Provider Accordion (Google, OpenAI, Anthropic, OpenRouter, Groq, Mistral, NVIDIA, Local)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rewriteProviders.forEach { profile ->
                                            val isActive = config.activeRewriteProviderId == profile.id
                                            val isExpanded = expandedRewriteProviderId == profile.id
                                            val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
                                            val hasKey = providerHasKeyMap[profile.id] == true
                                            val isBusy = busyProviderId == profile.id

                                            ProviderAccordionCard(
                                                profile = profile,
                                                isActive = isActive,
                                                isExpanded = isExpanded,
                                                hasKey = hasKey,
                                                isBusy = isBusy,
                                                subtitle = if (isLocal) {
                                                    val dlCount = LocalModelCatalog.REWRITE_MODELS.count {
                                                        localDownloadStates[it.id] is LocalDownloadState.Downloaded
                                                    }
                                                    "Free ₹0 · Offline ($dlCount/${LocalModelCatalog.REWRITE_MODELS.size} downloaded)"
                                                } else {
                                                    "${profile.rewriteModels.size} rewrite ${if (profile.rewriteModels.size == 1) "model" else "models"}"
                                                },
                                                canDelete = !ApiProviderProfile.isBuiltInId(profile.id),
                                                onToggleExpand = {
                                                    expandedRewriteProviderId = if (isExpanded) null else profile.id
                                                    if (!isActive) {
                                                        val firstModel = if (isLocal) {
                                                            LocalModelCatalog.REWRITE_MODELS.firstOrNull {
                                                                localDownloadStates[it.id] is LocalDownloadState.Downloaded
                                                            }?.id ?: LocalModelCatalog.REWRITE_MODELS.first().id
                                                        } else {
                                                            profile.rewriteModels.firstOrNull()?.id ?: config.activeRewriteModelId
                                                        }
                                                        app.settings.selectActiveRewriteModel(profile.id, firstModel)
                                                    }
                                                },
                                                onDelete = {
                                                    app.keyStore.removeApiKey(profile.id)
                                                    keyVersion++
                                                    app.settings.removeProvider(profile.id)
                                                }
                                            ) {
                                                if (isLocal) {
                                                    LocalModelCatalogList(
                                                        models = LocalModelCatalog.REWRITE_MODELS,
                                                        downloadStates = localDownloadStates,
                                                        activeModelId = if (isActive) config.activeRewriteModelId else "",
                                                        onDownload = { app.localModels.startDownload(it) },
                                                        onCancel = { app.localModels.cancelDownload(it.id) },
                                                        onDelete = { app.localModels.deleteModel(it.id) },
                                                        onSelect = { spec ->
                                                            app.settings.selectActiveRewriteModel(profile.id, spec.id)
                                                            statusBanner = "Active rewrite model: ${spec.displayName}" to false
                                                        }
                                                    )
                                                } else {
                                                    InlineCloudProviderConfig(
                                                        profile = profile,
                                                        hasKey = hasKey,
                                                        isBusy = isBusy,
                                                        onSaveAndFetch = { enteredKey -> saveAndFetchKey(profile, enteredKey, false) },
                                                        onEditEndpoint = { editingProvider = profile },
                                                        onTestLiveWs = null
                                                    )

                                                    Spacer(Modifier.height(10.dp))
                                                    val defaultRewriteId = if (profile.type == ApiProviderType.GEMINI) {
                                                        VoiceFlowSettings.DEFAULT_REWRITE_MODEL_ID
                                                    } else {
                                                        profile.rewriteModels.firstOrNull()?.id.orEmpty()
                                                    }
                                                    val orderedRewriteModels = remember(profile, defaultRewriteId) {
                                                        ModelDropdownHelper.buildFastRewriteModels(
                                                            provider = profile,
                                                            defaultModelId = defaultRewriteId
                                                        )
                                                    }
                                                    ModelDropdownPicker(
                                                        pickerTitle = "${profile.name} Rewrite Models",
                                                        searchPlaceholder = "Search rewrite models...",
                                                        selectedModelId = if (isActive) config.activeRewriteModelId else defaultRewriteId,
                                                        defaultModelId = defaultRewriteId,
                                                        models = orderedRewriteModels,
                                                        showTransportBadge = false,
                                                        isVoiceModel = false,
                                                        usdToInrRate = config.usdToInrRate,
                                                        emptyHint = "Save key & fetch models",
                                                        onSelectModel = { modelId ->
                                                            app.settings.selectActiveRewriteModel(profile.id, modelId)
                                                        }
                                                    )

                                                    Spacer(Modifier.height(10.dp))
                                                    ThinkingEffortSelector(
                                                        selectedEffort = config.rewriteThinkingEffort,
                                                        caption = PhraseRewriteService.describeEffectiveEffort(
                                                            modelId = if (isActive) config.activeRewriteModelId else defaultRewriteId,
                                                            effort = config.rewriteThinkingEffort,
                                                            isVoiceModel = false
                                                        ),
                                                        onSelect = { app.settings.setRewriteThinkingEffort(it) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        VoiceFlowTab.USAGE -> {
                            val snapshot = remember(usageRecords, usageFilter) {
                                UsageStatsReducer.computeSnapshot(usageRecords, usageFilter)
                            }
                            UsageStatsTabContent(
                                snapshot = snapshot,
                                selectedFilter = usageFilter,
                                onSelectFilter = { usageFilter = it },
                                fxRateInput = fxRateInput,
                                onFxRateInputChange = { next ->
                                    fxRateInput = next
                                    next.toFloatOrNull()?.let { parsed ->
                                        if (parsed in 1f..500f) app.settings.setUsdToInrRate(parsed)
                                    }
                                },
                                onResetClick = { showResetUsageDialog = true }
                            )
                        }

                        VoiceFlowTab.SETTINGS -> {
                            // Appearance & Keyboard Card (Themes, Height & Translate Language)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Appearance & Keyboard",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Applies instantly across both the app and the VoiceFlow keyboard.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )

                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Theme",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AppThemeMode.entries.forEach { mode ->
                                        val selected = config.appThemeMode == mode
                                        val swatchBrush = when (mode) {
                                            AppThemeMode.PITCH_BLACK -> Brush.linearGradient(
                                                listOf(Color(0xFF000000), Color(0xFF141418))
                                            )
                                            AppThemeMode.GRAPHITE -> Brush.linearGradient(
                                                listOf(Color(0xFF090B10), Color(0xFF1E2534))
                                            )
                                            AppThemeMode.TITANIUM_GLASS -> Brush.linearGradient(
                                                listOf(Color(0xFF283244), Color(0xFF53637A))
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .vfPressScaleClickable { app.settings.setAppThemeMode(mode) }
                                                .clip(RoundedCornerShape(VoiceFlowTokens.RadiusMd))
                                                .background(
                                                    if (selected) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.24f)
                                                    else LocalVoiceFlowPalette.current.glassSubFill
                                                )
                                                .border(
                                                    1.dp,
                                                    if (selected) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.72f)
                                                    else VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                                                    RoundedCornerShape(VoiceFlowTokens.RadiusMd)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(22.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(swatchBrush)
                                                    .border(
                                                        0.8.dp,
                                                        Color.White.copy(alpha = if (mode == AppThemeMode.TITANIUM_GLASS) 0.35f else 0.14f),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                            )
                                            Text(
                                                text = if (mode == AppThemeMode.TITANIUM_GLASS) "Titanium" else mode.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) Color.White else VoiceFlowTokens.OnSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Keyboard Height",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    KeyboardHeightMode.entries.forEach { mode ->
                                        val selected = config.keyboardHeightMode == mode
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .vfPressScaleClickable { app.settings.setKeyboardHeightMode(mode) }
                                                .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                                .background(
                                                    if (selected) VoiceFlowTokens.GeminiBlueDeep
                                                    else LocalVoiceFlowPalette.current.glassSubFill
                                                )
                                                .border(
                                                    1.dp,
                                                    if (selected) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.55f)
                                                    else VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                                                    RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                                                )
                                                .padding(vertical = 8.dp, horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = mode.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) Color.White else VoiceFlowTokens.OnSurface
                                            )
                                            Text(
                                                text = "${mode.centerHeightDp.toInt()}dp",
                                                fontSize = 10.sp,
                                                color = if (selected) Color.White.copy(alpha = 0.85f) else VoiceFlowTokens.SilverMuted
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Default Translate Language",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf("English", "Hindi", "Telugu", "Tamil", "Spanish", "French").forEach { lang ->
                                        FilterChip(
                                            selected = config.translateTargetLanguage.equals(lang, ignoreCase = true),
                                            onClick = { app.settings.setTranslateTargetLanguage(lang) },
                                            colors = smokedChipColors(),
                                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                            label = { Text(lang, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Tip: Long-hold any top-bar pill on the keyboard and drag left/right to put your favorites first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                if (config.topBarPillOrder != KeyboardPillId.DEFAULT_ORDER) {
                                    TextButton(
                                        onClick = {
                                            app.settings.setTopBarPillOrder(KeyboardPillId.DEFAULT_ORDER)
                                            statusBanner = "Keyboard pill order reset" to false
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Reset Pill Order",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoiceFlowTokens.PrimaryLightBlue
                                        )
                                    }
                                }
                            }

                            // Saved Snippets Vault Card (0ms Offline Templates)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp,
                                animateSize = true
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Saved Snippets (Offline · 0ms)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VoiceFlowTokens.OnSurface
                                    )
                                    Text(
                                        text = "${savedSnippets.size}",
                                        style = VoiceFlowTokens.MonoXs,
                                        color = VoiceFlowTokens.SilverMuted
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Insert saved templates instantly from the Snippets keyboard pill, or say their trigger phrase while dictating.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newSnippetTitle,
                                        onValueChange = { newSnippetTitle = it },
                                        placeholder = { Text("Title (e.g. Email)") },
                                        textStyle = VoiceFlowTokens.MonoXs,
                                        singleLine = true,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        colors = smokedInputColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                    )
                                    OutlinedTextField(
                                        value = newSnippetTrigger,
                                        onValueChange = { newSnippetTrigger = it },
                                        placeholder = { Text("Trigger (optional)") },
                                        textStyle = VoiceFlowTokens.MonoXs,
                                        singleLine = true,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        colors = smokedInputColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = newSnippetBody,
                                    onValueChange = { newSnippetBody = it },
                                    placeholder = { Text("Template text to insert...") },
                                    textStyle = VoiceFlowTokens.MonoXs,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = smokedInputColors(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        if (newSnippetBody.trim().isNotEmpty()) {
                                            app.snippets.saveSnippet(
                                                title = newSnippetTitle,
                                                body = newSnippetBody,
                                                trigger = newSnippetTrigger
                                            )
                                            newSnippetTitle = ""
                                            newSnippetTrigger = ""
                                            newSnippetBody = ""
                                            statusBanner = "Snippet saved locally" to false
                                        }
                                    },
                                    enabled = newSnippetBody.trim().isNotEmpty(),
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                        contentColor = Color.White,
                                        disabledContainerColor = VoiceFlowTokens.SurfaceCardHighest.copy(alpha = 0.78f),
                                        disabledContentColor = VoiceFlowTokens.SilverMuted.copy(alpha = 0.88f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Save Snippet",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (savedSnippets.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    savedSnippets.forEach { snippet ->
                                        SmokedGlassSubBox(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp),
                                            cornerRadius = VoiceFlowTokens.RadiusSm
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (snippet.trigger.isNotBlank()) {
                                                            "${snippet.title} · \"${snippet.trigger}\""
                                                        } else {
                                                            snippet.title
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = VoiceFlowTokens.PrimaryLightBlue,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = snippet.body,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = VoiceFlowTokens.OnSurface,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { app.snippets.delete(snippet.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Delete snippet",
                                                        tint = VoiceFlowTokens.SilverMuted,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Notes & Google Drive Card (Notes-only progressive disclosure: Link first -> expands Backup & Restore)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp,
                                animateSize = true
                            ) {
                                Text(
                                    text = "Notes & Google Drive",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Pin Notes to your home screen, sync VoiceFlow_Notes.md live, and back up or restore your notes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )

                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onPinScratchpadShortcut,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Pin Notes to Home", style = MaterialTheme.typography.labelSmall)
                                    }
                                    OutlinedButton(
                                        onClick = onOpenQuickScratchpad,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        border = BorderStroke(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Open Notes", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.PrimaryLightBlue)
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                GlassHairlineDivider()
                                Spacer(Modifier.height(10.dp))

                                // Google Drive (Notes Only) — Link first, then expand Backup & Restore
                                val hasLiveFile = config.liveSyncFileUri.isNotBlank()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Google Drive (Notes Only)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoiceFlowTokens.SilverMuted
                                    )
                                    if (hasLiveFile) {
                                        Text(
                                            text = "● Linked",
                                            fontSize = 10.5.sp,
                                            color = VoiceFlowTokens.LiveWsMint
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))

                                if (!hasLiveFile) {
                                    Text(
                                        text = "Link Google Drive to create VoiceFlow_Notes.md. Backup & Restore unlock once linked.",
                                        fontSize = 11.sp,
                                        color = VoiceFlowTokens.SilverSubtle
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = onLinkLiveSyncFile,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Link to Google Drive", style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                AnimatedVisibility(visible = hasLiveFile) {
                                    Column {
                                        val syncAgo = if (config.lastDriveSyncEpochMs > 0L) {
                                            " · ${formatRelativeTime(config.lastDriveSyncEpochMs)}"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "✓ ${config.liveSyncFileLabel.ifBlank { "VoiceFlow_Notes.md" }}$syncAgo",
                                            fontSize = 11.sp,
                                            color = VoiceFlowTokens.LiveWsMint
                                        )
                                        if (config.lastDriveBackupEpochMs > 0L) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Last notes backup: ${formatRelativeTime(config.lastDriveBackupEpochMs)}",
                                                fontSize = 10.5.sp,
                                                color = VoiceFlowTokens.SilverSubtle
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            CompactSmokedAction(label = "Sync Now", isAccent = true, onClick = onSyncLiveFileNow)
                                            CompactSmokedAction(label = "Change File", onClick = onLinkLiveSyncFile)
                                            CompactSmokedAction(
                                                label = "Unlink",
                                                onClick = {
                                                    app.settings.setLiveSyncFile("", "")
                                                    statusBanner = "Google Drive notes file unlinked" to false
                                                }
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onExportBackupFile,
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                border = BorderStroke(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.45f)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Backup Notes", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.PrimaryLightBlue)
                                            }
                                            OutlinedButton(
                                                onClick = onImportBackupFile,
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                border = BorderStroke(1.dp, VoiceFlowTokens.OutlineVariant),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Restore Notes", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.OnSurface)
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                GlassHairlineDivider()
                                Spacer(Modifier.height(10.dp))

                                // Local / Obsidian Folder (Notes Only, offline)
                                val hasLocalFolder = config.localSyncFolderUri.isNotBlank()
                                Text(
                                    text = "Local / Obsidian Folder (Offline Notes)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = if (hasLocalFolder) {
                                        val ago = if (config.lastLocalSyncEpochMs > 0L) " · ${formatRelativeTime(config.lastLocalSyncEpochMs)}" else ""
                                        "Linked: ${config.localSyncFolderLabel.ifBlank { "Folder" }}/VoiceFlow_Scratchpad.md$ago"
                                    } else {
                                        "Optional — pick an offline folder (e.g. Obsidian vault) to mirror notes as Markdown."
                                    },
                                    fontSize = 11.sp,
                                    color = if (hasLocalFolder) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SilverSubtle
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CompactSmokedAction(
                                        label = if (hasLocalFolder) "Sync Now" else "Choose Folder",
                                        isAccent = !hasLocalFolder,
                                        onClick = if (hasLocalFolder) onSyncLocalFolderNow else onPickLocalSyncFolder
                                    )
                                    if (hasLocalFolder) {
                                        CompactSmokedAction(label = "Change Folder", onClick = onPickLocalSyncFolder)
                                        CompactSmokedAction(
                                            label = "Disconnect",
                                            onClick = {
                                                app.settings.setLocalSyncFolder("", "")
                                                statusBanner = "Local folder sync disconnected" to false
                                            }
                                        )
                                    }
                                }

                                Spacer(Modifier.height(12.dp))
                                GlassHairlineDivider()
                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "When screen turns off (Notes)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoiceFlowTokens.SilverMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CompactSmokedAction(
                                            label = "Continue",
                                            isAccent = !config.stopNoteOnScreenOff,
                                            onClick = { app.settings.setStopNoteOnScreenOff(false) }
                                        )
                                        CompactSmokedAction(
                                            label = "Stop & Save",
                                            isAccent = config.stopNoteOnScreenOff,
                                            onClick = { app.settings.setStopNoteOnScreenOff(true) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "While recording a note, screen dims instead of sleeping. Choose what happens if you lock the phone.",
                                    fontSize = 10.5.sp,
                                    color = VoiceFlowTokens.SilverSubtle
                                )

                                Spacer(Modifier.height(12.dp))
                                GlassHairlineDivider()
                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Obsidian [[Project]] links",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoiceFlowTokens.SilverMuted
                                        )
                                        Text(
                                            text = "Wrap spoken project names in [[Project]] and show a red ! on notes missing one.",
                                            fontSize = 10.5.sp,
                                            color = VoiceFlowTokens.SilverSubtle
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = config.obsidianProjectLinksEnabled,
                                        onCheckedChange = { app.settings.setObsidianProjectLinksEnabled(it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = VoiceFlowTokens.GeminiBlueDeep,
                                            uncheckedThumbColor = VoiceFlowTokens.SilverMuted,
                                            uncheckedTrackColor = VoiceFlowTokens.SurfaceCardHighest
                                        )
                                    )
                                }
                            }

                            // Permissions Checklist Card (matching Stitch Settings.html)
                            val totalPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 4 else 3
                            val grantedPerms = listOfNotNull(
                                permissions.hasMicrophone,
                                permissions.hasImeEnabled,
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permissions.hasNotifications else null,
                                permissions.isIgnoringBatteryOptimizations
                            ).count { it }

                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Permissions",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VoiceFlowTokens.OnSurface
                                    )
                                    Text(
                                        text = "$grantedPerms / $totalPerms",
                                        style = VoiceFlowTokens.MonoXs,
                                        color = VoiceFlowTokens.SilverMuted
                                    )
                                }
                                Spacer(Modifier.height(6.dp))

                                PermissionRow("Microphone", permissions.hasMicrophone, "Grant", onRequestMic)
                                GlassHairlineDivider()
                                PermissionRow("VoiceFlow Keyboard", permissions.hasImeEnabled, "Enable", onRequestKeyboard)
                                if (permissions.hasImeEnabled) {
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = onSwitchKeyboard,
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        border = BorderStroke(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Switch Keyboard Now", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.PrimaryLightBlue)
                                    }
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    GlassHairlineDivider()
                                    PermissionRow("Notifications", permissions.hasNotifications, "Allow", onRequestNotifications)
                                }
                                GlassHairlineDivider()
                                PermissionRow("Battery (Optional · App Info)", permissions.isIgnoringBatteryOptimizations, "Open", onRequestBatteryUnrestricted)

                                Spacer(Modifier.height(10.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                        .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.08f))
                                        .border(
                                            1.dp,
                                            VoiceFlowTokens.LiveWsMint.copy(alpha = 0.24f),
                                            RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                                        )
                                        .padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VerifiedUser,
                                            contentDescription = null,
                                            tint = VoiceFlowTokens.LiveWsMint,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "100% Bank-Safe · Zero Accessibility",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoiceFlowTokens.LiveWsMint
                                        )
                                    }
                                    Text(
                                        text = "Switch to VoiceFlow Keyboard for live dictation, tones, notes, and pinned clipboard. Select text anywhere and tap \"VoiceFlow\" in the popup menu, or share any browser, Reddit, or Medium article to \"Summarize with VoiceFlow\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VoiceFlowTokens.SilverMuted,
                                        lineHeight = 17.sp
                                    )
                                }
                            }

                            // Tone & Action Suite Preview Card (Polish, Pro, Casual, Summarize, Clipboard)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Tone & Action Suite",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "5 core actions powering the VoiceFlow Keyboard Tones deck and Share / Text-Selection Action Sheet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(12.dp))

                                OrbitJewelConstellationPreview(
                                    selectedStyle = previewOrbitStyle,
                                    onSelectStyle = { previewOrbitStyle = it }
                                )

                                Spacer(Modifier.height(10.dp))
                                AnimatedContent(
                                    targetState = previewOrbitStyle,
                                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                                    label = "orbit_desc"
                                ) { style ->
                                    SmokedGlassSubBox(
                                        modifier = Modifier.fillMaxWidth(),
                                        cornerRadius = VoiceFlowTokens.RadiusSm
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = if (style == RefinementStyle.PROFESSIONAL) "Pro" else style.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = VoiceFlowTokens.OnSurface
                                            )
                                            Text(
                                                text = style.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = VoiceFlowTokens.SilverMuted
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "Keyboard Tones",
                                        "Select Text Menu",
                                        "Share Article Sheet"
                                    ).forEach { triggerLabel ->
                                        Box(
                                            modifier = Modifier
                                                .clip(VoiceFlowTokens.PillShape)
                                                .background(LocalVoiceFlowPalette.current.glassSubFill)
                                                .border(
                                                    0.8.dp,
                                                    VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                                                    VoiceFlowTokens.PillShape
                                                )
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = triggerLabel,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = VoiceFlowTokens.SilverMuted
                                            )
                                        }
                                    }
                                }
                            }

                            // Speech & Vocabulary Card
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Speech & Vocabulary",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Gemini Live Mode",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VoiceFlowTokens.OnSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TranscriptionMode.entries.forEach { mode ->
                                            val sel = config.transcriptionMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXs))
                                                    .background(
                                                        if (sel) VoiceFlowTokens.GeminiBlueDeep
                                                        else LocalVoiceFlowPalette.current.glassSubFill
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (sel) Color.White.copy(alpha = 0.25f)
                                                        else VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                                                        RoundedCornerShape(VoiceFlowTokens.RadiusXs)
                                                    )
                                                    .clickable { app.settings.setTranscriptionMode(mode) }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = mode.name,
                                                    style = VoiceFlowTokens.MonoXs,
                                                    color = if (sel) Color.White else VoiceFlowTokens.SilverMuted
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Auto phrase cleanup",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = VoiceFlowTokens.OnSurface
                                        )
                                        Text(
                                            text = "Polish every dictation & note with ${config.activeRewriteModelId.ifBlank { "your rewrite model" }} after stopping.",
                                            fontSize = 10.5.sp,
                                            color = VoiceFlowTokens.SilverSubtle
                                        )
                                    }
                                    Switch(
                                        checked = config.autoCorrectNonSmartPhrases,
                                        onCheckedChange = { app.settings.setAutoCorrectNonSmartPhrases(it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = VoiceFlowTokens.GeminiBlueDeep,
                                            uncheckedThumbColor = VoiceFlowTokens.SilverMuted,
                                            uncheckedTrackColor = VoiceFlowTokens.SurfaceCardHighest
                                        )
                                    )
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Custom Vocabulary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = vocabText,
                                    onValueChange = {
                                        vocabText = it
                                        app.settings.setCustomVocabulary(it.split(",", "\n"))
                                    },
                                    placeholder = { Text("VoiceFlow, HyperOS, Kubernetes") },
                                    textStyle = VoiceFlowTokens.MonoXs,
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = smokedInputColors(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                )

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Language Hints",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedTextField(
                                    value = languageText,
                                    onValueChange = {
                                        languageText = it
                                        app.settings.setLanguageCodes(it.split(","))
                                    },
                                    placeholder = { Text("en-US, hi-IN (blank = Auto)") },
                                    textStyle = VoiceFlowTokens.MonoXs,
                                    singleLine = true,
                                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                    colors = smokedInputColors(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                )
                            }
                        }
                    }

                    Spacer(
                        Modifier
                            .navigationBarsPadding()
                            .height(if (imeVisible) 24.dp else 108.dp)
                    )
                }
            }
        }

        // Floating Liquid Glass 4-Tab Pill Dock (exact Stitch Prismatic Smoked Graphite styling)
        AnimatedVisibility(
            visible = !imeVisible,
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(120)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            LiquidGlassDockBar(
                selectedTab = selectedTab,
                showSettingsBadge = !permissions.allCoreGranted,
                showModelsBadge = !activeVoiceHasKey,
                onSelect = { selectedTab = it }
            )
        }
    }

    if (showAddProviderDialog) {
        ProviderEditorDialog(
            initialProfile = null,
            initialApiKey = "",
            onDismiss = { showAddProviderDialog = false },
            onSave = { profile, apiKey ->
                app.keyStore.saveApiKey(profile.id, apiKey)
                keyVersion++
                app.settings.upsertProvider(profile, selectAsActive = false)
                showAddProviderDialog = false
                if (apiKey.isNotBlank()) {
                    busyProviderId = profile.id
                    scope.launch {
                        val res = discoveryService.discoverModels(profile, apiKey)
                        busyProviderId = null
                        res.onSuccess { discovered ->
                            app.settings.upsertProvider(
                                profile.copy(
                                    voiceModels = discovered.voiceModels,
                                    rewriteModels = discovered.rewriteModels,
                                    allModels = discovered.allModels,
                                    lastFetchedEpochMs = System.currentTimeMillis()
                                ),
                                selectAsActive = true
                            )
                            statusBanner = "Added ${profile.name}: ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models." to false
                        }.onFailure { err ->
                            statusBanner = "Saved ${profile.name}, model fetch failed: ${err.message}" to true
                        }
                    }
                }
            }
        )
    }

    if (showResetUsageDialog) {
        AlertDialog(
            onDismissRequest = { showResetUsageDialog = false },
            containerColor = LocalVoiceFlowPalette.current.dialogBackground,
            title = { Text("Reset Usage Stats?", color = VoiceFlowTokens.OnSurface) },
            text = {
                Text(
                    "This clears all local call totals, ₹1 milestones, and per-model usage history on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VoiceFlowTokens.SilverMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        app.usageStats.clearAll()
                        showResetUsageDialog = false
                        statusBanner = "Usage stats cleared" to false
                    },
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VoiceFlowTokens.ErrorLight,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetUsageDialog = false }) {
                    Text("Cancel", color = VoiceFlowTokens.SilverMuted)
                }
            }
        )
    }

    editingProvider?.let { profile ->
        ProviderEditorDialog(
            initialProfile = profile,
            initialApiKey = app.keyStore.getApiKey(profile.id).orEmpty(),
            onDismiss = { editingProvider = null },
            onSave = { updated, apiKey ->
                app.keyStore.saveApiKey(updated.id, apiKey)
                keyVersion++
                app.settings.upsertProvider(updated, selectAsActive = false)
                editingProvider = null
                if (apiKey.isNotBlank()) {
                    busyProviderId = updated.id
                    scope.launch {
                        val res = discoveryService.discoverModels(updated, apiKey)
                        busyProviderId = null
                        res.onSuccess { discovered ->
                            app.settings.upsertProvider(
                                updated.copy(
                                    voiceModels = discovered.voiceModels,
                                    rewriteModels = discovered.rewriteModels,
                                    allModels = discovered.allModels,
                                    lastFetchedEpochMs = System.currentTimeMillis()
                                ),
                                selectAsActive = false
                            )
                            statusBanner = "Updated ${updated.name}: ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models." to false
                        }.onFailure { err ->
                            statusBanner = "Key saved for ${updated.name}, model fetch error: ${err.message}" to true
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun Hero3DPillEmblem(
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(56.dp)
            .height(34.dp)
            .shadow(
                elevation = if (enabled) 14.dp else 4.dp,
                shape = VoiceFlowTokens.PillShape,
                ambientColor = VoiceFlowTokens.GeminiBlueDeep,
                spotColor = VoiceFlowTokens.GeminiBlueDeep
            )
            .clip(VoiceFlowTokens.PillShape)
            .background(
                if (enabled) {
                    VoiceFlowTokens.GeminiLivePillBrush
                } else {
                    Brush.linearGradient(listOf(Color(0xFF1F232C), Color(0xFF2D323E)))
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (enabled) 0.28f else 0.08f),
                        0.42f to Color.Transparent,
                        1f to Color(0xFF0A143C).copy(alpha = 0.28f)
                    )
                )
        )
        Image(
            painter = painterResource(id = R.drawable.ic_voiceflow_emblem),
            contentDescription = "VoiceFlow",
            modifier = Modifier.size(30.dp),
            colorFilter = ColorFilter.tint(if (enabled) Color.White else VoiceFlowTokens.SilverMuted)
        )
    }
}

@Composable
private fun LiquidGlassDockBar(
    selectedTab: VoiceFlowTab,
    showSettingsBadge: Boolean,
    showModelsBadge: Boolean,
    onSelect: (VoiceFlowTab) -> Unit
) {
    val palette = LocalVoiceFlowPalette.current
    val haptic = LocalHapticFeedback.current
    val tabs = VoiceFlowTab.entries
    val tabGap = 4.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 24.dp,
                shape = VoiceFlowTokens.PillShape,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(VoiceFlowTokens.PillShape)
            .background(palette.dockFillBrush)
            .border(1.dp, palette.dockRimBrush, VoiceFlowTokens.PillShape)
            .padding(6.dp)
    ) {
        val pillWidth = (maxWidth - tabGap * (tabs.size - 1)) / tabs.size
        val indicatorOffsetX by animateDpAsState(
            targetValue = (pillWidth + tabGap) * selectedTab.ordinal,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "dock_active_pill_x"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Sliding spring active pill highlight (zero hardcoded widths/heights)
            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetX.roundToPx(), 0) }
                    .width(pillWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 10.dp,
                        shape = VoiceFlowTokens.PillShape,
                        ambientColor = VoiceFlowTokens.GeminiBlueDeep,
                        spotColor = VoiceFlowTokens.GeminiBlueDeep
                    )
                    .clip(VoiceFlowTokens.PillShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                VoiceFlowTokens.GeminiBlue.copy(alpha = 0.96f),
                                VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.94f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.06f))
                        ),
                        VoiceFlowTokens.PillShape
                    )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tabGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    val showDot = (tab == VoiceFlowTab.SETTINGS && showSettingsBadge) ||
                        (tab == VoiceFlowTab.MODELS && showModelsBadge)
                    val contentTint by animateColorAsState(
                        targetValue = if (selected) Color.White else VoiceFlowTokens.SilverMuted,
                        animationSpec = tween(160),
                        label = "dock_tint_${tab.name}"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "dock_icon_scale_${tab.name}"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(VoiceFlowTokens.PillShape)
                            .clickable(interactionSource = interactionSource, indication = null) {
                                if (tab != selectedTab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(tab)
                            }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = contentTint,
                                modifier = Modifier.size(18.dp)
                            )
                            if (showDot) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(VoiceFlowTokens.Warning)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeQuickActionsRow(
    keyboardEnabled: Boolean,
    totalNotes: Int,
    starredNotes: Int,
    onSwitchKeyboard: () -> Unit,
    onOpenNotes: () -> Unit
) {
    val palette = LocalVoiceFlowPalette.current
    val notesSubtitle = remember(totalNotes, starredNotes) {
        buildAnnotatedString {
            when {
                totalNotes == 0 -> append("Voice scratchpad")
                starredNotes > 0 -> {
                    append("$totalNotes ${if (totalNotes == 1) "note" else "notes"} · ")
                    withStyle(SpanStyle(color = Color(0xFFFBBF24), fontWeight = FontWeight.SemiBold)) {
                        append("★ $starredNotes")
                    }
                }
                else -> append("$totalNotes ${if (totalNotes == 1) "note" else "notes"} saved")
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1-Tap Switch Keyboard Card
        Row(
            modifier = Modifier
                .weight(1f)
                .vfPressScaleClickable(onClick = onSwitchKeyboard)
                .clip(RoundedCornerShape(VoiceFlowTokens.RadiusLg))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.24f),
                            palette.glassSubFill
                        )
                    )
                )
                .border(
                    1.dp,
                    VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.30f),
                    RoundedCornerShape(VoiceFlowTokens.RadiusLg)
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.36f))
                    .border(
                        0.8.dp,
                        VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.35f),
                        RoundedCornerShape(11.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = "Switch Keyboard",
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = if (keyboardEnabled) "Switch Keyboard" else "Enable Keyboard",
                    style = MaterialTheme.typography.labelLarge,
                    color = VoiceFlowTokens.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (keyboardEnabled) "Voice & tones" else "Tap to turn on",
                    fontSize = 11.sp,
                    color = if (keyboardEnabled) VoiceFlowTokens.PrimaryLightBlue else VoiceFlowTokens.Warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 1-Tap Open Notes Card with live total + starred counts
        Row(
            modifier = Modifier
                .weight(1f)
                .vfPressScaleClickable(onClick = onOpenNotes)
                .clip(RoundedCornerShape(VoiceFlowTokens.RadiusLg))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VoiceFlowTokens.LiveWsMint.copy(alpha = 0.16f),
                            palette.glassSubFill
                        )
                    )
                )
                .border(
                    1.dp,
                    VoiceFlowTokens.LiveWsMint.copy(alpha = 0.28f),
                    RoundedCornerShape(VoiceFlowTokens.RadiusLg)
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.20f))
                    .border(
                        0.8.dp,
                        VoiceFlowTokens.LiveWsMint.copy(alpha = 0.35f),
                        RoundedCornerShape(11.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.EditNote,
                    contentDescription = "Open Notes",
                    tint = VoiceFlowTokens.LiveWsMint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = "Open Notes",
                    style = MaterialTheme.typography.labelLarge,
                    color = VoiceFlowTokens.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = notesSubtitle,
                    fontSize = 11.sp,
                    color = VoiceFlowTokens.SilverMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActiveModelGlanceCard(
    label: String,
    icon: ImageVector,
    modelId: String,
    priceBadge: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SmokedGlassSurface(
        modifier = modifier.vfPressScaleClickable(onClick = onClick),
        cornerRadius = VoiceFlowTokens.RadiusMd,
        contentPadding = 12.dp,
        animateSize = false
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VoiceFlowTokens.SilverMuted
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = VoiceFlowTokens.PrimaryLightBlue,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = modelId,
            style = VoiceFlowTokens.MonoXs.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
            fontWeight = FontWeight.Medium,
            color = VoiceFlowTokens.OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!priceBadge.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = priceBadge,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = VoiceFlowTokens.LiveWsMint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GestureLegendGrid() {
    val rows = listOf(
        Pair(
            Triple(Icons.Rounded.Keyboard, "Keyboard · Live Voice", VoiceFlowTokens.PrimaryLightBlue),
            Triple(Icons.Rounded.TouchApp, "Select Text · Rewrite", VoiceFlowTokens.TonePolish)
        ),
        Pair(
            Triple(Icons.Rounded.Share, "Share Link · Summary", VoiceFlowTokens.ToneCompact),
            Triple(Icons.Rounded.ContentPaste, "Vault · Pinned Clips", VoiceFlowTokens.LiveWsMint)
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (left, right) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GestureCell(left.first, left.second, left.third, Modifier.weight(1f))
                GestureCell(right.first, right.second, right.third, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GestureCell(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    SmokedGlassSubBox(
        modifier = modifier,
        cornerRadius = VoiceFlowTokens.RadiusSm
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = VoiceFlowTokens.OnSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SetupAlertCard(
    permissionsReady: Boolean,
    apiKeyReady: Boolean,
    onFixPermissions: () -> Unit,
    onAddApiKey: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXl))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0x33FBBC04),
                        Color(0x14FFFFFF)
                    )
                )
            )
            .border(1.dp, VoiceFlowTokens.Warning.copy(alpha = 0.40f), RoundedCornerShape(VoiceFlowTokens.RadiusXl))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = VoiceFlowTokens.Warning,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Finish quick setup",
                style = MaterialTheme.typography.titleSmall,
                color = VoiceFlowTokens.OnSurface
            )
        }
        Text(
            text = buildString {
                if (!permissionsReady) append("Enable Keyboard & Mic permissions")
                if (!permissionsReady && !apiKeyReady) append(" · ")
                if (!apiKeyReady) append("Save an API key or download a local model")
            },
            style = MaterialTheme.typography.bodySmall,
            color = VoiceFlowTokens.SilverMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!permissionsReady) {
                Button(
                    onClick = onFixPermissions,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VoiceFlowTokens.GeminiBlueDeep,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) { Text("Grant Permissions", style = MaterialTheme.typography.labelSmall) }
            }
            if (!apiKeyReady) {
                OutlinedButton(
                    onClick = onAddApiKey,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    border = BorderStroke(1.dp, VoiceFlowTokens.Warning.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                ) { Text("Add API Key", color = VoiceFlowTokens.Warning, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
private fun HistoryEntryRow(
    entry: HistoryEntry,
    copied: Boolean,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val isLivePure = entry.style == RefinementStyle.NONE && !entry.wasRewrite
    val badgeLabel = when {
        entry.style == RefinementStyle.PROFESSIONAL -> "Pro"
        entry.style != RefinementStyle.NONE -> entry.style.label
        entry.wasRewrite -> "Clean"
        else -> "Live"
    }

    SmokedGlassSubBox(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)),
        cornerRadius = VoiceFlowTokens.RadiusMd
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(VoiceFlowTokens.PillShape)
                            .background(
                                if (isLivePure) VoiceFlowTokens.GeminiBlueDeep
                                else VoiceFlowTokens.SurfaceCardHighest.copy(alpha = 0.85f)
                            )
                            .then(
                                if (!isLivePure) {
                                    Modifier.border(
                                        1.dp,
                                        VoiceFlowTokens.OutlineVariant.copy(alpha = 0.65f),
                                        VoiceFlowTokens.PillShape
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 9.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isLivePure) Color.White else VoiceFlowTokens.OnSurface
                        )
                    }
                    Text(
                        text = formatRelativeTime(entry.timestampEpochMs),
                        style = VoiceFlowTokens.MonoXs,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy item",
                            tint = if (copied) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SilverMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete item",
                            tint = VoiceFlowTokens.SilverMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodySmall,
                color = VoiceFlowTokens.OnSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

private fun formatRelativeTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 45L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86400L -> "${diffSec / 3600L}h ago"
        else -> "${diffSec / 86400L}d ago"
    }
}

@Composable
private fun ProviderProfileCard(
    profile: ApiProviderProfile,
    hasKey: Boolean,
    isBusy: Boolean,
    canDelete: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFetchModels: () -> Unit,
    onTestLiveWs: (() -> Unit)?
) {
    SmokedGlassSubBox(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)),
        cornerRadius = VoiceFlowTokens.RadiusMd
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = VoiceFlowTokens.OnSurface
                    )
                    Text(
                        text = buildString {
                            append(if (hasKey) "Encrypted key saved" else "No API key")
                            append(" · ")
                            append("${profile.voiceModels.size} voice / ${profile.rewriteModels.size} rewrite")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (hasKey) VoiceFlowTokens.Success else VoiceFlowTokens.Warning)
                    )
                    if (canDelete) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove API",
                                tint = VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactSmokedAction(
                    label = if (hasKey) "Edit Key" else "Add Key",
                    onClick = onEdit
                )
                CompactSmokedAction(
                    label = "Fetch Models",
                    isBusy = isBusy,
                    icon = Icons.Rounded.Refresh,
                    onClick = onFetchModels
                )
                if (onTestLiveWs != null) {
                    CompactSmokedAction(
                        label = "Test Live WS",
                        isAccent = true,
                        enabled = !isBusy,
                        onClick = onTestLiveWs
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSmokedAction(
    label: String,
    isAccent: Boolean = false,
    isBusy: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val bg = if (isAccent) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.88f)
    else VoiceFlowTokens.SurfaceCardHighest.copy(alpha = 0.85f)
    val borderColor = if (isAccent) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.68f)
    else VoiceFlowTokens.SilverAccent.copy(alpha = 0.16f)
    val textColor = if (isAccent) Color.White else VoiceFlowTokens.SilverMuted

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXs))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(VoiceFlowTokens.RadiusXs))
            .clickable(enabled = enabled && !isBusy, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.8.dp,
                color = textColor
            )
        } else if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = textColor, modifier = Modifier.size(14.dp))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = textColor)
    }
}

/**
 * Pure JVM-testable filtering, ordering, and keyword-search helper for VoiceFlow model dropdowns:
 * - Voice dropdown: strictly transcribe/STT models ONLY (e.g., gemini-transcribe-live-1), default pinned first.
 * - Rewrite dropdown: strictly fast Flash / Hydrogen / Helium models ONLY (e.g., gemini-helium), default pinned first.
 * - Keyword search: case-insensitive match across model ID, display name, and transport badge.
 */
object ModelDropdownHelper {
    fun buildVoiceTranscribeModels(
        provider: ApiProviderProfile,
        defaultModelId: String
    ): List<DiscoveredModel> {
        val pool = (provider.voiceModels + provider.allModels).distinctBy { it.id }
        val filtered = pool.filter { ModelClassifier.isTranscribeVoiceModel(it.id, provider.type) }
        return pinDefaultFirst(filtered, defaultModelId)
    }

    fun buildFastRewriteModels(
        provider: ApiProviderProfile,
        defaultModelId: String
    ): List<DiscoveredModel> {
        val pool = (provider.rewriteModels + provider.allModels).distinctBy { it.id }
        val strictFast = pool.filter { ModelClassifier.isFastFlashRewriteModel(it.id, provider.type) }
        val selected = if (strictFast.isNotEmpty() || provider.type == ApiProviderType.GEMINI) {
            strictFast
        } else {
            // Custom self-hosted OpenAI-compatible server fallback if it has no flash/mini/lite names
            provider.rewriteModels
        }
        return pinDefaultFirst(selected, defaultModelId)
    }

    fun pinDefaultFirst(
        models: List<DiscoveredModel>,
        defaultModelId: String
    ): List<DiscoveredModel> {
        val unique = models.distinctBy { it.id }
        val cleanDefault = defaultModelId.trim()
        if (cleanDefault.isEmpty()) return unique

        val existingDefault = unique.firstOrNull { it.id == cleanDefault }
        val defaultEntry = existingDefault ?: DiscoveredModel(
            id = cleanDefault,
            displayName = cleanDefault,
            isVoiceCapable = true,
            isRewriteCapable = true,
            voiceTransport = null
        )
        return listOf(defaultEntry) + unique.filterNot { it.id == cleanDefault }
    }

    fun filterByKeyword(
        models: List<DiscoveredModel>,
        query: String
    ): List<DiscoveredModel> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return models
        val tokens = needle.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return models.filter { m ->
            val haystack = buildString {
                append(m.id.lowercase())
                append(' ')
                append(m.displayName.lowercase())
                m.voiceTransport?.badge?.let {
                    append(' ')
                    append(it.lowercase())
                }
            }
            tokens.all { haystack.contains(it) }
        }
    }
}

@Composable
private fun ModelDropdownPicker(
    pickerTitle: String,
    searchPlaceholder: String,
    selectedModelId: String,
    defaultModelId: String,
    models: List<DiscoveredModel>,
    showTransportBadge: Boolean,
    isVoiceModel: Boolean = false,
    usdToInrRate: Float = ModelPricingCatalog.DEFAULT_USD_TO_INR,
    emptyHint: String,
    onSelectModel: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(160),
        label = "dropdown_chevron"
    )
    val selectedModel = models.firstOrNull { it.id == selectedModelId }
    val isDefaultSelected = defaultModelId.isNotBlank() && selectedModelId == defaultModelId

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .vfPressScaleClickable(enabled = models.isNotEmpty()) {
                searchQuery = ""
                expanded = true
            }
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
            .background(LocalVoiceFlowPalette.current.inputFill)
            .border(
                1.dp,
                if (expanded) VoiceFlowTokens.PrimaryLightBlue
                else VoiceFlowTokens.SilverAccent.copy(alpha = 0.16f),
                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = selectedModelId.ifBlank { emptyHint },
                style = VoiceFlowTokens.MonoSm,
                color = if (selectedModelId.isNotBlank()) VoiceFlowTokens.OnSurface else VoiceFlowTokens.SilverSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDefaultSelected) {
                    Box(
                        modifier = Modifier
                            .clip(VoiceFlowTokens.PillShape)
                            .background(VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.30f))
                            .border(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.45f), VoiceFlowTokens.PillShape)
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Default",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VoiceFlowTokens.PrimaryLightBlue
                        )
                    }
                }
                if (showTransportBadge && selectedModel?.voiceTransport != null) {
                    Text(
                        text = selectedModel.voiceTransport.badge,
                        style = MaterialTheme.typography.bodySmall,
                        color = VoiceFlowTokens.LiveWsMint
                    )
                } else if (models.isNotEmpty()) {
                    Text(
                        text = "${models.size} ${if (models.size == 1) "model" else "models"} · Tap to search",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoiceFlowTokens.SilverSubtle
                    )
                }
            }
            if (selectedModelId.isNotBlank()) {
                Text(
                    text = ModelPricingCatalog.formatModelPickerSubtitle(
                        modelId = selectedModelId,
                        usdToInrRate = usdToInrRate,
                        isVoiceModel = isVoiceModel
                    ),
                    fontSize = 11.sp,
                    color = VoiceFlowTokens.SilverMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Choose model",
            tint = VoiceFlowTokens.SilverAccent,
            modifier = Modifier
                .size(20.dp)
                .rotate(chevronRotation)
        )
    }

    if (expanded) {
        val filteredModels = remember(models, searchQuery) {
            ModelDropdownHelper.filterByKeyword(models, searchQuery)
        }
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .imePadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXl))
                        .background(LocalVoiceFlowPalette.current.dialogBackground)
                        .border(1.dp, LocalVoiceFlowPalette.current.glassRimBrush, RoundedCornerShape(VoiceFlowTokens.RadiusXl))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pickerTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = VoiceFlowTokens.OnSurface
                        )
                        IconButton(
                            onClick = { expanded = false },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Keyword search box
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = searchPlaceholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = VoiceFlowTokens.SilverMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else null,
                        textStyle = VoiceFlowTokens.MonoXs,
                        singleLine = true,
                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                        colors = smokedInputColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                    )

                    if (filteredModels.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No models matching \"$searchQuery\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = VoiceFlowTokens.SilverMuted
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(
                                items = filteredModels,
                                key = { _, m -> m.id }
                            ) { idx, model ->
                                val isSelected = model.id == selectedModelId
                                val isDefault = defaultModelId.isNotBlank() && model.id == defaultModelId

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                        .background(
                                            if (isSelected) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.24f)
                                            else LocalVoiceFlowPalette.current.glassSubFill
                                        )
                                        .border(
                                            1.dp,
                                            if (isSelected) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.70f)
                                            else VoiceFlowTokens.SilverAccent.copy(alpha = 0.08f),
                                            RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                                        )
                                        .clickable {
                                            expanded = false
                                            onSelectModel(model.id)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = model.id,
                                                style = VoiceFlowTokens.MonoXs,
                                                color = if (isSelected) Color.White else VoiceFlowTokens.OnSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isDefault) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(VoiceFlowTokens.PillShape)
                                                        .background(VoiceFlowTokens.GeminiBlueDeep)
                                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = "Default",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                        if (showTransportBadge && model.voiceTransport != null) {
                                            Text(
                                                text = model.voiceTransport.badge,
                                                fontSize = 11.sp,
                                                color = VoiceFlowTokens.LiveWsMint
                                            )
                                        }
                                        val rowPricing = ModelPricingCatalog.lookup(model.id, isVoiceHint = isVoiceModel)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = ModelPricingCatalog.formatModelPickerSubtitle(
                                                    modelId = model.id,
                                                    usdToInrRate = usdToInrRate,
                                                    isVoiceModel = isVoiceModel
                                                ),
                                                fontSize = 10.sp,
                                                color = VoiceFlowTokens.SilverMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (rowPricing?.badgeTag != null && rowPricing.badgeTag != "Live") {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(VoiceFlowTokens.PillShape)
                                                        .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.16f))
                                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = rowPricing.badgeTag,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = VoiceFlowTokens.LiveWsMint
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (isSelected) {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = VoiceFlowTokens.PrimaryLightBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                if (idx == 0 && isDefault && searchQuery.isBlank() && filteredModels.size > 1) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                        color = VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f)
                                    )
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
private fun GlassHairlineDivider() {
    HorizontalDivider(color = VoiceFlowTokens.SilverAccent.copy(alpha = 0.08f))
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = VoiceFlowTokens.OnSurface,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = VoiceFlowTokens.Success,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Enabled",
                    style = MaterialTheme.typography.labelSmall,
                    color = VoiceFlowTokens.Success
                )
            }
        } else {
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * Icon-only 5-Orbit Constellation Preview matching Stitch Settings.html:
 * 5 Google-color jewel circles spanning a 180° arc above the borderless 3D Gemini Blue pill —
 * strictly zero text labels inside the circles and zero radial guiding lines.
 */
@Composable
private fun OrbitJewelConstellationPreview(
    selectedStyle: RefinementStyle,
    onSelectStyle: (RefinementStyle) -> Unit
) {
    val styles = RefinementStyle.ORBIT_STYLES
    val orbitRadiusDp = 82.dp
    val boxHeight = 176.dp
    val anchorOffsetYDp = 48.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(boxHeight)
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusMd))
            .background(LocalVoiceFlowPalette.current.inputFill)
            .border(1.dp, VoiceFlowTokens.SilverAccent.copy(alpha = 0.10f), RoundedCornerShape(VoiceFlowTokens.RadiusMd)),
        contentAlignment = Alignment.Center
    ) {
        // Center anchor borderless 3D Gemini Live Blue Pill (generous clearance on all 4 sides)
        Hero3DPillEmblem(
            enabled = true,
            modifier = Modifier.offset { IntOffset(0, anchorOffsetYDp.roundToPx()) }
        )

        // 5 Icon-only Google-color orbiting jewel buttons
        styles.forEachIndexed { idx, style ->
            val selected = style == selectedStyle
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.14f else 0.96f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
                label = "jewel_scale_$idx"
            )
            val (jewelBg, iconTint, iconVec) = when (style) {
                RefinementStyle.POLISH -> Triple(VoiceFlowTokens.TonePolish, Color.White, Icons.Rounded.AutoFixHigh)
                RefinementStyle.PROFESSIONAL -> Triple(VoiceFlowTokens.TonePro, Color.White, Icons.Rounded.Work)
                RefinementStyle.CASUAL -> Triple(VoiceFlowTokens.ToneCasual, Color.White, Icons.Rounded.ChatBubble)
                RefinementStyle.COMPACT -> Triple(VoiceFlowTokens.ToneCompact, Color.White, Icons.Rounded.Compress)
                RefinementStyle.ELABORATE -> Triple(VoiceFlowTokens.ToneElaborate, Color.White, Icons.Rounded.UnfoldMore)
                RefinementStyle.SUMMARIZE -> Triple(VoiceFlowTokens.ToneCompact, Color.White, Icons.AutoMirrored.Rounded.FormatListBulleted)
                RefinementStyle.CLIPBOARD -> Triple(VoiceFlowTokens.ToneElaborate, Color.White, Icons.Rounded.ContentPaste)
                RefinementStyle.NONE -> Triple(VoiceFlowTokens.TonePolish, Color.White, Icons.Rounded.AutoFixHigh)
            }
            val darkGlareBrush = Brush.linearGradient(
                colors = listOf(Color(0xFF070A12), jewelBg.copy(alpha = 0.88f), Color(0xFF0B0F1A))
            )
            val angleDeg = 188f + (164f * idx / (styles.size - 1))
            val rad = Math.toRadians(angleDeg.toDouble())

            Box(
                modifier = Modifier
                    .offset {
                        val anchorOffsetY = anchorOffsetYDp.toPx()
                        val rPx = orbitRadiusDp.toPx()
                        IntOffset(
                            x = (rPx * cos(rad)).roundToInt(),
                            y = (anchorOffsetY + rPx * sin(rad)).roundToInt()
                        )
                    }
                    .scale(scale)
                    .size(40.dp)
                    .shadow(
                        elevation = if (selected) 16.dp else 10.dp,
                        shape = CircleShape,
                        ambientColor = jewelBg,
                        spotColor = Color.Black
                    )
                    .clip(CircleShape)
                    .background(darkGlareBrush)
                    .clickable { onSelectStyle(style) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconVec,
                    contentDescription = style.label,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    initialProfile: ApiProviderProfile?,
    initialApiKey: String,
    onDismiss: () -> Unit,
    onSave: (ApiProviderProfile, String) -> Unit
) {
    var name by remember { mutableStateOf(initialProfile?.name ?: ProviderPreset.OPENAI.displayName) }
    var type by remember { mutableStateOf(initialProfile?.type ?: ApiProviderType.OPENAI_COMPATIBLE) }
    var baseUrl by remember { mutableStateOf(initialProfile?.baseUrl ?: ProviderPreset.OPENAI.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var revealKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalVoiceFlowPalette.current.dialogBackground,
        titleContentColor = VoiceFlowTokens.OnSurface,
        textContentColor = VoiceFlowTokens.OnSurface,
        title = {
            Text(
                text = if (initialProfile == null) "Add Voice / Rewrite API" else "Edit ${initialProfile.name}",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initialProfile == null) {
                    Text("Quick Presets", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.SilverMuted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProviderPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = baseUrl == preset.defaultBaseUrl && type == preset.type,
                                onClick = {
                                    name = preset.displayName
                                    type = preset.type
                                    baseUrl = preset.defaultBaseUrl
                                },
                                colors = smokedChipColors(),
                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                label = { Text(preset.displayName, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Text("Protocol", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.SilverMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ApiProviderType.GEMINI, ApiProviderType.OPENAI_COMPATIBLE).forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            colors = smokedChipColors(),
                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                            label = {
                                Text(
                                    if (t == ApiProviderType.GEMINI) "Gemini" else "OpenAI-Compat",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = smokedInputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    textStyle = VoiceFlowTokens.MonoXs,
                    singleLine = true,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = smokedInputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    textStyle = VoiceFlowTokens.MonoXs,
                    singleLine = true,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = smokedInputColors(),
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(
                            text = if (revealKey) "Hide" else "Show",
                            style = MaterialTheme.typography.labelSmall,
                            color = VoiceFlowTokens.PrimaryLightBlue,
                            modifier = Modifier
                                .clickable { revealKey = !revealKey }
                                .padding(horizontal = 8.dp)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val profile = (initialProfile ?: ApiProviderProfile(
                        id = "provider_${UUID.randomUUID().toString().take(8)}",
                        name = name.trim().ifBlank { "Custom API" },
                        type = type,
                        baseUrl = baseUrl.trim()
                    )).copy(
                        name = name.trim().ifBlank { "Custom API" },
                        type = type,
                        baseUrl = baseUrl.trim()
                    )
                    onSave(profile, apiKey.trim())
                },
                enabled = baseUrl.isNotBlank(),
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                    contentColor = Color.White
                )
            ) {
                Text("Save & Fetch", style = MaterialTheme.typography.labelSmall)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VoiceFlowTokens.SilverMuted)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThinkingEffortSelector(
    selectedEffort: ThinkingEffort,
    caption: String,
    onSelect: (ThinkingEffort) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Thinking Effort",
            style = MaterialTheme.typography.labelSmall,
            color = VoiceFlowTokens.SilverMuted
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThinkingEffort.entries.forEach { effort ->
                FilterChip(
                    selected = selectedEffort == effort,
                    onClick = { onSelect(effort) },
                    colors = smokedChipColors(),
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    label = { Text(effort.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Text(
            text = caption,
            fontSize = 11.sp,
            color = VoiceFlowTokens.SilverSubtle
        )
    }
}

@Composable
private fun UsageStatsTabContent(
    snapshot: UsageSnapshot,
    selectedFilter: UsageTimeFilter,
    onSelectFilter: (UsageTimeFilter) -> Unit,
    fxRateInput: String,
    onFxRateInputChange: (String) -> Unit,
    onResetClick: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("d MMM, h:mm a", Locale.US) }

    // Time Filter Chips
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        UsageTimeFilter.entries.forEach { filter ->
            FilterChip(
                selected = selectedFilter == filter,
                onClick = { onSelectFilter(filter) },
                colors = smokedChipColors(),
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }

    // Hero Spend & Live ₹1 Progress Card
    SmokedGlassSurface(
        cornerRadius = VoiceFlowTokens.RadiusXl,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${selectedFilter.label} Spend",
                    style = MaterialTheme.typography.labelSmall,
                    color = VoiceFlowTokens.SilverMuted
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = ModelPricingCatalog.formatInr(snapshot.filtered.totalInr),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = VoiceFlowTokens.OnSurface,
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum")
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${snapshot.filtered.callCount} calls",
                    style = MaterialTheme.typography.titleMedium,
                    color = VoiceFlowTokens.LiveWsMint
                )
                Text(
                    text = "${snapshot.filtered.dictationCount} voice · ${snapshot.filtered.rewriteCount} rewrite",
                    fontSize = 11.sp,
                    color = VoiceFlowTokens.SilverMuted
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = VoiceFlowTokens.SilverAccent.copy(alpha = 0.12f))
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Current ₹1 Progress (#${snapshot.currentBucket.rupeeIndex})",
                style = MaterialTheme.typography.labelSmall,
                color = VoiceFlowTokens.SilverMuted
            )
            Text(
                text = "${ModelPricingCatalog.formatInr(snapshot.currentBucket.spendInCurrentRupeeInr)} / ₹1.00",
                style = VoiceFlowTokens.MonoXs,
                color = VoiceFlowTokens.PrimaryLightBlue
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { snapshot.currentBucket.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(VoiceFlowTokens.PillShape),
            color = VoiceFlowTokens.PrimaryLightBlue,
            trackColor = VoiceFlowTokens.SurfaceCardHighest
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${snapshot.currentBucket.callCount} calls · " +
                String.format(Locale.US, "%.1f min audio", snapshot.currentBucket.audioSeconds / 60.0) +
                " · ${snapshot.currentBucket.inputTokens + snapshot.currentBucket.outputTokens} tokens",
            fontSize = 11.sp,
            color = VoiceFlowTokens.SilverSubtle
        )
    }

    // Every ₹1 Used Milestone Ledger
    SmokedGlassSurface(
        cornerRadius = VoiceFlowTokens.RadiusXl,
        contentPadding = 16.dp
    ) {
        Text(
            text = "Every ₹1 Used",
            style = MaterialTheme.typography.titleMedium,
            color = VoiceFlowTokens.OnSurface
        )
        Spacer(Modifier.height(8.dp))
        if (snapshot.milestones.isEmpty()) {
            Text(
                text = "No completed ₹1 milestone yet. Once you cross ₹1.00 total, a summary row is logged here automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = VoiceFlowTokens.SilverMuted
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.milestones.forEach { m ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                            .background(LocalVoiceFlowPalette.current.glassSubFill)
                            .border(
                                0.8.dp,
                                VoiceFlowTokens.SilverAccent.copy(alpha = 0.10f),
                                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "₹${m.rupeeIndex} Used",
                                style = MaterialTheme.typography.labelLarge,
                                color = VoiceFlowTokens.LiveWsMint
                            )
                            Text(
                                text = dateFmt.format(Date(m.crossedEpochMs)),
                                fontSize = 10.sp,
                                color = VoiceFlowTokens.SilverSubtle
                            )
                        }
                        Text(
                            text = "${m.callCount} calls (${m.dictationCount} voice · ${m.rewriteCount} rewrite) · " +
                                String.format(Locale.US, "%.1f min", m.audioSeconds / 60.0),
                            fontSize = 11.sp,
                            color = VoiceFlowTokens.OnSurface
                        )
                        Text(
                            text = "Top: ${m.topModelId} · ${m.inputTokens + m.outputTokens} tokens",
                            fontSize = 10.sp,
                            color = VoiceFlowTokens.SilverMuted
                        )
                    }
                }
            }
        }
    }

    // Per-Model Breakdown
    SmokedGlassSurface(
        cornerRadius = VoiceFlowTokens.RadiusXl,
        contentPadding = 16.dp
    ) {
        Text(
            text = "By Model (${selectedFilter.label})",
            style = MaterialTheme.typography.titleMedium,
            color = VoiceFlowTokens.OnSurface
        )
        Spacer(Modifier.height(8.dp))
        if (snapshot.filtered.byModel.isEmpty()) {
            Text(
                text = "No API calls recorded yet for this period.",
                style = MaterialTheme.typography.bodySmall,
                color = VoiceFlowTokens.SilverMuted
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                snapshot.filtered.byModel.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                            .background(LocalVoiceFlowPalette.current.glassSubFill)
                            .border(
                                0.8.dp,
                                VoiceFlowTokens.SilverAccent.copy(alpha = 0.10f),
                                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
                            )
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.modelId,
                                style = VoiceFlowTokens.MonoXs,
                                color = VoiceFlowTokens.OnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${row.callCount} calls · " +
                                    String.format(Locale.US, "%.1f min", row.audioSeconds / 60.0) +
                                    " · ${row.inputTokens + row.outputTokens} tok",
                                fontSize = 10.sp,
                                color = VoiceFlowTokens.SilverMuted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = ModelPricingCatalog.formatInr(row.totalInr),
                            style = VoiceFlowTokens.MonoSm,
                            color = VoiceFlowTokens.PrimaryLightBlue
                        )
                    }
                }
            }
        }
    }

    // Offline Conversion Rate & Reset
    SmokedGlassSurface(
        cornerRadius = VoiceFlowTokens.RadiusXl,
        contentPadding = 16.dp
    ) {
        Text(
            text = "Rate: ₹ per 1 USD (offline)",
            style = MaterialTheme.typography.labelSmall,
            color = VoiceFlowTokens.SilverMuted
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = fxRateInput,
                onValueChange = onFxRateInputChange,
                placeholder = { Text("86") },
                textStyle = VoiceFlowTokens.MonoSm,
                singleLine = true,
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                colors = smokedInputColors(),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
            )
            OutlinedButton(
                onClick = onResetClick,
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                border = BorderStroke(1.dp, VoiceFlowTokens.ErrorLight.copy(alpha = 0.45f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = VoiceFlowTokens.ErrorLight,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Reset", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.ErrorLight)
            }
        }
    }
}

@Composable
private fun ProviderAccordionCard(
    profile: ApiProviderProfile,
    isActive: Boolean,
    isExpanded: Boolean,
    hasKey: Boolean,
    isBusy: Boolean,
    subtitle: String,
    canDelete: Boolean,
    onToggleExpand: () -> Unit,
    onDelete: () -> Unit,
    expandedContent: @Composable () -> Unit
) {
    val isLocal = profile.type == ApiProviderType.LOCAL_ON_DEVICE
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(160),
        label = "provider_chevron_${profile.id}"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusMd))
            .background(
                if (isActive) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.14f)
                else LocalVoiceFlowPalette.current.glassSubFill
            )
            .border(
                width = 1.dp,
                color = if (isActive) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.55f)
                else VoiceFlowTokens.SilverAccent.copy(alpha = 0.12f),
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusMd)
            )
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .vfPressScaleClickable(pressedScale = 0.985f, onClick = onToggleExpand)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = VoiceFlowTokens.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .clip(VoiceFlowTokens.PillShape)
                                .background(VoiceFlowTokens.GeminiBlueDeep)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text("Active", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    if (isLocal) {
                        Box(
                            modifier = Modifier
                                .clip(VoiceFlowTokens.PillShape)
                                .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text("Free ₹0", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = VoiceFlowTokens.LiveWsMint)
                        }
                    } else if (hasKey) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(VoiceFlowTokens.Success)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = VoiceFlowTokens.SilverMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = VoiceFlowTokens.PrimaryLightBlue
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove provider",
                            tint = VoiceFlowTokens.SilverMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = VoiceFlowTokens.SilverAccent,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(150)) + expandVertically(),
            exit = fadeOut(tween(100)) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                HorizontalDivider(color = VoiceFlowTokens.SilverAccent.copy(alpha = 0.10f))
                Spacer(Modifier.height(10.dp))
                expandedContent()
            }
        }
    }
}

@Composable
private fun InlineCloudProviderConfig(
    profile: ApiProviderProfile,
    hasKey: Boolean,
    isBusy: Boolean,
    onSaveAndFetch: (String) -> Unit,
    onEditEndpoint: () -> Unit,
    onTestLiveWs: (() -> Unit)?
) {
    var apiKeyInput by remember(profile.id) { mutableStateOf("") }
    var showKey by remember(profile.id) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Endpoint: ${profile.normalizedBaseUrl()}",
                fontSize = 10.sp,
                color = VoiceFlowTokens.SilverSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Edit URL",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = VoiceFlowTokens.PrimaryLightBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onEditEndpoint)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it },
            placeholder = {
                Text(
                    text = if (hasKey) "Encrypted key saved · paste new key to replace"
                    else "Paste ${profile.name} API key...",
                    fontSize = 11.sp
                )
            },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Text(
                    text = if (showKey) "Hide" else "Show",
                    fontSize = 10.sp,
                    color = VoiceFlowTokens.PrimaryLightBlue,
                    modifier = Modifier
                        .clickable { showKey = !showKey }
                        .padding(horizontal = 8.dp)
                )
            },
            textStyle = VoiceFlowTokens.MonoXs,
            singleLine = true,
            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
            colors = smokedInputColors(),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    onSaveAndFetch(apiKeyInput)
                    if (apiKeyInput.isNotBlank()) apiKeyInput = ""
                },
                enabled = !isBusy && (apiKeyInput.isNotBlank() || hasKey),
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (apiKeyInput.isNotBlank()) "Save Key & Fetch" else "Fetch Models",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            if (onTestLiveWs != null) {
                OutlinedButton(
                    onClick = onTestLiveWs,
                    enabled = !isBusy && hasKey,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    border = BorderStroke(1.dp, VoiceFlowTokens.LiveWsMint.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text("Test Live", style = MaterialTheme.typography.labelSmall, color = VoiceFlowTokens.LiveWsMint)
                }
            }
        }
    }
}

@Composable
private fun LocalModelCatalogList(
    models: List<LocalModelSpec>,
    downloadStates: Map<String, LocalDownloadState>,
    activeModelId: String,
    onDownload: (LocalModelSpec) -> Unit,
    onCancel: (LocalModelSpec) -> Unit,
    onDelete: (LocalModelSpec) -> Unit,
    onSelect: (LocalModelSpec) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        models.forEach { spec ->
            val state = downloadStates[spec.id] ?: LocalDownloadState.NotDownloaded
            val isSelected = activeModelId == spec.id
            LocalModelDownloadRow(
                spec = spec,
                state = state,
                isSelected = isSelected,
                onDownload = { onDownload(spec) },
                onCancel = { onCancel(spec) },
                onDelete = { onDelete(spec) },
                onSelect = { onSelect(spec) }
            )
        }
    }
}

@Composable
private fun LocalModelDownloadRow(
    spec: LocalModelSpec,
    state: LocalDownloadState,
    isSelected: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit
) {
    val isDownloaded = state is LocalDownloadState.Downloaded

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
            .background(
                if (isSelected && isDownloaded) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.22f)
                else LocalVoiceFlowPalette.current.inputFill
            )
            .border(
                1.dp,
                if (isSelected && isDownloaded) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.70f)
                else VoiceFlowTokens.SilverAccent.copy(alpha = 0.12f),
                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
            )
            .clickable(enabled = isDownloaded) { onSelect() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = spec.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = VoiceFlowTokens.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(VoiceFlowTokens.PillShape)
                            .background(VoiceFlowTokens.LiveWsMint.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = spec.badge,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VoiceFlowTokens.LiveWsMint
                        )
                    }
                }

                StarRatingRow(rating = spec.ratingOutOf5)

                Text(
                    text = spec.description,
                    fontSize = 11.sp,
                    color = VoiceFlowTokens.SilverMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = VoiceFlowTokens.PrimaryLightBlue,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(spec.formatRam(), fontSize = 10.sp, color = VoiceFlowTokens.SilverAccent)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = VoiceFlowTokens.Warning,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(spec.formatStorage(), fontSize = 10.sp, color = VoiceFlowTokens.SilverAccent)
                    }
                    Text("· ${spec.languages}", fontSize = 10.sp, color = VoiceFlowTokens.SilverSubtle)
                }
            }

            Spacer(Modifier.width(8.dp))

            when (state) {
                is LocalDownloadState.NotDownloaded,
                is LocalDownloadState.Failed -> {
                    Button(
                        onClick = onDownload,
                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoiceFlowTokens.GeminiBlueDeep,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Download", modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get", fontSize = 11.sp)
                    }
                }
                is LocalDownloadState.Downloading -> {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                        border = BorderStroke(1.dp, VoiceFlowTokens.ErrorLight.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Stop", fontSize = 11.sp, color = VoiceFlowTokens.ErrorLight)
                    }
                }
                is LocalDownloadState.Extracting -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = VoiceFlowTokens.LiveWsMint
                    )
                }
                is LocalDownloadState.Downloaded -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = onSelect,
                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SurfaceCardHighest,
                                contentColor = if (isSelected) Color.Black else Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(if (isSelected) "Active" else "Use", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete downloaded model",
                                tint = VoiceFlowTokens.ErrorLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        when (state) {
            is LocalDownloadState.Downloading -> {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(VoiceFlowTokens.PillShape),
                    color = VoiceFlowTokens.PrimaryLightBlue,
                    trackColor = VoiceFlowTokens.SurfaceCardHighest
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "Downloading %.0f%% (%.1f / %.0f MB)...",
                        state.progress * 100f,
                        state.downloadedMb,
                        state.totalMb
                    ),
                    fontSize = 10.sp,
                    color = VoiceFlowTokens.PrimaryLightBlue
                )
            }
            is LocalDownloadState.Extracting -> {
                Text(
                    text = "Extracting model files...",
                    fontSize = 10.sp,
                    color = VoiceFlowTokens.LiveWsMint
                )
            }
            is LocalDownloadState.Failed -> {
                Text(
                    text = state.message,
                    fontSize = 10.sp,
                    color = VoiceFlowTokens.ErrorLight
                )
            }
            else -> Unit
        }
    }
}

@Composable
private fun StarRatingRow(rating: Float) {
    val gold = Color(0xFFFBBC05)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        for (i in 1..5) {
            val icon = when {
                rating >= i -> Icons.Rounded.Star
                rating >= i - 0.5f -> Icons.AutoMirrored.Rounded.StarHalf
                else -> Icons.Rounded.StarOutline
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = gold,
                modifier = Modifier.size(13.dp)
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = String.format(Locale.US, "%.1f / 5", rating),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = VoiceFlowTokens.SilverAccent
        )
    }
}

/**
 * Self-contained tactile spring-press clickable with subtle haptic feedback
 * and GPU-only graphicsLayer scaling (zero layout thrash at 120Hz).
 */
internal fun Modifier.vfPressScaleClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "vf_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (pressed && enabled) 0.93f else 1f
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}
