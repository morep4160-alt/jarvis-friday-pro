package com.jarvisfriday.app.automation

import com.jarvisfriday.app.model.ConversationTaskState
import com.jarvisfriday.app.model.ParsedCompoundCommand
import com.jarvisfriday.app.model.PendingTask
import com.jarvisfriday.app.model.PendingTaskType

class CompoundCommandParser(
    private val appScanner: AppScanner
) {
    fun parse(rawInput: String, requireWhatsAppConfirm: Boolean): ParsedCompoundCommand? {
        val text = rawInput.trim()
        val lower = text.lowercase()
        if (text.isBlank()) return null

        // Do not hijack YouTube Shorts / Reel swipe commands or device/accessibility navigation
        if (isReelOrSwipeCommand(lower)) return null

        // 1. Compound & Slot-ready WhatsApp commands
        parseWhatsApp(text, lower, requireWhatsAppConfirm)?.let { return it }

        // 2. Compound & Slot-ready YouTube commands
        parseYouTube(text, lower)?.let { return it }

        // 3. Universal App Open + Type / Search / Ask (Gemini, ChatGPT, Google, Chrome, Notes, Instagram, etc.)
        parseUniversalAppInput(text, lower)?.let { return it }

        return null
    }

    private fun isReelOrSwipeCommand(lower: String): Boolean {
        val isShorts = listOf("reel", "reels", "real", "short", "shorts").any {
            Regex("""\b$it\b""").containsMatchIn(lower)
        } || lower.contains("रील") || lower.contains("शॉर्ट्स")
        val isNextPrev = lower == "next" || lower == "agla" || lower == "previous" || lower == "pichla" ||
            lower.contains("next reel") || lower.contains("agla reel") ||
            lower.contains("previous reel") || lower.contains("pichla reel")
        return isShorts || isNextPrev
    }

    private fun parseWhatsApp(
        raw: String,
        lower: String,
        requireWhatsAppConfirm: Boolean
    ): ParsedCompoundCommand? {
        val hasWaKeyword = lower.contains("whatsapp") || lower.contains("व्हाट्सएप") || lower.contains("वाट्सएप")
        val hasMsgTrigger = Regex("""(?i)\b(.+?)\s+ko\s+(?:whatsapp\s+(?:pe|par|mein|me)\s+)?(?:message|msg)\s+(?:karo|kar do|bhejo|likho|send karo)\b""").containsMatchIn(raw) ||
            Regex("""(?i)\b(.+?)\s+ko\s+(?:whatsapp\s+(?:pe|par|mein|me)\s+)(.+)$""").containsMatchIn(raw)

        if (!hasWaKeyword && !hasMsgTrigger) return null

        val waPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

        // Pattern A: "whatsapp [kholo aur] [name] ko [message]"
        val patternWaWithRecipient = Regex(
            """(?i)(?:whatsapp|व्हाट्सएप|वाट्सएप)\s*(?:kholo|khol|open\s+karo|open|khol\s+ke|open\s+karke)?\s*(?:aur|and|phir|then|mein|me|pe|par)?\s*(.+?)\s+ko\s+(.*)$"""
        )
        // Pattern B: "[name] ko whatsapp pe [message]"
        val patternRecipientBeforeWa = Regex(
            """(?i)^(.+?)\s+ko\s+(?:whatsapp|व्हाट्सएप|वाट्सएप)\s*(?:mein|me|pe|par)?\s*(.*)$"""
        )
        // Pattern C: "[name] ko message karo [message]" (without "whatsapp" word)
        val patternDirectMessage = Regex(
            """(?i)^(.+?)\s+ko\s+(?:message\s+karo|message\s+bhejo|msg\s+karo|msg\s+bhejo|message\s+likho)\s*(.*)$"""
        )

        val match = patternWaWithRecipient.find(raw)
            ?: patternRecipientBeforeWa.find(raw)
            ?: patternDirectMessage.find(raw)

        if (match != null) {
            val rawRecipient = cleanRecipient(match.groupValues[1])
            val rawMessage = cleanMessageBody(match.groupValues[2])

            if (rawRecipient.isNotBlank() && rawMessage.isNotBlank()) {
                return ParsedCompoundCommand(
                    pendingTask = PendingTask(
                        type = PendingTaskType.WHATSAPP_SEND,
                        targetPackages = waPackages,
                        appDisplayName = "WhatsApp",
                        recipient = rawRecipient,
                        message = rawMessage,
                        requireSendConfirm = requireWhatsAppConfirm
                    )
                )
            }
            if (rawRecipient.isNotBlank()) {
                return ParsedCompoundCommand(
                    nextSlotState = ConversationTaskState.AWAITING_WA_MESSAGE,
                    appDisplayName = "WhatsApp",
                    targetPackages = waPackages,
                    partialRecipient = rawRecipient,
                    promptReply = "$rawRecipient ko kya message bhejna hai?"
                )
            }
        }

        // Plain "WhatsApp kholo" / "WhatsApp open karo" -> launch WhatsApp and ask recipient
        val isOpenOrBareWa = hasWaKeyword && (
            lower.contains("kholo") || lower.contains("open") || lower.contains("message") ||
                lower.contains("msg") || lower.contains("bhejo") || lower.contains("likho") ||
                lower == "whatsapp"
            )
        if (isOpenOrBareWa) {
            return ParsedCompoundCommand(
                nextSlotState = ConversationTaskState.AWAITING_WA_RECIPIENT,
                appDisplayName = "WhatsApp",
                targetPackages = waPackages,
                promptReply = "WhatsApp khol diya. Kisko message karna hai?"
            )
        }
        return null
    }

    private fun parseYouTube(raw: String, lower: String): ParsedCompoundCommand? {
        val hasYt = lower.contains("youtube") || lower.contains("यूट्यूब") || lower.contains("युट्यूब")
        if (!hasYt) return null

        val ytPackages = listOf("com.google.android.youtube")
        val wantsPlay = lower.contains("play") || lower.contains("chalao") || lower.contains("chala do") ||
            lower.contains("gana") || lower.contains("gaana") || lower.contains("song") ||
            lower.contains("sunao") || lower.contains("lagao") || lower.contains("video")

        // Pattern A: "youtube kholo aur [query] search/play karo"
        val afterYt = Regex(
            """(?i)(?:youtube|यूट्यूब|युट्यूब)\s*(?:kholo|khol|open\s+karo|open|chalu\s+karo|khol\s+ke|open\s+karke)?\s*(?:aur|and|phir|then|usme|usmein|mein|me|pe|par)?\s+(.+)$"""
        ).find(raw)

        // Pattern B: "[query] youtube pe chalao/search karo"
        val beforeYt = Regex(
            """(?i)^(.+?)\s+(?:youtube|यूट्यूब|युट्यूब)\s*(?:pe|par|mein|me)?\s*(?:search|play|chalao|chala\s+do|dikhao|sunao|lagao|karo|kar\s+do)?.*$"""
        ).find(raw)

        val candidateRaw = when {
            afterYt != null -> afterYt.groupValues[1]
            beforeYt != null -> beforeYt.groupValues[1]
            else -> ""
        }
        val query = cleanQuery(candidateRaw)

        if (query.isNotBlank()) {
            return ParsedCompoundCommand(
                pendingTask = PendingTask(
                    type = PendingTaskType.YOUTUBE_SEARCH_PLAY,
                    targetPackages = ytPackages,
                    appDisplayName = "YouTube",
                    query = query,
                    shouldAutoPlay = wantsPlay,
                    shouldSubmit = true
                )
            )
        }

        // Plain "YouTube kholo"
        return ParsedCompoundCommand(
            nextSlotState = ConversationTaskState.AWAITING_SEARCH_QUERY,
            appDisplayName = "YouTube",
            targetPackages = ytPackages,
            shouldAutoPlay = true,
            promptReply = "YouTube khol diya. Kya search ya play karna hai?"
        )
    }

    private fun parseUniversalAppInput(raw: String, lower: String): ParsedCompoundCommand? {
        // Pattern 1: "[app] kholo aur usme [text] likho/search karo/pucho"
        val openAndDoMatch = Regex(
            """(?i)^(.+?)\s+(?:kholo|khol|open\s+karo|open\s+kar\s+do|open|launch|khol\s+do)\s*(?:aur|and|phir|then|karke)?\s*(?:usme|usmein|isme|ismein|me|mein|pe|par)?\s+(.+)$"""
        ).find(raw)

        if (openAndDoMatch != null) {
            val appPart = openAndDoMatch.groupValues[1].trim()
            val actionPart = openAndDoMatch.groupValues[2].trim()
            val resolvedApp = resolveTargetApp(appPart)
            if (resolvedApp != null) {
                val wantsSubmit = hasSubmitVerb(actionPart.lowercase())
                val cleanedText = cleanUniversalActionText(actionPart)
                if (cleanedText.isNotBlank()) {
                    return ParsedCompoundCommand(
                        pendingTask = PendingTask(
                            type = PendingTaskType.UNIVERSAL_APP_INPUT,
                            targetPackages = resolvedApp.second,
                            appDisplayName = resolvedApp.first,
                            query = cleanedText,
                            shouldSubmit = wantsSubmit
                        )
                    )
                }
            }
        }

        // Pattern 2: "[known prompt/search app] pe/mein/par [text] pucho/search karo/likho"
        for ((alias, info) in KNOWN_PROMPT_APPS) {
            val directPromptRegex = Regex(
                """(?i)^(?:$alias)\s+(?:mein|me|pe|par)\s+(.+)$"""
            )
            val m = directPromptRegex.find(raw)
            if (m != null) {
                val actionPart = m.groupValues[1].trim()
                val wantsSubmit = hasSubmitVerb(actionPart.lowercase())
                val cleanedText = cleanUniversalActionText(actionPart)
                if (cleanedText.isNotBlank()) {
                    return ParsedCompoundCommand(
                        pendingTask = PendingTask(
                            type = PendingTaskType.UNIVERSAL_APP_INPUT,
                            targetPackages = info.second,
                            appDisplayName = info.first,
                            query = cleanedText,
                            shouldSubmit = wantsSubmit
                        )
                    )
                }
            }
        }

        // Pattern 3: Plain open for prompt/search apps ("Gemini kholo", "ChatGPT kholo", "Google kholo")
        val openOnlyMatch = Regex(
            """(?i)^(?:open|launch)?\s*(.+?)\s*(?:kholo|khol|open\s+karo|open|launch|khol\s+do)?$"""
        ).find(raw)
        if (openOnlyMatch != null && (lower.contains("khol") || lower.contains("open") || lower.contains("launch"))) {
            val appQuery = openOnlyMatch.groupValues[1].trim()
            val matchedPromptApp = KNOWN_PROMPT_APPS.entries.firstOrNull { (alias, _) ->
                appQuery.equals(alias, ignoreCase = true) || appQuery.lowercase().contains(alias)
            }?.value
            if (matchedPromptApp != null) {
                return ParsedCompoundCommand(
                    nextSlotState = ConversationTaskState.AWAITING_APP_TEXT,
                    appDisplayName = matchedPromptApp.first,
                    targetPackages = matchedPromptApp.second,
                    promptReply = "${matchedPromptApp.first} khol diya. Kya likhna ya puchna hai?"
                )
            }
        }

        return null
    }

    private fun resolveTargetApp(appQuery: String): Pair<String, List<String>>? {
        val lower = appQuery.lowercase().trim()
        KNOWN_PROMPT_APPS.entries.firstOrNull { (alias, _) ->
            lower == alias || lower.contains(alias)
        }?.let { return it.value }

        val installed = appScanner.findBestMatch(appQuery) ?: return null
        return installed.appName to listOf(installed.packageName)
    }

    private fun hasSubmitVerb(lower: String): Boolean {
        return lower.contains("search") ||
            lower.contains("pucho") ||
            lower.contains("pooch") ||
            lower.contains("ask") ||
            lower.contains("bhejo") ||
            lower.contains("send") ||
            lower.contains("karo") ||
            lower.contains("batao") ||
            lower.contains("सर्च") ||
            lower.contains("पूछो")
    }

    private fun cleanRecipient(raw: String): String {
        return raw
            .replace(Regex("""(?i)\b(app|mein|me|pe|par|aur|ko|please|bhai)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanMessageBody(raw: String): String {
        return raw
            .replace(Regex("""(?i)^(?:ki|ke|message\s+karo|message\s+bhejo|msg\s+karo|likho|bhejo|send\s+karo|type\s+karo)\s*"""), "")
            .replace(Regex("""(?i)\s*(?:message\s+bhej\s+do|message\s+bhejo|msg\s+bhejo|send\s+kar\s+do|send\s+karo|bhej\s+do|bhejo|likh\s+do|likho|type\s+karo|kar\s+do|karo|भेजो|लिखो|करो)$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanQuery(raw: String): String {
        return raw
            .replace(Regex("""(?i)^(?:par|pe|mein|me|aur|and|search|play|chalao|dikhao|sunao)\s+"""), "")
            .replace(Regex("""(?i)\s*(?:search\s+kar\s+do|search\s+karo|play\s+kar\s+do|play\s+karo|chalao|chala\s+do|dikhao|sunao|lagao|kar\s+do|karo|search|play|सर्च|चलाओ|दिखाओ)$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanUniversalActionText(raw: String): String {
        return raw
            .replace(Regex("""(?i)^(?:likho|type\s+karo|search\s+karo|pucho|ask|ki)\s+"""), "")
            .replace(Regex("""(?i)\s*(?:search\s+kar\s+do|search\s+karo|type\s+kar\s+do|type\s+karo|likh\s+do|likho|puch\s+lo|pucho|pooch\s+lo|bhej\s+do|bhejo|send\s+karo|kar\s+do|karo|search|सर्च|लिखो|पूछो)$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    companion object {
        private val KNOWN_PROMPT_APPS = linkedMapOf(
            "gemini" to ("Gemini" to listOf("com.google.android.apps.bard")),
            "जेमिनी" to ("Gemini" to listOf("com.google.android.apps.bard")),
            "chatgpt" to ("ChatGPT" to listOf("com.openai.chatgpt")),
            "chat gpt" to ("ChatGPT" to listOf("com.openai.chatgpt")),
            "चैटजीपीटी" to ("ChatGPT" to listOf("com.openai.chatgpt")),
            "google" to ("Google" to listOf("com.google.android.googlequicksearchbox")),
            "गूगल" to ("Google" to listOf("com.google.android.googlequicksearchbox")),
            "chrome" to ("Chrome" to listOf("com.android.chrome")),
            "क्रोम" to ("Chrome" to listOf("com.android.chrome")),
            "perplexity" to ("Perplexity" to listOf("ai.perplexity.app.android")),
            "notes" to ("Notes" to listOf("com.google.android.keep")),
            "keep" to ("Notes" to listOf("com.google.android.keep")),
            "instagram" to ("Instagram" to listOf("com.instagram.android")),
            "insta" to ("Instagram" to listOf("com.instagram.android"))
        )
    }
}
