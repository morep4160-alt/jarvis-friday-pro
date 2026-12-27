package com.jarvisfriday.app.model

import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user" or "assistant"
    val content: String,
    val persona: Persona = Persona.JARVIS,
    val timestamp: Long = System.currentTimeMillis()
)
