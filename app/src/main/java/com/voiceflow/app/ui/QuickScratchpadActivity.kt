package com.voiceflow.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.voiceflow.app.R
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.RefinementStyle
import com.voiceflow.app.data.ScratchpadNote
import com.voiceflow.app.data.UsageCallType
import com.voiceflow.app.provider.PhraseRewriteService
import com.voiceflow.app.service.DictationBus
import com.voiceflow.app.service.DictationForegroundService
import com.voiceflow.app.service.DictationState
import com.voiceflow.app.service.LiveBoxCommand
import com.voiceflow.app.sync.GoogleDriveSyncManager
import com.voiceflow.app.sync.LocalFolderSyncManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Instant one-tap Quick Scratchpad activity launched from the Home Screen shortcut.
 * - Auto-starts listening immediately on launch (zero extra clicks!).
 * - Stopping dictation auto-saves the note straight into encrypted `ScratchpadStore`
 *   and triggers real-time Local/Obsidian folder + Google Drive file sync automatically.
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
                return "Long-press the VoiceFlow app icon to drag Scratchpad to your home screen."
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
                "Long-press the VoiceFlow app icon to drag Scratchpad to your home screen."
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
    var isDictatingForPad by remember { mutableStateOf(false) }
    var didAutoStart by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var convertingId by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var liveAmp by remember { mutableStateOf(0f) }
    var micReceiving by remember { mutableStateOf(false) }
    var micSilencedLive by remember { mutableStateOf(false) }

    fun beginVoiceNote() {
        if (DictationBus.isSessionActive()) return
        DictationBus.externalCaptureActive = true
        isDictatingForPad = true
        draftText = ""
        statusText = "Connecting to ${config.activeVoiceModelId.ifBlank { "model" }}..." to false
        val started = DictationForegroundService.startDictation(context, RefinementStyle.NONE)
        if (!started) {
            isDictatingForPad = false
            DictationBus.externalCaptureActive = false
            val msg = (DictationBus.state.value as? DictationState.Feedback)?.message
                ?: "Could not start dictation"
            statusText = msg to true
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginVoiceNote()
        } else {
            statusText = "Grant Microphone permission to auto-record notes." to true
        }
    }

    // Auto-start listening immediately when Quick Scratchpad opens!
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
                    DictationBus.externalCaptureActive = false
                    val clean = cmd.text.trim()
                    if (clean.isNotEmpty()) {
                        app.scratchpad.addNote(clean)
                        draftText = ""
                        statusText = "Note saved & syncing..." to false
                    } else {
                        statusText = "No speech detected — tap Speak to try again." to false
                    }
                }
                is LiveBoxCommand.RevertBaseline -> {
                    isDictatingForPad = false
                    DictationBus.externalCaptureActive = false
                    statusText = "No speech detected." to false
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(dictationState) {
        if (dictationState is DictationState.Feedback && isDictatingForPad) {
            val fb = dictationState as DictationState.Feedback
            if (fb.isError) {
                isDictatingForPad = false
                DictationBus.externalCaptureActive = false
                statusText = fb.message to true
            }
        }
    }

    val activeMic = isDictatingForPad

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

    val activeModelLabel = config.activeVoiceModelId.ifBlank { "No model selected" }
    val micButtonLabel = when {
        !activeMic -> "Speak a New Note"
        dictationState is DictationState.Connecting -> "Connecting to $activeModelLabel…"
        dictationState is DictationState.Processing -> (dictationState as DictationState.Processing).statusLabel
        dictationState is DictationState.Listening -> {
            val st = dictationState as DictationState.Listening
            when {
                st.micSilenced -> "⚠ Mic receiving silence — check mic / Bluetooth"
                !st.supportsLiveInterim -> "Recording ($activeModelLabel) · Tap to Stop & Save"
                else -> "Listening… Tap to Stop & Save Note"
            }
        }
        else -> "Listening… Tap to Stop & Save Note"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidAmbientBackdrop(enabled = true)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Scratchpad",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VoiceFlowTokens.OnSurface
                    )
                    Text(
                        text = "${notes.size} encrypted note${if (notes.size == 1) "" else "s"} · $activeModelLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoiceFlowTokens.SilverMuted
                    )
                }
                IconButton(
                    onClick = {
                        val msg = QuickScratchpadActivity.pinScratchpadShortcut(context)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pin to Home Screen",
                        tint = VoiceFlowTokens.PrimaryLightBlue
                    )
                }
                IconButton(
                    enabled = !isSyncing,
                    onClick = {
                        scope.launch {
                            isSyncing = true
                            val parts = mutableListOf<String>()
                            if (config.localSyncFolderUri.isNotBlank()) {
                                LocalFolderSyncManager.syncScratchpadNow(context)
                                    .onSuccess { parts.add("Folder synced") }
                                    .onFailure { parts.add(it.message ?: "Folder sync failed") }
                            }
                            if (config.liveSyncFileUri.isNotBlank()) {
                                LocalFolderSyncManager.syncScratchpadToLinkedFile(context)
                                    .onSuccess { parts.add("Drive file synced") }
                                    .onFailure { parts.add(it.message ?: "Drive file failed") }
                            }
                            if (config.googleDriveConnected) {
                                GoogleDriveSyncManager.silentSyncScratchpad(context)
                                    .onSuccess { parts.add("Drive synced") }
                                    .onFailure { parts.add(it.message ?: "Drive sync failed") }
                            }
                            isSyncing = false
                            statusText = if (parts.isEmpty()) {
                                "Link a folder or live Drive file in Settings." to false
                            } else {
                                parts.joinToString(" · ") to false
                            }
                        }
                    }
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VoiceFlowTokens.PrimaryLightBlue
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = "Sync now",
                            tint = VoiceFlowTokens.SilverAccent
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = VoiceFlowTokens.SilverMuted
                    )
                }
            }

            // Capture Card (Auto-listens on launch + 1-tap Stop & Save!)
            SmokedGlassSurface(
                cornerRadius = VoiceFlowTokens.RadiusXl,
                contentPadding = 14.dp
            ) {
                // Big 1-tap Speak / Stop & Save button
                Button(
                    onClick = {
                        if (activeMic) {
                            statusText = "Saving note..." to false
                            DictationForegroundService.stopAndInsert(context)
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
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusMd),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (activeMic) Color(0xFFB91C1C) else VoiceFlowTokens.GeminiBlueDeep,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (activeMic) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = micButtonLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (activeMic) {
                    Spacer(Modifier.height(8.dp))
                    val barColor = when {
                        micSilencedLive -> Color(0xFFFBBF24)
                        micReceiving -> VoiceFlowTokens.LiveWsMint
                        else -> VoiceFlowTokens.SilverSubtle
                    }
                    val level = (liveAmp * 5f).roundToInt().coerceIn(0, 5)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = when {
                                micSilencedLive -> "⚠ No mic audio"
                                micReceiving -> "Mic active"
                                else -> "Waiting for audio..."
                            },
                            fontSize = 11.sp,
                            color = barColor,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.weight(1f))
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.height(14.dp)
                        ) {
                            val heights = listOf(4.dp, 7.dp, 12.dp, 9.dp, 5.dp)
                            heights.forEachIndexed { idx, h ->
                                val lit = !micSilencedLive && (idx < level || (micReceiving && idx == 0))
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(if (lit) h else 3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (lit) barColor else VoiceFlowTokens.SilverSubtle.copy(alpha = 0.35f))
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = {
                        Text(if (activeMic) "Words appear live here..." else "Or type a note manually...")
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                    colors = smokedInputColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!activeMic && draftText.trim().isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val clean = draftText.trim()
                            if (clean.isNotEmpty()) {
                                app.scratchpad.addNote(clean)
                                draftText = ""
                                statusText = "Saved & auto-syncing..." to false
                            }
                        },
                        shape = RoundedCornerShape(VoiceFlowTokens.RadiusSm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VoiceFlowTokens.Success,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Typed Note", style = MaterialTheme.typography.labelSmall)
                    }
                }

                statusText?.let { (msg, isErr) ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = msg,
                        fontSize = 11.sp,
                        color = if (isErr) VoiceFlowTokens.ErrorLight else VoiceFlowTokens.LiveWsMint
                    )
                }
            }

            // Sync badges line
            val syncSummary = buildString {
                if (config.localSyncFolderUri.isNotBlank()) {
                    append("Folder: ${config.localSyncFolderLabel.ifBlank { "Linked" }}")
                } else {
                    append("Folder: Off")
                }
                append("  ·  ")
                when {
                    config.liveSyncFileUri.isNotBlank() -> append("Drive File: Live")
                    config.googleDriveConnected -> append(if (config.googleDriveAutoSync) "Drive: Auto" else "Drive: Manual")
                    else -> append("Drive: Off")
                }
            }
            Text(
                text = syncSummary,
                fontSize = 11.sp,
                color = VoiceFlowTokens.SilverMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // Notes List
            if (notes.isEmpty()) {
                SmokedGlassSubBox(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = VoiceFlowTokens.RadiusMd
                ) {
                    Text(
                        text = "No notes yet. Just start speaking — tap Stop & Save when finished.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(notes, key = { it.id }) { note ->
                        ScratchpadNoteRow(
                            note = note,
                            isConverting = convertingId == note.id,
                            onChecklist = {
                                scope.launch {
                                    val cfg = app.settings.current
                                    val provider = cfg.activeRewriteProvider()
                                    val isLocal = provider?.type == ApiProviderType.LOCAL_ON_DEVICE
                                    val key = provider?.let { app.keyStore.getApiKey(it.id) }.orEmpty()
                                    val modelId = cfg.activeRewriteModelId
                                    if (provider == null || modelId.isBlank() || (!isLocal && key.isBlank())) {
                                        statusText = "Configure a rewrite model in VoiceFlow Models." to true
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
                                        statusText = (err.message ?: "Checklist failed") to true
                                    }
                                    convertingId = null
                                }
                            },
                            onCopy = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = ClipData.newPlainText("VoiceFlow Scratchpad", note.text)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                }
                                cm?.setPrimaryClip(clip)
                                statusText = "Copied note" to false
                            },
                            onDelete = { app.scratchpad.delete(note.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScratchpadNoteRow(
    note: ScratchpadNote,
    isConverting: Boolean,
    onChecklist: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit
) {
    val timeLabel = remember(note.createdEpochMs) {
        if (note.createdEpochMs > 0L) {
            SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(note.createdEpochMs))
        } else {
            ""
        }
    }
    SmokedGlassSubBox(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = VoiceFlowTokens.RadiusMd
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, end = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = note.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = VoiceFlowTokens.OnSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = timeLabel,
                    fontSize = 10.sp,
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
                            color = VoiceFlowTokens.Warning
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = "Convert to checklist",
                            tint = VoiceFlowTokens.Warning,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy",
                        tint = VoiceFlowTokens.SilverMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete",
                        tint = VoiceFlowTokens.ErrorLight,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
