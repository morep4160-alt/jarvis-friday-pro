package com.jarvisfriday.app.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jarvisfriday.app.service.FloatingJarvisService
import com.jarvisfriday.app.ui.MainActivity

class JarvisQuickSettingsTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = if (FloatingJarvisService.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "Jarvis & Friday"
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (Settings.canDrawOverlays(this)) {
            val serviceIntent = Intent(this, FloatingJarvisService::class.java).apply {
                action = if (FloatingJarvisService.isRunning) {
                    FloatingJarvisService.ACTION_WAKE_LISTEN
                } else {
                    FloatingJarvisService.ACTION_START_AND_LISTEN
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            qsTile?.apply {
                state = Tile.STATE_ACTIVE
                updateTile()
            }
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(MainActivity.EXTRA_START_VOICE, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    2001,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}
