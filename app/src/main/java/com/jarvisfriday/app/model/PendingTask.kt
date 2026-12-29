package com.jarvisfriday.app.model

import java.util.UUID

data class PendingTask(
    val id: String = UUID.randomUUID().toString(),
    val type: PendingTaskType,
    val targetPackages: List<String>,
    val appDisplayName: String,
    val query: String = "",
    val recipient: String = "",
    val message: String = "",
    val shouldAutoPlay: Boolean = false,
    val shouldSubmit: Boolean = true,
    val requireSendConfirm: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
