package com.jarvisfriday.app.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.model.PendingTask
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.model.TaskExecutionOutcome

class JarvisAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingTaskExecutor = PendingTaskExecutor(this)
    private val autonomousAgent by lazy { AutonomousScreenAgent(this) }

    @Volatile
    var currentPackageName: String? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            currentPackageName = pkg
        }
        pendingTaskExecutor.onAccessibilityEvent(event)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        cancelActiveAgent("Accessibility service band ho gayi.")
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun executePendingTask(task: PendingTask, onComplete: (TaskExecutionOutcome) -> Unit) {
        pendingTaskExecutor.startTask(task, onComplete)
    }

    fun cancelActiveAgent(reason: String = "Task rok diya.") {
        pendingTaskExecutor.cancelActiveTask(reason)
        autonomousAgent.cancel(reason)
    }

    fun isAgentRunning(): Boolean = autonomousAgent.isRunning

    suspend fun runAutonomousGoal(
        goal: String,
        persona: Persona,
        prefs: AppPreferences,
        onProgress: ((String) -> Unit)? = null
    ): TaskExecutionOutcome {
        return autonomousAgent.runGoal(goal, persona, prefs, onProgress)
    }

    fun readScreenText(maxChars: Int = 1800): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        collectText(root, sb, maxChars)
        return sb.toString().trim()
    }

    private fun collectText(node: AccessibilityNodeInfo?, sb: StringBuilder, maxChars: Int) {
        if (node == null || sb.length >= maxChars) return
        val txt = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        if (!txt.isNullOrBlank()) {
            sb.append(txt).append(". ")
        } else if (!desc.isNullOrBlank()) {
            sb.append(desc).append(". ")
        }
        for (i in 0 until node.childCount) {
            if (sb.length >= maxChars) break
            collectText(node.getChild(i), sb, maxChars)
        }
    }

    fun tapByText(targetText: String, bypassConfirmCheck: Boolean = false): Pair<Boolean, String> {
        val root = rootInActiveWindow ?: return false to "Screen access unavailable."
        val query = targetText.trim()
        if (query.isEmpty()) return false to "Kya tap karna hai ye batao."

        val risk = RiskGate.evaluateTap(query, currentPackageName)
        if (risk == RiskGate.Decision.BLOCK) {
            return false to "Safety ke liye '$query' par auto-tap block kar diya gaya hai."
        }
        if (risk == RiskGate.Decision.REQUIRE_CONFIRMATION && !bypassConfirmCheck) {
            return false to "CONFIRM_REQUIRED:$query"
        }

        val matches = root.findAccessibilityNodeInfosByText(query)
        val node = matches?.firstOrNull { isNodeOrParentClickable(it) }
            ?: findNodeByContentDesc(root, query)
            ?: return false to "'$query' screen par nahi mila."

        val clicked = clickNodeOrParent(node)
        return if (clicked) {
            true to "'$query' par tap kar diya."
        } else {
            false to "'$query' mila, par tap nahi ho paaya."
        }
    }

    fun typeInFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findEditableNode(root)
            ?: return false
        focused.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        focused.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        focused.refresh()
        if (setOk && focused.text?.toString()?.contains(text, ignoreCase = true) == true) {
            return true
        }
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("jarvis_input", text))
            focused.performAction(AccessibilityNodeInfo.ACTION_PASTE) || setOk
        } catch (_: Exception) {
            setOk
        }
    }

    fun clickWhatsAppSendButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        val sendCandidates = listOf(
            "com.whatsapp:id/send",
            "com.whatsapp.w4b:id/send"
        )
        for (id in sendCandidates) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val clickable = nodes?.firstOrNull { isNodeOrParentClickable(it) }
            if (clickable != null && clickNodeOrParent(clickable)) {
                return true
            }
        }
        val byDesc = findNodeByContentDesc(root, "Send")
        return byDesc != null && clickNodeOrParent(byDesc)
    }

    fun scrollDown(): Boolean {
        val root = rootInActiveWindow
        if (root != null && tryScrollNode(root, forward = true)) return true
        return performVerticalSwipe(fromYFraction = 0.78f, toYFraction = 0.25f)
    }

    fun scrollUp(): Boolean {
        val root = rootInActiveWindow
        if (root != null && tryScrollNode(root, forward = false)) return true
        return performVerticalSwipe(fromYFraction = 0.28f, toYFraction = 0.78f)
    }

    fun swipeNextReel(): Boolean = performVerticalSwipe(fromYFraction = 0.80f, toYFraction = 0.18f, durationMs = 260L)

    fun swipePreviousReel(): Boolean = performVerticalSwipe(fromYFraction = 0.22f, toYFraction = 0.82f, durationMs = 260L)

    fun scrollLeft(): Boolean = performHorizontalSwipe(fromXFraction = 0.82f, toXFraction = 0.18f)

    fun scrollRight(): Boolean = performHorizontalSwipe(fromXFraction = 0.18f, toXFraction = 0.82f)

    fun performHorizontalSwipe(fromXFraction: Float, toXFraction: Float, durationMs: Long = 300L): Boolean {
        val dm = resources.displayMetrics
        val y = dm.heightPixels * 0.5f
        val startX = dm.widthPixels * fromXFraction
        val endX = dm.widthPixels * toXFraction

        val path = Path().apply {
            moveTo(startX, y)
            lineTo(endX, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performVerticalSwipe(fromYFraction: Float, toYFraction: Float, durationMs: Long = 320L): Boolean {
        val dm = resources.displayMetrics
        val x = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * fromYFraction
        val endY = dm.heightPixels * toYFraction

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun scheduleAutoTapFirstYouTubeResult(delayMs: Long = 2200L) {
        mainHandler.postDelayed({
            tapFirstYouTubeVideoResult()
        }, delayMs)
    }

    private fun tapFirstYouTubeVideoResult(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (!pkg.contains("youtube", ignoreCase = true)) return false
        // Avoid blind coordinate taps that could hit sponsored ads / Play Store banners
        return false
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun openQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun openSplitScreen(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
    }

    fun takeScreenshotAction(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    fun lockScreenAction(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    fun isWhatsAppInForeground(): Boolean {
        val pkg = currentPackageName?.lowercase().orEmpty()
        return pkg.contains("com.whatsapp")
    }

    fun isWhatsAppChatOpen(): Boolean {
        if (!isWhatsAppInForeground()) return false
        val root = rootInActiveWindow ?: return false
        val entries = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry")
        val bizEntries = root.findAccessibilityNodeInfosByViewId("com.whatsapp.w4b:id/entry")
        return (!entries.isNullOrEmpty()) || (!bizEntries.isNullOrEmpty())
    }

    private fun tryScrollNode(node: AccessibilityNodeInfo, forward: Boolean): Boolean {
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (tryScrollNode(child, forward)) return true
        }
        return false
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun findNodeByContentDesc(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
        if (desc.contains(query.lowercase())) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByContentDesc(node.getChild(i), query)
            if (found != null) return found
        }
        return null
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

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        fun isEnabled(): Boolean = instance != null
    }
}
