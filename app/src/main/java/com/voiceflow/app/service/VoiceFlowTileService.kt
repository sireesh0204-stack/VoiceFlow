package com.voiceflow.app.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.voiceflow.app.VoiceFlowApp

/**
 * Android Quick Settings Tile allowing instant 1-tap re-enable/pause of the VoiceFlow
 * floating 3D pill from any app (especially handy right after dragging the pill to ×).
 */
class VoiceFlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val settings = VoiceFlowApp.instance.settings
        val nextEnabled = !settings.current.masterEnabled
        settings.setMasterEnabled(nextEnabled)
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val enabled = VoiceFlowApp.instance.settings.current.masterEnabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "VoiceFlow"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (enabled) "Floating pill on" else "Paused"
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
