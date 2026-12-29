package com.jarvisfriday.app.model

data class WakeMatch(
    val matched: Boolean,
    val targetPersona: Persona? = null,
    val trailingCommand: String = ""
)
