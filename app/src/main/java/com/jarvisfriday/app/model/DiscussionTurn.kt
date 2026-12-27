package com.jarvisfriday.app.model

data class DiscussionTurn(
    val persona: Persona,
    val text: String,
    val audioBase64: String? = null
)
