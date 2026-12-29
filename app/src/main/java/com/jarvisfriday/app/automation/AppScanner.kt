package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.jarvisfriday.app.model.InstalledApp

class AppScanner(private val context: Context) {
    private var cachedApps: List<InstalledApp> = emptyList()
    private var lastScanMillis: Long = 0L

    fun scanInstalledApps(forceRefresh: Boolean = false): List<InstalledApp> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedApps.isNotEmpty() && now - lastScanMillis < CACHE_TTL_MS) {
            return cachedApps
        }

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val apps = resolveInfos.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) return@mapNotNull null
            val normalized = FuzzyMatcher.normalizeBasic(label)
            val aliases = DevanagariAliases.ALIAS_MAP
                .filter { (key, list) ->
                    normalized.contains(key) ||
                        pkg.lowercase().contains(key.replace(" ", "")) ||
                        list.any { normalized.contains(FuzzyMatcher.normalizeBasic(it)) }
                }
                .flatMap { (key, list) -> list + key }
                .distinct()
            InstalledApp(
                appName = label,
                packageName = pkg,
                normalizedName = normalized,
                aliases = aliases
            )
        }.distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }

        cachedApps = apps
        lastScanMillis = now
        return apps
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

        // Refresh once in case an app was installed recently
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
        val match = findBestMatch(rawQuery, minScore) ?: return null
        return if (launchApp(match)) match else null
    }

    companion object {
        private const val CACHE_TTL_MS = 60_000L
        const val DEFAULT_MIN_SCORE = 0.60
    }
}
