package com.jarvisfriday.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.jarvisfriday.app.R
import com.jarvisfriday.app.model.AssistantState
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.ui.MainActivity

object NotificationHelper {
    const val CHANNEL_ORB_SERVICE = "jarvis_friday_orb_channel"
    const val CHANNEL_BATTERY_ALERTS = "jarvis_friday_battery_channel"
    const val NOTIFICATION_ID_ORB = 1001
    const val NOTIFICATION_ID_BATTERY = 1002

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val orbChannel = NotificationChannel(
                CHANNEL_ORB_SERVICE,
                "Jarvis & Friday Edge Orb",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Jarvis & Friday floating orb and hands-free voice ready."
                setShowBadge(false)
            }

            val batteryChannel = NotificationChannel(
                CHANNEL_BATTERY_ALERTS,
                "Battery Voice Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when battery is low or fully charged."
            }

            nm.createNotificationChannel(orbChannel)
            nm.createNotificationChannel(batteryChannel)
        }
    }

    fun buildOrbNotification(
        context: Context,
        persona: Persona,
        state: AssistantState,
        handsFreeOn: Boolean = true,
        phoneControlOn: Boolean = true
    ): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleHfIntent = Intent(context, FloatingJarvisService::class.java).apply {
            action = FloatingJarvisService.ACTION_TOGGLE_HANDS_FREE
        }
        val toggleHfPending = PendingIntent.getService(
            context,
            2,
            toggleHfIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, FloatingJarvisService::class.java).apply {
            action = FloatingJarvisService.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hfLabel = if (handsFreeOn) "Hands-Free: ON" else "Hands-Free: OFF"
        val pcBadge = if (phoneControlOn) "Control: ON" else "Control: OFF"
        val title = if (state == AssistantState.LISTENING || (handsFreeOn && state == AssistantState.IDLE)) {
            "Jarvis & Friday • Listening"
        } else {
            "Jarvis & Friday • ${state.label}"
        }
        val subtitle = "$pcBadge • Say '${persona.displayName}' or tap orb"

        return NotificationCompat.Builder(context, CHANNEL_ORB_SERVICE)
            .setSmallIcon(R.drawable.ic_orb_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, hfLabel, toggleHfPending)
            .addAction(0, "Close Orb", stopPending)
            .build()
    }

    fun postBatteryAlertNotification(context: Context, title: String, message: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_BATTERY_ALERTS)
            .setSmallIcon(R.drawable.ic_orb_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(NOTIFICATION_ID_BATTERY, notification)
    }
}
