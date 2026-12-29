package com.jarvisfriday.app.ai

import com.jarvisfriday.app.model.AgentAction
import org.json.JSONObject

object AgentActionParser {

    private val ALLOWED_ACTS = setOf(
        "open_app", "close_app", "click", "type", "scroll", "nav", "done", "ask", "chat"
    )

    fun parse(raw: String): AgentAction {
        val trimmed = raw.trim()
        val jsonCandidate = extractFirstJsonObject(trimmed)
        if (jsonCandidate != null) {
            try {
                val obj = JSONObject(jsonCandidate)
                val act = obj.optString("act").lowercase().trim()
                if (act in ALLOWED_ACTS) {
                    val say = PromptSanitizer.cleanReply(obj.optString("say"))
                    return AgentAction(
                        act = act,
                        nodeId = obj.optInt("node_id", -1),
                        target = obj.optString("target").trim(),
                        text = obj.optString("text"),
                        submit = obj.optBoolean("submit", false),
                        direction = obj.optString("direction", "down").lowercase().trim(),
                        say = say
                    )
                }
            } catch (_: Exception) {
            }
        }
        return AgentAction(
            act = "chat",
            say = PromptSanitizer.cleanReply(trimmed)
        )
    }

    private fun extractFirstJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start == -1) return null
        var depth = 0
        for (i in start until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        return text.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }
}
