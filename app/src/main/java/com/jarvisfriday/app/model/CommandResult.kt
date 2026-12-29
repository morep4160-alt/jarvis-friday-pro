package com.jarvisfriday.app.model

data class CommandResult(
    val handled: Boolean,
    val reply: String = "",
    val personaOverride: Persona? = null,
    val audioBase64: String? = null,
    val shouldSleep: Boolean = false,
    val shouldContinueListening: Boolean = false,
    val launchedExternalApp: Boolean = false,
    val triggerDualDiscussionTopic: String? = null,
    val keepScreenOnChanged: Boolean? = null,
    val sleepTimerMinutes: Int? = null,
    val pendingConfirmation: PendingConfirmation? = null,
    val awaitingSlotInput: Boolean = false
)
