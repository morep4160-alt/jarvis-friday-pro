package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.jarvisfriday.app.model.InstalledApp
import kotlin.math.min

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
            val normalized = normalize(label)
            val aliases = DevanagariAliases.ALIAS_MAP
                .filter { (key, _) -> normalized.contains(key) || pkg.lowercase().contains(key.replace(" ", "")) }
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

    fun findBestMatch(rawQuery: String): InstalledApp? {
        val apps = scanInstalledApps()
        if (apps.isEmpty()) return null

        val resolved = DevanagariAliases.resolveAliasQuery(rawQuery)
        val query = normalize(resolved)
        val originalNorm = normalize(rawQuery)
        if (query.isBlank() && originalNorm.isBlank()) return null

        // Exact match on normalized name or alias
        apps.firstOrNull { app ->
            app.normalizedName == query ||
                app.normalizedName == originalNorm ||
                app.aliases.any { normalize(it) == originalNorm || normalize(it) == query }
        }?.let { return it }

        // Starts-with or contains match
        apps.firstOrNull { app ->
            app.normalizedName.startsWith(query) ||
                app.aliases.any { it.equals(rawQuery.trim(), ignoreCase = true) }
        }?.let { return it }

        apps.firstOrNull { app ->
            app.normalizedName.contains(query) ||
                app.packageName.lowercase().contains(query.replace(" ", ""))
        }?.let { return it }

        // Fuzzy Levenshtein match
        var bestApp: InstalledApp? = null
        var bestScore = 0.0
        for (app in apps) {
            val score = similarity(query, app.normalizedName)
            if (score > bestScore && score >= 0.58) {
                bestScore = score
                bestApp = app
            }
        }
        return bestApp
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

    fun launchByName(rawQuery: String): InstalledApp? {
        val match = findBestMatch(rawQuery) ?: return null
        return if (launchApp(match)) match else null
    }

    private fun normalize(input: String): String {
        return input.lowercase()
            .replace(Regex("""[^a-z0-9\u0900-\u097f\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val dist = levenshtein(a, b)
        val maxLen = maxOf(a.length, b.length)
        return 1.0 - (dist.toDouble() / maxLen.toDouble())
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[a.length][b.length]
    }

    companion object {
        private const val CACHE_TTL_MS = 60_000L
    }
}
