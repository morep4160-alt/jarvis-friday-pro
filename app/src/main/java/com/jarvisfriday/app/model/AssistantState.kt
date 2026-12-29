package com.jarvisfriday.app.model

import android.graphics.Color

enum class AssistantState(val label: String) {
    IDLE("Mic Off"),
    LISTENING("Listening..."),
    THINKING("Thinking..."),
    EXECUTING("Executing..."),
    SPEAKING("Speaking..."),
    SLEEP("Sleeping");

    fun colorFor(persona: Persona): Int {
        return when (this) {
            IDLE -> Color.parseColor("#475569")
            LISTENING -> persona.accentColor
            THINKING -> Color.parseColor("#FFB300")
            EXECUTING -> Color.parseColor("#FFB300")
            SPEAKING -> persona.accentColor
            SLEEP -> Color.parseColor("#475569")
        }
    }
}
