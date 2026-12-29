package com.jarvisfriday.app.automation

object CommandVerbSanitizer {

    // All action verbs to strictly strip in both Devanagari and Roman Hinglish
    private val STRIP_VERBS_REGEX = Regex(
        """(?iu)(?:^|\s)(?:खोल\s*दे|खोल\s*दो|खोलना|खोलो|खोल|चला\s*दो|चलाओ|चालू\s*करो|चालू|भेज\s*दो|भेजो|भेज|लिख\s*दो|लिखो|लिख|सर्च\s*करो|सर्च|ढूंढो|ढूँढो|कर\s*दो|करो|कर|khol\s*de|khol\s*do|kholna|kholo|khol|chala\s*do|chalao|chalu\s*karo|chalu|open\s*karo|open\s*kar\s*do|open|launch|start|play\s*karo|play|search\s*karo|search|dhundo|bhej\s*do|bhejo|bhej|send\s*karo|send|likh\s*do|likho|likh|type\s*karo|type|kar\s*do|karo|kar|aur|and|phir|then|usme|usmein|isme|ismein|mein|me|pe|par|dikhao|sunao|lagao|please|pls|app|do|de|ki|ke)(?=\s|$)"""
    )

    private val STANDALONE_VERBS = setOf(
        "खोलो", "खोल", "खोलना", "खोल दे", "खोल दो",
        "kholo", "khol", "kholna", "open", "karo", "kar",
        "chalu", "chalao", "bhejo", "bhej", "send",
        "likho", "likh", "search", "dhundo", "play",
        "aur", "usme", "isme", "mein", "me", "pe", "par",
        "do", "de", "app", "please"
    )

    fun stripActionVerbs(raw: String): String {
        var cleaned = raw.trim()
        if (cleaned.isEmpty()) return ""
        // Strip repeatedly to handle consecutive verbs like "kholo aur search karo"
        repeat(3) {
            cleaned = cleaned.replace(STRIP_VERBS_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }
        // Final token-level filter for Devanagari/mixed punctuation boundaries
        val tokens = cleaned
            .split(Regex("""\s+"""))
            .map { it.trim(',', '.', '!', '?', ':', ';', '"', '\'') }
            .filter { it.isNotBlank() && it.lowercase() !in STANDALONE_VERBS }
        return tokens.joinToString(" ").trim()
    }

    fun isOnlyVerbOrEmpty(raw: String): Boolean {
        return stripActionVerbs(raw).isBlank()
    }
}
