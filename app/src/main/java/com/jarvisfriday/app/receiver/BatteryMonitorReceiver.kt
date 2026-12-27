package com.jarvisfriday.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.service.NotificationHelper
import com.jarvisfriday.app.voice.NeuralVoicePlayer

class BatteryMonitorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
        val prefs = AppPreferences(context)
        if (!prefs.batteryAlertsEnabled) return

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return

        val pct = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val persona = prefs.activePersona
        val lastTag = prefs.lastBatteryAlertTag

        when {
            !isCharging && pct <= 15 && lastTag != "LOW_15" -> {
                prefs.lastBatteryAlertTag = "LOW_15"
                val msg = "Battery sirf $pct% bachi hai! Charger laga lo."
                NotificationHelper.postBatteryAlertNotification(context, "Low Battery ($pct%)", msg)
                speakAlert(context, msg, persona)
            }
            !isCharging && pct in 16..20 && lastTag != "LOW_20" && lastTag != "LOW_15" -> {
                prefs.lastBatteryAlertTag = "LOW_20"
                val msg = "Battery $pct% par aa gayi hai."
                NotificationHelper.postBatteryAlertNotification(context, "Battery Alert ($pct%)", msg)
                speakAlert(context, msg, persona)
            }
            isCharging && pct >= 100 && lastTag != "FULL_100" -> {
                prefs.lastBatteryAlertTag = "FULL_100"
                val msg = "Battery 100% full charge ho gayi hai! Charger nikal sakte ho."
                NotificationHelper.postBatteryAlertNotification(context, "Battery Full (100%)", msg)
                speakAlert(context, msg, persona)
            }
            pct in 25..95 && lastTag.isNotEmpty() -> {
                prefs.lastBatteryAlertTag = ""
            }
        }
    }

    private fun speakAlert(
        context: Context,
        message: String,
        persona: com.jarvisfriday.app.model.Persona
    ) {
        val player = NeuralVoicePlayer(context.applicationContext)
        player.speak(
            text = message,
            persona = persona,
            audioBase64 = null,
            onComplete = { player.destroy() }
        )
    }
}
