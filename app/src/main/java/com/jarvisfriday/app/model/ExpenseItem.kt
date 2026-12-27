package com.jarvisfriday.app.model

import java.util.UUID

data class ExpenseItem(
    val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val description: String,
    val category: String = "General",
    val createdAt: Long = System.currentTimeMillis()
)
