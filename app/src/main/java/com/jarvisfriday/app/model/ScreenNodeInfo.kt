package com.jarvisfriday.app.model

import android.view.accessibility.AccessibilityNodeInfo

data class ScreenNodeInfo(
    val nodeId: Int,
    val resourceId: String,
    val label: String,
    val isEditable: Boolean,
    val isClickable: Boolean,
    val isScrollable: Boolean,
    val isPassword: Boolean,
    val bounds: String,
    val node: AccessibilityNodeInfo
)
