package com.voiceflow.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.Identity
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.data.VoiceFlowBackupSerializer
import com.voiceflow.app.sync.GoogleDriveSyncManager
import com.voiceflow.app.sync.LocalFolderSyncManager
import kotlinx.coroutines.launch

data class PermissionStatusSnapshot(
    val hasMicrophone: Boolean = false,
    val hasImeEnabled: Boolean = false,
    val hasNotifications: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false
) {
    val allCoreGranted: Boolean
        get() = hasMicrophone && hasImeEnabled
}

class MainActivity : ComponentActivity() {

    private enum class PendingDriveAction {
        CONNECT,
        SYNC,
        BACKUP,
        RESTORE
    }

    private var permissionSnapshot by mutableStateOf(PermissionStatusSnapshot())
    private var openTabRequest by mutableStateOf<String?>(null)
    private var syncStatusFeedback by mutableStateOf<Pair<String, Boolean>?>(null)
    private var pendingDriveAction: PendingDriveAction = PendingDriveAction.CONNECT

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissions() }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshPermissions() }

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            contentResolver.takePersistableUriPermission(uri, flags)
        }
        val label = DocumentFile.fromTreeUri(this, uri)?.name?.takeIf { it.isNotBlank() } ?: "Selected Folder"
        VoiceFlowApp.instance.settings.setLocalSyncFolder(uri.toString(), label)
        lifecycleScope.launch {
            LocalFolderSyncManager.syncScratchpadNow(this@MainActivity)
                .onSuccess { syncStatusFeedback = it to false }
                .onFailure { syncStatusFeedback = (it.message ?: "Folder sync failed") to true }
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            LocalFolderSyncManager.exportBackupToUri(this@MainActivity, uri)
                .onSuccess { syncStatusFeedback = it to false }
                .onFailure { syncStatusFeedback = (it.message ?: "Export failed") to true }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            LocalFolderSyncManager.importBackupFromUri(this@MainActivity, uri)
                .onSuccess { syncStatusFeedback = it to false }
                .onFailure { syncStatusFeedback = (it.message ?: "Import failed") to true }
        }
    }

    private val linkLiveSyncFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            contentResolver.takePersistableUriPermission(uri, flags)
        }
        val label = DocumentFile.fromSingleUri(this, uri)?.name?.takeIf { it.isNotBlank() }
            ?: VoiceFlowBackupSerializer.SCRATCHPAD_MD_FILENAME
        VoiceFlowApp.instance.settings.setLiveSyncFile(uri.toString(), label)
        lifecycleScope.launch {
            LocalFolderSyncManager.syncScratchpadToLinkedFile(this@MainActivity)
                .onSuccess { syncStatusFeedback = "Linked live file: $it" to false }
                .onFailure { syncStatusFeedback = (it.message ?: "Live file sync failed") to true }
        }
    }

    private val driveAuthLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode != Activity.RESULT_OK || activityResult.data == null) {
            syncStatusFeedback = "Google Drive sign-in cancelled." to true
            return@registerForActivityResult
        }
        runCatching {
            val authResult = Identity.getAuthorizationClient(this)
                .getAuthorizationResultFromIntent(activityResult.data!!)
            val token = authResult.accessToken?.takeIf { it.isNotBlank() }
                ?: error("No access token returned by Google.")
            VoiceFlowApp.instance.settings.setGoogleDriveConnected(true)
            executeDriveAction(pendingDriveAction, token)
        }.onFailure { err ->
            syncStatusFeedback = (err.message ?: "Google Drive authorization failed.") to true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent screenshots, screen recording, and Recents previews from capturing API keys or history
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        requestHighestRefreshRate()
        refreshPermissions()
        openTabRequest = intent?.getStringExtra(EXTRA_OPEN_TAB)

        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        refreshPermissions()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val appConfig by VoiceFlowApp.instance.settings.config.collectAsState()
            VoiceFlowTheme(themeMode = appConfig.appThemeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = LocalVoiceFlowPalette.current.canvasBase
                ) {
                    VoiceFlowScreen(
                        app = VoiceFlowApp.instance,
                        permissions = permissionSnapshot,
                        initialTabRequest = openTabRequest,
                        onConsumeTabRequest = { openTabRequest = null },
                        onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestKeyboard = { openInputMethodSettings() },
                        onSwitchKeyboard = {
                            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            imm?.showInputMethodPicker()
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onRequestBatteryUnrestricted = { openAppBatteryInfoSettings() },
                        syncStatusFeedback = syncStatusFeedback,
                        onConsumeSyncFeedback = { syncStatusFeedback = null },
                        onOpenQuickScratchpad = {
                            startActivity(Intent(this@MainActivity, QuickScratchpadActivity::class.java))
                        },
                        onPinScratchpadShortcut = {
                            syncStatusFeedback = QuickScratchpadActivity.pinScratchpadShortcut(this@MainActivity) to false
                        },
                        onPickLocalSyncFolder = {
                            runCatching { folderPickerLauncher.launch(null) }
                                .onFailure { syncStatusFeedback = "Could not open folder picker." to true }
                        },
                        onSyncLocalFolderNow = {
                            lifecycleScope.launch {
                                LocalFolderSyncManager.syncScratchpadNow(this@MainActivity)
                                    .onSuccess { syncStatusFeedback = it to false }
                                    .onFailure { syncStatusFeedback = (it.message ?: "Folder sync failed") to true }
                            }
                        },
                        onConnectGoogleDrive = { requestDriveAction(PendingDriveAction.CONNECT) },
                        onSyncGoogleDriveNow = { requestDriveAction(PendingDriveAction.SYNC) },
                        onBackupGoogleDrive = { requestDriveAction(PendingDriveAction.BACKUP) },
                        onRestoreGoogleDrive = { requestDriveAction(PendingDriveAction.RESTORE) },
                        onExportBackupFile = {
                            runCatching {
                                exportBackupLauncher.launch(VoiceFlowBackupSerializer.FULL_BACKUP_JSON_FILENAME)
                            }.onFailure { syncStatusFeedback = "Could not open file saver." to true }
                        },
                        onImportBackupFile = {
                            runCatching {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }.onFailure { syncStatusFeedback = "Could not open file picker." to true }
                        },
                        onLinkLiveSyncFile = {
                            runCatching {
                                linkLiveSyncFileLauncher.launch(VoiceFlowBackupSerializer.SCRATCHPAD_MD_FILENAME)
                            }.onFailure { syncStatusFeedback = "Could not open file picker." to true }
                        },
                        onSyncLiveFileNow = {
                            lifecycleScope.launch {
                                LocalFolderSyncManager.syncScratchpadToLinkedFile(this@MainActivity)
                                    .onSuccess { syncStatusFeedback = it to false }
                                    .onFailure { syncStatusFeedback = (it.message ?: "Live file sync failed") to true }
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openTabRequest = intent.getStringExtra(EXTRA_OPEN_TAB)
    }

    private fun requestHighestRefreshRate() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = bestMode.modeId
                preferredRefreshRate = bestMode.refreshRate
            }
        }
    }

    private fun refreshPermissions() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(packageName)

        permissionSnapshot = PermissionStatusSnapshot(
            hasMicrophone = hasMic,
            hasImeEnabled = isVoiceFlowImeEnabled(),
            hasNotifications = hasNotifications,
            isIgnoringBatteryOptimizations = ignoringBattery
        )
    }

    private fun isVoiceFlowImeEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }

    private fun openInputMethodSettings() {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
        runCatching { startActivity(intent) }
    }

    private fun requestDriveAction(action: PendingDriveAction) {
        pendingDriveAction = action
        lifecycleScope.launch {
            val result = GoogleDriveSyncManager.authorize(this@MainActivity)
            result.onSuccess { auth ->
                if (auth.hasResolution() && auth.pendingIntent != null) {
                    val req = IntentSenderRequest.Builder(auth.pendingIntent!!.intentSender).build()
                    runCatching { driveAuthLauncher.launch(req) }
                        .onFailure { syncStatusFeedback = "Could not launch Google sign-in." to true }
                } else {
                    val token = auth.accessToken
                    if (token.isNullOrBlank()) {
                        syncStatusFeedback = "Google Drive OAuth not configured for this build yet. Use Export/Import Backup or Folder Sync." to true
                    } else {
                        VoiceFlowApp.instance.settings.setGoogleDriveConnected(true)
                        executeDriveAction(action, token)
                    }
                }
            }.onFailure { err ->
                val rawMsg = err.message.orEmpty()
                val friendly = if (rawMsg.contains("10:") || rawMsg.contains("DEVELOPER_ERROR", ignoreCase = true) || rawMsg.contains("10")) {
                    "Direct Drive OAuth requires 1-time Google Cloud Android Client ID setup (copy Package & SHA-1 below). Meanwhile, use 'Link Live Drive File' or 'Backup to Drive' — both work immediately!"
                } else {
                    "Drive OAuth unavailable (${rawMsg.ifBlank { "setup needed" }}). Use 'Link Live Drive File' or 'Backup to Drive' right above — both work with Google Drive right now!"
                }
                syncStatusFeedback = friendly to true
            }
        }
    }

    private fun executeDriveAction(action: PendingDriveAction, accessToken: String) {
        lifecycleScope.launch {
            val outcome = when (action) {
                PendingDriveAction.CONNECT -> {
                    VoiceFlowApp.instance.settings.setGoogleDriveConnected(true)
                    Result.success("Google Drive connected! You can now enable Auto-sync or tap Backup.")
                }
                PendingDriveAction.SYNC -> GoogleDriveSyncManager.syncScratchpadToDrive(accessToken)
                PendingDriveAction.BACKUP -> GoogleDriveSyncManager.backupAllToDrive(accessToken)
                PendingDriveAction.RESTORE -> GoogleDriveSyncManager.restoreAllFromDrive(accessToken)
            }
            outcome.onSuccess { syncStatusFeedback = it to false }
                .onFailure { syncStatusFeedback = (it.message ?: "Google Drive action failed.") to true }
        }
    }

    private fun openAppBatteryInfoSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_SETTINGS_SNIPPETS = "SETTINGS_SNIPPETS"
    }
}
