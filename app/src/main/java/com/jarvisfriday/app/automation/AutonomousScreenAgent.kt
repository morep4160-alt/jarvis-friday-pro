package com.jarvisfriday.app.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvisfriday.app.ai.ModalApiClient
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.model.TaskExecutionOutcome
import kotlinx.coroutines.delay

class AutonomousScreenAgent(
    private val service: JarvisAccessibilityService,
    private val modalClient: ModalApiClient = ModalApiClient(),
    private val observer: ScreenObserver = ScreenObserver(),
    private val appScanner: AppScanner = AppScanner(service)
) {
    @Volatile
    private var cancelled = false

    @Volatile
    var isRunning: Boolean = false
        private set

    fun cancel(reason: String = "Agent ruk gaya.") {
        cancelled = true
        isRunning = false
    }

    suspend fun runGoal(
        goal: String,
        persona: Persona,
        prefs: AppPreferences,
        onProgress: ((String) -> Unit)? = null
    ): TaskExecutionOutcome {
        if (!prefs.phoneControlEnabled) {
            return TaskExecutionOutcome(
                success = false,
                reply = "Phone control abhi band hai. 'Phone control on karo' bol kar chalu karo."
            )
        }

        cancelled = false
        isRunning = true
        val history = mutableListOf<String>()
        var consecutiveFailures = 0

        try {
            for (step in 1..MAX_STEPS) {
                if (cancelled || !prefs.phoneControlEnabled) {
                    return TaskExecutionOutcome(
                        success = false,
                        reply = if (!prefs.phoneControlEnabled) "Phone control band kar diya." else "Task rok diya."
                    )
                }

                val root = service.rootInActiveWindow
                val snapshot = observer.capture(root, service.currentPackageName.orEmpty())

                if (snapshot.isSensitiveBlocked) {
                    return TaskExecutionOutcome(
                        success = false,
                        reply = snapshot.sensitiveReason
                    )
                }

                onProgress?.invoke("Step $step: Observing ${snapshot.packageName}")
                val action = modalClient.decideAgentAction(
                    goal = goal,
                    currentApp = snapshot.packageName,
                    stepIndex = step,
                    screenNodesJson = snapshot.compactJson,
                    lastActions = history.takeLast(6),
                    persona = persona
                )

                if (cancelled || !prefs.phoneControlEnabled) {
                    return TaskExecutionOutcome(success = false, reply = "Task rok diya.")
                }

                val nodeMap = snapshot.nodes.associateBy { it.nodeId }
                var stepFailed = false
                when (action.act) {
                    "done" -> {
                        return TaskExecutionOutcome(
                            success = true,
                            reply = action.say.ifBlank { "Kaam poora ho gaya." }
                        )
                    }
                    "ask" -> {
                        return TaskExecutionOutcome(
                            success = true,
                            reply = action.say.ifBlank { "Thoda clear batao, aage kya karna hai?" },
                            shouldContinueListening = true
                        )
                    }
                    "chat" -> {
                        return TaskExecutionOutcome(
                            success = true,
                            reply = action.say.ifBlank { "Samajh gaya." }
                        )
                    }
                    "open_app" -> {
                        val target = CommandVerbSanitizer.stripActionVerbs(action.target).ifBlank { action.target }
                        val launched = appScanner.launchByName(target, minScore = 0.50)
                        if (launched != null) {
                            history.add("open_app:${launched.appName}:ok")
                            delay(STEP_SETTLE_MS)
                            val fg = service.currentPackageName.orEmpty()
                            if (fg.equals(launched.packageName, ignoreCase = true)) {
                                history.add("fg_verified:${launched.packageName}")
                            }
                        } else {
                            history.add("open_app:$target:not_found")
                            return TaskExecutionOutcome(
                                success = false,
                                reply = "'$target' app phone mein nahi mila."
                            )
                        }
                    }
                    "close_app" -> {
                        val ok = service.goHome()
                        history.add("close_app:$ok")
                        return TaskExecutionOutcome(
                            success = ok,
                            reply = action.say.ifBlank { if (ok) "App band kar diya." else "Home screen par nahi ja paaya." }
                        )
                    }
                    "nav" -> {
                        val ok = when (action.target.lowercase()) {
                            "back" -> service.goBack()
                            "recents" -> service.openRecents()
                            "notifications" -> service.openNotifications()
                            else -> service.goHome()
                        }
                        if (!ok) stepFailed = true
                        history.add("nav:${action.target}:$ok")
                    }
                    "scroll" -> {
                        val ok = if (action.direction == "up") service.scrollUp() else service.scrollDown()
                        if (!ok) stepFailed = true
                        history.add("scroll:${action.direction}:$ok")
                    }
                    "click" -> {
                        val nodeInfo = nodeMap[action.nodeId]
                        if (nodeInfo == null) {
                            stepFailed = true
                            history.add("click:${action.nodeId}:missing")
                        } else if (SensitiveScreenGuard.isSensitiveField(nodeInfo.label, nodeInfo.isPassword)) {
                            return TaskExecutionOutcome(
                                success = false,
                                reply = "Ye sensitive payment ya security button hai. Ise aap khud tap karo."
                            )
                        } else {
                            val ok = clickNodeOrParent(nodeInfo.node)
                            if (!ok) stepFailed = true
                            history.add("click:${action.nodeId}(${nodeInfo.label.take(20)}):$ok")
                        }
                    }
                    "type" -> {
                        val nodeInfo = nodeMap[action.nodeId]
                        if (nodeInfo == null) {
                            stepFailed = true
                            history.add("type:${action.nodeId}:missing")
                        } else if (SensitiveScreenGuard.isSensitiveField(nodeInfo.label, nodeInfo.isPassword)) {
                            return TaskExecutionOutcome(
                                success = false,
                                reply = "Password, OTP ya PIN field mein auto-type safe nahi hai. Aap khud type karo."
                            )
                        } else {
                            val typed = injectTextVerified(nodeInfo.node, action.text)
                            var submitted = false
                            if (typed && action.submit) {
                                submitted = triggerImeEnter(nodeInfo.node)
                            }
                            if (!typed) stepFailed = true
                            history.add("type:${action.nodeId}:$typed:submit=$submitted")
                        }
                    }
                }

                if (stepFailed) {
                    consecutiveFailures++
                    if (consecutiveFailures >= 2) {
                        return TaskExecutionOutcome(success = false, reply = "")
                    }
                } else {
                    consecutiveFailures = 0
                }

                delay(STEP_SETTLE_MS)
            }

            return TaskExecutionOutcome(success = false, reply = "")
        } finally {
            isRunning = false
        }
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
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

    private fun injectTextVerified(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        node.refresh()
        if (setOk && node.text?.toString()?.contains(text, ignoreCase = true) == true) {
            return true
        }
        return try {
            val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("jf_input", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE) || setOk
        } catch (_: Exception) {
            setOk
        }
    }

    private fun triggerImeEnter(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return false
    }

    companion object {
        private const val MAX_STEPS = 12
        private const val STEP_SETTLE_MS = 900L
    }
}
