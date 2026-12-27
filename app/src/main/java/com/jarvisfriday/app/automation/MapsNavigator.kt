package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvisfriday.app.model.CommandResult

class MapsNavigator(private val context: Context) {

    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()
        val triggered = lower.contains("rasta dikhao") ||
            lower.contains("directions to") ||
            lower.contains("navigate to") ||
            lower.contains("maps par") ||
            lower.contains("route to") ||
            lower.contains("रास्ता दिखाओ")

        if (!triggered) return null

        val place = rawInput
            .replace(Regex("""(?i)\b(rasta dikhao|rasta|dikhao|directions to|directions|navigate to|navigate|route to|maps par|google maps|open|kholo|ka|ki|ke|to|तक|का|रास्ता दिखाओ)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (place.isBlank()) {
            return CommandResult(
                handled = true,
                reply = "Kahan ka rasta dikhaoon? Jagah ka naam batao."
            )
        }

        val uri = Uri.parse("google.navigation:q=${Uri.encode(place)}")
        val navIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(navIntent)
            CommandResult(
                handled = true,
                reply = "$place ke liye Google Maps navigation start kar diya!",
                launchedExternalApp = true
            )
        } catch (_: Exception) {
            try {
                val web = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(place)}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(web)
                CommandResult(
                    handled = true,
                    reply = "$place ke liye Maps browser mein khol diya!",
                    launchedExternalApp = true
                )
            } catch (_: Exception) {
                CommandResult(handled = true, reply = "Google Maps open nahi ho paaya.")
            }
        }
    }
}
