package com.jarvisfriday.app.voice

import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.model.WakeMatch

object WakeWordDetector {

    private val JARVIS_TRIGGERS = listOf(
        "hey jarvis",
        "ok jarvis",
        "hi jarvis",
        "hello jarvis",
        "jarvis",
        "हे जार्विस",
        "जार्विस"
    )

    private val FRIDAY_TRIGGERS = listOf(
        "hey friday",
        "ok friday",
        "hi friday",
        "hello friday",
        "friday",
        "हे फ्राइडे",
        "फ्राइडे"
    )

    private val BARGE_IN_STOP_WORDS = listOf(
        "jarvis",
        "friday",
        "ruk ja",
        "ruk jao",
        "ruk",
        "stop",
        "chup",
        "जार्विस",
        "फ्राइडे",
        "रुक जा",
        "रुक",
        "चुप"
    )

    fun detect(rawInput: String): WakeMatch {
        val text = rawInput.trim()
        if (text.isBlank()) return WakeMatch(matched = false)
        val lower = text.lowercase()

        for (phrase in JARVIS_TRIGGERS) {
            if (lower == phrase || lower.startsWith("$phrase ") || lower.startsWith("$phrase,")) {
                val trailing = text.substring(phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = Persona.JARVIS, trailingCommand = trailing)
            }
        }
        for (phrase in FRIDAY_TRIGGERS) {
            if (lower == phrase || lower.startsWith("$phrase ") || lower.startsWith("$phrase,")) {
                val trailing = text.substring(phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = Persona.FRIDAY, trailingCommand = trailing)
            }
        }

        for (phrase in JARVIS_TRIGGERS) {
            if (lower.contains(phrase)) {
                val idx = lower.indexOf(phrase)
                val after = text.substring(idx + phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = Persona.JARVIS, trailingCommand = after)
            }
        }
        for (phrase in FRIDAY_TRIGGERS) {
            if (lower.contains(phrase)) {
                val idx = lower.indexOf(phrase)
                val after = text.substring(idx + phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = Persona.FRIDAY, trailingCommand = after)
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
