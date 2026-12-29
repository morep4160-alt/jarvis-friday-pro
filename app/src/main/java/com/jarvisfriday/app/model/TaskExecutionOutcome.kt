package com.jarvisfriday.app.model

data class TaskExecutionOutcome(
    val success: Boolean,
    val reply: String,
    val pendingConfirmation: PendingConfirmation? = null,
    val shouldContinueListening: Boolean = false
)
