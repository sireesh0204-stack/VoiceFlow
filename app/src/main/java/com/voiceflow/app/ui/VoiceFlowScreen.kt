package com.voiceflow.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.accessibility.VoiceFlowAccessibilityService
import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.DiscoveredModel
import com.voiceflow.app.data.OrbitExistingTextBehavior
import com.voiceflow.app.data.ProviderPreset
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.live.GeminiLiveProtocol
import com.voiceflow.app.live.GeminiLiveTranscribeEngine
import com.voiceflow.app.provider.ModelDiscoveryService
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val config by app.settings.config.collectAsState()
    val scope = rememberCoroutineScope()
    val discoveryService = remember { ModelDiscoveryService(app.httpClient) }

    var showAddProviderDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ApiProviderProfile?>(null) }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busyProviderId by remember { mutableStateOf<String?>(null) }
    var showAllModelsForVoice by remember { mutableStateOf(false) }
    var showAllModelsForRewrite by remember { mutableStateOf(false) }
    var keyVersion by remember { mutableStateOf(0) }
    val providerHasKeyMap = remember(config.providers, keyVersion) {
        config.providers.associate { it.id to app.keyStore.hasApiKey(it.id) }
    }

    var previewOrbitStyle by remember { mutableStateOf(RefinementStyle.POLISH) }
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

    val infiniteTransition = rememberInfiniteTransition(label = "voiceflow_ambient")
    val auroraAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_angle"
    )
    val ambientBreath by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambient_breath"
    )

    val heroOrbScale by animateFloatAsState(
        targetValue = if (config.masterEnabled) 1f else 0.90f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "hero_orb_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060A14))
    ) {
        // Subtle breathing atmospheric aurora glow behind the hero header
        Canvas(modifier = Modifier.fillMaxSize()) {
            val glowAlpha = if (config.masterEnabled) 0.22f else 0.07f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = glowAlpha),
                        Color(0xFF818CF8).copy(alpha = glowAlpha * 0.45f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.22f, size.height * 0.08f),
                    radius = size.width * 0.68f * ambientBreath
                ),
                center = Offset(size.width * 0.22f, size.height * 0.08f),
                radius = size.width * 0.68f * ambientBreath
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFEC4899).copy(alpha = glowAlpha * 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.14f),
                    radius = size.width * 0.52f
                ),
                center = Offset(size.width * 0.88f, size.height * 0.14f),
                radius = size.width * 0.52f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Fluid Aurora Hero Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(62.dp)
                            .height(40.dp)
                            .scale(heroOrbScale),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF1A73E8),
                                            Color(0xFF4285F4),
                                            Color(0xFF6366F1),
                                            Color(0xFF7C3AED)
                                        )
                                    )
                                )
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_voiceflow_emblem),
                            contentDescription = "VoiceFlow",
                            modifier = Modifier.size(44.dp),
                            colorFilter = ColorFilter.tint(
                                if (config.masterEnabled) Color.White else Color(0xFFCBD5E1)
                            )
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "VoiceFlow",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (config.masterEnabled && permissions.allCoreGranted) {
                                "Active · Tap any text box to float"
                            } else if (!config.masterEnabled) {
                                "Paused · Toggle on to enable overlay"
                            } else {
                                "Complete setup below to auto-popup"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (config.masterEnabled && permissions.allCoreGranted) {
                                Color(0xFF34D399)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                Switch(
                    checked = config.masterEnabled,
                    onCheckedChange = { app.settings.setMasterEnabled(it) }
                )
            }

            // Animated Status Feedback Banner
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(tween(200)) + expandVertically(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)),
                exit = fadeOut(tween(180)) + shrinkVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium))
            ) {
                statusBanner?.let { (message, isError) ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isError) Color(0xFF3B1518) else Color(0xFF0C2E26)
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isError) Color(0xFFEF4444) else Color(0xFF10B981)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = message,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) Color(0xFFFCA5A5) else Color(0xFF6EE7B7)
                        )
                    }
                }
            }

            // 1. Permissions Checklist
            SectionCard(
                title = "1. Permissions (Auto-Popup Setup)",
                subtitle = if (permissions.allCoreGranted) {
                    "All core permissions granted — floating mic pops up automatically with your keyboard"
                } else {
                    "Grant these so the floating button appears whenever any text box opens"
                }
            ) {
                PermissionRow(
                    label = "Microphone",
                    granted = permissions.hasMicrophone,
                    actionLabel = "Grant",
                    onAction = onRequestMic
                )
                PermissionRow(
                    label = "Display over other apps",
                    granted = permissions.hasOverlay,
                    actionLabel = "Allow",
                    onAction = onRequestOverlay
                )
                PermissionRow(
                    label = "Accessibility Service (Auto-popup & Insert)",
                    granted = permissions.hasAccessibility,
                    actionLabel = "Enable",
                    onAction = onRequestAccessibility
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermissionRow(
                        label = "Notifications (Recording status)",
                        granted = permissions.hasNotifications,
                        actionLabel = "Allow",
                        onAction = onRequestNotifications
                    )
                }
                PermissionRow(
                    label = "Unrestricted Battery (Recommended)",
                    granted = permissions.isIgnoringBatteryOptimizations,
                    actionLabel = "Allow",
                    onAction = onRequestBatteryUnrestricted
                )
            }

            // 2. Multi-API Connections & Automatic Voice Model Extraction
            SectionCard(
                title = "2. API Connections & Voice Model Extractor",
                subtitle = "Connect Google AI Studio, OpenAI, Groq, Mistral, or any OpenAI-compatible API to extract its voice and rewrite models automatically.",
                headerAction = {
                    OutlinedButton(onClick = { showAddProviderDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add API")
                    }
                }
            ) {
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
                                        statusBanner = "${profile.name}: extracted ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models (${discovered.allModels.size} total)." to false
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

            // 3. Active Voice & Phrase-Rewrite Model Picker
            SectionCard(
                title = "3. Active Voice & Phrase-Rewrite Models",
                subtitle = "Choose any extracted voice model for live dictation and any fast text model for phrase cleanup and the 5 orbiting buttons."
            ) {
                val activeVoiceProvider = config.activeVoiceProvider()
                Text(
                    text = "Voice / Transcription Provider",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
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
                            label = { Text(p.name) }
                        )
                    }
                }

                if (activeVoiceProvider != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllModelsForVoice) "All Discovered Models" else "Extracted Voice Models",
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(onClick = { showAllModelsForVoice = !showAllModelsForVoice }) {
                            Text(if (showAllModelsForVoice) "Voice only" else "Show all (${activeVoiceProvider.allModels.size})")
                        }
                    }

                    val list = if (showAllModelsForVoice) {
                        activeVoiceProvider.allModels
                    } else {
                        activeVoiceProvider.voiceModels
                    }
                    if (list.isEmpty()) {
                        Text(
                            text = "Tap 'Fetch Models' on ${activeVoiceProvider.name} above, or enter any model ID below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            list.forEach { m ->
                                ModelSelectionChip(
                                    model = m,
                                    selected = config.activeVoiceModelId == m.id,
                                    showTransport = true,
                                    onClick = {
                                        app.settings.selectActiveVoiceModel(activeVoiceProvider.id, m.id)
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customVoiceModelInput,
                            onValueChange = { customVoiceModelInput = it },
                            label = { Text("Active Voice Model ID") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                        )
                        OutlinedButton(onClick = {
                            if (customVoiceModelInput.isNotBlank()) {
                                app.settings.selectActiveVoiceModel(activeVoiceProvider.id, customVoiceModelInput.trim())
                                statusBanner = "Active voice model set to ${customVoiceModelInput.trim()}" to false
                            }
                        }) {
                            Text("Use")
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = Color(0xFF1F2937))

                val activeRewriteProvider = config.activeRewriteProvider()
                Text(
                    text = "Phrase Rewrite / 5-Orbit Style Provider",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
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
                            label = { Text(p.name) }
                        )
                    }
                }

                if (activeRewriteProvider != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showAllModelsForRewrite) "All Discovered Models" else "Fast Rewrite Models",
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(onClick = { showAllModelsForRewrite = !showAllModelsForRewrite }) {
                            Text(if (showAllModelsForRewrite) "Rewrite only" else "Show all (${activeRewriteProvider.allModels.size})")
                        }
                    }

                    val rewriteList = if (showAllModelsForRewrite) {
                        activeRewriteProvider.allModels
                    } else {
                        activeRewriteProvider.rewriteModels
                    }
                    if (rewriteList.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rewriteList.forEach { m ->
                                ModelSelectionChip(
                                    model = m,
                                    selected = config.activeRewriteModelId == m.id,
                                    showTransport = false,
                                    onClick = {
                                        app.settings.selectActiveRewriteModel(activeRewriteProvider.id, m.id)
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customRewriteModelInput,
                            onValueChange = { customRewriteModelInput = it },
                            label = { Text("Active Rewrite Model ID") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                        )
                        OutlinedButton(onClick = {
                            if (customRewriteModelInput.isNotBlank()) {
                                app.settings.selectActiveRewriteModel(activeRewriteProvider.id, customRewriteModelInput.trim())
                                statusBanner = "Active rewrite model set to ${customRewriteModelInput.trim()}" to false
                            }
                        }) {
                            Text("Use")
                        }
                    }
                }
            }

            // 4. Interactive 5-Button Radial Orbit Preview & Preferences
            SectionCard(
                title = "4. Long-Hold 5-Button Orbit & Phrase Cleanup",
                subtitle = "Short-tap the floating mic to dictate. Long-hold (~0.3s) to bloom 5 fluid orbiting buttons — tap any satellite below to preview."
            ) {
                OrbitConstellationPreview(
                    selectedStyle = previewOrbitStyle,
                    onSelectStyle = { previewOrbitStyle = it }
                )

                AnimatedContent(
                    targetState = previewOrbitStyle,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "orbit_preview_desc"
                ) { style ->
                    val accent = Color(style.accentColorHex)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.12f))
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Spacer(Modifier.width(9.dp))
                        Column {
                            Text(
                                text = style.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = style.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Gemini Live Transcription Mode",
                    style = MaterialTheme.typography.labelMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TranscriptionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = config.transcriptionMode == mode,
                            onClick = { app.settings.setTranscriptionMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto phrase cleanup on Whisper/REST", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Fixes filler words & phrasing after raw STT models",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.autoCorrectNonSmartPhrases,
                        onCheckedChange = { app.settings.setAutoCorrectNonSmartPhrases(it) }
                    )
                }

                Text(
                    text = "When picking an Orbit Style on a non-empty text box",
                    style = MaterialTheme.typography.labelMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrbitExistingTextBehavior.entries.forEach { behavior ->
                        FilterChip(
                            selected = config.orbitExistingTextBehavior == behavior,
                            onClick = { app.settings.setOrbitExistingTextBehavior(behavior) },
                            label = { Text(behavior.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = vocabText,
                    onValueChange = {
                        vocabText = it
                        app.settings.setCustomVocabulary(it.split(",", "\n"))
                    },
                    label = { Text("Custom Vocabulary (names, tech terms, comma-separated)") },
                    placeholder = { Text("VoiceFlow, HyperOS, Sireesh, Kubernetes") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )

                OutlinedTextField(
                    value = languageText,
                    onValueChange = {
                        languageText = it
                        app.settings.setLanguageCodes(it.split(","))
                    },
                    label = { Text("Language Hints (optional BCP-47, blank = Auto 88 languages)") },
                    placeholder = { Text("en-US, hi-IN") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )
            }

            // 5. Built-in Live Test Sandbox
            SectionCard(
                title = "5. Live Test Sandbox",
                subtitle = "Tap either box below — the floating mic pops up right above the keyboard. Short-tap to dictate, or long-hold to orbit Polish / Pro / Casual / Compact / Elaborate."
            ) {
                OutlinedTextField(
                    value = sandboxMessage,
                    onValueChange = { sandboxMessage = it },
                    label = { Text("Test Message Box") },
                    placeholder = { Text("Tap here and watch the floating mic pop up...") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sandboxSearch,
                    onValueChange = { sandboxSearch = it },
                    label = { Text("Test Search Box") },
                    placeholder = { Text("Search anything by voice...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(28.dp))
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
                            statusBanner = "Added ${profile.name}: found ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models." to false
                        }.onFailure { err ->
                            statusBanner = "Saved ${profile.name}, but model fetch failed: ${err.message}" to true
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
                            statusBanner = "Updated ${updated.name}: extracted ${discovered.voiceModels.size} voice & ${discovered.rewriteModels.size} rewrite models." to false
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
private fun OrbitConstellationPreview(
    selectedStyle: RefinementStyle,
    onSelectStyle: (RefinementStyle) -> Unit
) {
    val styles = RefinementStyle.ORBIT_STYLES
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A101F))
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val orbitRadiusDp = 96.dp
        Canvas(modifier = Modifier.fillMaxSize()) {
            val anchor = Offset(size.width / 2f, size.height * 0.78f)
            val r = orbitRadiusDp.toPx()
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = r,
                center = anchor,
                style = Stroke(width = 1.5.dp.toPx())
            )
            // Highlighted tether to selected satellite
            val selIdx = styles.indexOf(selectedStyle).coerceAtLeast(0)
            val angleDeg = 195f + (150f * selIdx / (styles.size - 1))
            val rad = Math.toRadians(angleDeg.toDouble())
            val end = Offset(anchor.x + r * cos(rad).toFloat(), anchor.y + r * sin(rad).toFloat())
            drawLine(
                color = Color(selectedStyle.accentColorHex).copy(alpha = 0.65f),
                start = anchor,
                end = end,
                strokeWidth = 2.dp.toPx()
            )
        }

        // Center anchor 3D Gemini Live Blue Pill node
        Box(
            modifier = Modifier
                .offset { IntOffset(0, (152.dp.roundToPx() * 0.28f).roundToInt()) }
                .width(58.dp)
                .height(38.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1A73E8),
                            Color(0xFF4285F4),
                            Color(0xFF6366F1),
                            Color(0xFF7C3AED)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_voiceflow_emblem),
                contentDescription = null,
                modifier = Modifier.size(42.dp)
            )
        }

        // 5 orbiting style nodes
        styles.forEachIndexed { idx, style ->
            val selected = style == selectedStyle
            val scale by animateFloatAsState(
                targetValue = if (selected) 1.18f else 0.94f,
                animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
                label = "sat_scale_$idx"
            )
            val accent = Color(style.accentColorHex)
            val fill by animateColorAsState(
                targetValue = if (selected) accent else Color(0xFF111827),
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "sat_fill_$idx"
            )
            val angleDeg = 195f + (150f * idx / (styles.size - 1))
            val rad = Math.toRadians(angleDeg.toDouble())
            val shortLabel = if (style == RefinementStyle.PROFESSIONAL) "Pro" else style.label

            Box(
                modifier = Modifier
                    .offset {
                        val anchorOffsetY = (152.dp.roundToPx() * 0.28f)
                        val rPx = orbitRadiusDp.toPx()
                        IntOffset(
                            x = (rPx * cos(rad)).roundToInt(),
                            y = (anchorOffsetY + rPx * sin(rad)).roundToInt()
                        )
                    }
                    .scale(scale)
                    .clip(RoundedCornerShape(50))
                    .background(fill)
                    .border(1.5.dp, if (selected) Color.White else accent, RoundedCornerShape(50))
                    .clickable { onSelectStyle(style) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = shortLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun GeminiSparkleIcon(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    pureWhite: Boolean = false
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.46f
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx, cy, cx + r, cy)
            quadraticTo(cx, cy, cx, cy + r)
            quadraticTo(cx, cy, cx - r, cy)
            quadraticTo(cx, cy, cx, cy - r)
            close()
        }
        val brush = when {
            pureWhite && active -> Brush.linearGradient(listOf(Color.White, Color(0xFFE0F2FE)))
            active -> Brush.linearGradient(
                colors = listOf(
                    Color(0xFF60A5FA),
                    Color(0xFFA78BFA),
                    Color(0xFFF472B6),
                    Color(0xFF38BDF8)
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
            else -> Brush.linearGradient(listOf(Color(0xFFCBD5E1), Color(0xFF94A3B8)))
        }
        drawPath(path = path, brush = brush)
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1525)),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (headerAction != null) {
                    Spacer(Modifier.width(8.dp))
                    headerAction()
                }
            }
            content()
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val iconColor by animateColorAsState(
        targetValue = if (granted) Color(0xFF10B981) else Color(0xFFF59E0B),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "perm_color"
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
        }
        if (granted) {
            Text(
                text = "Enabled",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF10B981)
            )
        } else {
            OutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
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
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141E33)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (hasKey) Color(0xFF1E3A5F) else Color(0xFF283244))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = profile.normalizedBaseUrl(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (hasKey) "Key saved (encrypted)" else "No API key yet")
                            append(" · ")
                            append("${profile.voiceModels.size} voice / ${profile.rewriteModels.size} rewrite")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasKey) Color(0xFF38BDF8) else Color(0xFFF59E0B)
                    )
                }
                if (canDelete) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove API",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onEdit) {
                    Text(if (hasKey) "Edit Key" else "Add Key")
                }
                Button(onClick = onFetchModels, enabled = !isBusy) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Fetch Models")
                }
                if (onTestLiveWs != null) {
                    TextButton(onClick = onTestLiveWs, enabled = !isBusy) {
                        Text("Test Live WS")
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelSelectionChip(
    model: DiscoveredModel,
    selected: Boolean,
    showTransport: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "chip_scale"
    )
    val label = if (showTransport && model.voiceTransport != null) {
        "${model.id} (${model.voiceTransport.badge})"
    } else {
        model.id
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.scale(scale),
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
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
        title = {
            Text(if (initialProfile == null) "Add Voice / Rewrite API" else "Edit ${initialProfile.name}")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initialProfile == null) {
                    Text("Quick Presets", style = MaterialTheme.typography.labelMedium)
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
                                label = { Text(preset.displayName) }
                            )
                        }
                    }
                }

                Text("Protocol", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ApiProviderType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(if (t == ApiProviderType.GEMINI) "Gemini" else "OpenAI-Compat") }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = VoiceFlowAccessibilityService.SUPPRESS_MARKER }
                )

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(
                            text = if (revealKey) "Hide" else "Show",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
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
                enabled = baseUrl.isNotBlank()
            ) {
                Text("Save & Fetch Models")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
