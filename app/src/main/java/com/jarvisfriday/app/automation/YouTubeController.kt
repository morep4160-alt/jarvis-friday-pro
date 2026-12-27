package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jarvisfriday.app.model.CommandResult

class YouTubeController(private val context: Context) {

    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()

        // Swipe Reels/Shorts controls
        if (isNextReelCommand(lower)) {
            val acc = JarvisAccessibilityService.instance
            val ok = acc?.swipeNextReel() == true
            return CommandResult(
                handled = true,
                reply = if (ok) "Agla reel!" else "Accessibility on karo reel swipe karne ke liye."
            )
        }
        if (isPrevReelCommand(lower)) {
            val acc = JarvisAccessibilityService.instance
            val ok = acc?.swipePreviousReel() == true
            return CommandResult(
                handled = true,
                reply = if (ok) "Pichla reel!" else "Accessibility on karo reel swipe karne ke liye."
            )
        }

        // Recognize reel / reels / real / short / shorts -> open YouTube Shorts directly!
        val isShortsRequest = SHORTS_KEYWORDS.any { Regex("""\b$it\b""").containsMatchIn(lower) } ||
            lower.contains("रील") || lower.contains("शॉर्ट्स")

        if (isShortsRequest) {
            val opened = openYouTubeShorts()
            return CommandResult(
                handled = true,
                reply = if (opened) {
                    "YouTube Shorts chala raha hoon! 'Agla' ya 'Pichla' bol kar swipe kar sakte ho."
                } else {
                    "YouTube Shorts open nahi ho paaya."
                },
                launchedExternalApp = opened
            )
        }

        // YouTube search + auto-tap first result
        val hasYouTube = lower.contains("youtube") || lower.contains("यूट्यूब") || lower.contains("युट्यूब")
        if (!hasYouTube) return null

        val query = extractSearchQuery(rawInput)
        if (query.isBlank()) {
            val opened = openYouTubeHome()
            return CommandResult(
                handled = true,
                reply = if (opened) "YouTube khol diya! Orb active hai." else "YouTube nahi mila.",
                launchedExternalApp = opened
            )
        }

        return searchAndAutoPlay(query)
    }

    private fun openYouTubeShorts(): Boolean {
        val shortsUris = listOf(
            "https://www.youtube.com/shorts",
            "vnd.youtube://shorts"
        )
        for (uriStr in shortsUris) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
                    setPackage("com.google.android.youtube")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return try {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/shorts")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun openYouTubeHome(): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                ?: return false
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun searchAndAutoPlay(query: String): CommandResult {
        return try {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(searchIntent)
            JarvisAccessibilityService.instance?.scheduleAutoTapFirstYouTubeResult(2200L)
            CommandResult(
                handled = true,
                reply = "YouTube par '$query' search kar diya! First result auto-play ho raha hai.",
                launchedExternalApp = true
            )
        } catch (_: Exception) {
            try {
                val encoded = Uri.encode(query)
                val fallback = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                CommandResult(
                    handled = true,
                    reply = "YouTube search '$query' browser mein khol diya!",
                    launchedExternalApp = true
                )
            } catch (_: Exception) {
                CommandResult(
                    handled = true,
                    reply = "YouTube search open nahi ho paaya."
                )
            }
        }
    }

    private fun isNextReelCommand(lower: String): Boolean {
        return lower == "next" || lower == "agla" || lower == "agli" ||
            lower.contains("next reel") || lower.contains("agla reel") ||
            lower.contains("next short") || lower.contains("agla video") ||
            lower.contains("अगला")
    }

    private fun isPrevReelCommand(lower: String): Boolean {
        return lower == "previous" || lower == "prev" || lower == "pichla" || lower == "pichli" ||
            lower.contains("previous reel") || lower.contains("pichla reel") ||
            lower.contains("previous short") || lower.contains("pichla video") ||
            lower.contains("पिछला")
    }

    private fun extractSearchQuery(raw: String): String {
        return raw
            .replace(Regex("""(?i)\b(youtube|par|pe|mein|me|open|kholo|search|karo|play|chalao|chala do|dikhao|video|song|gaana|यूट्यूब|युट्यूब|सर्च|चलाओ|दिखाओ)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    companion object {
        private val SHORTS_KEYWORDS = listOf("reel", "reels", "real", "short", "shorts")
    }
}
