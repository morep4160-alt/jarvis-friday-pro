package com.jarvisfriday.app.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.model.CommandResult

class EmergencyController(
    private val context: Context,
    private val prefs: AppPreferences
) {
    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()
        val triggered = lower.contains("emergency") ||
            lower.contains("sos") ||
            lower.contains("bachao") ||
            lower.contains("help me call") ||
            lower.contains("112 call") ||
            lower.contains("बचाओ") ||
            lower.contains("इमरजेंसी")

        if (!triggered) return null

        val number = prefs.emergencyContact.ifBlank { "112" }
        val hasCallPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:$number")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            CommandResult(
                handled = true,
                reply = if (number == "112") {
                    "Emergency Mode ON! 112 dial kar raha hoon. Safe raho!"
                } else {
                    "Emergency Mode ON! Aapke saved emergency contact ($number) par call laga raha hoon!"
                },
                launchedExternalApp = true
            )
        } catch (_: Exception) {
            CommandResult(
                handled = true,
                reply = "Emergency dialer open nahi ho paaya. Turant 112 call karo."
            )
        }
    }
}
