package com.voiceflow.app.ui

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.ui.viewinterop.AndroidView
import com.voiceflow.app.ime.AuroraKeyboardRootLayout
import com.voiceflow.app.overlay.RadialOrbitView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.documentfile.provider.DocumentFile
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.ObsidianProjectLinkFormatter
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import com.voiceflow.app.service.LiveBoxCommand
import com.voiceflow.app.sync.LocalFolderSyncManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * VoiceFlow Notes (Quick Scratchpad) — rebuilt from Google Stitch
 * ("Notes — Live Voice Dock" & "Notes — Drive Sync Expanded").
 *
 * - Auto-starts listening immediately on launch from the Home Screen shortcut.
 * - Floating thumb-reachable bottom Voice Capture Dock with frosted Live Voice Sheet.
 * - Notes-only Google Drive progressive disclosure: shows only "Link to Google Drive"
 *   until linked, then expands Sync Now, Backup Notes, Restore Notes, and Unlink.
 */
class QuickScratchpadActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            val app = VoiceFlowApp.instance
            val config by app.settings.config.collectAsState()
            VoiceFlowTheme(themeMode = config.appThemeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = LocalVoiceFlowPalette.current.canvasBase
                ) {
                    QuickScratchpadScreen(
                        app = app,
                        onClose = { finish() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        if (DictationBus.externalCaptureActive) {
            DictationBus.externalCaptureActive = false
            if (DictationBus.isSessionActive()) {
                DictationForegroundService.cancel(this)
            }
        }
        super.onDestroy()
    }

    companion object {
        private const val SHORTCUT_ID = "quick_scratchpad"

        fun pinScratchpadShortcut(context: Context): String {
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
                return "Long-press the VoiceFlow app icon to drag Notes to your home screen."
            }
            val launchIntent = Intent(context, QuickScratchpadActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val shortcut = ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
                .setShortLabel(context.getString(R.string.shortcut_scratchpad_short))
                .setLongLabel(context.getString(R.string.shortcut_scratchpad_long))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher_round))
                .setIntent(launchIntent)
                .build()
            val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            return if (requested) {
                "Shortcut pin requested — check your home screen."
            } else {
                "Long-press the VoiceFlow app icon to drag Notes to your home screen."
            }
        }
    }
}

@Composable
private fun QuickScratchpadScreen(
    app: VoiceFlowApp,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by app.settings.config.collectAsState()
    val notes by app.scratchpad.notes.collectAsState()
    val dictationState by DictationBus.state.collectAsState()

    var draftText by remember { mutableStateOf("") }
    var typedDraft by remember { mutableStateOf("") }
    var showTypeSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showStarredOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showDrivePanel by remember { mutableStateOf(false) }
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var editingDraft by remember { mutableStateOf("") }
    var assigningProjectNoteId by remember { mutableStateOf<String?>(null) }
    var projectNameInput by remember { mutableStateOf("") }

    var isDictatingForPad by remember { mutableStateOf(false) }
    var sawActiveStateForPad by remember { mutableStateOf(false) }
    var didAutoStart by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var convertingId by remember { mutableStateOf<String?>(null) }
    var statusToast by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var liveAmp by remember { mutableStateOf(0f) }
    var micReceiving by remember { mutableStateOf(false) }
    var micSilencedLive by remember { mutableStateOf(false) }

    val hasLiveDrive = config.liveSyncFileUri.isNotBlank()
    val hasLocalFolder = config.localSyncFolderUri.isNotBlank()
    val obsidianEnabled = config.obsidianProjectLinksEnabled
    val knownProjects = remember(notes) { ObsidianProjectLinkFormatter.collectKnownProjects(notes) }
    val unlinkedCount = remember(notes, obsidianEnabled) {
        if (!obsidianEnabled) 0 else notes.count { !ObsidianProjectLinkFormatter.hasProjectWikilink(it.text) }
    }

    fun showStatus(msg: String, isError: Boolean = false) {
        statusToast = msg to isError
    }

    LaunchedEffect(statusToast) {
        if (statusToast != null) {
            delay(3200L)
            statusToast = null
        }
    }

    fun beginVoiceNote() {
        if (DictationBus.isSessionActive()) {
            if (isDictatingForPad) return
            // Clear stale session left behind by another surface instead of silently ignoring the tap
            DictationForegroundService.cancel(context)
            DictationBus.updateState(DictationState.Idle)
        }
        showTypeSheet = false
        editingNoteId = null
        DictationBus.externalCaptureActive = true
        sawActiveStateForPad = false
        isDictatingForPad = true
        draftText = ""
        val started = DictationForegroundService.startDictation(
            context,
            RefinementStyle.NONE,
            forNotes = true
        )
        if (!started) {
            isDictatingForPad = false
            sawActiveStateForPad = false
            DictationBus.externalCaptureActive = false
            val msg = (DictationBus.state.value as? DictationState.Feedback)?.message
                ?: "Could not start dictation"
            showStatus(msg, isError = true)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginVoiceNote()
        } else {
            showStatus("Grant Microphone permission to record notes.", isError = true)
        }
    }

    val linkDriveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
        val label = DocumentFile.fromSingleUri(context, uri)?.name?.takeIf { it.isNotBlank() }
            ?: VoiceFlowBackupSerializer.NOTES_MD_FILENAME
        app.settings.setLiveSyncFile(uri.toString(), label)
        scope.launch {
            isSyncing = true
            LocalFolderSyncManager.syncScratchpadToLinkedFile(context)
                .onSuccess { showStatus("Linked · $label") }
                .onFailure { showStatus(it.message ?: "Drive sync failed", isError = true) }
            isSyncing = false
        }
    }

    val backupNotesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isSyncing = true
            LocalFolderSyncManager.exportNotesBackupToUri(context, uri)
                .onSuccess { showStatus(it) }
                .onFailure { showStatus(it.message ?: "Backup failed", isError = true) }
            isSyncing = false
        }
    }

    val restoreNotesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isSyncing = true
            LocalFolderSyncManager.importNotesBackupFromUri(context, uri)
                .onSuccess { showStatus(it) }
                .onFailure { showStatus(it.message ?: "Restore failed", isError = true) }
            isSyncing = false
        }
    }

    fun syncNow() {
        if (isSyncing) return
        scope.launch {
            isSyncing = true
            val parts = mutableListOf<String>()
            var anyErr = false
            if (hasLiveDrive) {
                LocalFolderSyncManager.syncScratchpadToLinkedFile(context)
                    .onSuccess { parts.add("Drive synced") }
                    .onFailure {
                        anyErr = true
                        parts.add(it.message ?: "Drive sync failed")
                    }
            }
            if (hasLocalFolder) {
                LocalFolderSyncManager.syncScratchpadNow(context)
                    .onSuccess { parts.add("Folder synced") }
                    .onFailure {
                        anyErr = true
                        parts.add(it.message ?: "Folder sync failed")
                    }
            }
            isSyncing = false
            if (parts.isEmpty()) {
                showDrivePanel = true
            } else {
                showStatus(parts.joinToString(" · "), isError = anyErr)
            }
        }
    }

    // Auto-start listening immediately when Quick Scratchpad opens from shortcut
    LaunchedEffect(Unit) {
        if (!didAutoStart) {
            didAutoStart = true
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                beginVoiceNote()
            } else {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            DictationBus.externalCaptureActive = false
        }
    }

    LaunchedEffect(Unit) {
        DictationBus.boxCommands.collect { cmd ->
            if (!isDictatingForPad) return@collect
            when (cmd) {
                is LiveBoxCommand.UpdateLiveText -> draftText = cmd.text
                is LiveBoxCommand.CommitFinalText -> {
                    isDictatingForPad = false
                    sawActiveStateForPad = false
                    DictationBus.externalCaptureActive = false
                    val clean = cmd.text.trim()
                    if (clean.isNotEmpty()) {
                        val finalNote = if (obsidianEnabled) ObsidianProjectLinkFormatter.formatNote(clean) else clean
                        app.scratchpad.addNote(finalNote)
                        draftText = ""
                        if (obsidianEnabled && !ObsidianProjectLinkFormatter.hasProjectWikilink(finalNote)) {
                            showStatus("! Missing [[Project]] — tap the red ! to add", isError = true)
                        } else {
                            showStatus(if (hasLiveDrive) "Saved · syncing to Drive..." else "Note saved")
                        }
                    } else {
                        showStatus("No speech detected")
                    }
                }
                is LiveBoxCommand.RevertBaseline -> {
                    isDictatingForPad = false
                    sawActiveStateForPad = false
                    DictationBus.externalCaptureActive = false
                    draftText = ""
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(dictationState) {
        if (!isDictatingForPad) return@LaunchedEffect
        when (val st = dictationState) {
            is DictationState.Connecting,
            is DictationState.Listening,
            is DictationState.Processing -> {
                sawActiveStateForPad = true
            }
            is DictationState.Feedback -> {
                isDictatingForPad = false
                sawActiveStateForPad = false
                DictationBus.externalCaptureActive = false
                showStatus(st.message, isError = st.isError)
            }
            DictationState.Idle -> {
                if (sawActiveStateForPad) {
                    isDictatingForPad = false
                    sawActiveStateForPad = false
                    DictationBus.externalCaptureActive = false
                }
            }
        }
    }

    val activeMic = isDictatingForPad
    val hostWindow = (context as? Activity)?.window
    var isScreenDimmed by remember { mutableStateOf(false) }
    var touchWakeTick by remember { mutableStateOf(0) }
    val currentActiveMic by rememberUpdatedState(activeMic)
    val currentStopOnScreenOff by rememberUpdatedState(config.stopNoteOnScreenOff)

    // Keep screen awake (and dim after 15s instead of sleeping) while recording a note
    DisposableEffect(activeMic, hostWindow) {
        if (activeMic) {
            hostWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            hostWindow?.let { w ->
                val attrs = w.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = attrs
            }
            isScreenDimmed = false
        }
        onDispose {
            hostWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            hostWindow?.let { w ->
                val attrs = w.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = attrs
            }
            isScreenDimmed = false
        }
    }

    LaunchedEffect(activeMic, touchWakeTick, hostWindow) {
        hostWindow?.let { w ->
            val attrs = w.attributes
            attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            w.attributes = attrs
        }
        isScreenDimmed = false
        if (activeMic) {
            delay(15_000L)
            isScreenDimmed = true
            hostWindow?.let { w ->
                val attrs = w.attributes
                attrs.screenBrightness = 0.02f
                w.attributes = attrs
            }
        }
    }

    // Listen for manual Power/Lock screen-off and obey Continue vs Stop & Save toggle
    DisposableEffect(context) {
        val screenOffReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF &&
                    currentActiveMic &&
                    currentStopOnScreenOff
                ) {
                    DictationForegroundService.stopAndInsert(context)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(screenOffReceiver) }
        }
    }

    LaunchedEffect(activeMic) {
        if (!activeMic) {
            liveAmp = 0f
            micReceiving = false
            micSilencedLive = false
            return@LaunchedEffect
        }
        while (true) {
            liveAmp = DictationBus.liveAmplitude
            micReceiving = DictationBus.micReceivingSignal
            micSilencedLive = DictationBus.micSilenced
            delay(80L)
        }
    }

    val starredCount = remember(notes) { notes.count { it.starred } }
    val filteredNotes = remember(notes, searchQuery, showStarredOnly) {
        val base = if (showStarredOnly) notes.filter { it.starred } else notes
        val q = searchQuery.trim()
        if (q.isEmpty()) base else base.filter { it.text.contains(q, ignoreCase = true) }
    }

    val activeModelLabel = config.activeVoiceModelId.ifBlank { "No model selected" }
    val liveStatusLabel = when {
        dictationState is DictationState.Connecting -> "Connecting · $activeModelLabel"
        dictationState is DictationState.Processing -> (dictationState as DictationState.Processing).statusLabel
        dictationState is DictationState.Listening -> {
            val st = dictationState as DictationState.Listening
            when {
                st.micSilenced || micSilencedLive -> "Mic receiving silence · check mic / BT"
                !st.supportsLiveInterim -> "Recording · $activeModelLabel"
                else -> "Listening · $activeModelLabel"
            }
        }
        else -> "Listening · $activeModelLabel"
    }

    // Subtle lung-breathing scale for the wide bottom dock pill ONLY while actively recording
    var breathScale by remember { mutableStateOf(1f) }
    LaunchedEffect(activeMic) {
        if (!activeMic) {
            breathScale = 1f
            return@LaunchedEffect
        }
        var elapsed = 0f
        var lastNanos = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsed += dt
                    val raw = RadialOrbitView.computeLungScale(elapsed, 1f)
                    // Attenuate slightly so the wide capsule pill breathes smoothly inside the dock
                    breathScale = (1f + (raw - 1f) * 0.28f).coerceIn(0.95f, 1.055f)
                }
                lastNanos = nanos
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-screen 100% infinite grainy fluid Google-color aurora backdrop
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                AuroraKeyboardRootLayout(ctx).apply {
                    setThemeMode(config.appThemeMode)
                    setActive(activeMic)
                    setRunning(true)
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        setOriginPx(v.width * 0.5f, v.height * 0.90f)
                    }
                }
            },
            update = { view ->
                view.setThemeMode(config.appThemeMode)
                view.setActive(activeMic)
                view.setRunning(true)
            },
            onRelease = { view ->
                view.setRunning(false)
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Minimal Top Header (Stitch: Notes + count pill | Search, Drive pill, Pin, Close)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showStarredOnly) "Starred" else "Notes",
                    style = MaterialTheme.typography.headlineMedium,
                    color = VoiceFlowTokens.OnSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(VoiceFlowTokens.SurfaceCardHighest.copy(alpha = 0.72f))
                        .border(1.dp, VoiceFlowTokens.OutlineVariant.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${if (showStarredOnly) starredCount else notes.size}",
                        style = VoiceFlowTokens.MonoXs,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }
                if (unlinkedCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = 0.22f))
                            .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "! $unlinkedCount",
                            style = VoiceFlowTokens.MonoXs.copy(fontWeight = FontWeight.Bold),
                            color = Color(0xFFFCA5A5)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                IconButton(
                    onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search notes",
                        tint = if (showSearch) VoiceFlowTokens.PrimaryLightBlue else VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Compact Cloud Drive Status Pill
                val drivePillBg = when {
                    showDrivePanel && hasLiveDrive -> Color(0xFF34A853).copy(alpha = 0.18f)
                    showDrivePanel -> VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.07f)
                }
                val drivePillBorder = when {
                    hasLiveDrive -> VoiceFlowTokens.LiveWsMint.copy(alpha = if (showDrivePanel) 0.48f else 0.26f)
                    else -> VoiceFlowTokens.SilverAccent.copy(alpha = 0.16f)
                }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(drivePillBg)
                        .border(1.dp, drivePillBorder, CircleShape)
                        .clickable { showDrivePanel = !showDrivePanel }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (hasLiveDrive) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(VoiceFlowTokens.Success)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Cloud,
                        contentDescription = "Google Drive notes sync",
                        tint = if (hasLiveDrive) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SilverAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Drive",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = VoiceFlowTokens.OnSurface
                    )
                }

                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (showStarredOnly) VoiceFlowTokens.Warning.copy(alpha = 0.18f) else Color.Transparent
                        )
                        .then(
                            if (showStarredOnly) {
                                Modifier.border(1.dp, VoiceFlowTokens.Warning.copy(alpha = 0.48f), CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { showStarredOnly = !showStarredOnly },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (showStarredOnly) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (showStarredOnly) "Show all notes" else "Show starred notes",
                        tint = if (showStarredOnly) VoiceFlowTokens.Warning else VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // Expandable Search Bar
            AnimatedVisibility(
                visible = showSearch,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search encrypted notes...", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusMd),
                    colors = smokedInputColors(),
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = VoiceFlowTokens.SilverMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                )
            }

            // Collapsible Google Drive · Notes Only Card (Stitch Screen 2 progressive disclosure)
            AnimatedVisibility(
                visible = showDrivePanel,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(modifier = Modifier.padding(bottom = 12.dp)) {
                    SmokedGlassSurface(
                        cornerRadius = VoiceFlowTokens.RadiusXl,
                        contentPadding = 16.dp,
                        animateSize = true
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Google Drive · Notes Only",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = VoiceFlowTokens.OnSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (hasLiveDrive) {
                                        val ago = if (config.lastDriveSyncEpochMs > 0L) {
                                            " · ${formatNoteRelativeTime(config.lastDriveSyncEpochMs)}"
                                        } else {
                                            ""
                                        }
                                        "✓ Linked · ${config.liveSyncFileLabel.ifBlank { VoiceFlowBackupSerializer.NOTES_MD_FILENAME }}$ago"
                                    } else {
                                        "Link Google Drive to sync & unlock Backup/Restore for Notes."
                                    },
                                    style = VoiceFlowTokens.MonoXs,
                                    color = if (hasLiveDrive) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SilverSubtle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (hasLiveDrive) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(VoiceFlowTokens.Success)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        if (!hasLiveDrive) {
                            Button(
                                onClick = {
                                    runCatching {
                                        linkDriveLauncher.launch(VoiceFlowBackupSerializer.NOTES_MD_FILENAME)
                                    }.onFailure {
                                        showStatus("Could not open Google Drive file saver.", isError = true)
                                    }
                                },
                                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = "Link to Google Drive",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        } else {
                            // 2x2 progressive-disclosure grid (strictly Notes actions)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DriveActionTile(
                                    label = if (isSyncing) "Syncing..." else "Sync Now",
                                    icon = Icons.Rounded.Sync,
                                    enabled = !isSyncing,
                                    modifier = Modifier.weight(1f),
                                    onClick = { syncNow() }
                                )
                                DriveActionTile(
                                    label = "Backup Notes",
                                    icon = Icons.Rounded.CloudUpload,
                                    enabled = !isSyncing,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runCatching {
                                            backupNotesLauncher.launch(VoiceFlowBackupSerializer.NOTES_BACKUP_JSON_FILENAME)
                                        }.onFailure {
                                            showStatus("Could not open backup saver.", isError = true)
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DriveActionTile(
                                    label = "Restore Notes",
                                    icon = Icons.Rounded.CloudDownload,
                                    enabled = !isSyncing,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runCatching {
                                            restoreNotesLauncher.launch(
                                                arrayOf("application/json", "text/markdown", "text/plain", "*/*")
                                            )
                                        }.onFailure {
                                            showStatus("Could not open backup picker.", isError = true)
                                        }
                                    }
                                )
                                DriveActionTile(
                                    label = "Unlink",
                                    icon = Icons.Rounded.LinkOff,
                                    tint = VoiceFlowTokens.ErrorLight,
                                    enabled = !isSyncing,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        app.settings.setLiveSyncFile("", "")
                                        showStatus("Google Drive unlinked")
                                    }
                                )
                            }
                            if (config.lastDriveBackupEpochMs > 0L) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Last notes backup: ${formatNoteRelativeTime(config.lastDriveBackupEpochMs)}",
                                    fontSize = 10.5.sp,
                                    color = VoiceFlowTokens.SilverSubtle
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(VoiceFlowTokens.SilverAccent.copy(alpha = 0.12f))
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "When screen turns off",
                                style = MaterialTheme.typography.labelSmall,
                                color = VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ScreenOffModeChip(
                                    label = "Continue",
                                    selected = !config.stopNoteOnScreenOff,
                                    onClick = { app.settings.setStopNoteOnScreenOff(false) }
                                )
                                ScreenOffModeChip(
                                    label = "Stop & Save",
                                    selected = config.stopNoteOnScreenOff,
                                    onClick = { app.settings.setStopNoteOnScreenOff(true) }
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Screen stays dim while recording. Choose what happens if you press Power.",
                            fontSize = 10.5.sp,
                            color = VoiceFlowTokens.SilverSubtle
                        )

                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(VoiceFlowTokens.SilverAccent.copy(alpha = 0.12f))
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Obsidian [[Project]] links",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = VoiceFlowTokens.SilverMuted
                                )
                                Text(
                                    text = "Auto-bracket spoken project names & flag missing ones with !",
                                    fontSize = 10.sp,
                                    color = VoiceFlowTokens.SilverSubtle
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = obsidianEnabled,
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
                }
            }

            // Spacious Scrollable Feed of Encrypted Note Cards
            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 110.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                searchQuery.isNotBlank() -> Icons.Rounded.Search
                                showStarredOnly -> Icons.Rounded.StarBorder
                                else -> Icons.Rounded.Mic
                            },
                            contentDescription = null,
                            tint = if (showStarredOnly && searchQuery.isBlank()) {
                                VoiceFlowTokens.Warning.copy(alpha = 0.78f)
                            } else {
                                VoiceFlowTokens.SilverSubtle
                            },
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "No matching notes"
                                showStarredOnly -> "No starred notes yet"
                                else -> "No notes yet"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = VoiceFlowTokens.SilverMuted
                        )
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "Try a different search term."
                                showStarredOnly -> "Tap the star on a note or long-press any note to star it."
                                else -> "Tap Speak Note below or start talking."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = VoiceFlowTokens.SilverSubtle
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(
                        top = 2.dp,
                        bottom = when {
                            editingNoteId != null -> 24.dp
                            activeMic || showTypeSheet -> 230.dp
                            else -> 104.dp
                        }
                    )
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        val isEditing = editingNoteId == note.id
                        val isAssigningProject = assigningProjectNoteId == note.id
                        StitchNoteCard(
                            note = note,
                            obsidianEnabled = obsidianEnabled,
                            knownProjects = knownProjects,
                            isAssigningProject = isAssigningProject,
                            projectNameInput = if (isAssigningProject) projectNameInput else "",
                            onToggleAssignProject = {
                                if (isAssigningProject) {
                                    assigningProjectNoteId = null
                                } else {
                                    assigningProjectNoteId = note.id
                                    projectNameInput = ""
                                }
                            },
                            onProjectNameInputChange = { projectNameInput = it },
                            onAssignProject = { chosen ->
                                val cleanProj = chosen.trim()
                                if (cleanProj.isNotEmpty()) {
                                    val updated = ObsidianProjectLinkFormatter.prependProjectLink(note.text, cleanProj)
                                    app.scratchpad.updateNote(note.id, updated)
                                    showStatus("Linked to [[$cleanProj]]")
                                }
                                assigningProjectNoteId = null
                                projectNameInput = ""
                            },
                            onToggleStar = {
                                val nextStarred = !note.starred
                                app.scratchpad.toggleStar(note.id)
                                showStatus(if (nextStarred) "Added to starred" else "Removed from starred")
                            },
                            isEditing = isEditing,
                            editingDraft = if (isEditing) editingDraft else note.text,
                            isConverting = convertingId == note.id,
                            onStartEdit = {
                                // Close any open new-note composer so a blank note never opens parallelly while editing
                                showTypeSheet = false
                                typedDraft = ""
                                assigningProjectNoteId = null
                                if (isDictatingForPad && draftText.isBlank()) {
                                    DictationForegroundService.cancel(context)
                                    isDictatingForPad = false
                                    sawActiveStateForPad = false
                                    DictationBus.externalCaptureActive = false
                                    draftText = ""
                                }
                                editingNoteId = note.id
                                editingDraft = note.text
                            },
                            onEditChange = { editingDraft = it },
                            onCancelEdit = { editingNoteId = null },
                            onSaveEdit = {
                                val clean = editingDraft.trim()
                                if (clean.isNotEmpty()) {
                                    val finalNote = if (obsidianEnabled) ObsidianProjectLinkFormatter.formatNote(clean) else clean
                                    app.scratchpad.updateNote(note.id, finalNote)
                                    if (obsidianEnabled && !ObsidianProjectLinkFormatter.hasProjectWikilink(finalNote)) {
                                        showStatus("! Missing [[Project]] — tap the red ! to add", isError = true)
                                    } else {
                                        showStatus("Note updated")
                                    }
                                }
                                editingNoteId = null
                            },
                            onChecklist = {
                                scope.launch {
                                    val cfg = app.settings.current
                                    val provider = cfg.activeRewriteProvider()
                                    val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
                                    val key = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
                                    val modelId = cfg.activeRewriteModelId
                                    if (provider == null || modelId.isBlank() || (!isLocal && key.isBlank())) {
                                        showStatus("Configure a rewrite model in VoiceFlow Models.", isError = true)
                                        return@launch
                                    }
                                    convertingId = note.id
                                    PhraseRewriteService(app.httpClient).convertToChecklist(
                                        provider = provider,
                                        apiKey = key,
                                        modelId = modelId,
                                        rawNote = note.text,
                                        effort = cfg.rewriteThinkingEffort
                                    ).onSuccess { res ->
                                        if (res.text.isNotBlank()) {
                                            app.scratchpad.updateNote(note.id, res.text)
                                            showStatus("Converted to checklist")
                                        }
                                        app.usageStats.recordCall(
                                            callType = UsageCallType.REWRITE,
                                            modelId = modelId,
                                            inputTokens = res.usage.inputTokens,
                                            outputTokens = res.usage.outputTokens,
                                            audioSeconds = 0.0,
                                            usdToInrRate = cfg.usdToInrRate
                                        )
                                    }.onFailure { err ->
                                        showStatus(err.message ?: "Checklist failed", isError = true)
                                    }
                                    convertingId = null
                                }
                            },
                            onCopy = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = ClipData.newPlainText("VoiceFlow Note", note.text)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                }
                                cm?.setPrimaryClip(clip)
                                showStatus("Copied note")
                            },
                            onDelete = {
                                app.scratchpad.delete(note.id)
                                showStatus("Note deleted")
                            }
                        )
                    }
                }
            }
        }

        // Transient subtle status toast above the floating bottom dock
        AnimatedVisibility(
            visible = statusToast != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = if (activeMic || showTypeSheet) 216.dp else 88.dp)
        ) {
            statusToast?.let { (msg, isErr) ->
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isErr) Color(0xE85C1D24) else Color(0xE8132E24))
                        .border(
                            1.dp,
                            if (isErr) VoiceFlowTokens.ErrorLight.copy(alpha = 0.45f) else VoiceFlowTokens.LiveWsMint.copy(alpha = 0.35f),
                            CircleShape
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = msg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isErr) VoiceFlowTokens.ErrorLight else VoiceFlowTokens.LiveWsMint
                    )
                }
            }
        }

        // Floating Bottom Voice Capture Dock + Frosted Live Voice Sheet / Manual Type Sheet
        // Hidden cleanly while editing an existing note so no blank note opens parallelly above the keyboard.
        AnimatedVisibility(
            visible = editingNoteId == null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Expanded Frosted Live Voice Sheet (Stitch Screen 1)
            AnimatedVisibility(
                visible = activeMic,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXl))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xDC1C202A), Color(0xEB0E1118))
                            )
                        )
                        .border(
                            1.dp,
                            VoiceFlowTokens.SilverAccent.copy(alpha = 0.18f),
                            RoundedCornerShape(VoiceFlowTokens.RadiusXl)
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            micSilencedLive -> VoiceFlowTokens.Warning
                                            micReceiving -> VoiceFlowTokens.LiveWsMint
                                            else -> VoiceFlowTokens.PrimaryLightBlue
                                        }
                                    )
                            )
                            Text(
                                text = liveStatusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (micSilencedLive) VoiceFlowTokens.Warning else VoiceFlowTokens.SilverMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            // Live 5-bar Mic Signal Indicator harmonized with aurora mint-blue
                            val barColor = when {
                                micSilencedLive -> VoiceFlowTokens.Warning
                                micReceiving -> VoiceFlowTokens.LiveWsMint
                                else -> VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.72f)
                            }
                            val level = (liveAmp * 5f).roundToInt().coerceIn(0, 5)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.height(16.dp)
                            ) {
                                val heights = listOf(6.dp, 11.dp, 16.dp, 12.dp, 7.dp)
                                heights.forEachIndexed { idx, h ->
                                    val lit = !micSilencedLive && (idx < level || (micReceiving && idx == 0))
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(if (lit) h else 4.dp)
                                            .clip(CircleShape)
                                            .background(if (lit) barColor else VoiceFlowTokens.SilverSubtle.copy(alpha = 0.35f))
                                    )
                                }
                            }
                        }

                        Text(
                            text = draftText.ifBlank { "Speak your note..." },
                            style = VoiceFlowTokens.MonoSm.copy(fontSize = 13.sp, lineHeight = 20.sp),
                            color = if (draftText.isBlank()) VoiceFlowTokens.SilverSubtle else VoiceFlowTokens.OnSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Optional Manual Type Sheet (only when user taps Type)
            AnimatedVisibility(
                visible = !activeMic && showTypeSheet,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(VoiceFlowTokens.RadiusXl))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xDC1C202A), Color(0xEB0E1118))
                            )
                        )
                        .border(
                            1.dp,
                            VoiceFlowTokens.SilverAccent.copy(alpha = 0.18f),
                            RoundedCornerShape(VoiceFlowTokens.RadiusXl)
                        )
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = typedDraft,
                            onValueChange = { typedDraft = it },
                            placeholder = { Text("Type a quick note...") },
                            minLines = 2,
                            maxLines = 5,
                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusMd),
                            colors = smokedInputColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    showTypeSheet = false
                                    typedDraft = ""
                                }
                            ) {
                                Text("Cancel", color = VoiceFlowTokens.SilverMuted)
                            }
                            Spacer(Modifier.width(6.dp))
                            Button(
                                enabled = typedDraft.trim().isNotEmpty(),
                                onClick = {
                                    val clean = typedDraft.trim()
                                    if (clean.isNotEmpty()) {
                                        val finalNote = if (obsidianEnabled) ObsidianProjectLinkFormatter.formatNote(clean) else clean
                                        app.scratchpad.addNote(finalNote)
                                        typedDraft = ""
                                        showTypeSheet = false
                                        if (obsidianEnabled && !ObsidianProjectLinkFormatter.hasProjectWikilink(finalNote)) {
                                            showStatus("! Missing [[Project]] — tap the red ! to add", isError = true)
                                        } else {
                                            showStatus(if (hasLiveDrive) "Saved · syncing to Drive..." else "Note saved")
                                        }
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Text("Save Note", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Floating Liquid-Glass Dock Capsule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xD6161A24), Color(0xF00A0C12))
                        )
                    )
                    .border(
                        1.dp,
                        VoiceFlowTokens.SilverAccent.copy(alpha = 0.20f),
                        CircleShape
                    )
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Left: Type button
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (showTypeSheet && !activeMic) Color.White.copy(alpha = 0.12f) else Color.Transparent
                        )
                        .clickable {
                            editingNoteId = null
                            if (activeMic) {
                                DictationForegroundService.cancel(context)
                                isDictatingForPad = false
                                sawActiveStateForPad = false
                                DictationBus.externalCaptureActive = false
                                draftText = ""
                                showTypeSheet = true
                            } else {
                                showTypeSheet = !showTypeSheet
                            }
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Keyboard,
                        contentDescription = "Type note",
                        tint = VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Type",
                        style = MaterialTheme.typography.labelLarge,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }

                // Center Hero Pill: Grainy fluid Google-color aurora pill with lung-breathing scale while active
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .graphicsLayer {
                            scaleX = breathScale
                            scaleY = breathScale
                        }
                        .clip(CircleShape)
                        .border(
                            width = 1.dp,
                            color = if (activeMic) {
                                Color.White.copy(alpha = 0.34f)
                            } else {
                                VoiceFlowTokens.SilverAccent.copy(alpha = 0.22f)
                            },
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FluidAuroraPillView(ctx).apply {
                                isClickable = false
                                isFocusable = false
                                setActive(activeMic)
                                setRunning(true)
                            }
                        },
                        update = { view ->
                            view.isClickable = false
                            view.isFocusable = false
                            view.setActive(activeMic)
                            view.setRunning(true)
                        },
                        onRelease = { view ->
                            view.setRunning(false)
                        }
                    )
                    // Top Compose click overlay so AndroidView never intercepts taps
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable {
                                touchWakeTick++
                                if (activeMic) {
                                    if (!DictationBus.isSessionActive()) {
                                        isDictatingForPad = false
                                        sawActiveStateForPad = false
                                        DictationBus.externalCaptureActive = false
                                    } else {
                                        DictationForegroundService.stopAndInsert(context)
                                    }
                                } else {
                                    val hasMic = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasMic) {
                                        beginVoiceNote()
                                    } else {
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = if (activeMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (activeMic) "Stop & Save" else "Speak Note",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Right: Cancel (recording) OR Quick Sync (idle)
                if (activeMic) {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                DictationForegroundService.cancel(context)
                                isDictatingForPad = false
                                sawActiveStateForPad = false
                                DictationBus.externalCaptureActive = false
                                draftText = ""
                                showStatus("Cancelled")
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = VoiceFlowTokens.SilverMuted
                        )
                    }
                } else {
                    IconButton(
                        enabled = !isSyncing,
                        onClick = { syncNow() },
                        modifier = Modifier.size(44.dp)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                strokeWidth = 2.dp,
                                color = VoiceFlowTokens.PrimaryLightBlue
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Sync notes",
                                tint = if (hasLiveDrive || hasLocalFolder) VoiceFlowTokens.LiveWsMint else VoiceFlowTokens.SilverMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
        }

        // OLED dim veil while recording after 15s of inactivity (tap anywhere to brighten without stopping)
        AnimatedVisibility(
            visible = activeMic && isScreenDimmed,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { touchWakeTick++ },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xD80D111A))
                        .border(1.dp, VoiceFlowTokens.SilverAccent.copy(alpha = 0.22f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Screen dimmed · Recording · Tap to brighten",
                        style = MaterialTheme.typography.labelSmall,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenOffModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(
                if (selected) VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.85f)
                else Color.White.copy(alpha = 0.065f)
            )
            .border(
                1.dp,
                if (selected) Color.White.copy(alpha = 0.28f)
                else VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f),
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else VoiceFlowTokens.SilverMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun DriveActionTile(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = VoiceFlowTokens.OnSurface,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusSm))
            .background(Color.White.copy(alpha = 0.065f))
            .border(1.dp, VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f), RoundedCornerShape(VoiceFlowTokens.RadiusSm))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StitchNoteCard(
    note: ScratchpadNote,
    obsidianEnabled: Boolean,
    knownProjects: List<String>,
    isAssigningProject: Boolean,
    projectNameInput: String,
    onToggleAssignProject: () -> Unit,
    onProjectNameInputChange: (String) -> Unit,
    onAssignProject: (String) -> Unit,
    onToggleStar: () -> Unit,
    isEditing: Boolean,
    editingDraft: String,
    isConverting: Boolean,
    onStartEdit: () -> Unit,
    onEditChange: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    onChecklist: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var showCardMenu by remember { mutableStateOf(false) }
    val timeLabel = remember(note.createdEpochMs) {
        formatNoteRelativeTime(note.createdEpochMs)
    }
    val (projectName, noteBody) = remember(note.text) {
        ObsidianProjectLinkFormatter.splitProjectAndBody(note.text)
    }
    val isMissingProject = obsidianEnabled && projectName == null
    val cardBg = if (isEditing) {
        Brush.verticalGradient(listOf(Color(0x22FFFFFF), Color(0x14E2E8F0)))
    } else {
        VoiceFlowTokens.SmokedGlassFillBrush
    }
    val cardBorder = when {
        isEditing -> VoiceFlowTokens.SilverAccent.copy(alpha = 0.34f)
        isMissingProject -> Color(0xFFEF4444).copy(alpha = 0.42f)
        note.starred -> VoiceFlowTokens.Warning.copy(alpha = 0.32f)
        else -> VoiceFlowTokens.SilverAccent.copy(alpha = 0.14f)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VoiceFlowTokens.RadiusLg))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(VoiceFlowTokens.RadiusLg))
            .combinedClickable(
                enabled = !isEditing,
                onClick = onStartEdit,
                onLongClick = { showCardMenu = true }
            )
            .padding(start = 16.dp, top = 10.dp, end = 10.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isEditing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (projectName != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VoiceFlowTokens.GeminiBlueDeep.copy(alpha = 0.24f))
                                .border(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.35f), CircleShape)
                                .clickable(onClick = onToggleAssignProject)
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "[[$projectName]]",
                                style = VoiceFlowTokens.MonoXs.copy(fontWeight = FontWeight.SemiBold),
                                color = VoiceFlowTokens.PrimaryLightBlue
                            )
                        }
                    } else if (isMissingProject) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                                .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.55f), CircleShape)
                                .clickable(onClick = onToggleAssignProject)
                                .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "!",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "Add [[Project]]",
                                style = VoiceFlowTokens.MonoXs.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFFFCA5A5)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = if (note.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (note.starred) "Unstar note" else "Star note",
                        tint = if (note.starred) VoiceFlowTokens.Warning else VoiceFlowTokens.SilverSubtle,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isAssigningProject) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (knownProjects.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            knownProjects.forEach { proj ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(1.dp, VoiceFlowTokens.PrimaryLightBlue.copy(alpha = 0.30f), CircleShape)
                                        .clickable { onAssignProject(proj) }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "[[$proj]]",
                                        style = VoiceFlowTokens.MonoXs,
                                        color = VoiceFlowTokens.PrimaryLightBlue
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = projectNameInput,
                            onValueChange = onProjectNameInputChange,
                            placeholder = { Text("Project name...", fontSize = 12.sp) },
                            singleLine = true,
                            textStyle = VoiceFlowTokens.MonoXs,
                            shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                            colors = smokedInputColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = projectNameInput.trim().isNotEmpty(),
                            onClick = { onAssignProject(projectNameInput) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VoiceFlowTokens.GeminiBlueDeep,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Link", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (isEditing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Editing inline",
                    style = VoiceFlowTokens.MonoXs,
                    color = VoiceFlowTokens.SilverMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = onCancelEdit,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, VoiceFlowTokens.OutlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("Cancel", fontSize = 11.sp, color = VoiceFlowTokens.SilverMuted)
                    }
                    Button(
                        onClick = onSaveEdit,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoiceFlowTokens.SurfaceCardHighest,
                            contentColor = VoiceFlowTokens.OnSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Text("Done", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            OutlinedTextField(
                value = editingDraft,
                onValueChange = onEditChange,
                textStyle = MaterialTheme.typography.bodyMedium,
                minLines = 2,
                maxLines = 8,
                shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                colors = smokedInputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp)
            )
        } else {
            Text(
                text = if (projectName != null) noteBody.ifBlank { "No note body yet." } else note.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp
                ),
                color = if (projectName != null && noteBody.isBlank()) VoiceFlowTokens.SilverSubtle else VoiceFlowTokens.OnSurface,
                modifier = Modifier.padding(end = 6.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = VoiceFlowTokens.SilverSubtle.copy(alpha = 0.8f),
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = timeLabel,
                style = VoiceFlowTokens.MonoXs.copy(fontSize = 11.sp),
                color = VoiceFlowTokens.SilverSubtle,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                enabled = !isConverting,
                onClick = onChecklist,
                modifier = Modifier.size(32.dp)
            ) {
                if (isConverting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.8.dp,
                        color = VoiceFlowTokens.SilverAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = "Convert to checklist",
                        tint = VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy note",
                    tint = VoiceFlowTokens.SilverMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete note",
                    tint = VoiceFlowTokens.SilverMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
    DropdownMenu(
        expanded = showCardMenu,
        onDismissRequest = { showCardMenu = false },
        modifier = Modifier.background(LocalVoiceFlowPalette.current.dialogBackground)
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    if (note.starred) "Unstar Note" else "Star Note",
                    color = VoiceFlowTokens.OnSurface
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (note.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = null,
                    tint = VoiceFlowTokens.Warning
                )
            },
            onClick = {
                showCardMenu = false
                onToggleStar()
            }
        )
        DropdownMenuItem(
            text = { Text("Edit Note", color = VoiceFlowTokens.OnSurface) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = VoiceFlowTokens.SilverMuted
                )
            },
            onClick = {
                showCardMenu = false
                onStartEdit()
            }
        )
        DropdownMenuItem(
            text = { Text("Copy", color = VoiceFlowTokens.OnSurface) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = VoiceFlowTokens.SilverMuted
                )
            },
            onClick = {
                showCardMenu = false
                onCopy()
            }
        )
        DropdownMenuItem(
            text = { Text("Delete", color = VoiceFlowTokens.ErrorLight) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = VoiceFlowTokens.ErrorLight
                )
            },
            onClick = {
                showCardMenu = false
                onDelete()
            }
        )
    }
    }
}

private fun formatNoteRelativeTime(epochMs: Long): String {
    if (epochMs <= 0L) return "Saved"
    val diffMs = (System.currentTimeMillis() - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        else -> SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(epochMs))
    }
}

/**
 * Lightweight zero-allocation grainy fluid Google-color aurora pill surface
 * matching VoiceFlow's keyboard mic pill. Runs continuously even when idle
 * and gently accelerates while recording.
 */
private class FluidAuroraPillView(context: Context) : View(context) {

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false

    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    private var targetActive: Float = 0f
    private var currentActive: Float = 0f
    private var phaseSec: Float = 0f
    private var isRunning: Boolean = false
    private var frameLoopActive: Boolean = false
    private var lastFrameNanos: Long = 0L

    private val agslShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching { RuntimeShader(RadialOrbitView.FLUID_PILL_AGSL) }.getOrNull()
    } else {
        null
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blobMatrix = Matrix()
    private var cachedBevelH: Float = -1f

    private val fallbackBlue = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(AndroidColor.argb(235, 37, 116, 241), AndroidColor.argb(110, 37, 116, 241), AndroidColor.argb(0, 37, 116, 241)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackGreen = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(AndroidColor.argb(220, 22, 167, 93), AndroidColor.argb(105, 22, 167, 93), AndroidColor.argb(0, 22, 167, 93)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackGold = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(AndroidColor.argb(215, 244, 185, 17), AndroidColor.argb(95, 244, 185, 17), AndroidColor.argb(0, 244, 185, 17)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val fallbackViolet = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(AndroidColor.argb(225, 234, 65, 56), AndroidColor.argb(110, 125, 73, 235), AndroidColor.argb(0, 125, 73, 235)),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val sz = 64
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        var seed = 0x517CC1B7L
        val px = IntArray(sz * sz)
        for (i in px.indices) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val lum = ((seed ushr 32) and 0xFFL).toInt()
            px[i] = AndroidColor.argb(255, lum, lum, lum)
        }
        bmp.setPixels(px, 0, sz, 0, 0, sz, sz)
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        alpha = 24
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning || !isAttachedToWindow) {
                frameLoopActive = false
                lastFrameNanos = 0L
                return
            }
            val dt = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.002f, 0.05f)
            }
            lastFrameNanos = frameTimeNanos
            currentActive += (targetActive - currentActive) * (dt * 6f).coerceIn(0f, 1f)
            phaseSec = RadialOrbitView.advanceGradientPhase(phaseSec, dt, currentActive)
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun setActive(active: Boolean) {
        targetActive = if (active) 1f else 0f
    }

    fun setRunning(running: Boolean) {
        isRunning = running
        if (running) ensureLoop() else stopLoop()
    }

    private fun ensureLoop() {
        if (isRunning && isAttachedToWindow && !frameLoopActive) {
            frameLoopActive = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopLoop() {
        if (frameLoopActive) {
            frameLoopActive = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslShader != null) {
            agslShader.setFloatUniform("uSize", w, h)
            agslShader.setFloatUniform("uTime", phaseSec)
            agslShader.setFloatUniform("uActive", currentActive)
            paint.shader = agslShader
            canvas.drawRect(0f, 0f, w, h, paint)
        } else {
            canvas.drawColor(AndroidColor.rgb(9, 12, 24))
            val t = phaseSec
            val r = max(w, h) * 0.72f
            drawBlob(canvas, fallbackBlue, w * 0.5f + sin(t * 0.54).toFloat() * w * 0.35f, h * 0.5f + cos(t * 0.71).toFloat() * h * 0.30f, r)
            drawBlob(canvas, fallbackGreen, w * 0.5f + cos(t * 0.46 + 1.9).toFloat() * w * 0.36f, h * 0.5f + sin(t * 0.63 + 1.1).toFloat() * h * 0.30f, r * 0.94f)
            drawBlob(canvas, fallbackGold, w * 0.5f + sin(t * 0.39 + 3.8).toFloat() * w * 0.32f, h * 0.5f + cos(t * 0.52 + 2.4).toFloat() * h * 0.28f, r * 0.85f)
            drawBlob(canvas, fallbackViolet, w * 0.5f + cos(t * 0.42 + 4.5).toFloat() * w * 0.34f, h * 0.5f + sin(t * 0.59 + 3.1).toFloat() * h * 0.28f, r * 0.88f)
            canvas.drawRect(0f, 0f, w, h, grainPaint)
        }

        // Delicate top liquid-glass sheen for crisp tactile legibility under white label
        if (cachedBevelH != h) {
            cachedBevelH = h
            bevelPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    AndroidColor.argb(66, 255, 255, 255),
                    AndroidColor.argb(10, 255, 255, 255),
                    AndroidColor.argb(56, 4, 6, 14)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bevelPaint)
    }

    private fun drawBlob(canvas: Canvas, shader: RadialGradient, cx: Float, cy: Float, r: Float) {
        blobMatrix.setScale(r, r)
        blobMatrix.postTranslate(cx, cy)
        shader.setLocalMatrix(blobMatrix)
        blobPaint.shader = shader
        canvas.drawCircle(cx, cy, r, blobPaint)
    }
}
