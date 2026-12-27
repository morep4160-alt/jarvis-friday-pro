package com.jarvisfriday.app.model

import java.util.UUID

data class NoteItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val isScript: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
