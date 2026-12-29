package com.jarvisfriday.app.model

data class ScreenSnapshot(
    val packageName: String,
    val nodes: List<ScreenNodeInfo>,
    val compactJson: String,
    val isSensitiveBlocked: Boolean,
    val sensitiveReason: String = ""
)
