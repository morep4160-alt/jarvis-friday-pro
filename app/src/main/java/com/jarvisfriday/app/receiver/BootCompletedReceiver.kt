package com.jarvisfriday.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvisfriday.app.data.AppPreferences

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = AppPreferences(context)
            prefs.lastBatteryAlertTag = ""
        }
    }
}
