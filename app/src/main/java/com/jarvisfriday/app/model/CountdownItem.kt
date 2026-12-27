package com.jarvisfriday.app.model

import java.util.UUID

data class CountdownItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val targetEpochMillis: Long
)
