package com.jarvisfriday.app.automation

object DevanagariAliases {
    val ALIAS_MAP: Map<String, List<String>> = mapOf(
        "whatsapp" to listOf("व्हाट्सएप", "व्हाट्सऐप", "वाट्सएप", "वॉट्सएप", "watsap", "whatsup"),
        "youtube" to listOf("यूट्यूब", "युट्यूब", "यू ट्यूब", "yt", "you tube"),
        "instagram" to listOf("इंस्टाग्राम", "इंस्टा", "insta", "instagram"),
        "facebook" to listOf("फेसबुक", "fb"),
        "chrome" to listOf("क्रोम", "ब्राउज़र", "browser", "google chrome"),
        "maps" to listOf("मैप्स", "गूगल मैप्स", "नक्शा", "google maps"),
        "camera" to listOf("कैमरा", "केमरा", "cam"),
        "gallery" to listOf("गैलरी", "फोटो", "फ़ोटो", "photos", "google photos"),
        "settings" to listOf("सेटिंग्स", "सेटिंग", "setting"),
        "phone" to listOf("फ़ोन", "फोन", "डायलर", "कॉल", "dialer", "call"),
        "messages" to listOf("मैसेज", "संदेश", "एसएमएस", "sms", "messaging"),
        "spotify" to listOf("स्पॉटिफाई", "स्पॉटिफ़ाई", "गाने", "music"),
        "telegram" to listOf("टेलीग्राम", "tg"),
        "paytm" to listOf("पेटीएम"),
        "phonepe" to listOf("फोनपे", "फ़ोनपे", "phone pay"),
        "google pay" to listOf("जीपे", "गूगल पे", "gpay"),
        "zomato" to listOf("ज़ोमैटो", "जोमैटो"),
        "swiggy" to listOf("स्विगी"),
        "amazon" to listOf("अमेज़न", "अमेजन", "ऐमज़ॉन"),
        "flipkart" to listOf("फ्लिपकार्ट", "फ़्लिपकार्ट"),
        "netflix" to listOf("नेटफ्लिक्स", "नेटफ़्लिक्स"),
        "hotstar" to listOf("हॉटस्टार", "डिज़्नी"),
        "gmail" to listOf("जीमेल", "ईमेल", "email", "mail"),
        "calculator" to listOf("कैलकुलेटर", "कैल्कुलेटर", "calc"),
        "calendar" to listOf("कैलेंडर"),
        "clock" to listOf("घड़ी", "अलार्म", "alarm", "timer"),
        "contacts" to listOf("कॉन्टैक्ट्स", "संपर्क", "contact"),
        "files" to listOf("फ़ाइल", "फाइल", "files", "file manager"),
        "play store" to listOf("प्ले स्टोर", "playstore", "store"),
        "snapchat" to listOf("स्नैपचैट", "स्नैप"),
        "x" to listOf("ट्विटर", "twitter"),
        "uber" to listOf("उबर"),
        "ola" to listOf("ओला"),
        "rapido" to listOf("रैपिडो"),
        "meesho" to listOf("मीशो"),
        "chatgpt" to listOf("चैटजीपीटी", "chat gpt"),
        "gemini" to listOf("जेमिनी", "bard"),
        "perplexity" to listOf("परप्लेक्सिटी"),
        "free fire" to listOf("फ्री फायर", "free fire india", "free fire max", "ff", "freefire"),
        "bgmi" to listOf("pubg", "बीजीएमआई", "battlegrounds"),
        "capcut" to listOf("कैपकट", "cap cut"),
        "studio" to listOf("yt studio", "youtube studio", "वाईटी स्टूडियो", "स्टूडियो")
    )

    fun resolveAliasQuery(rawQuery: String): String {
        val cleaned = rawQuery.lowercase().trim()
        for ((canonical, aliases) in ALIAS_MAP) {
            if (cleaned == canonical) return canonical
            if (aliases.any { cleaned == it || cleaned.contains(it) }) {
                return canonical
            }
        }
        return cleaned
    }
}
