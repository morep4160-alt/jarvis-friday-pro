package com.jarvisfriday.app.voice

object StopPhraseDetector {
    private val STOP_PHRASES = listOf(
        "so jao",
        "soja",
        "so ja",
        "sleep",
        "go to sleep",
        "ruk jao",
        "ruk ja",
        "band ho ja",
        "band ho jao",
        "stop listening",
        "chup ho jao",
        "chup hoja",
        "सो जाओ",
        "सो जा",
        "रुक जाओ",
        "बंद हो जा"
    )

    private val YES_PHRASES = listOf(
        "haan", "ha", "han", "yes", "yeah", "yep", "ok", "okay", "sure",
        "bhej do", "bhejo", "send", "confirm", "kar do", "kardo", "हाँ", "हां", "भेज दो", "भेजो"
    )

    private val NO_PHRASES = listOf(
        "nahi", "nah", "no", "cancel", "mat bhejo", "mat karo", "stop", "ruk", "nope",
        "नहीं", "कैंसल", "मत भेजो", "मत करो"
    )

    fun isStopCommand(input: String): Boolean {
        val lower = input.lowercase().trim()
        if (lower.isBlank()) return false
        return STOP_PHRASES.any { lower == it || lower.contains(it) }
    }

    fun isConfirmationYes(input: String): Boolean {
        val lower = input.lowercase().trim()
        return YES_PHRASES.any { lower == it || lower.startsWith("$it ") || lower.contains(" $it") }
    }

    fun isConfirmationNo(input: String): Boolean {
        val lower = input.lowercase().trim()
        return NO_PHRASES.any { lower == it || lower.startsWith("$it ") || lower.contains(" $it") }
    }
}
