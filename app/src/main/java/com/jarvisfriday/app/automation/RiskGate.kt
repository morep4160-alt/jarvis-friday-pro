package com.jarvisfriday.app.automation

object RiskGate {
    enum class Decision {
        ALLOW,
        REQUIRE_CONFIRMATION,
        BLOCK
    }

    private val BLOCKED_KEYWORDS = listOf(
        "factory reset",
        "erase all data",
        "delete account",
        "permanently delete",
        "transfer money",
        "send money",
        "pay now",
        "confirm payment",
        "proceed to pay",
        "upi pin",
        "format sd",
        "clear all data"
    )

    private val CONFIRM_KEYWORDS = listOf(
        "send",
        "bhejo",
        "delete",
        "uninstall",
        "remove",
        "logout",
        "log out",
        "sign out",
        "call",
        "order",
        "buy",
        "purchase",
        "pay"
    )

    fun evaluateTap(targetLabel: String, currentPackage: String? = null): Decision {
        val lower = targetLabel.lowercase().trim()
        if (lower.isEmpty()) return Decision.ALLOW

        if (BLOCKED_KEYWORDS.any { lower.contains(it) }) {
            return Decision.BLOCK
        }

        val isWhatsApp = currentPackage?.contains("whatsapp", ignoreCase = true) == true
        if (isWhatsApp && (lower == "send" || lower.contains("send"))) {
            return Decision.REQUIRE_CONFIRMATION
        }

        if (CONFIRM_KEYWORDS.any { lower == it || lower.startsWith("$it ") || lower.contains(" $it ") }) {
            return Decision.REQUIRE_CONFIRMATION
        }

        return Decision.ALLOW
    }
}
