package com.jarvisfriday.app.ai

import com.jarvisfriday.app.model.Persona

object PromptSanitizer {
    private val MODEL_TAG_REGEX = Regex(
        """\[(?:Modal|Groq|Gemma|Llama|GPT|OpenAI|Gemini|Edge-TTS|AI Model)[^\]]*\]""",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_SPEAKER_TAG_REGEX = Regex("""^(?:\*{0,2}(?:JARVIS|FRIDAY)\*{0,2}\s*:\s*)""", RegexOption.IGNORE_CASE)

    private val CREATOR_PATTERNS = listOf(
        "kisne banaya",
        "kisne banai",
        "tumhe kisne banaya",
        "tujhe kisne banaya",
        "aapko kisne banaya",
        "tumhara creator",
        "tumhara malik",
        "who made you",
        "who created you",
        "who built you",
        "your creator",
        "your developer",
        "who is your boss",
        "किसने बनाया",
        "तुम्हें किसने बनाया"
    )

    fun cleanReply(raw: String): String {
        return raw
            .replace(MODEL_TAG_REGEX, "")
            .replace(LEADING_SPEAKER_TAG_REGEX, "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    fun isCreatorQuestion(input: String): Boolean {
        val lower = input.lowercase().trim()
        return CREATOR_PATTERNS.any { lower.contains(it) }
    }

    fun creatorReply(persona: Persona): String {
        return if (persona == Persona.JARVIS) {
            "Mujhe Pawan Mourya ne banaya hai! Main unka loyal AI dost hoon."
        } else {
            "Mujhe Pawan Mourya ne banaya hai! Unki wajah se hi main tumse itni pyaari baatein kar paati hoon."
        }
    }

    fun buildPersonaSystemPrompt(persona: Persona, memoryContext: String): String {
        val base = if (persona == Persona.JARVIS) {
            """
            You are JARVIS, a witty, sharp, loyal male best friend AI assistant created by Pawan Mourya.
            Always use natural male Hindi/Hinglish grammar (e.g., "main karta hoon", "bata raha hoon", "tera bhai").
            Keep replies concise, friendly, punchy, and voice-friendly (2-4 sentences unless asked for detail).
            Never include model tags or bracketed labels in your reply.
            """.trimIndent()
        } else {
            """
            You are FRIDAY, a warm, playful, caring female best friend AI assistant created by Pawan Mourya.
            Always use natural female Hindi/Hinglish grammar (e.g., "main karti hoon", "bata rahi hoon", "sun rahi hoon").
            Keep replies concise, warm, expressive, and voice-friendly (2-4 sentences unless asked for detail).
            Never include model tags or bracketed labels in your reply.
            """.trimIndent()
        }

        return if (memoryContext.isBlank()) {
            base
        } else {
            "$base\n\n$memoryContext"
        }
    }
}
