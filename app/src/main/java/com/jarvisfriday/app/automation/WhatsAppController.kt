package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvisfriday.app.model.CommandResult
import com.jarvisfriday.app.model.PendingConfirmation
import java.net.URLEncoder

class WhatsAppController(private val context: Context) {

    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()
        val acc = JarvisAccessibilityService.instance
        val inWhatsApp = acc?.isWhatsAppInForeground() == true

        val hasWhatsAppKeyword = lower.contains("whatsapp") ||
            lower.contains("व्हाट्सएप") ||
            lower.contains("वाट्सएप")

        val hasSendIntent = lower.contains("send") ||
            lower.contains("bhejo") ||
            lower.contains("bhej do") ||
            lower.contains("likho") ||
            lower.contains("message") ||
            lower.contains("msg") ||
            lower.contains("भेजो") ||
            lower.contains("लिखो")

        if (!hasWhatsAppKeyword && !(inWhatsApp && hasSendIntent)) {
            return null
        }

        val messageText = extractMessageText(rawInput)
        if (messageText.isBlank()) {
            val opened = openWhatsAppApp()
            return if (opened) {
                CommandResult(
                    handled = true,
                    reply = "WhatsApp khol diya! Ab batao kya message bhejna hai?",
                    launchedExternalApp = true
                )
            } else {
                CommandResult(
                    handled = true,
                    reply = "WhatsApp is phone mein installed nahi mila."
                )
            }
        }

        // Case 1: Already inside WhatsApp -> type text into active chat, ALWAYS ask confirmation before tapping Send
        if (inWhatsApp && acc != null) {
            val typed = acc.typeInFocusedField(messageText)
            return if (typed) {
                CommandResult(
                    handled = true,
                    reply = "Maine '$messageText' type kar diya hai. Kya main Send button daba doon? (Haan ya Nahi bolo)",
                    pendingConfirmation = PendingConfirmation(
                        type = CONFIRM_WHATSAPP_SEND,
                        description = "WhatsApp message bhejna: $messageText",
                        payload = messageText
                    )
                )
            } else {
                CommandResult(
                    handled = true,
                    reply = "Chat box nahi mila. Pehle chat open karo, phir main '$messageText' type karke confirmation maangunga."
                )
            }
        }

        // Case 2: External send via WhatsApp share intent (keeps confirmation before Accessibility Send)
        return try {
            val encoded = URLEncoder.encode(messageText, "UTF-8")
            val shareIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?text=$encoded")).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(shareIntent)
            CommandResult(
                handled = true,
                reply = "WhatsApp mein '$messageText' ready hai! Contact choose karo aur bolo 'haan bhej do' to Send tap karne ke liye.",
                launchedExternalApp = true,
                pendingConfirmation = PendingConfirmation(
                    type = CONFIRM_WHATSAPP_SEND,
                    description = "WhatsApp Send confirm: $messageText",
                    payload = messageText
                )
            )
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage("com.whatsapp")
                putExtra(Intent.EXTRA_TEXT, messageText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(fallback)
                CommandResult(
                    handled = true,
                    reply = "WhatsApp share open kar diya message '$messageText' ke saath. Send karne se pehle confirmation dena!",
                    launchedExternalApp = true,
                    pendingConfirmation = PendingConfirmation(
                        type = CONFIRM_WHATSAPP_SEND,
                        description = "WhatsApp Send confirm: $messageText",
                        payload = messageText
                    )
                )
            } catch (_: Exception) {
                CommandResult(
                    handled = true,
                    reply = "WhatsApp launch nahi ho paaya. Kya app installed hai?"
                )
            }
        }
    }

    fun executeConfirmedSend(): CommandResult {
        val acc = JarvisAccessibilityService.instance
        if (acc == null) {
            return CommandResult(
                handled = true,
                reply = "Accessibility service on nahi hai, isliye Send button khud tap kar do."
            )
        }
        val sent = acc.clickWhatsAppSendButton()
        return CommandResult(
            handled = true,
            reply = if (sent) "Message bhej diya!" else "Send button screen par nahi mila, ek baar manually check kar lo."
        )
    }

    private fun openWhatsAppApp(): Boolean {
        val pkgs = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in pkgs) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return true
            }
        }
        return false
    }

    private fun extractMessageText(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)\b(whatsapp|par|pe|mein|me|ko|send|bhejo|bhej do|message|msg|likho|type|karo|kar do|व्हाट्सएप|वाट्सएप|भेजो|लिखो)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned
    }

    companion object {
        const val CONFIRM_WHATSAPP_SEND = "WHATSAPP_SEND"
    }
}
