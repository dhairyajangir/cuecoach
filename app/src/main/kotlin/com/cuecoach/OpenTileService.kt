package com.cuecoach

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** The Quick Settings tile. Toggles the overlay when active, otherwise opens CueCoach. */
class OpenTileService : TileService() {
    override fun onStartListening() {
        syncTile()
    }

    override fun onClick() {
        if (OverlayService.isRunning) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_TOGGLE))
            syncTile()
            return
        }
        if (isLocked) unlockAndRun { open() } else open()
    }

    private fun syncTile() {
        val prefs = OverlayPrefs(this)
        qsTile?.apply {
            state = if (OverlayService.isRunning && prefs.enabled) {
                Tile.STATE_ACTIVE
            } else {
                Tile.STATE_INACTIVE
            }
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
