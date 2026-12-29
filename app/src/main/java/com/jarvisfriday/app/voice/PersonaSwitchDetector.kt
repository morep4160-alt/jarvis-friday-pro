package com.jarvisfriday.app.voice

import com.jarvisfriday.app.model.Persona

object PersonaSwitchDetector {
    private val VOICE_B_PHRASES = listOf(
        "voice b",
        "female voice",
        "female mode",
        "lady voice",
        "girl voice",
        "switch to female"
    )

    private val VOICE_A_PHRASES = listOf(
        "voice a",
        "male voice",
        "male mode",
        "boy voice",
        "switch to male"
    )

    fun detect(rawInput: String): Persona? {
        val lower = rawInput.lowercase().trim()
        if (lower.isBlank()) return null

        if (VOICE_B_PHRASES.any { lower.contains(it) }) {
            return Persona.FRIDAY
        }
        if (VOICE_A_PHRASES.any { lower.contains(it) }) {
            return Persona.JARVIS
        }
        return null
    }
}
