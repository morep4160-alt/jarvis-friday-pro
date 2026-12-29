package com.jarvisfriday.app.voice

import com.jarvisfriday.app.model.WakeMatch

object WakeWordDetector {

    private val WAKE_TRIGGERS = listOf(
        "hey kairo",
        "ok kairo",
        "hi kairo",
        "hello kairo",
        "kairo",
        "cairo",
        "kyro",
        "हे काइरो",
        "काइरो"
    )

    private val BARGE_IN_STOP_WORDS = listOf(
        "kairo",
        "cairo",
        "kyro",
        "ruk ja",
        "ruk jao",
        "ruk",
        "stop",
        "chup",
        "काइरो",
        "रुक जा",
        "रुक",
        "चुप"
    )

    fun detect(rawInput: String): WakeMatch {
        val text = rawInput.trim()
        if (text.isBlank()) return WakeMatch(matched = false)
        val lower = text.lowercase()

        for (phrase in WAKE_TRIGGERS) {
            if (lower == phrase || lower.startsWith("$phrase ") || lower.startsWith("$phrase,")) {
                val trailing = text.substring(phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = null, trailingCommand = trailing)
            }
        }

        for (phrase in WAKE_TRIGGERS) {
            if (lower.contains(phrase)) {
                val idx = lower.indexOf(phrase)
                val after = text.substring(idx + phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = null, trailingCommand = after)
            }
        }

        return WakeMatch(matched = false)
    }

    fun isInstantBargeIn(rawInput: String): Boolean {
        val lower = rawInput.lowercase().trim()
        if (lower.isBlank()) return false
        return BARGE_IN_STOP_WORDS.any { lower == it || lower.startsWith("$it ") || lower.contains(" $it") }
    }
}
