package com.jarvisfriday.app.model

import android.graphics.Color

enum class Persona(
    val apiMode: String,
    val displayName: String,
    val accentColorHex: String,
    val ttsPitch: Float,
    val ttsSpeechRate: Float,
    val tagline: String
) {
    JARVIS(
        apiMode = "male",
        displayName = "JARVIS",
        accentColorHex = "#00E5FF",
        ttsPitch = 0.88f,
        ttsSpeechRate = 1.02f,
        tagline = "Witty • Sharp • Loyal"
    ),
    FRIDAY(
        apiMode = "female",
        displayName = "FRIDAY",
        accentColorHex = "#FF2E93",
        ttsPitch = 1.12f,
        ttsSpeechRate = 1.0f,
        tagline = "Warm • Playful • Caring"
    );

    val accentColor: Int
        get() = Color.parseColor(accentColorHex)

    fun opposite(): Persona = if (this == JARVIS) FRIDAY else JARVIS

    companion object {
        fun fromMode(mode: String?): Persona {
            return if (mode.equals("female", ignoreCase = true) || mode.equals("friday", ignoreCase = true)) {
                FRIDAY
            } else {
                JARVIS
            }
        }
    }
}
