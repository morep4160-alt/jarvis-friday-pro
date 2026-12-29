package com.jarvisfriday.app.automation

import java.util.Locale
import kotlin.math.min

object FuzzyMatcher {

    private val APP_NOISE_WORDS = setOf(
        "india", "lite", "pro", "app", "kholo", "khol", "open",
        "chalu", "chalao", "karo", "kar", "do", "launch", "start", "please"
    )

    fun normalizeBasic(input: String): String {
        return input.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9\u0900-\u097f\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun stripAppNoise(input: String): String {
        val tokens = normalizeBasic(input).split(" ").filter { it.isNotBlank() && it !in APP_NOISE_WORDS }
        return tokens.joinToString(" ")
    }

    fun phoneticSkeleton(input: String): String {
        var s = input.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]"""), "")
        if (s.isEmpty()) return ""
        s = s.replace("ph", "f")
            .replace("bh", "b")
            .replace("dh", "d")
            .replace("th", "t")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("sh", "s")
            .replace("ee", "i")
            .replace("oo", "u")
            .replace("aa", "a")
            .replace('w', 'v')
            .replace('q', 'k')
            .replace('z', 'j')
        // Collapse consecutive duplicate characters
        val collapsed = StringBuilder(s.length)
        var prev = '\u0000'
        for (ch in s) {
            if (ch != prev) {
                collapsed.append(ch)
                prev = ch
            }
        }
        return collapsed.toString()
    }

    fun consonantSkeleton(input: String): String {
        val skel = phoneticSkeleton(input)
        if (skel.length <= 2) return skel
        val sb = StringBuilder(skel.length)
        skel.forEachIndexed { idx, ch ->
            if (idx == 0 || ch !in "aeiou") {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun scoreAppMatch(rawQuery: String, appLabel: String, packageName: String, aliases: List<String>): Double {
        val qNorm = normalizeBasic(rawQuery)
        val qStripped = stripAppNoise(rawQuery)
        val qCompact = qStripped.replace(" ", "")
        if (qNorm.isBlank() && qStripped.isBlank()) return 0.0

        val appNorm = normalizeBasic(appLabel)
        val appStripped = stripAppNoise(appLabel)
        val appCompact = appNorm.replace(" ", "")
        val appStrippedCompact = appStripped.replace(" ", "")

        // Exact matches
        if (qNorm == appNorm || (qStripped.isNotBlank() && (qStripped == appNorm || qStripped == appStripped))) {
            return 1.0
        }
        if (qCompact.isNotBlank() && (qCompact == appCompact || qCompact == appStrippedCompact)) {
            return 0.99
        }
        if (aliases.any {
                val aNorm = normalizeBasic(it)
                aNorm == qNorm || (qStripped.isNotBlank() && aNorm == qStripped)
            }
        ) {
            return 0.98
        }

        // Starts-with / Substring matches
        if (qStripped.length >= 2) {
            if (appNorm.startsWith(qStripped) || appStripped.startsWith(qStripped)) return 0.94
            if (appNorm.contains(qStripped) || appCompact.contains(qCompact)) return 0.90
            if (appStripped.length >= 3 && qStripped.contains(appStripped)) return 0.86
        }

        // Token coverage (e.g., "free fire" vs "free fire india", "yt studio" vs "youtube studio")
        val qTokens = qStripped.split(" ").filter { it.isNotBlank() }
        val appTokens = appNorm.split(" ").filter { it.isNotBlank() }
        if (qTokens.isNotEmpty() && appTokens.isNotEmpty()) {
            val matchedTokens = qTokens.count { qt ->
                appTokens.any { at ->
                    at == qt ||
                        at.startsWith(qt) ||
                        (qt.length >= 3 && levenshteinSimilarity(qt, at) >= 0.72)
                }
            }
            if (matchedTokens == qTokens.size) {
                return 0.88
            }
            if (matchedTokens > 0 && qTokens.size > 1) {
                val ratio = matchedTokens.toDouble() / qTokens.size.toDouble()
                if (ratio >= 0.5) {
                    return 0.65 + ratio * 0.20
                }
            }
        }

        // Package name check
        val pkgLower = packageName.lowercase(Locale.US)
        if (qCompact.length >= 4 && pkgLower.contains(qCompact)) {
            return 0.82
        }

        // Alias substring / similarity
        var bestAliasScore = 0.0
        for (alias in aliases) {
            val aNorm = normalizeBasic(alias)
            if (aNorm.isBlank()) continue
            if (qStripped.isNotBlank() && (aNorm.contains(qStripped) || qStripped.contains(aNorm))) {
                bestAliasScore = maxOf(bestAliasScore, 0.85)
            } else if (qStripped.isNotBlank()) {
                bestAliasScore = maxOf(bestAliasScore, levenshteinSimilarity(qStripped, aNorm))
            }
        }

        // Fuzzy Levenshtein on full & stripped names + phonetic
        val simFull = levenshteinSimilarity(qStripped.ifBlank { qNorm }, appNorm)
        val simStripped = levenshteinSimilarity(qStripped.ifBlank { qNorm }, appStripped.ifBlank { appNorm })
        val simCompact = levenshteinSimilarity(qCompact, appStrippedCompact.ifBlank { appCompact })
        val simPhonetic = levenshteinSimilarity(
            phoneticSkeleton(qStripped.ifBlank { qNorm }),
            phoneticSkeleton(appStripped.ifBlank { appNorm })
        )

        return maxOf(bestAliasScore, simFull, simStripped, simCompact, simPhonetic)
    }

    fun scoreNameMatch(spokenName: String, candidateName: String): Double {
        val qNorm = normalizeBasic(spokenName)
        val cNorm = normalizeBasic(candidateName)
        if (qNorm.isBlank() || cNorm.isBlank()) return 0.0

        if (qNorm == cNorm) return 1.0
        if (cNorm.startsWith(qNorm)) return 0.95
        if (cNorm.contains(qNorm)) return 0.90

        val qPhonetic = phoneticSkeleton(qNorm)
        val cPhonetic = phoneticSkeleton(cNorm)
        val qCons = consonantSkeleton(qNorm)
        val cCons = consonantSkeleton(cNorm)

        val qTokens = qNorm.split(" ").filter { it.isNotBlank() }
        val cTokens = cNorm.split(" ").filter { it.isNotBlank() }

        var bestTokenScore = 0.0
        for (qt in qTokens) {
            val qtPh = phoneticSkeleton(qt)
            val qtCons = consonantSkeleton(qt)
            for (ct in cTokens) {
                val ctPh = phoneticSkeleton(ct)
                val ctCons = consonantSkeleton(ct)

                val direct = levenshteinSimilarity(qt, ct)
                val phSim = levenshteinSimilarity(qtPh, ctPh)
                val consSim = if (qtCons.length >= 3 && ctCons.length >= 3) {
                    levenshteinSimilarity(qtCons, ctCons)
                } else {
                    0.0
                }
                // Extra boost for common Indian consonant confusion (m/n/v/b at tail, e.g. Pranam/Pranab -> Pranav)
                val prefixMatch = commonPrefixLength(qtPh, ctPh).toDouble() / maxOf(qtPh.length, ctPh.length).coerceAtLeast(1)
                val tokenScore = maxOf(direct, phSim, consSim * 0.96, prefixMatch * 0.92)
                if (tokenScore > bestTokenScore) {
                    bestTokenScore = tokenScore
                }
            }
        }

        val fullSim = levenshteinSimilarity(qNorm, cNorm)
        val fullPhSim = levenshteinSimilarity(qPhonetic, cPhonetic)
        val fullConsSim = if (qCons.length >= 3 && cCons.length >= 3) {
            levenshteinSimilarity(qCons, cCons) * 0.94
        } else {
            0.0
        }

        return maxOf(bestTokenScore, fullSim, fullPhSim, fullConsSim)
    }

    fun levenshteinSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val dist = levenshtein(a, b)
        val maxLen = maxOf(a.length, b.length)
        return 1.0 - (dist.toDouble() / maxLen.toDouble())
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val n = min(a.length, b.length)
        var count = 0
        for (i in 0 until n) {
            if (a[i] == b[i]) count++ else break
        }
        return count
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
}
