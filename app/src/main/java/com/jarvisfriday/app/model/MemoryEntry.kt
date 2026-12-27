package com.jarvisfriday.app.model

import java.util.UUID

data class MemoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val fact: String,
    val createdAt: Long = System.currentTimeMillis()
)
