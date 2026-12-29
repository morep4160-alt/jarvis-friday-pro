package com.jarvisfriday.app.model

data class ParsedCompoundCommand(
    val pendingTask: PendingTask? = null,
    val nextSlotState: ConversationTaskState = ConversationTaskState.IDLE,
    val appDisplayName: String = "",
    val targetPackages: List<String> = emptyList(),
    val partialRecipient: String = "",
    val promptReply: String = "",
    val shouldAutoPlay: Boolean = false
)
