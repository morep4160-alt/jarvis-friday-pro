package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.jarvisfriday.app.model.InstalledApp

object InstalledAppRegistry {
    @Volatile
    private var cachedApps: List<InstalledApp> = emptyList()

    @Volatile
    private var lastScanMillis: Long = 0L

    private const val CACHE_TTL_MS = 60_000L

    fun invalidate() {
        cachedApps = emptyList()
        lastScanMillis = 0L
    }

    fun getAllApps(context: Context, forceRefresh: Boolean = false): List<InstalledApp> {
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
}
