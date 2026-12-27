package com.jarvisfriday.app.model

data class PendingConfirmation(
    val type: String, // e.g., "WHATSAPP_SEND", "DANGEROUS_TAP"
    val description: String,
    val payload: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
