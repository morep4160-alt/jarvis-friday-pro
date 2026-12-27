package com.jarvisfriday.app.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.model.CommandResult
import java.security.SecureRandom
import java.util.Locale
import kotlin.random.Random

class OfflineUtilityEngine(
    private val context: Context,
    private val prefs: AppPreferences
) {
    private val secureRandom = SecureRandom()

    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()

        // Keep screen on toggle
        if (lower.contains("keep screen on") || lower.contains("screen on rakho") || lower.contains("screen jagao")) {
            val off = lower.contains("off") || lower.contains("band")
            prefs.keepScreenOn = !off
            return CommandResult(
                handled = true,
                reply = if (!off) "Keep Screen On enable kar diya!" else "Keep Screen On disable kar diya.",
                keepScreenOnChanged = !off
            )
        }

        // Coin toss
        if (lower.contains("toss") || lower.contains("coin") || lower.contains("sikka") || lower.contains("सिक्का")) {
            val result = if (Random.nextBoolean()) "HEADS (Chit)" else "TAILS (Pat)"
            return CommandResult(handled = true, reply = "Sikka uchhala... aur aaya: $result!")
        }

        // Dice roll
        if (lower.contains("dice") || lower.contains("pasa") || lower.contains("पासा")) {
            val result = Random.nextInt(1, 7)
            return CommandResult(handled = true, reply = "Pasa phenka... aur aaya: $result!")
        }

        // Strong Password Generator
        if (lower.contains("password") || lower.contains("पासवर्ड")) {
            val lengthMatch = Regex("""(\d{1,2})""").find(lower)
            val length = (lengthMatch?.groupValues?.get(1)?.toIntOrNull() ?: 16).coerceIn(8, 32)
            val password = generatePassword(length)
            copyToClipboard("Password", password)
            return CommandResult(
                handled = true,
                reply = "Strong password generate karke clipboard par copy kar diya: $password"
            )
        }

        // Clipboard Magic
        if (lower.contains("clipboard") || lower.contains("क्लिपबोर्ड")) {
            return handleClipboard(lower)
        }

        // Discount calculator
        if (lower.contains("discount") || lower.contains("chhoot") || lower.contains("छूट")) {
            return handleDiscount(lower)
        }

        // GST calculator
        if (lower.contains("gst")) {
            return handleGst(lower)
        }

        // Simple arithmetic expression (e.g., "250 + 450", "12 * 8")
        handleSimpleMath(lower)?.let { return it }

        return null
    }

    private fun handleDiscount(lower: String): CommandResult {
        val nums = Regex("""\d+(?:\.\d+)?""").findAll(lower).map { it.value.toDouble() }.toList()
        if (nums.size < 2) {
            return CommandResult(handled = true, reply = "Example bolo: '1000 pe 20% discount'.")
        }
        val price = maxOf(nums[0], nums[1])
        val pct = minOf(nums[0], nums[1]).coerceIn(0.0, 100.0)
        val saved = price * (pct / 100.0)
        val finalPrice = price - saved
        return CommandResult(
            handled = true,
            reply = String.format(
                Locale.US,
                "₹%.2f par %.1f%% discount: ₹%.2f ki bachat! Final price = ₹%.2f.",
                price, pct, saved, finalPrice
            )
        )
    }

    private fun handleGst(lower: String): CommandResult {
        val nums = Regex("""\d+(?:\.\d+)?""").findAll(lower).map { it.value.toDouble() }.toList()
        if (nums.isEmpty()) {
            return CommandResult(handled = true, reply = "Example bolo: '5000 pe 18% GST'.")
        }
        val amount = nums[0]
        val rate = if (nums.size >= 2) nums[1] else 18.0
        val gst = amount * (rate / 100.0)
        val total = amount + gst
        return CommandResult(
            handled = true,
            reply = String.format(
                Locale.US,
                "₹%.2f par %.1f%% GST = ₹%.2f. Total payable = ₹%.2f.",
                amount, rate, gst, total
            )
        )
    }

    private fun handleSimpleMath(lower: String): CommandResult? {
        val cleaned = lower
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("into", "*")
            .replace("multiply by", "*")
            .replace("divided by", "/")
            .replace("x", "*")

        val match = Regex("""(-?\d+(?:\.\d+)?)\s*([+\-*/])\s*(-?\d+(?:\.\d+)?)""").find(cleaned)
            ?: return null

        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b != 0.0) a / b else return CommandResult(handled = true, reply = "Zero se divide nahi kar sakte!")
            else -> return null
        }
        val formatted = if (result % 1.0 == 0.0) result.toLong().toString() else String.format(Locale.US, "%.2f", result)
        return CommandResult(handled = true, reply = "Answer hai: $formatted")
    }

    private fun handleClipboard(lower: String): CommandResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val current = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (current.isBlank()) {
            return CommandResult(handled = true, reply = "Clipboard abhi khali hai.")
        }

        return when {
            lower.contains("upper") || lower.contains("capital") -> {
                val res = current.uppercase(Locale.getDefault())
                copyToClipboard("Magic Upper", res)
                CommandResult(handled = true, reply = "Clipboard text UPPERCASE karke copy kar diya!")
            }
            lower.contains("lower") -> {
                val res = current.lowercase(Locale.getDefault())
                copyToClipboard("Magic Lower", res)
                CommandResult(handled = true, reply = "Clipboard text lowercase karke copy kar diya!")
            }
            lower.contains("count") || lower.contains("word") -> {
                val words = current.trim().split(Regex("""\s+""")).count { it.isNotBlank() }
                CommandResult(handled = true, reply = "Clipboard mein $words words aur ${current.length} characters hain.")
            }
            lower.contains("clean") -> {
                val cleaned = current.replace(Regex("""\s+"""), " ").trim()
                copyToClipboard("Magic Clean", cleaned)
                CommandResult(handled = true, reply = "Clipboard ke extra spaces clean karke copy kar diya!")
            }
            else -> {
                val preview = if (current.length > 160) current.take(160) + "..." else current
                CommandResult(handled = true, reply = "Clipboard mein ye hai: $preview")
            }
        }
    }

    private fun generatePassword(length: Int): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%&*_"
        return buildString {
            repeat(length) {
                append(chars[secureRandom.nextInt(chars.length)])
            }
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
