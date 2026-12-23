package com.voiceflow.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.inputmethod.InputMethodManager
import com.voiceflow.app.VoiceFlowApp
import com.voiceflow.app.ui.MainActivity

/**
 * Android Quick Settings Tile giving instant 1-tap access to VoiceFlow Keyboard / App
 * with zero AccessibilityService dependency.
 */
class VoiceFlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val imeEnabled = imm?.enabledInputMethodList?.any { it.packageName == packageName } == true
        if (imeEnabled && imm != null) {
            imm.showInputMethodPicker()
        } else {
            val open = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        0,
                        open,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(open)
            }
        }
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val enabled = VoiceFlowApp.instance.settings.current.masterEnabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "VoiceFlow"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = "Voice Keyboard"
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileSync(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, VoiceFlowTileService::class.java)
                )
            }
        }
    }
}
