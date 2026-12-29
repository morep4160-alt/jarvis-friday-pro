package com.jarvisfriday.app.automation

object SensitiveScreenGuard {
    private val SENSITIVE_PACKAGES = listOf(
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user",
        "net.one97.paytm",
        "in.org.npci.upiapp",
        "com.amazon.mShop.android.shopping",
        "com.sbi.",
        "com.icicibank.",
        "com.hdfcbank.",
        "com.axis.",
        "com.kotak."
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "enter upi pin",
        "upi pin",
        "enter otp",
        "one time password",
        "cvv",
        "card number",
        "netbanking",
        "confirm payment",
        "proceed to pay",
        "pay now",
        "mpin"
    )

    fun isSensitivePackage(packageName: String): Boolean {
        val lower = packageName.lowercase()
        return SENSITIVE_PACKAGES.any { lower.contains(it) }
    }

    fun isSensitiveField(label: String, isPassword: Boolean): Boolean {
        if (isPassword) return true
        val lower = label.lowercase()
        return SENSITIVE_KEYWORDS.any { lower.contains(it) }
    }
}
