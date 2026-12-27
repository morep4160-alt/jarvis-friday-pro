package com.jarvisfriday.app.model

import android.graphics.Color

enum class AssistantState(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening..."),
    THINKING("Thinking..."),
    SPEAKING("Speaking..."),
    SLEEP("Sleeping");

    fun colorFor(persona: Persona): Int {
        return when (this) {
            IDLE -> persona.accentColor
            LISTENING -> Color.parseColor("#00E676")
            THINKING -> Color.parseColor("#FFB300")
            SPEAKING -> persona.accentColor
            SLEEP -> Color.parseColor("#607D8B")
        }
    }
}
