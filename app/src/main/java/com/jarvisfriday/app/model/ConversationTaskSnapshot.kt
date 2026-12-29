package com.jarvisfriday.app.model

data class ConversationTaskSnapshot(
    val state: ConversationTaskState,
    val recipient: String,
    val message: String,
    val targetAppName: String,
    val targetPackages: List<String>,
    val shouldAutoPlay: Boolean,
    val shouldSubmit: Boolean
)
