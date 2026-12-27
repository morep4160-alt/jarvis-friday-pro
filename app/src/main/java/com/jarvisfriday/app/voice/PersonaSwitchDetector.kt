package com.jarvisfriday.app.voice

import com.jarvisfriday.app.model.Persona

object PersonaSwitchDetector {
    private val FRIDAY_PHRASES = listOf(
        "friday pe jao",
        "friday par jao",
        "friday pe aa jao",
        "friday par aa jao",
        "friday ko bulao",
        "friday ko bula",
        "friday ko lao",
        "friday se baat",
        "friday ban",
        "friday aao",
        "friday mode",
        "switch to friday",
        "talk to friday",
        "call friday",
        "female mode",
        "girl mode",
        "फ्राइडे पे जाओ",
        "फ्राइडे पर जाओ",
        "फ्राइडे को बुलाओ",
        "फ्राइडे से बात",
        "फ्राइडे बन"
    )

    private val JARVIS_PHRASES = listOf(
        "jarvis pe jao",
        "jarvis par jao",
        "jarvis pe aa jao",
        "jarvis par aa jao",
        "jarvis ko bulao",
        "jarvis ko bula",
        "jarvis ko lao",
        "jarvis se baat",
        "jarvis ban",
        "jarvis aao",
        "jarvis mode",
        "switch to jarvis",
        "talk to jarvis",
        "call jarvis",
        "male mode",
        "boy mode",
        "जार्विस पे जाओ",
        "जार्विस पर जाओ",
        "जार्विस को बुलाओ",
        "जार्विस से बात",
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
