package com.jarvisfriday.app.model

data class AgentAction(
    val act: String,
    val nodeId: Int = -1,
    val target: String = "",
    val text: String = "",
    val submit: Boolean = false,
    val direction: String = "down",
    val say: String = ""
)
