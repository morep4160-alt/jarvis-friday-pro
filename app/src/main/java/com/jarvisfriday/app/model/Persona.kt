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
        displayName = "Voice A",
        accentColorHex = "#00F5A0",
        ttsPitch = 0.88f,
        ttsSpeechRate = 1.02f,
        tagline = "Calm • Sharp • Male"
    ),
    FRIDAY(
        apiMode = "female",
        displayName = "Voice B",
        accentColorHex = "#00D9F5",
        ttsPitch = 1.12f,
        ttsSpeechRate = 1.0f,
        tagline = "Warm • Crisp • Female"
    );

    val accentColor: Int
        get() = Color.parseColor(accentColorHex)

    fun opposite(): Persona = if (this == JARVIS) FRIDAY else JARVIS

    companion object {
        fun fromMode(mode: String?): Persona {
            return if (mode.equals("female", ignoreCase = true) ||
                mode.equals("voice b", ignoreCase = true) ||
                mode.equals("friday", ignoreCase = true)
            ) {
                FRIDAY
            } else {
                JARVIS
            }
        }
    }
}
