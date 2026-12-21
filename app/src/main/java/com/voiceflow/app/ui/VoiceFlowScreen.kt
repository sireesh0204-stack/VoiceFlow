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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PanToolAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
import com.voiceflow.app.data.DiscoveredModel
import com.voiceflow.app.data.HistoryEntry
import com.voiceflow.app.data.OrbitExistingTextBehavior
import com.voiceflow.app.data.ProviderPreset
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.data.VoiceFlowSettings
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.GeminiLiveTranscribeEngine
import com.voiceflow.app.provider.ModelClassifier
import com.voiceflow.app.provider.ModelDiscoveryService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceFlowScreen(
    app: VoiceFlowApp,
    permissions: PermissionStatusSnapshot,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit
) {
    val context = LocalContext.current
    val config by app.settings.config.collectAsState()
    val historyEntries by app.history.entries.collectAsState()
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
    val settingsScrollState = rememberScrollState()

    LaunchedEffect(statusBanner) {
        val current = statusBanner ?: return@LaunchedEffect
        if (!current.second) {
            delay(3200L)
            if (statusBanner == current) statusBanner = null
        }
    }

    LaunchedEffect(copiedHistoryId) {
        if (copiedHistoryId != null) {
            delay(1600L)
            copiedHistoryId = null
        }
    }

    val activeVoiceProvider = config.activeVoiceProvider()
    val activeVoiceHasKey = activeVoiceProvider?.let { providerHasKeyMap[it.id] == true } == true
    val isFullyReady = permissions.allCoreGranted && activeVoiceHasKey
    val voiceTransportBadge = config.activeVoiceModel()?.voiceTransport?.badge ?: "Live WS"

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    val heroPillScale by animateFloatAsState(
        targetValue = if (config.masterEnabled) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "hero_pill_scale"
    )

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
                    Hero3DPillEmblem(
                        enabled = config.masterEnabled,
                        modifier = Modifier.scale(heroPillScale)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "VoiceFlow",
                            style = MaterialTheme.typography.headlineMedium,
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
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = when {
                                    !config.masterEnabled -> "Paused · Toggle on or use Quick Tile"
                                    isFullyReady -> "Ready · Floats on any text field"
                                    !permissions.allCoreGranted -> "Permissions needed"
                                    else -> "Add an API key to dictate"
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

            // 3-Tab Body with lightweight 120Hz crossfade & preserved per-tab scroll state
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(90)) },
                modifier = Modifier.weight(1f),
                label = "main_tab_content"
            ) { tab ->
                val tabScroll = when (tab) {
                    VoiceFlowTab.HOME -> homeScrollState
                    VoiceFlowTab.MODELS -> modelsScrollState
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

                            // Active Models 2-Column Glance Row (exact Stitch structure)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActiveModelGlanceCard(
                                    label = "Voice model",
                                    icon = Icons.Rounded.GraphicEq,
                                    modelId = config.activeVoiceModelId.ifBlank { "Not set" },
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedTab = VoiceFlowTab.MODELS }
                                )
                                ActiveModelGlanceCard(
                                    label = "Rewrite model",
                                    icon = Icons.Rounded.AutoFixHigh,
                                    modelId = config.activeRewriteModelId.ifBlank { "Not set" },
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedTab = VoiceFlowTab.MODELS }
                                )
                            }

                            // 2x2 Minimal Smoked-Glass Gesture Legend Grid (exact Stitch structure)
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
                                    Text(
                                        text = "Live Sandbox",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VoiceFlowTokens.OnSurface
                                    )
                                    Text(
                                        text = voiceTransportBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoiceFlowTokens.LiveWsMint
                                    )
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
                                    placeholder = { Text("Tap the floating pill to dictate or long-hold to rewrite...") },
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
                                    placeholder = { Text("Dictate a quick query...") },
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
                                    Text(
                                        text = "Recent",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VoiceFlowTokens.OnSurface
                                    )
                                    if (historyEntries.isNotEmpty()) {
                                        Text(
                                            text = "Clear all",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VoiceFlowTokens.SilverAccent,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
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
                            // API Connections Card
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
                                        text = "API Connections",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VoiceFlowTokens.OnSurface
                                    )
                                    Button(
                                        onClick = { showAddProviderDialog = true },
                                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add API", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    config.providers.forEach { profile ->
                                        val hasKey = providerHasKeyMap[profile.id] == true
                                        val isBusy = busyProviderId == profile.id
                                        ProviderProfileCard(
                                            profile = profile,
                                            hasKey = hasKey,
                                            isBusy = isBusy,
                                            canDelete = config.providers.size > 1,
                                            onEdit = { editingProvider = profile },
                                            onDelete = {
                                                app.keyStore.removeApiKey(profile.id)
                                                keyVersion++
                                                app.settings.removeProvider(profile.id)
                                            },
                                            onFetchModels = {
                                                val key = app.keyStore.getApiKey(profile.id).orEmpty()
                                                if (key.isBlank()) {
                                                    editingProvider = profile
                                                    statusBanner = "Enter an API key for ${profile.name} first." to true
                                                } else {
                                                    busyProviderId = profile.id
                                                    scope.launch {
                                                        val result = discoveryService.discoverModels(profile, key)
                                                        busyProviderId = null
                                                        result.onSuccess { discovered ->
                                                            val updated = profile.copy(
                                                                voiceModels = discovered.voiceModels,
                                                                rewriteModels = discovered.rewriteModels,
                                                                allModels = discovered.allModels,
                                                                lastFetchedEpochMs = System.currentTimeMillis()
                                                            )
                                                            app.settings.upsertProvider(updated, selectAsActive = false)
                                                            statusBanner = "${profile.name}: ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models extracted." to false
                                                        }.onFailure { err ->
                                                            statusBanner = "${profile.name}: ${err.message}" to true
                                                        }
                                                    }
                                                }
                                            },
                                            onTestLiveWs = if (profile.type == ApiProviderType.GEMINI) {
                                                {
                                                    val key = app.keyStore.getApiKey(profile.id).orEmpty()
                                                    val testModel = if (config.activeVoiceProviderId == profile.id &&
                                                        config.activeVoiceModelId.isNotBlank() &&
                                                        GeminiLiveProtocol.isDedicatedTranscribeModel(config.activeVoiceModelId)
                                                    ) {
                                                        config.activeVoiceModelId
                                                    } else {
                                                        profile.voiceModels.firstOrNull()?.id ?: "gemini-transcribe-live-1"
                                                    }
                                                    if (key.isBlank()) {
                                                        editingProvider = profile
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
                                    }
                                }
                            }

                            // Live Voice Model Selector Card (compact dropdown with default pinned on top)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Live Voice Model",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    config.providers.forEach { p ->
                                        FilterChip(
                                            selected = config.activeVoiceProviderId == p.id,
                                            onClick = {
                                                val firstModel = p.voiceModels.firstOrNull()?.id
                                                    ?: p.allModels.firstOrNull()?.id
                                                    ?: config.activeVoiceModelId
                                                app.settings.selectActiveVoiceModel(p.id, firstModel)
                                            },
                                            colors = smokedChipColors(),
                                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                            label = { Text(p.name, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                if (activeVoiceProvider != null) {
                                    Spacer(Modifier.height(10.dp))
                                    val defaultVoiceId = if (activeVoiceProvider.type == ApiProviderType.GEMINI) {
                                        "gemini-transcribe-live-1"
                                    } else {
                                        activeVoiceProvider.voiceModels.firstOrNull()?.id.orEmpty()
                                    }
                                    val orderedVoiceModels = remember(activeVoiceProvider, defaultVoiceId) {
                                        ModelDropdownHelper.buildVoiceTranscribeModels(
                                            provider = activeVoiceProvider,
                                            defaultModelId = defaultVoiceId
                                        )
                                    }

                                    ModelDropdownPicker(
                                        pickerTitle = "Live Voice Model",
                                        searchPlaceholder = "Search transcribe models (e.g. transcribe, live, whisper)...",
                                        selectedModelId = config.activeVoiceModelId,
                                        defaultModelId = defaultVoiceId,
                                        models = orderedVoiceModels,
                                        showTransportBadge = true,
                                        emptyHint = "Tap 'Fetch Models' above or set a custom ID",
                                        onSelectModel = { modelId ->
                                            app.settings.selectActiveVoiceModel(activeVoiceProvider.id, modelId)
                                        }
                                    )

                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = if (showCustomVoiceInput) "Hide custom model ID" else "Enter custom model ID",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoiceFlowTokens.PrimaryLightBlue,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { showCustomVoiceInput = !showCustomVoiceInput }
                                            .padding(vertical = 4.dp)
                                    )

                                    AnimatedVisibility(visible = showCustomVoiceInput) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = customVoiceModelInput,
                                                onValueChange = { customVoiceModelInput = it },
                                                placeholder = { Text("Custom model ID") },
                                                textStyle = VoiceFlowTokens.MonoXs,
                                                singleLine = true,
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                colors = smokedInputColors(),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                            )
                                            Button(
                                                onClick = {
                                                    if (customVoiceModelInput.isNotBlank()) {
                                                        app.settings.selectActiveVoiceModel(activeVoiceProvider.id, customVoiceModelInput.trim())
                                                        statusBanner = "Voice model set to ${customVoiceModelInput.trim()}" to false
                                                        showCustomVoiceInput = false
                                                    }
                                                },
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                            ) { Text("Use", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }

                            // Phrase Rewrite & 5-Tone Model Selector Card (compact dropdown with gemini-helium default on top)
                            val activeRewriteProvider = config.activeRewriteProvider()
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Phrase Rewrite & 5-Tone Model",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
                                )
                                Spacer(Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    config.providers.forEach { p ->
                                        FilterChip(
                                            selected = config.activeRewriteProviderId == p.id,
                                            onClick = {
                                                val firstRewrite = p.rewriteModels.firstOrNull()?.id
                                                    ?: p.allModels.firstOrNull()?.id
                                                    ?: config.activeRewriteModelId
                                                app.settings.selectActiveRewriteModel(p.id, firstRewrite)
                                            },
                                            colors = smokedChipColors(),
                                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                            label = { Text(p.name, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                if (activeRewriteProvider != null) {
                                    Spacer(Modifier.height(10.dp))
                                    val defaultRewriteId = if (activeRewriteProvider.type == ApiProviderType.GEMINI) {
                                        VoiceFlowSettings.DEFAULT_REWRITE_MODEL_ID
                                    } else {
                                        activeRewriteProvider.rewriteModels.firstOrNull()?.id.orEmpty()
                                    }
                                    val orderedRewriteModels = remember(activeRewriteProvider, defaultRewriteId) {
                                        ModelDropdownHelper.buildFastRewriteModels(
                                            provider = activeRewriteProvider,
                                            defaultModelId = defaultRewriteId
                                        )
                                    }

                                    ModelDropdownPicker(
                                        pickerTitle = "Phrase Rewrite Model",
                                        searchPlaceholder = "Search fast models (e.g. helium, hydrogen, flash)...",
                                        selectedModelId = config.activeRewriteModelId,
                                        defaultModelId = defaultRewriteId,
                                        models = orderedRewriteModels,
                                        showTransportBadge = false,
                                        emptyHint = "Tap 'Fetch Models' above or set a custom ID",
                                        onSelectModel = { modelId ->
                                            app.settings.selectActiveRewriteModel(activeRewriteProvider.id, modelId)
                                        }
                                    )

                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = if (showCustomRewriteInput) "Hide custom model ID" else "Enter custom model ID",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VoiceFlowTokens.PrimaryLightBlue,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { showCustomRewriteInput = !showCustomRewriteInput }
                                            .padding(vertical = 4.dp)
                                    )

                                    AnimatedVisibility(visible = showCustomRewriteInput) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = customRewriteModelInput,
                                                onValueChange = { customRewriteModelInput = it },
                                                placeholder = { Text("Custom model ID") },
                                                textStyle = VoiceFlowTokens.MonoXs,
                                                singleLine = true,
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                colors = smokedInputColors(),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                                            )
                                            Button(
                                                onClick = {
                                                    if (customRewriteModelInput.isNotBlank()) {
                                                        app.settings.selectActiveRewriteModel(activeRewriteProvider.id, customRewriteModelInput.trim())
                                                        statusBanner = "Rewrite model set to ${customRewriteModelInput.trim()}" to false
                                                        showCustomRewriteInput = false
                                                    }
                                                },
                                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                            ) { Text("Use", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }
                        }

                        VoiceFlowTab.SETTINGS -> {
                            // Permissions Checklist Card (matching Stitch Settings.html)
                            val totalPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 5 else 4
                            val grantedPerms = listOfNotNull(
                                permissions.hasMicrophone,
                                permissions.hasOverlay,
                                permissions.hasAccessibility,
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
                                PermissionRow("Display over other apps", permissions.hasOverlay, "Allow", onRequestOverlay)
                                GlassHairlineDivider()
                                PermissionRow("Accessibility Service", permissions.hasAccessibility, "Enable", onRequestAccessibility)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    GlassHairlineDivider()
                                    PermissionRow("Notifications", permissions.hasNotifications, "Allow", onRequestNotifications)
                                }
                                GlassHairlineDivider()
                                PermissionRow("Unrestricted Battery", permissions.isIgnoringBatteryOptimizations, "Allow", onRequestBatteryUnrestricted)

                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                        .background(VoiceFlowTokens.SmokedInputFill)
                                        .border(1.dp, VoiceFlowTokens.SilverAccent.copy(alpha = 0.08f), RoundedCornerShape(VoiceFlowTokens.RadiusSm))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "Tip: Dragging the pill to × hides it only for the current typing session (it returns automatically on your next text box or app). Pin the \"VoiceFlow\" Quick Settings tile to pause/resume globally. On HyperOS, enable \"Allow restricted settings\" in App info if Accessibility is grayed out.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VoiceFlowTokens.SilverMuted
                                    )
                                }
                            }

                            // Long-Hold 5-Tone Orbit Card (Icon-Only Google-Color Jewels, NO inner labels, NO guiding lines)
                            SmokedGlassSurface(
                                cornerRadius = VoiceFlowTokens.RadiusXl,
                                contentPadding = 16.dp
                            ) {
                                Text(
                                    text = "Long-Hold 5-Tone Orbit",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VoiceFlowTokens.OnSurface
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OrbitExistingTextBehavior.entries.forEach { behavior ->
                                        val shortText = when (behavior) {
                                            OrbitExistingTextBehavior.REWRITE_EXISTING_OR_DICTATE -> "Rewrite typed text"
                                            OrbitExistingTextBehavior.ALWAYS_DICTATE -> "Always dictate"
                                        }
                                        FilterChip(
                                            selected = config.orbitExistingTextBehavior == behavior,
                                            onClick = { app.settings.setOrbitExistingTextBehavior(behavior) },
                                            colors = smokedChipColors(),
                                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                            label = { Text(shortText, style = MaterialTheme.typography.labelSmall) }
                                        )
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
                                                        else VoiceFlowTokens.SmokedGlassSubFill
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
                                    Text(
                                        text = "Auto phrase cleanup",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VoiceFlowTokens.OnSurface,
                                        modifier = Modifier.weight(1f)
                                    )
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

        // Floating Liquid Glass 3-Tab Pill Dock (exact Stitch Prismatic Smoked Graphite styling)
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 24.dp,
                shape = VoiceFlowTokens.PillShape,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(VoiceFlowTokens.PillShape)
            .background(VoiceFlowTokens.LiquidDockFillBrush)
            .border(1.dp, VoiceFlowTokens.LiquidDockRimBrush, VoiceFlowTokens.PillShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VoiceFlowTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val showDot = (tab == VoiceFlowTab.SETTINGS && showSettingsBadge) ||
                (tab == VoiceFlowTab.MODELS && showModelsBadge)
            val pillBg by animateColorAsState(
                targetValue = if (selected) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.92f) else Color.Transparent,
                animationSpec = tween(140),
                label = "dock_bg_${tab.name}"
            )
            val contentTint by animateColorAsState(
                targetValue = if (selected) Color.White else VoiceFlowTokens.SilverMuted,
                animationSpec = tween(140),
                label = "dock_tint_${tab.name}"
            )
            val interactionSource = remember { MutableInteractionSource() }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (selected) {
                            Modifier.shadow(
                                elevation = 10.dp,
                                shape = VoiceFlowTokens.PillShape,
                                ambientColor = VoiceFlowTokens.GeminiBlueDeep,
                                spotColor = VoiceFlowTokens.GeminiBlueDeep
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(VoiceFlowTokens.PillShape)
                    .background(pillBg)
                    .then(
                        if (selected) {
                            Modifier.border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.36f), Color.Transparent)
                                ),
                                VoiceFlowTokens.PillShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(interactionSource = interactionSource, indication = null) { onSelect(tab) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box {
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
                Spacer(Modifier.width(5.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentTint,
                    maxLines = 1,
                    softWrap = false,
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SmokedGlassSurface(
        modifier = modifier.clickable(onClick = onClick),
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
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VoiceFlowTokens.SilverAccent,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = modelId,
            style = VoiceFlowTokens.MonoXs,
            color = VoiceFlowTokens.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun GestureLegendGrid() {
    val rows = listOf(
        Pair(Icons.Rounded.TouchApp to "Tap · Dictate", Icons.Rounded.PanToolAlt to "Hold · 5 Tones"),
        Pair(Icons.AutoMirrored.Rounded.Undo to "2× Tap · Undo 6s", Icons.Rounded.Timelapse to "10s Idle · Fade")
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (left, right) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GestureCell(left.first, left.second, Modifier.weight(1f))
                GestureCell(right.first, right.second, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GestureCell(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    SmokedGlassSubBox(
        modifier = modifier,
        cornerRadius = VoiceFlowTokens.RadiusSm
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VoiceFlowTokens.SilverAccent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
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
                if (!permissionsReady) append("Enable Accessibility, Overlay & Mic permissions")
                if (!permissionsReady && !apiKeyReady) append(" · ")
                if (!apiKeyReady) append("Save your API key")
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
    val bg = if (isAccent) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.28f)
    else VoiceFlowTokens.SurfaceCardHighest.copy(alpha = 0.85f)
    val borderColor = if (isAccent) VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.42f)
    else VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f)
    val textColor = if (isAccent) VoiceFlowTokens.PrimaryLightBlue else VoiceFlowTokens.OnSurface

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
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
            .background(VoiceFlowTokens.SmokedInputFill)
            .border(
                1.dp,
                if (expanded) VoiceFlowTokens.PrimaryLightBlue
                else VoiceFlowTokens.SilverAccent.copy(alpha = 0.16f),
                RoundedCornerShape(VoiceFlowTokens.RadiusSm)
            )
            .clickable(enabled = models.isNotEmpty()) {
                searchQuery = ""
                expanded = true
            }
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
                        .background(Color(0xF7111520))
                        .border(1.dp, VoiceFlowTokens.SmokedGlassRimBrush, RoundedCornerShape(VoiceFlowTokens.RadiusXl))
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

                    // Keyword search box (suppressed from spawning VoiceFlow floating pill!)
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
                                            else VoiceFlowTokens.SmokedGlassSubFill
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
            .background(VoiceFlowTokens.SmokedInputFill)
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
                RefinementStyle.COMPACT -> Triple(VoiceFlowTokens.ToneCompact, VoiceFlowTokens.OnWarning, Icons.Rounded.Compress)
                RefinementStyle.ELABORATE -> Triple(VoiceFlowTokens.ToneElaborate, Color.White, Icons.Rounded.UnfoldMore)
                RefinementStyle.NONE -> Triple(VoiceFlowTokens.TonePolish, Color.White, Icons.Rounded.AutoFixHigh)
            }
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
                        elevation = if (selected) 12.dp else 6.dp,
                        shape = CircleShape,
                        ambientColor = jewelBg,
                        spotColor = Color.Black
                    )
                    .clip(CircleShape)
                    .background(jewelBg)
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.80f), CircleShape)
                        } else {
                            Modifier
                        }
                    )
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
        containerColor = Color(0xFF121620),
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
                    ApiProviderType.entries.forEach { t ->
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
