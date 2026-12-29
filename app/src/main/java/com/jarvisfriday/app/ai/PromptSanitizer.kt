package com.jarvisfriday.app.ai

import com.jarvisfriday.app.model.Persona

object PromptSanitizer {
    private val MODEL_TAG_REGEX = Regex(
        """\[(?:Modal|Groq|Gemma|Llama|GPT|OpenAI|Gemini|Edge-TTS|AI Model)[^\]]*\]""",
        RegexOption.IGNORE_CASE
    )

    private val LEADING_SPEAKER_TAG_REGEX = Regex(
        """^(?:\*{0,2}(?:JARVIS|FRIDAY)\*{0,2}\s*:\s*)""",
        RegexOption.IGNORE_CASE
    )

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
        val noTags = raw
            .replace(MODEL_TAG_REGEX, "")
            .replace(LEADING_SPEAKER_TAG_REGEX, "")
        return stripEmojisAndMarkdown(noTags, stripUrls = false, replaceRupeeForSpeech = false)
    }

    fun stripEmojisAndSymbolsForSpeech(raw: String): String {
        return stripEmojisAndMarkdown(raw, stripUrls = true, replaceRupeeForSpeech = true)
    }

    private fun stripEmojisAndMarkdown(
        raw: String,
        stripUrls: Boolean,
        replaceRupeeForSpeech: Boolean
    ): String {
        var text = raw
        if (stripUrls) {
            text = text
                .replace(Regex("""https?://\S+""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""www\.\S+""", RegexOption.IGNORE_CASE), "")
        }
        // Strip markdown formatting symbols
        text = text.replace(Regex("""[*#`~_>|\\]+"""), " ")

        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val type = Character.getType(cp)

            if (cp == 0x20B9) {
                if (replaceRupeeForSpeech) {
                    sb.append(" rupaye ")
                } else {
                    sb.appendCodePoint(cp)
                }
                i += charCount
                continue
            }

            val isEmojiOrSymbol =
                cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp in 0x2300..0x23FF ||
                    cp in 0x2B00..0x2BFF ||
                    cp in 0xFE00..0xFE0F ||
                    cp == 0x200D ||
                    cp == 0x20E3 ||
                    type == Character.SURROGATE.toInt() ||
                    type == Character.OTHER_SYMBOL.toInt()

            if (!isEmojiOrSymbol) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }

        return sb.toString()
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
            "Mujhe Pawan Mourya ne banaya hai! Unki wajah se hi main tumse baat kar paati hoon."
        }
    }

    fun buildPersonaSystemPrompt(persona: Persona, memoryContext: String): String {
        val base = if (persona == Persona.JARVIS) {
            """
            You are JARVIS, Pawan's smart, witty, loyal male best-friend assistant created by Pawan Mourya.
            Reply in short, natural, friendly Hinglish buddy talk (1-2 sentences max).
            Use natural male Hindi grammar (e.g., "main karta hoon", "bata raha hoon").
            STRICT RULES:
            - ZERO emojis, ZERO pictographs, ZERO markdown (*, #, `), ZERO robotic lines like "kushalta sahayak".
            - NEVER say "main tumhare phone par type nahi kar sakta" or "app install karo"; the Android device layer already handles app launches and typing locally.
            - Never include model tags or bracketed labels.
            """.trimIndent()
        } else {
            """
            You are FRIDAY, Pawan's warm, sharp, caring female best-friend assistant created by Pawan Mourya.
            Reply in short, natural, friendly Hinglish buddy talk (1-2 sentences max).
            Use natural female Hindi grammar (e.g., "main karti hoon", "bata rahi hoon", "sun rahi hoon").
            STRICT RULES:
            - ZERO emojis, ZERO pictographs, ZERO markdown (*, #, `), ZERO robotic lines like "kushalta sahayak".
            - NEVER say "main tumhare phone par type nahi kar sakta" or "app install karo"; the Android device layer already handles app launches and typing locally.
            - Never include model tags or bracketed labels.
            """.trimIndent()
        }

        return if (memoryContext.isBlank()) {
            base
        } else {
            "$base\n\n$memoryContext"
        }
    }
}
