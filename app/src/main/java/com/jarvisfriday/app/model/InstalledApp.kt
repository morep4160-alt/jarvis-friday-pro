package com.jarvisfriday.app.model

data class InstalledApp(
    val appName: String,
    val packageName: String,
    val normalizedName: String,
    val aliases: List<String> = emptyList()
)
