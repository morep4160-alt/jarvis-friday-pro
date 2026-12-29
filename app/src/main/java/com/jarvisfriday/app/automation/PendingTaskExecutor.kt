package com.jarvisfriday.app.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvisfriday.app.model.PendingConfirmation
import com.jarvisfriday.app.model.PendingTask
import com.jarvisfriday.app.model.PendingTaskStep
import com.jarvisfriday.app.model.PendingTaskType
import com.jarvisfriday.app.model.TaskExecutionOutcome
import java.util.Locale

class PendingTaskExecutor(
    private val service: JarvisAccessibilityService
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeTask: PendingTask? = null
    private var currentStep: PendingTaskStep = PendingTaskStep.WAIT_WINDOW
    private var stepStartedAt: Long = 0L
    private var waitDelayUntil: Long = 0L
    private var injectedInputNode: AccessibilityNodeInfo? = null
    private var activeCallback: ((TaskExecutionOutcome) -> Unit)? = null
    private var clickedPromptContainerOnce = false
    private var triedPrefixSearch = false
    private var consecutiveFailures = 0
    private var targetPackageSeen = false
    private var clearedMultiSelectOnce = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (activeTask == null) return
            evaluateCurrentStep()
            if (activeTask != null) {
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    fun startTask(task: PendingTask, onComplete: (TaskExecutionOutcome) -> Unit) {
        mainHandler.post {
            cancelActiveTask("")
            activeTask = task
            activeCallback = onComplete
            currentStep = PendingTaskStep.WAIT_WINDOW
            stepStartedAt = System.currentTimeMillis()
            waitDelayUntil = 0L
            injectedInputNode = null
            clickedPromptContainerOnce = false
            triedPrefixSearch = false
            consecutiveFailures = 0
            targetPackageSeen = false
            clearedMultiSelectOnce = false

            evaluateCurrentStep()
            if (activeTask != null) {
                mainHandler.removeCallbacks(pollRunnable)
                mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
            }
        }
    }

    fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (activeTask == null || event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            mainHandler.post {
                if (activeTask != null) {
                    evaluateCurrentStep()
                }
            }
        }
    }

    fun cancelActiveTask(reason: String = "") {
        mainHandler.removeCallbacks(pollRunnable)
        val cb = activeCallback
        activeTask = null
        activeCallback = null
        injectedInputNode = null
        cb?.invoke(TaskExecutionOutcome(success = false, reply = reason))
    }

    private fun transitionTo(nextStep: PendingTaskStep, delayMs: Long = 0L) {
        currentStep = nextStep
        stepStartedAt = System.currentTimeMillis()
        waitDelayUntil = if (delayMs > 0L) System.currentTimeMillis() + delayMs else 0L
        consecutiveFailures = 0
    }

    private fun finishTask(outcome: TaskExecutionOutcome) {
        mainHandler.removeCallbacks(pollRunnable)
        val cb = activeCallback
        activeTask = null
        activeCallback = null
        injectedInputNode = null
        cb?.invoke(outcome)
    }

    private fun recordFailureAndMaybeStop(reason: String) {
        consecutiveFailures++
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            finishTask(TaskExecutionOutcome(success = false, reply = reason))
        }
    }

    private fun evaluateCurrentStep() {
        val task = activeTask ?: return
        val now = System.currentTimeMillis()
        if (waitDelayUntil > now) return

        val root = service.rootInActiveWindow
        val activePkg = (root?.packageName?.toString() ?: service.currentPackageName).orEmpty()

        // If we already saw the target app and user pressed Home/Back or switched away manually -> stop silently!
        if (task.targetPackages.isNotEmpty()) {
            val inTarget = task.targetPackages.any { activePkg.equals(it, ignoreCase = true) }
            if (inTarget) {
                targetPackageSeen = true
            } else if (targetPackageSeen && activePkg.isNotBlank() && activePkg != service.packageName) {
                finishTask(TaskExecutionOutcome(success = false, reply = ""))
                return
            }
        }

        if (now - stepStartedAt > STEP_TIMEOUT_MS) {
            finishTask(TaskExecutionOutcome(success = false, reply = ""))
            return
        }

        when (task.type) {
            PendingTaskType.YOUTUBE_SEARCH_PLAY -> evaluateYouTubeStep(task, root, activePkg)
            PendingTaskType.WHATSAPP_SEND -> evaluateWhatsAppStep(task, root, activePkg)
            PendingTaskType.UNIVERSAL_APP_INPUT -> evaluateUniversalStep(task, root, activePkg)
        }
    }

    // ------------------------------------------------------------------------
    // FLOW 1: YouTube Search & Auto-Play
    // ------------------------------------------------------------------------
    private fun evaluateYouTubeStep(
        task: PendingTask,
        root: AccessibilityNodeInfo?,
        activePkg: String
    ) {
        if (currentStep == PendingTaskStep.WAIT_WINDOW) {
            if (activePkg == "com.google.android.youtube" && root != null) {
                transitionTo(PendingTaskStep.YT_FIND_SEARCH_OR_BOX)
            } else {
                return
            }
        }

        if (root == null) return

        when (currentStep) {
            PendingTaskStep.YT_FIND_SEARCH_OR_BOX -> {
                val existingBox = findYouTubeSearchBox(root)
                if (existingBox != null) {
                    transitionTo(PendingTaskStep.YT_INJECT_QUERY)
                    evaluateYouTubeStep(task, root, activePkg)
                    return
                }
                val searchBtn = findSearchIcon(root)
                if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                    transitionTo(PendingTaskStep.YT_WAIT_SEARCH_BOX, delayMs = 350L)
                }
            }

            PendingTaskStep.YT_WAIT_SEARCH_BOX -> {
                val box = findYouTubeSearchBox(root)
                if (box != null) {
                    transitionTo(PendingTaskStep.YT_INJECT_QUERY)
                    evaluateYouTubeStep(task, root, activePkg)
                }
            }

            PendingTaskStep.YT_INJECT_QUERY -> {
                val box = findYouTubeSearchBox(root) ?: return
                if (injectTextVerified(box, task.query)) {
                    injectedInputNode = box
                    transitionTo(PendingTaskStep.YT_SUBMIT_SEARCH, delayMs = 350L)
                }
            }

            PendingTaskStep.YT_SUBMIT_SEARCH -> {
                val box = injectedInputNode?.takeIf { it.refresh() } ?: findYouTubeSearchBox(root)
                var submitted = false

                if (box != null && triggerImeEnter(box)) {
                    submitted = true
                }
                if (!submitted) {
                    val suggestion = findYouTubeSuggestion(root, task.query)
                    if (suggestion != null && clickNodeOrParent(suggestion)) {
                        submitted = true
                    }
                }
                if (!submitted) {
                    val submitBtn = findSubmitButton(root)
                    if (submitBtn != null && clickNodeOrParent(submitBtn)) {
                        submitted = true
                    }
                }

                if (submitted) {
                    if (task.shouldAutoPlay) {
                        transitionTo(PendingTaskStep.YT_WAIT_RESULTS, delayMs = 1400L)
                    } else {
                        finishTask(
                            TaskExecutionOutcome(
                                success = true,
                                reply = "YouTube par '${task.query}' search kar diya!"
                            )
                        )
                    }
                }
            }

            PendingTaskStep.YT_WAIT_RESULTS -> {
                transitionTo(PendingTaskStep.YT_TAP_FIRST_VIDEO)
                evaluateYouTubeStep(task, root, activePkg)
            }

            PendingTaskStep.YT_TAP_FIRST_VIDEO -> {
                val videoNode = findFirstYouTubeVideoNode(root)
                if (videoNode != null && clickNodeOrParent(videoNode)) {
                    finishTask(
                        TaskExecutionOutcome(
                            success = true,
                            reply = "YouTube par '${task.query}' play kar diya!"
                        )
                    )
                } else {
                    recordFailureAndMaybeStop("")
                }
            }

            else -> Unit
        }
    }

    // ------------------------------------------------------------------------
    // FLOW 2: WhatsApp Search -> Contact -> Message -> RiskGate Send
    // ------------------------------------------------------------------------
    private fun evaluateWhatsAppStep(
        task: PendingTask,
        root: AccessibilityNodeInfo?,
        activePkg: String
    ) {
        if (currentStep == PendingTaskStep.WAIT_WINDOW) {
            if (task.targetPackages.any { activePkg.equals(it, ignoreCase = true) } && root != null) {
                transitionTo(PendingTaskStep.WA_CHECK_OPEN_CHAT_OR_SEARCH)
            } else {
                return
            }
        }

        if (root == null) return

        // Guard against WhatsApp multi-select ("1 selected" / "2 selected"): press Back once to clear selection
        if (!clearedMultiSelectOnce && isWhatsAppMultiSelectActive(root)) {
            clearedMultiSelectOnce = true
            service.goBack()
            waitDelayUntil = System.currentTimeMillis() + 450L
            return
        }

        when (currentStep) {
            PendingTaskStep.WA_CHECK_OPEN_CHAT_OR_SEARCH -> {
                // 1. Already inside the target recipient's chat?
                val contactTitle = findNodeTextByIdSuffix(root, "conversation_contact_name")
                val entryBox = findWhatsAppMessageInput(root)
                if (entryBox != null &&
                    !contactTitle.isNullOrBlank() &&
                    FuzzyMatcher.scoreNameMatch(task.recipient, contactTitle) >= 0.64
                ) {
                    transitionTo(PendingTaskStep.WA_INJECT_MESSAGE)
                    evaluateWhatsAppStep(task, root, activePkg)
                    return
                }

                // 2. Scan currently visible WhatsApp screen FIRST using fuzzy/phonetic similarity
                val visibleMatch = findWhatsAppContactRow(root, task.recipient, minScore = 0.64)
                if (visibleMatch != null && clickNodeOrParent(visibleMatch)) {
                    transitionTo(PendingTaskStep.WA_INJECT_MESSAGE, delayMs = 500L)
                    return
                }

                // 3. Search bar already visible?
                val searchInput = findWhatsAppSearchInput(root)
                if (searchInput != null) {
                    transitionTo(PendingTaskStep.WA_TYPE_RECIPIENT)
                    evaluateWhatsAppStep(task, root, activePkg)
                    return
                }

                // 4. Tap Search icon
                val searchBtn = findSearchIcon(root)
                if (searchBtn != null && clickNodeOrParent(searchBtn)) {
                    transitionTo(PendingTaskStep.WA_TYPE_RECIPIENT, delayMs = 350L)
                }
            }

            PendingTaskStep.WA_TYPE_RECIPIENT -> {
                val searchInput = findWhatsAppSearchInput(root) ?: return
                if (injectTextVerified(searchInput, task.recipient)) {
                    transitionTo(PendingTaskStep.WA_WAIT_RESULTS, delayMs = 1000L)
                }
            }

            PendingTaskStep.WA_WAIT_RESULTS -> {
                transitionTo(PendingTaskStep.WA_CLICK_CONTACT)
                evaluateWhatsAppStep(task, root, activePkg)
            }

            PendingTaskStep.WA_CLICK_CONTACT -> {
                val contactNode = findWhatsAppContactRow(root, task.recipient, minScore = 0.58)
                if (contactNode != null && clickNodeOrParent(contactNode)) {
                    transitionTo(PendingTaskStep.WA_INJECT_MESSAGE, delayMs = 500L)
                    return
                }

                // If ASR mistyped a vowel or tail consonant, retry with a 3-character prefix
                val elapsedInStep = System.currentTimeMillis() - stepStartedAt
                if (!triedPrefixSearch && elapsedInStep >= 2200L && task.recipient.length >= 4) {
                    triedPrefixSearch = true
                    val searchInput = findWhatsAppSearchInput(root)
                    if (searchInput != null && injectTextVerified(searchInput, task.recipient.take(3))) {
                        waitDelayUntil = System.currentTimeMillis() + 1000L
                    }
                }
            }

            PendingTaskStep.WA_INJECT_MESSAGE -> {
                val msgBox = findWhatsAppMessageInput(root) ?: return
                if (injectTextVerified(msgBox, task.message)) {
                    transitionTo(PendingTaskStep.WA_HANDLE_SEND, delayMs = 350L)
                }
            }

            PendingTaskStep.WA_HANDLE_SEND -> {
                val sendBtn = findWhatsAppSendButton(root) ?: return
                val riskDecision = RiskGate.evaluateTap("send", activePkg)
                val mustConfirm = task.requireSendConfirm || riskDecision == RiskGate.Decision.BLOCK
                if (mustConfirm) {
                    finishTask(
                        TaskExecutionOutcome(
                            success = true,
                            reply = "${task.recipient} ke liye '${task.message}' type kar diya hai. Bhej dun?",
                            pendingConfirmation = PendingConfirmation(
                                type = WhatsAppController.CONFIRM_WHATSAPP_SEND,
                                description = "WhatsApp Send: ${task.recipient}",
                                payload = task.message
                            ),
                            shouldContinueListening = true
                        )
                    )
                } else {
                    if (clickNodeOrParent(sendBtn)) {
                        finishTask(
                            TaskExecutionOutcome(
                                success = true,
                                reply = "${task.recipient} ko WhatsApp message bhej diya!"
                            )
                        )
                    }
                }
            }

            else -> Unit
        }
    }

    // ------------------------------------------------------------------------
    // FLOW 3: Universal App Open + Input + Optional Submit
    // ------------------------------------------------------------------------
    private fun evaluateUniversalStep(
        task: PendingTask,
        root: AccessibilityNodeInfo?,
        activePkg: String
    ) {
        if (currentStep == PendingTaskStep.WAIT_WINDOW) {
            val windowMatched = if (task.targetPackages.isNotEmpty()) {
                task.targetPackages.any { activePkg.equals(it, ignoreCase = true) }
            } else {
                activePkg.isNotBlank() &&
                    activePkg != service.packageName &&
                    !activePkg.contains("launcher", ignoreCase = true)
            }
            if (windowMatched && root != null) {
                transitionTo(PendingTaskStep.UNI_FIND_AND_INJECT, delayMs = 350L)
            } else {
                return
            }
        }

        if (root == null) return

        when (currentStep) {
            PendingTaskStep.UNI_FIND_AND_INJECT -> {
                val editable = findBestUniversalEditable(root)
                if (editable != null) {
                    if (injectTextVerified(editable, task.query)) {
                        injectedInputNode = editable
                        if (task.shouldSubmit) {
                            transitionTo(PendingTaskStep.UNI_SUBMIT, delayMs = 350L)
                        } else {
                            finishTask(
                                TaskExecutionOutcome(
                                    success = true,
                                    reply = "${task.appDisplayName} mein '${task.query}' likh diya!"
                                )
                            )
                        }
                    }
                    return
                }

                // Some apps (Google / Chrome / Gemini) show a clickable prompt pill before exposing EditText
                if (!clickedPromptContainerOnce) {
                    val trigger = findClickablePromptTrigger(root)
                    if (trigger != null && clickNodeOrParent(trigger)) {
                        clickedPromptContainerOnce = true
                        waitDelayUntil = System.currentTimeMillis() + 450L
                    }
                }
            }

            PendingTaskStep.UNI_SUBMIT -> {
                val input = injectedInputNode?.takeIf { it.refresh() } ?: findBestUniversalEditable(root)
                val submitBtn = findSubmitButton(root)
                val clickedBtn = submitBtn != null && clickNodeOrParent(submitBtn)
                val imeDone = if (!clickedBtn && input != null) triggerImeEnter(input) else false

                if (clickedBtn || imeDone) {
                    finishTask(
                        TaskExecutionOutcome(
                            success = true,
                            reply = "${task.appDisplayName} mein '${task.query}' submit kar diya!"
                        )
                    )
                } else {
                    finishTask(
                        TaskExecutionOutcome(
                            success = true,
                            reply = "${task.appDisplayName} mein '${task.query}' type kar diya hai."
                        )
                    )
                }
            }

            else -> Unit
        }
    }

    // ------------------------------------------------------------------------
    // Node Search & Injection Helpers
    // ------------------------------------------------------------------------
    private fun injectTextVerified(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.refresh()
        val currentText = node.text?.toString().orEmpty()
        if (setOk && currentText.contains(text, ignoreCase = true)) {
            return true
        }

        // Fallback: Clipboard + ACTION_PASTE for Compose / WebView inputs (Gemini, ChatGPT, etc.)
        return try {
            val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("jarvis_input", text))
            val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            pasted || setOk
        } catch (_: Exception) {
            setOk
        }
    }

    private fun triggerImeEnter(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                return true
            }
        }
        return false
    }

    private fun findSearchIcon(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        // Prefer resource-id matches first
        all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            (id.contains("menu_search") || id.contains("menuitem_search") || id.endsWith(":id/search")) &&
                isNodeOrParentClickable(node)
        }?.let { return it }

        return all.firstOrNull { node ->
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val txt = node.text?.toString()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val isVoice = desc.contains("voice") || id.contains("voice") || desc.contains("mic")
            !isVoice &&
                (desc.contains("search") || txt == "search" || id.contains("search_button")) &&
                isNodeOrParentClickable(node)
        }
    }

    private fun findYouTubeSearchBox(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            node.isEditable && id.contains("search_edit_text")
        } ?: all.firstOrNull { node ->
            node.isEditable || node.className?.toString() == "android.widget.EditText"
        }
    }

    private fun findYouTubeSuggestion(root: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        val firstWord = query.trim().split(" ").firstOrNull()?.lowercase().orEmpty()
        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            if (node.isEditable) return@firstOrNull false
            val txt = node.text?.toString()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            (id.contains("text") || id.contains("suggestion")) &&
                txt.isNotBlank() &&
                (txt.contains(query.lowercase()) || (firstWord.length >= 3 && txt.contains(firstWord))) &&
                isNodeOrParentClickable(node)
        }
    }

    private fun findFirstYouTubeVideoNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val dm = service.resources.displayMetrics
        val minY = (dm.heightPixels * 0.16f).toInt()
        val maxY = (dm.heightPixels * 0.78f).toInt()
        val rect = Rect()
        val adKeywords = listOf(
            "sponsored", "ad ", "install", "watch now", "bgmi air",
            "play store", "download", "shop now", "learn more", "promoted", "get app"
        )

        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            if (node.isEditable) return@firstOrNull false
            node.getBoundsInScreen(rect)
            val inBand = rect.top in minY..maxY && rect.height() > (dm.heightPixels * 0.08f)
            if (!inBand || !isNodeOrParentClickable(node)) return@firstOrNull false
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val txt = node.text?.toString()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val rowContext = "$desc $txt ${collectSiblingContextText(node.parent)}"
            val isAd = adKeywords.any { rowContext.contains(it) } ||
                rowContext.contains("watch") && rowContext.contains("install")
            !isAd &&
                !desc.contains("search") &&
                (desc.contains("ago") || desc.contains("views") || desc.contains("minutes") ||
                    desc.contains("seconds") || id.contains("thumbnail") || id.contains("video"))
        }
    }

    private fun isWhatsAppMultiSelectActive(root: AccessibilityNodeInfo): Boolean {
        val all = collectAllNodes(root)
        val selectedRegex = Regex("""(?i)\b\d+\s+selected\b""")
        return all.any { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            id.contains("action_mode_bar") ||
                selectedRegex.containsMatchIn(txt) ||
                selectedRegex.containsMatchIn(desc)
        }
    }

    private fun findWhatsAppSearchInput(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            node.isEditable && !id.endsWith(":id/entry") &&
                (id.contains("search_src_text") || id.contains("search_input") || id.contains("search"))
        } ?: all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val hint = getHintOrDesc(node)
            node.isEditable && !id.endsWith(":id/entry") && hint.contains("search")
        }
    }

    private fun findWhatsAppContactRow(
        root: AccessibilityNodeInfo,
        recipient: String,
        minScore: Double = 0.58
    ): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        val ignoredHeaders = setOf(
            "chats", "updates", "calls", "communities", "archived",
            "whatsapp", "search", "ask meta ai or search", "meta ai",
            "contacts on whatsapp", "frequently contacted", "recent chats"
        )

        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = 0.0

        for (node in all) {
            if (node.isEditable) continue
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val candidate = txt.ifBlank { desc }
            if (candidate.isBlank()) continue

            val lowerCandidate = candidate.lowercase(Locale.getDefault())
            if (lowerCandidate in ignoredHeaders) continue
            if (!isNodeOrParentClickable(node)) continue

            var score = FuzzyMatcher.scoreNameMatch(recipient, candidate)
            val isContactId = id.contains("conversations_row_contact_name") ||
                id.contains("contactpicker_row_name") ||
                id.contains("row_contact_name")
            if (isContactId) {
                score += 0.05
            }

            // Penalize Business Account / Meta AI rows so personal chats always win
            val parentText = collectSiblingContextText(node.parent)
            if (parentText.contains("business account") ||
                parentText.contains("official business") ||
                parentText.contains("sponsored") ||
                lowerCandidate.contains("business account")
            ) {
                score -= 0.25
            }

            if (score >= minScore && score > bestScore) {
                bestScore = score
                bestNode = node
            }
        }
        return bestNode
    }

    private fun collectSiblingContextText(parent: AccessibilityNodeInfo?): String {
        if (parent == null) return ""
        val sb = StringBuilder()
        for (i in 0 until parent.childCount) {
            val child = parent.getChild(i) ?: continue
            child.text?.toString()?.let { sb.append(it).append(' ') }
            child.contentDescription?.toString()?.let { sb.append(it).append(' ') }
        }
        return sb.toString().lowercase(Locale.getDefault())
    }

    private fun findWhatsAppMessageInput(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            (node.isEditable || node.className?.toString() == "android.widget.EditText") &&
                id.endsWith(":id/entry")
        } ?: all.firstOrNull { node ->
            val hint = getHintOrDesc(node)
            (node.isEditable || node.className?.toString() == "android.widget.EditText") &&
                (hint.contains("message") || hint.contains("type a message"))
        }
    }

    private fun findWhatsAppSendButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        return all.firstOrNull { node ->
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            (id.endsWith(":id/send") || node.contentDescription?.toString()?.equals("Send", ignoreCase = true) == true) &&
                isNodeOrParentClickable(node)
        }
    }

    private fun findBestUniversalEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        val editables = all.filter {
            it.isEditable || it.className?.toString() == "android.widget.EditText"
        }
        if (editables.isEmpty()) return null

        editables.firstOrNull { it.isFocused }?.let { return it }

        val hintKeywords = listOf("ask", "message", "search", "type", "prompt", "chat", "write", "url", "query")
        editables.firstOrNull { node ->
            val meta = getHintOrDesc(node) + " " + (node.viewIdResourceName?.lowercase().orEmpty())
            hintKeywords.any { meta.contains(it) }
        }?.let { return it }

        return editables.firstOrNull()
    }

    private fun findClickablePromptTrigger(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        val keywords = listOf("ask", "message", "search", "type", "prompt")
        return all.firstOrNull { node ->
            if (!isNodeOrParentClickable(node)) return@firstOrNull false
            val meta = getHintOrDesc(node) + " " + (node.text?.toString()?.lowercase().orEmpty())
            val isExcluded = meta.contains("voice") || meta.contains("mic") || meta.contains("camera")
            !isExcluded && keywords.any { meta.contains(it) }
        }
    }

    private fun findSubmitButton(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val all = collectAllNodes(root)
        val keywords = listOf("send", "submit", "search", "ask", "go", "done")
        return all.firstOrNull { node ->
            if (node.isEditable || !isNodeOrParentClickable(node)) return@firstOrNull false
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            val txt = node.text?.toString()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            val combined = "$desc $txt $id"
            val isExcluded = combined.contains("voice") ||
                combined.contains("mic") ||
                combined.contains("speech") ||
                combined.contains("camera") ||
                combined.contains("attach") ||
                combined.contains("clear") ||
                combined.contains("search_edit") ||
                combined.contains("search_box") ||
                combined.contains("search_bar")
            !isExcluded && keywords.any {
                desc == it || txt == it || desc.contains(it) || id.contains("send") || id.contains("submit")
            }
        }
    }

    private fun findNodeTextByIdSuffix(root: AccessibilityNodeInfo, suffix: String): String? {
        val all = collectAllNodes(root)
        return all.firstOrNull {
            it.viewIdResourceName?.lowercase()?.endsWith(suffix.lowercase()) == true
        }?.text?.toString()
    }

    private fun getHintOrDesc(node: AccessibilityNodeInfo): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString()?.lowercase().orEmpty()
        } else {
            ""
        }
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        val txt = node.text?.toString()?.lowercase().orEmpty()
        return "$hint $desc $txt"
    }

    private fun collectAllNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(64)
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty() && result.size < 250) {
            val node = stack.removeLast()
            result.add(node)
            for (i in node.childCount - 1 downTo 0) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return result
    }

    private fun isNodeOrParentClickable(node: AccessibilityNodeInfo?): Boolean {
        var cur = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo?): Boolean {
        var cur = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun timeoutReasonFor(task: PendingTask, step: PendingTaskStep): String {
        return when (step) {
            PendingTaskStep.WAIT_WINDOW -> "${task.appDisplayName} open nahi hua."
            PendingTaskStep.YT_FIND_SEARCH_OR_BOX -> "YouTube Search button nahi mila."
            PendingTaskStep.YT_WAIT_SEARCH_BOX,
            PendingTaskStep.YT_INJECT_QUERY -> "Search box nahi mila."
            PendingTaskStep.YT_SUBMIT_SEARCH -> "YouTube search submit nahi ho paaya."
            PendingTaskStep.YT_WAIT_RESULTS,
            PendingTaskStep.YT_TAP_FIRST_VIDEO -> "YouTube video result nahi mila."
            PendingTaskStep.WA_CHECK_OPEN_CHAT_OR_SEARCH -> "WhatsApp Search button nahi mila."
            PendingTaskStep.WA_TYPE_RECIPIENT -> "WhatsApp search box nahi mila."
            PendingTaskStep.WA_WAIT_RESULTS,
            PendingTaskStep.WA_CLICK_CONTACT -> "Contact '${task.recipient}' nahi mila."
            PendingTaskStep.WA_INJECT_MESSAGE -> "Message box nahi mila."
            PendingTaskStep.WA_HANDLE_SEND -> "Send button nahi mila."
            PendingTaskStep.UNI_FIND_AND_INJECT -> "Input box nahi mila."
            PendingTaskStep.UNI_SUBMIT -> "Submit button nahi mila."
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 400L
        private const val STEP_TIMEOUT_MS = 8000L
        private const val MAX_CONSECUTIVE_FAILURES = 2
    }
}
