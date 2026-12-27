package com.jarvisfriday.app.model

data class AiReply(
    val text: String,
    val audioBase64: String? = null,
    val success: Boolean = true,
    val errorMessage: String? = null
)
