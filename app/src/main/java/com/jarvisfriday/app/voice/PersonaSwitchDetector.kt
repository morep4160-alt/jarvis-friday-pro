package com.jarvisfriday.app.voice

import com.jarvisfriday.app.model.Persona

object PersonaSwitchDetector {
    private val FRIDAY_PHRASES = listOf(
        "friday pe jao",
        "friday par jao",
        "friday pe aa jao",
        "friday ko bulao",
        "friday ko bula",
        "friday ban",
        "switch to friday",
        "talk to friday",
        "female voice",
        "female mode",
        "फ्राइडे पे जाओ",
        "फ्राइडे को बुलाओ",
        "फ्राइडे बन"
    )

    private val JARVIS_PHRASES = listOf(
        "jarvis pe jao",
        "jarvis par jao",
        "jarvis pe aa jao",
        "jarvis ko bulao",
        "jarvis ko bula",
        "jarvis ban",
        "switch to jarvis",
        "talk to jarvis",
        "male voice",
        "male mode",
        "जार्विस पे जाओ",
        "जार्विस को बुलाओ",
        "जार्विस बन"
    )

    fun detect(rawInput: String): Persona? {
        val lower = rawInput.lowercase().trim()
        if (lower.isBlank()) return null

        if (FRIDAY_PHRASES.any { lower.contains(it) }) {
            return Persona.FRIDAY
        }
        if (JARVIS_PHRASES.any { lower.contains(it) }) {
            return Persona.JARVIS
        }
        return null
    }
}
