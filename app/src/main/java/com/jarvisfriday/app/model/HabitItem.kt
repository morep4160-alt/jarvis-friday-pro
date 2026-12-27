package com.jarvisfriday.app.model

import java.util.UUID

data class HabitItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val streak: Int = 0,
    val lastCompletedDate: String = ""
)
