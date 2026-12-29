package com.jarvisfriday.app.voice

object PhoneControlSwitchDetector {
    private val ENABLE_PHRASES = listOf(
        "phone control on karo",
        "phone control on",
        "phone ko control karo",
        "control chalu karo",
        "auto control on",
        "phone control chalu"
    )

    private val DISABLE_PHRASES = listOf(
        "phone control off karo",
        "phone control off",
        "phone control band karo",
        "phone control band",
        "control mat karo",
        "phone mat chhoo",
        "phone mat chhuo",
        "auto control off"
    )

    /**
     * Returns true to enable Phone Control, false to disable, or null if not a toggle command.
     */
    fun detect(rawInput: String): Boolean? {
        val lower = rawInput.lowercase().trim()
        if (lower.isBlank()) return null

        if (DISABLE_PHRASES.any { lower.contains(it) }) return false
        if (ENABLE_PHRASES.any { lower.contains(it) }) return true
        return null
    }
}
