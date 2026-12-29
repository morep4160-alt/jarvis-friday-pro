package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import com.jarvisfriday.app.ai.AiRouter
import com.jarvisfriday.app.ai.CurrencyClient
import com.jarvisfriday.app.ai.DualAgentOrchestrator
import com.jarvisfriday.app.ai.PromptSanitizer
import com.jarvisfriday.app.ai.WeatherClient
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.data.CountdownStore
import com.jarvisfriday.app.data.ExpenseStore
import com.jarvisfriday.app.data.HabitStore
import com.jarvisfriday.app.data.MemoryStore
import com.jarvisfriday.app.data.NotesStore
import com.jarvisfriday.app.data.SmartDataExporter
import com.jarvisfriday.app.data.TodoStore
import com.jarvisfriday.app.model.CommandResult
import com.jarvisfriday.app.model.ConversationTaskState
import com.jarvisfriday.app.model.PendingConfirmation
import com.jarvisfriday.app.model.PendingTask
import com.jarvisfriday.app.model.PendingTaskType
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.model.TaskExecutionOutcome
import com.jarvisfriday.app.ui.PermissionHelper
import com.jarvisfriday.app.voice.PersonaSwitchDetector
import com.jarvisfriday.app.voice.PhoneControlSwitchDetector
import com.jarvisfriday.app.voice.StopPhraseDetector
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

class CommandProcessor(
    private val context: Context,
    private val prefs: AppPreferences,
    private val memoryStore: MemoryStore,
    private val notesStore: NotesStore,
    private val expenseStore: ExpenseStore,
    private val todoStore: TodoStore,
    private val habitStore: HabitStore,
    private val countdownStore: CountdownStore,
    private val aiRouter: AiRouter
) {
    private val appScanner = AppScanner(context)
    private val compoundParser = CompoundCommandParser(appScanner)
    private val whatsAppController = WhatsAppController(context)
    private val youTubeController = YouTubeController(context)
    private val deviceController = DeviceController(context)
    private val mapsNavigator = MapsNavigator(context)
    private val emergencyController = EmergencyController(context, prefs)
    private val utilityEngine = OfflineUtilityEngine(context, prefs)
    private val weatherClient = WeatherClient()
    private val currencyClient = CurrencyClient()
    private val summaryExporter = SmartDataExporter(context)

    suspend fun process(
        rawInput: String,
        activePersona: Persona,
        history: List<Pair<String, String>>,
        onAppTaskExecuting: (() -> Unit)? = null
    ): CommandResult {
        val text = rawInput.trim()
        val lower = text.lowercase()

        if (text.isEmpty()) {
            return CommandResult(handled = true, reply = "")
        }

        // 0. Voice Master Switch: Phone Control ON / OFF
        PhoneControlSwitchDetector.detect(text)?.let { enable ->
            prefs.phoneControlEnabled = enable
            if (!enable) {
                JarvisAccessibilityService.instance?.cancelActiveAgent("Phone control band kar diya.")
                ConversationTaskManager.clearAll()
            }
            val reply = if (enable) {
                "Phone control ON kar diya. Ab bolo kya karna hai?"
            } else {
                "Phone control OFF kar diya. Ab main sirf chat assistant hoon."
            }
            return CommandResult(
                handled = true,
                reply = reply,
                shouldContinueListening = true
            )
        }

        // 1. Handle active confirmation gate (e.g. WhatsApp Send or risky tap)
        ConversationTaskManager.getPendingConfirmation()?.let { pending ->
            if (StopPhraseDetector.isConfirmationYes(lower)) {
                ConversationTaskManager.setPendingConfirmation(null)
                if (!prefs.phoneControlEnabled) {
                    return CommandResult(handled = true, reply = "Phone control abhi band hai.")
                }
                return when (pending.type) {
                    WhatsAppController.CONFIRM_WHATSAPP_SEND ->
                        whatsAppController.executeConfirmedSend()
                    CONFIRM_RISKY_TAP -> {
                        val acc = JarvisAccessibilityService.instance
                        val res = acc?.tapByText(pending.payload, bypassConfirmCheck = true)
                        CommandResult(
                            handled = true,
                            reply = res?.second ?: accessibilityMissingResult().reply
                        )
                    }
                    else -> CommandResult(handled = true, reply = "Confirmed!")
                }
            }
            if (StopPhraseDetector.isConfirmationNo(lower)) {
                ConversationTaskManager.setPendingConfirmation(null)
                return CommandResult(handled = true, reply = "Theek hai, cancel kar diya.")
            }
        }

        // 2. Sleep / Stop phrases (always cancel any active agent loop & pending slot)
        if (StopPhraseDetector.isStopCommand(text)) {
            JarvisAccessibilityService.instance?.cancelActiveAgent("Task rok diya.")
            ConversationTaskManager.clearAll()
            val sleepMsg = if (activePersona == Persona.JARVIS) {
                "Theek hai, so raha hoon. Jab zaroorat ho Jarvis bol dena."
            } else {
                "Theek hai, aaram kar rahi hoon. Jab zaroorat ho Friday bol dena."
            }
            return CommandResult(
                handled = true,
                reply = sleepMsg,
                shouldSleep = true,
                shouldContinueListening = false
            )
        }

        // 3. Cancel / Reset active multi-turn slot filling or running agent
        if ((ConversationTaskManager.currentState() != ConversationTaskState.IDLE ||
                JarvisAccessibilityService.instance?.isAgentRunning() == true) && isCancelPhrase(lower)
        ) {
            JarvisAccessibilityService.instance?.cancelActiveAgent("Task cancel kar diya.")
            ConversationTaskManager.clear()
            return CommandResult(handled = true, reply = "Theek hai, cancel kar diya.")
        }

        // 4. Global instant navigation / Shorts swipe (only when Phone Control is ON)
        if (prefs.phoneControlEnabled && isGlobalQuickCommand(lower)) {
            youTubeController.tryHandle(text)?.let { return it }
            handleAccessibilityCommand(text, lower)?.let {
                if (it.pendingConfirmation != null) {
                    ConversationTaskManager.setPendingConfirmation(it.pendingConfirmation)
                }
                return it
            }
        }

        // 5. Multi-turn slot filling (only when Phone Control is ON)
        if (prefs.phoneControlEnabled) {
            handleActiveSlotState(text, onAppTaskExecuting)?.let { return it }
        }

        // 6. Creator identity (explicit requirement: Pawan Mourya)
        if (PromptSanitizer.isCreatorQuestion(text)) {
            return CommandResult(handled = true, reply = PromptSanitizer.creatorReply(activePersona))
        }

        // 7. Sleep Timer
        if (lower.contains("sleep timer") || (lower.contains("minute baad") && lower.contains("so"))) {
            val mins = Regex("""(\d{1,3})""").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 15
            return CommandResult(
                handled = true,
                reply = "$mins minute ka sleep timer laga diya! Uske baad main so jaoonga.",
                sleepTimerMinutes = mins
            )
        }

        // 8. Persona switching (Hindi/Hinglish & English)
        PersonaSwitchDetector.detect(text)?.let { targetPersona ->
            prefs.activePersona = targetPersona
            val reply = if (targetPersona == Persona.FRIDAY) {
                "Hey! Ab main FRIDAY bol rahi hoon. Batao kya baat karni hai?"
            } else {
                "Yo! JARVIS reporting for duty. Bolo kya kaam hai?"
            }
            return CommandResult(
                handled = true,
                reply = reply,
                personaOverride = targetPersona
            )
        }

        // 9. Dual-Agent Discussion trigger
        if (DualAgentOrchestrator.shouldTrigger(text)) {
            return CommandResult(
                handled = true,
                triggerDualDiscussionTopic = text
            )
        }

        // 10. Persistent Long-Term Memory commands
        handleMemoryCommand(text, lower)?.let { return it }

        // 11. Smart Everyday Features (Notes/Scripts, Expense/Kharcha, To-Do, Habits, Countdowns)
        handleNotesCommand(text, lower)?.let { return it }
        handleExpenseCommand(text, lower)?.let { return it }
        handleTodoCommand(text, lower)?.let { return it }
        handleHabitCommand(text, lower)?.let { return it }
        handleCountdownCommand(lower)?.let { return it }

        // 12. Daily Briefing & Live Weather (Bhopal default)
        if (lower.contains("briefing") || lower.contains("morning brief") || lower.contains("aaj ka update")) {
            val weather = weatherClient.fetchWeather(prefs.weatherCity)
            val battery = deviceController.getBatteryReport()
            val summary = summaryExporter.buildBriefSummary()
            return CommandResult(
                handled = true,
                reply = "Daily Briefing: $weather $battery $summary"
            )
        }
        if (lower.contains("weather") || lower.contains("mausam") || lower.contains("temperature") || lower.contains("मौसम")) {
            val city = extractCity(lower) ?: prefs.weatherCity
            val report = weatherClient.fetchWeather(city)
            return CommandResult(handled = true, reply = report)
        }

        // 13. Live Currency Converter
        handleCurrencyCommand(lower)?.let { return it }

        // 14. Emergency Mode & Google Maps Navigation
        emergencyController.tryHandle(text)?.let { return it }
        mapsNavigator.tryHandle(text)?.let { return it }

        // 15-20. Phone Control actions (strictly gated by master switch phoneControlEnabled)
        if (prefs.phoneControlEnabled) {
            // 15. Play Store install/download goals -> Autonomous Observe-Think-Act Agent
            if (isPlayStoreInstallGoal(lower)) {
                val acc = JarvisAccessibilityService.instance
                    ?: return accessibilityMissingResult()
                onAppTaskExecuting?.invoke()
                val outcome = acc.runAutonomousGoal(text, activePersona, prefs)
                return CommandResult(
                    handled = true,
                    reply = outcome.reply,
                    launchedExternalApp = true,
                    shouldContinueListening = outcome.shouldContinueListening
                )
            }

            // 15b. Compound Multi-Step Commands BEFORE plain app launch or LLM chat
            compoundParser.parse(text, prefs.requireWhatsAppSendConfirm)?.let { parsed ->
                return executeParsedCompound(parsed, onAppTaskExecuting)
            }

            // 16. YouTube Shorts / Reel swipe & inside-WhatsApp quick typing
            youTubeController.tryHandle(text)?.let { return it }
            whatsAppController.tryHandle(text)?.let {
                if (it.pendingConfirmation != null) {
                    ConversationTaskManager.setPendingConfirmation(it.pendingConfirmation)
                }
                return it
            }

            // 17. Accessibility Screen Automation
            handleAccessibilityCommand(text, lower)?.let {
                if (it.pendingConfirmation != null) {
                    ConversationTaskManager.setPendingConfirmation(it.pendingConfirmation)
                }
                return it
            }

            // 18. Offline Device Controls
            deviceController.tryHandle(text)?.let { return it }

            // 19. Offline Utility Engine (Discount/GST/Math, Clipboard, Password, Coin, Dice, Keep Screen On)
            utilityEngine.tryHandle(text)?.let { return it }

            // 20. Open App via AppScanner (dynamic InstalledAppRegistry + fuzzy matching)
            handleOpenAppCommand(text, lower)?.let { return it }

            // 20b. Direct short app name without "kholo"
            if (!isQuestionUtterance(lower) && text.split(Regex("""\s+""")).size <= 4) {
                appScanner.findBestMatchWithScore(text, minScore = 0.72)?.let { (app, _) ->
                    if (appScanner.launchApp(app)) {
                        return CommandResult(
                            handled = true,
                            reply = "${app.appName} khol diya!",
                            launchedExternalApp = true
                        )
                    }
                }
            }

            // 20c. If inside an open WhatsApp chat and user spoke a short non-question phrase, type locally
            val acc = JarvisAccessibilityService.instance
            if (acc != null && acc.isWhatsAppChatOpen() && !isQuestionUtterance(lower) && text.split(Regex("""\s+""")).size <= 6) {
                val typed = acc.typeInFocusedField(text)
                if (typed) {
                    val confirm = PendingConfirmation(
                        type = WhatsAppController.CONFIRM_WHATSAPP_SEND,
                        description = "WhatsApp message bhejna: $text",
                        payload = text
                    )
                    ConversationTaskManager.setPendingConfirmation(confirm)
                    return CommandResult(
                        handled = true,
                        reply = "Maine '$text' type kar diya hai. Bhej dun?",
                        pendingConfirmation = confirm,
                        shouldContinueListening = true,
                        awaitingSlotInput = true
                    )
                }
            }

            // 20d. Generic complex screen-action requests -> Autonomous Observe-Think-Act Agent
            if (isGenericAgentActionGoal(lower)) {
                val accSvc = JarvisAccessibilityService.instance
                    ?: return accessibilityMissingResult()
                onAppTaskExecuting?.invoke()
                val outcome = accSvc.runAutonomousGoal(text, activePersona, prefs)
                return CommandResult(
                    handled = true,
                    reply = outcome.reply,
                    shouldContinueListening = outcome.shouldContinueListening
                )
            }
        } else {
            // Still allow safe read-only device info/math utilities when phone control is OFF
            utilityEngine.tryHandle(text)?.let { return it }
        }

        // 21. Fallback to live AI (Modal free backend or user's Groq key) with persistent memories injected
        val aiReply = aiRouter.sendMessage(text, activePersona, history)
        return CommandResult(
            handled = true,
            reply = PromptSanitizer.cleanReply(aiReply.text),
            audioBase64 = aiReply.audioBase64
        )
    }

    private suspend fun handleActiveSlotState(
        text: String,
        onAppTaskExecuting: (() -> Unit)?
    ): CommandResult? {
        val snap = ConversationTaskManager.snapshot()
        return when (snap.state) {
            ConversationTaskState.IDLE -> null

            ConversationTaskState.AWAITING_WA_RECIPIENT -> {
                val cleanedRecipient = text.trim()
                if (snap.message.isNotBlank()) {
                    ConversationTaskManager.clear()
                    val task = PendingTask(
                        type = PendingTaskType.WHATSAPP_SEND,
                        targetPackages = snap.targetPackages.ifEmpty { listOf("com.whatsapp", "com.whatsapp.w4b") },
                        appDisplayName = "WhatsApp",
                        recipient = cleanedRecipient,
                        message = snap.message,
                        requireSendConfirm = prefs.requireWhatsAppSendConfirm
                    )
                    executePendingTaskWithLaunch(task, onAppTaskExecuting)
                } else {
                    ConversationTaskManager.setRecipientAndAwaitMessage(cleanedRecipient)
                    CommandResult(
                        handled = true,
                        reply = "$cleanedRecipient ko kya message bhejna hai?",
                        shouldContinueListening = true,
                        awaitingSlotInput = true
                    )
                }
            }

            ConversationTaskState.AWAITING_WA_MESSAGE -> {
                val recipient = snap.recipient
                val packages = snap.targetPackages.ifEmpty { listOf("com.whatsapp", "com.whatsapp.w4b") }
                ConversationTaskManager.clear()
                val task = PendingTask(
                    type = PendingTaskType.WHATSAPP_SEND,
                    targetPackages = packages,
                    appDisplayName = "WhatsApp",
                    recipient = recipient,
                    message = text.trim(),
                    requireSendConfirm = prefs.requireWhatsAppSendConfirm
                )
                executePendingTaskWithLaunch(task, onAppTaskExecuting)
            }

            ConversationTaskState.AWAITING_SEARCH_QUERY -> {
                val appName = snap.targetAppName.ifBlank { "YouTube" }
                val packages = snap.targetPackages.ifEmpty { listOf("com.google.android.youtube") }
                val autoPlay = snap.shouldAutoPlay
                ConversationTaskManager.clear()
                val task = PendingTask(
                    type = PendingTaskType.YOUTUBE_SEARCH_PLAY,
                    targetPackages = packages,
                    appDisplayName = appName,
                    query = text.trim(),
                    shouldAutoPlay = autoPlay,
                    shouldSubmit = true
                )
                executePendingTaskWithLaunch(task, onAppTaskExecuting)
            }

            ConversationTaskState.AWAITING_APP_TEXT -> {
                val appName = snap.targetAppName.ifBlank { "App" }
                val packages = snap.targetPackages
                val submit = snap.shouldSubmit
                ConversationTaskManager.clear()
                val task = PendingTask(
                    type = PendingTaskType.UNIVERSAL_APP_INPUT,
                    targetPackages = packages,
                    appDisplayName = appName,
                    query = text.trim(),
                    shouldSubmit = submit
                )
                executePendingTaskWithLaunch(task, onAppTaskExecuting)
            }
        }
    }

    private suspend fun executeParsedCompound(
        parsed: com.jarvisfriday.app.model.ParsedCompoundCommand,
        onAppTaskExecuting: (() -> Unit)?
    ): CommandResult {
        parsed.pendingTask?.let { task ->
            return executePendingTaskWithLaunch(task, onAppTaskExecuting)
        }

        val launched = launchAnyPackage(parsed.targetPackages, parsed.appDisplayName)
        if (!launched) {
            ConversationTaskManager.clear()
            return CommandResult(
                handled = true,
                reply = "${parsed.appDisplayName} is phone mein installed nahi mila."
            )
        }

        when (parsed.nextSlotState) {
            ConversationTaskState.AWAITING_WA_RECIPIENT ->
                ConversationTaskManager.beginWhatsAppRecipient()
            ConversationTaskState.AWAITING_WA_MESSAGE ->
                ConversationTaskManager.setRecipientAndAwaitMessage(parsed.partialRecipient)
            ConversationTaskState.AWAITING_SEARCH_QUERY ->
                ConversationTaskManager.beginSearchQuery(
                    parsed.appDisplayName,
                    parsed.targetPackages,
                    parsed.shouldAutoPlay
                )
            ConversationTaskState.AWAITING_APP_TEXT ->
                ConversationTaskManager.beginAppText(
                    parsed.appDisplayName,
                    parsed.targetPackages,
                    submit = true
                )
            ConversationTaskState.IDLE -> ConversationTaskManager.clear()
        }

        return CommandResult(
            handled = true,
            reply = parsed.promptReply,
            launchedExternalApp = true,
            shouldContinueListening = true,
            awaitingSlotInput = true
        )
    }

    private suspend fun executePendingTaskWithLaunch(
        task: PendingTask,
        onAppTaskExecuting: (() -> Unit)?
    ): CommandResult {
        val acc = JarvisAccessibilityService.instance
            ?: return accessibilityMissingResult()

        val currentPkg = acc.currentPackageName.orEmpty()
        val alreadyInTarget = task.targetPackages.any { currentPkg.equals(it, ignoreCase = true) }
        if (!alreadyInTarget) {
            val launched = launchAnyPackage(task.targetPackages, task.appDisplayName)
            if (!launched) {
                return CommandResult(
                    handled = true,
                    reply = "${task.appDisplayName} is phone mein installed nahi mila."
                )
            }
        }

        onAppTaskExecuting?.invoke()

        val outcome: TaskExecutionOutcome = suspendCancellableCoroutine { cont ->
            acc.executePendingTask(task) { result ->
                if (cont.isActive) {
                    cont.resume(result)
                }
            }
        }

        outcome.pendingConfirmation?.let {
            ConversationTaskManager.setPendingConfirmation(it)
        }

        return CommandResult(
            handled = true,
            reply = outcome.reply,
            launchedExternalApp = !alreadyInTarget,
            pendingConfirmation = outcome.pendingConfirmation,
            shouldContinueListening = outcome.shouldContinueListening,
            awaitingSlotInput = outcome.pendingConfirmation != null
        )
    }

    private fun launchAnyPackage(packages: List<String>, fallbackName: String): Boolean {
        for (pkg in packages) {
            try {
                val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    context.startActivity(launch)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        if (fallbackName.isNotBlank()) {
            return appScanner.launchByName(fallbackName) != null
        }
        return false
    }

    private fun isCancelPhrase(lower: String): Boolean {
        return lower == "cancel" ||
            lower == "chhodo" ||
            lower == "chodo" ||
            lower == "rehne do" ||
            lower == "mat karo" ||
            lower == "band karo" ||
            lower == "stop" ||
            lower == "nahi" ||
            lower == "no"
    }

    private fun isGlobalQuickCommand(lower: String): Boolean {
        return lower == "home" ||
            lower == "back" ||
            lower == "go back" ||
            lower == "recents" ||
            lower == "next" ||
            lower == "agla" ||
            lower == "previous" ||
            lower == "pichla" ||
            lower.contains("reel next") ||
            lower.contains("next reel") ||
            lower.contains("agla reel") ||
            lower.contains("previous reel") ||
            lower.contains("pichla reel") ||
            lower.contains("home screen") ||
            lower.contains("band karo")
    }

    private fun handleMemoryCommand(raw: String, lower: String): CommandResult? {
        if (lower.contains("yaad rakhna") || lower.contains("yaad rakh") || lower.contains("remember that") || lower.contains("याद रखना")) {
            val fact = raw
                .replace(Regex("""(?i)(yaad rakhna|yaad rakh|remember that|remember|ki|ke|याद रखना)"""), "")
                .trim()
            if (fact.isBlank()) {
                return CommandResult(handled = true, reply = "Kya yaad rakhna hai? Poora sentence bolo.")
            }
            memoryStore.add(fact)
            return CommandResult(handled = true, reply = "Yaad rakh liya: \"$fact\"")
        }

        if (lower.contains("kya yaad hai") || lower.contains("what do you remember") || lower.contains("meri memories") || lower.contains("क्या याद है")) {
            val all = memoryStore.getAll()
            if (all.isEmpty()) {
                return CommandResult(handled = true, reply = "Abhi kuch saved memories nahi hain. 'Yaad rakhna...' bol kar save kar sakte ho.")
            }
            val listText = all.take(8).mapIndexed { idx, m -> "${idx + 1}. ${m.fact}" }.joinToString(" | ")
            return CommandResult(handled = true, reply = "Mujhe ye yaad hai: $listText")
        }

        if (lower.contains("bhool jao") || lower.contains("forget") || lower.contains("भूल जाओ")) {
            val q = raw
                .replace(Regex("""(?i)(bhool jao|bhool ja|forget|about|ki|ko|भूल जाओ)"""), "")
                .trim()
            if (q.isBlank() || q.equals("sab", ignoreCase = true) || q.equals("all", ignoreCase = true)) {
                memoryStore.clearAll()
                return CommandResult(handled = true, reply = "Saari memories clear kar di.")
            }
            val removed = memoryStore.forgetMatching(q)
            return CommandResult(
                handled = true,
                reply = if (removed > 0) "$removed memory delete kar di." else "'$q' se matching koi memory nahi mili."
            )
        }
        return null
    }

    private fun handleNotesCommand(raw: String, lower: String): CommandResult? {
        if (lower.startsWith("note ") || lower.contains("note save") || lower.contains("note likh") || lower.contains("script save")) {
            val isScript = lower.contains("script")
            val content = raw
                .replace(Regex("""(?i)\b(note|script|save|likho|likh do|karo|kar do|ek)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (content.isBlank()) {
                return CommandResult(handled = true, reply = "Note mein kya save karoon?")
            }
            val title = content.split(" ").take(4).joinToString(" ")
            notesStore.add(title, content, isScript)
            return CommandResult(
                handled = true,
                reply = if (isScript) "Script save kar di!" else "Voice note save kar diya!"
            )
        }
        return null
    }

    private fun handleExpenseCommand(raw: String, lower: String): CommandResult? {
        val isExpense = lower.contains("kharcha") || lower.contains("expense") || lower.contains("spent") || lower.contains("खर्चा")
        if (!isExpense) return null

        if (lower.contains("total") || lower.contains("kitna") || lower.contains("summary") || lower.contains("कितना")) {
            val today = String.format(Locale.US, "%.0f", expenseStore.totalToday())
            val all = String.format(Locale.US, "%.0f", expenseStore.totalAllTime())
            return CommandResult(handled = true, reply = "Aaj ka kharcha ₹$today hai. Total kharcha ₹$all hai.")
        }

        val amount = Regex("""(\d+(?:\.\d+)?)""").find(lower)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: return CommandResult(handled = true, reply = "Kitne rupaye ka kharcha hai? Example: '150 chai kharcha'.")

        val desc = raw
            .replace(Regex("""(\d+(?:\.\d+)?)"""), "")
            .replace(Regex("""(?i)\b(kharcha|expense|spent|rupees|rupaye|rs|inr|mein|me|add|likho|karo|का|खर्चा|रुपये)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { "General Kharcha" }

        expenseStore.add(amount, desc)
        val today = String.format(Locale.US, "%.0f", expenseStore.totalToday())
        return CommandResult(
            handled = true,
            reply = "₹${amount.toInt()} ($desc) add kar diya. Aaj ka total kharcha ₹$today hai."
        )
    }

    private fun handleTodoCommand(raw: String, lower: String): CommandResult? {
        if (lower.contains("todo") || lower.contains("to-do") || lower.contains("shopping list") || lower.contains("list mein")) {
            if (lower.contains("dikhao") || lower.contains("show") || lower.contains("kya hai")) {
                val items = todoStore.getAll().filter { !it.isDone }
                if (items.isEmpty()) {
                    return CommandResult(handled = true, reply = "To-Do list khali hai! Sab kaam done.")
                }
                val summary = items.take(8).joinToString(", ") { it.text }
                return CommandResult(handled = true, reply = "Pending kaam: $summary")
            }
            val itemText = raw
                .replace(Regex("""(?i)\b(todo|to-do|shopping list|list mein|add|karo|daal do|show|task)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (itemText.isBlank()) {
                return CommandResult(handled = true, reply = "List mein kya add karoon?")
            }
            todoStore.add(itemText)
            return CommandResult(handled = true, reply = "List mein add kar diya: $itemText")
        }
        return null
    }

    private fun handleHabitCommand(raw: String, lower: String): CommandResult? {
        if (!lower.contains("habit") && !lower.contains("streak")) return null
        if (lower.contains("status") || lower.contains("show") || lower.contains("dikhao")) {
            val habits = habitStore.getAll()
            if (habits.isEmpty()) {
                return CommandResult(handled = true, reply = "Abhi koi habit tracked nahi hai.")
            }
            val summary = habits.take(5).joinToString(", ") { "${it.name}: ${it.streak} din" }
            return CommandResult(handled = true, reply = "Habit streaks: $summary")
        }
        val name = raw
            .replace(Regex("""(?i)\b(habit|streak|done|complete|check in|checkin|aaj|today|mera|ki)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { "Daily Focus" }
        val updated = habitStore.checkIn(name)
        return CommandResult(
            handled = true,
            reply = "Shabash! '${updated.name}' habit streak ab ${updated.streak} din ho gayi!"
        )
    }

    private fun handleCountdownCommand(lower: String): CommandResult? {
        if (!lower.contains("countdown")) return null
        val list = countdownStore.getAll()
        if (list.isEmpty()) {
            return CommandResult(handled = true, reply = "Abhi koi countdown nahi hai. Dashboard mein add kar sakte ho.")
        }
        val summary = list.take(5).joinToString(", ") {
            val days = countdownStore.daysRemaining(it)
            "${it.title}: $days din"
        }
        return CommandResult(handled = true, reply = "Countdowns: $summary")
    }

    private suspend fun handleCurrencyCommand(lower: String): CommandResult? {
        val match = Regex("""(\d+(?:\.\d+)?)\s*(usd|inr|eur|gbp|jpy|aed|cad|aud|dollar|dollars|euro|pound)\s*(?:to|in|mein|me|=)?\s*(usd|inr|eur|gbp|jpy|aed|cad|aud|rupee|rupees)""").find(lower)
            ?: return null

        val amount = match.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeCurrency(match.groupValues[2])
        val to = normalizeCurrency(match.groupValues[3])
        val result = currencyClient.convert(amount, from, to)
        return CommandResult(handled = true, reply = result)
    }

    private fun normalizeCurrency(raw: String): String = when (raw) {
        "dollar", "dollars" -> "USD"
        "euro" -> "EUR"
        "pound" -> "GBP"
        "rupee", "rupees" -> "INR"
        else -> raw.uppercase(Locale.US)
    }

    private fun extractCity(lower: String): String? {
        val match = Regex("""(?:weather in|mausam in|in)\s+([a-z\s]{3,20})""").find(lower)
        return match?.groupValues?.get(1)?.trim()
    }

    private fun handleAccessibilityCommand(raw: String, lower: String): CommandResult? {
        val acc = JarvisAccessibilityService.instance

        if (lower.contains("read screen") ||
            lower.contains("screen padho") ||
            lower.contains("screen dekho") ||
            lower.contains("screen par kya hai") ||
            lower.contains("स्क्रीन पढ़ो") ||
            lower.contains("स्क्रीन देखो")
        ) {
            if (acc == null) return accessibilityMissingResult()
            val text = acc.readScreenText(900)
            return CommandResult(
                handled = true,
                reply = if (text.isBlank()) "Screen par koi readable text nahi mila." else "Screen par hai: $text"
            )
        }

        if (lower.startsWith("tap ") || lower.startsWith("click ") || lower.contains(" par tap")) {
            if (acc == null) return accessibilityMissingResult()
            val target = raw
                .replace(Regex("""(?i)\b(tap|click|par|pe|button|karo)\b"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val (ok, msg) = acc.tapByText(target)
            if (!ok && msg.startsWith("CONFIRM_REQUIRED:")) {
                val label = msg.removePrefix("CONFIRM_REQUIRED:")
                val confirmation = PendingConfirmation(
                    type = CONFIRM_RISKY_TAP,
                    description = "Tap confirm: $label",
                    payload = label
                )
                return CommandResult(
                    handled = true,
                    reply = "'$label' sensitive action hai. Kya pakka tap karoon? (Haan ya Nahi bolo)",
                    pendingConfirmation = confirmation
                )
            }
            return CommandResult(handled = true, reply = msg)
        }

        if (lower.contains("scroll down") || lower.contains("neeche scroll") || lower.contains("niche scroll")) {
            if (acc == null) return accessibilityMissingResult()
            acc.scrollDown()
            return CommandResult(handled = true, reply = "Neeche scroll kar diya.")
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll")) {
            if (acc == null) return accessibilityMissingResult()
            acc.scrollUp()
            return CommandResult(handled = true, reply = "Upar scroll kar diya.")
        }

        if (lower.startsWith("type ") || lower.startsWith("likho ")) {
            if (acc == null) return accessibilityMissingResult()
            val toType = raw
                .replace(Regex("""(?i)^(?:type|likho)\s+"""), "")
                .trim()
            if (toType.isBlank()) return CommandResult(handled = true, reply = "Kya type karna hai?")
            val ok = acc.typeInFocusedField(toType)
            return CommandResult(
                handled = true,
                reply = if (ok) "Type kar diya: $toType" else "Koi active text box focused nahi mila."
            )
        }

        if (lower == "close" ||
            lower == "exit" ||
            lower == "home" ||
            lower.contains("band karo") ||
            lower.contains("close app") ||
            lower.contains("exit app") ||
            lower.contains("home screen") ||
            lower.contains("home jao") ||
            lower.contains("ghar jao")
        ) {
            if (acc == null) return accessibilityMissingResult()
            acc.goHome()
            return CommandResult(handled = true, reply = "Home screen par aa gaye!")
        }

        if (lower == "back" || lower == "go back" || lower == "peeche jao") {
            if (acc == null) return accessibilityMissingResult()
            acc.goBack()
            return CommandResult(handled = true, reply = "Back kar diya.")
        }

        if (lower == "recents" || lower.contains("recent apps") || lower.contains("pichle apps")) {
            if (acc == null) return accessibilityMissingResult()
            acc.openRecents()
            return CommandResult(handled = true, reply = "Recent apps khol diye.")
        }

        if (lower.contains("screenshot") || lower.contains("screen shot") || lower.contains("स्क्रीनशॉट")) {
            if (acc == null) return accessibilityMissingResult()
            val ok = acc.takeScreenshotAction()
            return CommandResult(
                handled = true,
                reply = if (ok) "Screenshot le liya!" else "Screenshot action supported nahi hai is Android version par."
            )
        }

        if (lower.contains("lock screen") || lower.contains("phone lock") || lower.contains("स्क्रीन लॉक")) {
            if (acc == null) return accessibilityMissingResult()
            val ok = acc.lockScreenAction()
            return CommandResult(
                handled = true,
                reply = if (ok) "Screen lock kar di!" else "Lock action available nahi hai."
            )
        }

        if (lower == "notifications" ||
            lower.contains("open notifications") ||
            lower.contains("notification panel") ||
            lower.contains("notification dikhao") ||
            lower.contains("notifications kholo")
        ) {
            if (acc == null) return accessibilityMissingResult()
            acc.openNotifications()
            return CommandResult(handled = true, reply = "Notifications panel khol diya.")
        }

        if (lower.contains("scroll left") || lower.contains("swipe left") || lower.contains("left scroll")) {
            if (acc == null) return accessibilityMissingResult()
            acc.scrollLeft()
            return CommandResult(handled = true, reply = "Left scroll kar diya.")
        }
        if (lower.contains("scroll right") || lower.contains("swipe right") || lower.contains("right scroll")) {
            if (acc == null) return accessibilityMissingResult()
            acc.scrollRight()
            return CommandResult(handled = true, reply = "Right scroll kar diya.")
        }
        if (lower.contains("split screen") || lower.contains("स्प्लिट स्क्रीन")) {
            if (acc == null) return accessibilityMissingResult()
            val ok = acc.openSplitScreen()
            return CommandResult(
                handled = true,
                reply = if (ok) "Split screen toggle kar diya." else "Is screen par split screen supported nahi hai."
            )
        }

        if (lower.contains("quick settings")) {
            if (acc == null) return accessibilityMissingResult()
            acc.openQuickSettings()
            return CommandResult(handled = true, reply = "Quick Settings khol diya.")
        }

        return null
    }

    private fun handleOpenAppCommand(raw: String, lower: String): CommandResult? {
        val isOpenCmd = lower.startsWith("open ") ||
            lower.startsWith("launch ") ||
            lower.startsWith("start ") ||
            lower.contains("kholo") ||
            lower.contains("khol do") ||
            lower.contains("khol de") ||
            lower.contains("kholna") ||
            lower.contains("chalu karo") ||
            lower.contains("chalu kar") ||
            lower.contains("chalao") ||
            lower.contains("chala do") ||
            lower.contains("खोलो") ||
            lower.contains("खोल दो") ||
            lower.contains("खोल दे") ||
            lower.contains("खोलना") ||
            lower.contains("चालू करो") ||
            lower.contains("चलाओ")

        if (!isOpenCmd) return null

        val targetName = CommandVerbSanitizer.stripActionVerbs(raw)
        if (targetName.isBlank()) return null

        val launched = appScanner.launchByName(targetName, minScore = 0.52)
        return if (launched != null) {
            CommandResult(
                handled = true,
                reply = "${launched.appName} khol diya!",
                launchedExternalApp = true
            )
        } else {
            CommandResult(
                handled = true,
                reply = "'$targetName' app phone mein nahi mila."
            )
        }
    }

    private fun isQuestionUtterance(lower: String): Boolean {
        if (lower.endsWith("?")) return true
        val questionWords = listOf(
            "kya", "kyu", "kyun", "kaise", "kab", "kahan", "kaun", "kitna", "kitne",
            "what", "why", "how", "when", "where", "who", "which", "explain", "tell me", "batao"
        )
        return questionWords.any { Regex("""\b$it\b""").containsMatchIn(lower) }
    }

    private fun isPlayStoreInstallGoal(lower: String): Boolean {
        return lower.contains("play store") ||
            lower.contains("playstore") ||
            (lower.contains("install") && !lower.contains("uninstall")) ||
            lower.contains("download karo")
    }

    private fun isGenericAgentActionGoal(lower: String): Boolean {
        val actionVerbs = listOf(
            "click ", "tap ", "press ", "dabao", "button ", "submit", "install ", "download "
        )
        return actionVerbs.any { lower.contains(it) }
    }

    private fun accessibilityMissingResult(): CommandResult {
        try {
            PermissionHelper.openAccessibilitySettings(context)
        } catch (_: Exception) {
        }
        return CommandResult(
            handled = true,
            reply = "Accessibility permission band hai, on kar raha hoon."
        )
    }

    companion object {
        private const val CONFIRM_RISKY_TAP = "RISKY_TAP"
    }
}
