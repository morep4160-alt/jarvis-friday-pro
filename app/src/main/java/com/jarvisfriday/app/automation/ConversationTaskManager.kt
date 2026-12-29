package com.jarvisfriday.app.automation

import com.jarvisfriday.app.model.ConversationTaskSnapshot
import com.jarvisfriday.app.model.ConversationTaskState
import com.jarvisfriday.app.model.PendingConfirmation

object ConversationTaskManager {
    private const val SLOT_TIMEOUT_MS = 30_000L
    private const val CONFIRM_TIMEOUT_MS = 45_000L
    private val lock = Any()

    private var state: ConversationTaskState = ConversationTaskState.IDLE
    private var recipient: String = ""
    private var message: String = ""
    private var targetAppName: String = ""
    private var targetPackages: List<String> = emptyList()
    private var shouldAutoPlay: Boolean = false
    private var shouldSubmit: Boolean = true
    private var lastUpdatedAt: Long = 0L
    private var pendingConfirmation: PendingConfirmation? = null

    fun currentState(): ConversationTaskState = synchronized(lock) {
        expireIfTimedOutLocked()
        state
    }

    fun isAwaitingInput(): Boolean = synchronized(lock) {
        expireIfTimedOutLocked()
        val hasConfirm = pendingConfirmation?.let {
            System.currentTimeMillis() - it.createdAt < CONFIRM_TIMEOUT_MS
        } == true
        state != ConversationTaskState.IDLE || hasConfirm
    }

    fun getPendingConfirmation(): PendingConfirmation? = synchronized(lock) {
        val current = pendingConfirmation ?: return@synchronized null
        if (System.currentTimeMillis() - current.createdAt >= CONFIRM_TIMEOUT_MS) {
            pendingConfirmation = null
            null
        } else {
            current
        }
    }

    fun setPendingConfirmation(confirmation: PendingConfirmation?) = synchronized(lock) {
        pendingConfirmation = confirmation
    }

    fun snapshot(): ConversationTaskSnapshot = synchronized(lock) {
        expireIfTimedOutLocked()
        ConversationTaskSnapshot(
            state = state,
            recipient = recipient,
            message = message,
            targetAppName = targetAppName,
            targetPackages = targetPackages,
            shouldAutoPlay = shouldAutoPlay,
            shouldSubmit = shouldSubmit
        )
    }

    fun beginWhatsAppRecipient(initialMessage: String = "") = synchronized(lock) {
        state = ConversationTaskState.AWAITING_WA_RECIPIENT
        recipient = ""
        message = initialMessage.trim()
        targetAppName = "WhatsApp"
        targetPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        lastUpdatedAt = System.currentTimeMillis()
    }

    fun setRecipientAndAwaitMessage(name: String) = synchronized(lock) {
        recipient = name.trim()
        state = ConversationTaskState.AWAITING_WA_MESSAGE
        targetAppName = "WhatsApp"
        if (targetPackages.isEmpty()) {
            targetPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        }
        lastUpdatedAt = System.currentTimeMillis()
    }

    fun beginSearchQuery(appName: String, packages: List<String>, autoPlay: Boolean) = synchronized(lock) {
        state = ConversationTaskState.AWAITING_SEARCH_QUERY
        recipient = ""
        message = ""
        targetAppName = appName
        targetPackages = packages
        shouldAutoPlay = autoPlay
        shouldSubmit = true
        lastUpdatedAt = System.currentTimeMillis()
    }

    fun beginAppText(appName: String, packages: List<String>, submit: Boolean = true) = synchronized(lock) {
        state = ConversationTaskState.AWAITING_APP_TEXT
        recipient = ""
        message = ""
        targetAppName = appName
        targetPackages = packages
        shouldAutoPlay = false
        shouldSubmit = submit
        lastUpdatedAt = System.currentTimeMillis()
    }

    fun clear() = synchronized(lock) {
        state = ConversationTaskState.IDLE
        recipient = ""
        message = ""
        targetAppName = ""
        targetPackages = emptyList()
        shouldAutoPlay = false
        shouldSubmit = true
        lastUpdatedAt = 0L
    }

    fun clearAll() = synchronized(lock) {
        clear()
        pendingConfirmation = null
    }

    private fun expireIfTimedOutLocked() {
        if (state != ConversationTaskState.IDLE &&
            lastUpdatedAt > 0L &&
            System.currentTimeMillis() - lastUpdatedAt > SLOT_TIMEOUT_MS
        ) {
            state = ConversationTaskState.IDLE
            recipient = ""
            message = ""
            targetAppName = ""
            targetPackages = emptyList()
            shouldAutoPlay = false
            shouldSubmit = true
            lastUpdatedAt = 0L
        }
    }
}
