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
        "जार्विस",
        "हे जार्विस"
    )

    private val FRIDAY_TRIGGERS = listOf(
        "hey friday",
        "ok friday",
        "hi friday",
        "hello friday",
        "friday",
        "फ्राइडे",
        "हे फ्राइडे"
    )

    private val NEUTRAL_TRIGGERS = listOf(
        "sun bhai",
        "suno bhai",
        "sun yaar",
        "suno yaar",
        "सुन भाई",
        "सुनो भाई"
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

        for (phrase in NEUTRAL_TRIGGERS) {
            if (lower == phrase || lower.startsWith("$phrase ") || lower.startsWith("$phrase,")) {
                val trailing = text.substring(phrase.length).trimStart(',', ' ', ':', '-')
                return WakeMatch(matched = true, targetPersona = null, trailingCommand = trailing)
            }
        }

        // Also match if wake phrase appears anywhere in short ambient utterance (e.g. "arey jarvis")
        if (lower.contains("jarvis")) {
            val after = text.substringAfter("jarvis", "").trimStart(',', ' ', ':', '-')
            return WakeMatch(matched = true, targetPersona = Persona.JARVIS, trailingCommand = after)
        }
        if (lower.contains("friday")) {
            val after = text.substringAfter("friday", "").trimStart(',', ' ', ':', '-')
            return WakeMatch(matched = true, targetPersona = Persona.FRIDAY, trailingCommand = after)
        }
        if (lower.contains("sun bhai") || lower.contains("सुन भाई")) {
            return WakeMatch(matched = true, targetPersona = null, trailingCommand = "")
        }

        return WakeMatch(matched = false)
    }
}
