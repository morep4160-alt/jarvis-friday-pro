package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import com.jarvisfriday.app.model.InstalledApp

class AppScanner(private val context: Context) {

    fun scanInstalledApps(forceRefresh: Boolean = false): List<InstalledApp> {
        return InstalledAppRegistry.getAllApps(context, forceRefresh)
    }

    fun findBestMatch(rawQuery: String, minScore: Double = DEFAULT_MIN_SCORE): InstalledApp? {
        return findBestMatchWithScore(rawQuery, minScore)?.first
    }

    fun findBestMatchWithScore(rawQuery: String, minScore: Double = DEFAULT_MIN_SCORE): Pair<InstalledApp, Double>? {
        val resolved = DevanagariAliases.resolveAliasQuery(rawQuery)
        val cleanedQuery = FuzzyMatcher.stripAppNoise(rawQuery)
        val effectiveQuery = if (resolved != rawQuery.lowercase().trim()) resolved else cleanedQuery.ifBlank { rawQuery }
        if (FuzzyMatcher.normalizeBasic(effectiveQuery).isBlank()) return null

        val initialMatch = findBestInList(scanInstalledApps(forceRefresh = false), rawQuery, effectiveQuery, minScore)
        if (initialMatch != null) return initialMatch

        // Auto-refresh immediately in case a new app was just downloaded from Play Store
        return findBestInList(scanInstalledApps(forceRefresh = true), rawQuery, effectiveQuery, minScore)
    }

    private fun findBestInList(
        apps: List<InstalledApp>,
        rawQuery: String,
        effectiveQuery: String,
        minScore: Double
    ): Pair<InstalledApp, Double>? {
        if (apps.isEmpty()) return null
        var bestApp: InstalledApp? = null
        var bestScore = 0.0

        for (app in apps) {
            val scoreRaw = FuzzyMatcher.scoreAppMatch(rawQuery, app.appName, app.packageName, app.aliases)
            val scoreEff = FuzzyMatcher.scoreAppMatch(effectiveQuery, app.appName, app.packageName, app.aliases)
            val score = maxOf(scoreRaw, scoreEff)
            if (score > bestScore && score >= minScore) {
                bestScore = score
                bestApp = app
            }
        }
        return bestApp?.let { it to bestScore }
    }

    fun launchApp(app: InstalledApp): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchByName(rawQuery: String, minScore: Double = DEFAULT_MIN_SCORE): InstalledApp? {
        // 1. Check built-in system app fallbacks FIRST for Camera / Settings / Phone / Files / Gallery
        val canonical = DevanagariAliases.resolveAliasQuery(CommandVerbSanitizer.stripActionVerbs(rawQuery).ifBlank { rawQuery })
        val systemFallback = tryLaunchBuiltInSystemApp(canonical)
        if (systemFallback != null) {
            return systemFallback
        }

        val match = findBestMatch(rawQuery, minScore) ?: return null
        return if (launchApp(match)) match else null
    }

    fun tryLaunchBuiltInSystemApp(canonicalOrQuery: String): InstalledApp? {
        val lower = canonicalOrQuery.lowercase().trim()
        val (displayName, intents) = when {
            lower == "camera" || lower.contains("कैमरा") || lower.contains("cam") -> {
                "Camera" to listOf(
                    Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                )
            }
            lower == "settings" || lower.contains("सेटिंग") -> {
                "Settings" to listOf(Intent(Settings.ACTION_SETTINGS))
            }
            lower == "phone" || lower == "dialer" || lower.contains("फोन") || lower.contains("फ़ोन") || lower.contains("डायलर") -> {
                "Phone" to listOf(Intent(Intent.ACTION_DIAL))
            }
            lower == "gallery" || lower == "photos" || lower.contains("गैलरी") || lower.contains("फोटो") -> {
                "Gallery" to listOf(
                    Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
                )
            }
            lower == "files" || lower == "file manager" || lower.contains("फाइल") || lower.contains("फ़ाइल") -> {
                "Files" to listOf(
                    Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                    }
                )
            }
            else -> return null
        }

        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val resolved = intent.resolveActivity(context.packageManager)
                if (resolved != null) {
                    context.startActivity(intent)
                    return InstalledApp(
                        appName = displayName,
                        packageName = resolved.packageName,
                        normalizedName = displayName.lowercase(),
                        aliases = emptyList()
                    )
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    companion object {
        const val DEFAULT_MIN_SCORE = 0.56
    }
}
