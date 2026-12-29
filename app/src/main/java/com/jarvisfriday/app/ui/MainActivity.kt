package com.jarvisfriday.app.ui

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.jarvisfriday.app.R
import com.jarvisfriday.app.ai.AiRouter
import com.jarvisfriday.app.ai.DualAgentOrchestrator
import com.jarvisfriday.app.automation.CommandProcessor
import com.jarvisfriday.app.automation.ConversationTaskManager
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.data.ChatHistoryStore
import com.jarvisfriday.app.data.CountdownStore
import com.jarvisfriday.app.data.ExpenseStore
import com.jarvisfriday.app.data.HabitStore
import com.jarvisfriday.app.data.MemoryStore
import com.jarvisfriday.app.data.NotesStore
import com.jarvisfriday.app.data.TodoStore
import com.jarvisfriday.app.databinding.ActivityMainBinding
import com.jarvisfriday.app.model.AssistantState
import com.jarvisfriday.app.model.ChatMessage
import com.jarvisfriday.app.model.DiscussionTurn
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.receiver.BatteryMonitorReceiver
import com.jarvisfriday.app.sensors.ShakeToWakeDetector
import com.jarvisfriday.app.service.FloatingJarvisService
import com.jarvisfriday.app.voice.AudioCuePlayer
import com.jarvisfriday.app.voice.ContinuousVoiceController
import com.jarvisfriday.app.voice.NeuralVoicePlayer
import com.jarvisfriday.app.voice.SleepTimerManager
import com.jarvisfriday.app.voice.WakeWordDetector
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity(), ContinuousVoiceController.Listener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AppPreferences
    private lateinit var chatStore: ChatHistoryStore
    private lateinit var chatAdapter: ChatAdapter
    private lateinit var aiRouter: AiRouter
    private lateinit var dualOrchestrator: DualAgentOrchestrator
    private lateinit var commandProcessor: CommandProcessor
    private lateinit var voicePlayer: NeuralVoicePlayer
    private lateinit var voiceController: ContinuousVoiceController
    private lateinit var shakeDetector: ShakeToWakeDetector
    private lateinit var audioCue: AudioCuePlayer
    private lateinit var sleepTimer: SleepTimerManager
    private val batteryReceiver = BatteryMonitorReceiver()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activePersona: Persona = Persona.JARVIS
    private var currentState: AssistantState = AssistantState.IDLE
    private var isBatteryReceiverRegistered = false
    private var isActivityResumed = false
    private var activeConversationUntil = 0L

    private val activeWindowExpiryRunnable = Runnable {
        if (!voicePlayer.isSpeaking() &&
            currentState != AssistantState.THINKING &&
            currentState != AssistantState.EXECUTING
        ) {
            activeConversationUntil = 0L
            if (!ConversationTaskManager.isAwaitingInput()) {
                voiceController.stopLoop()
                enterWakeStandbyOrIdle()
            }
        }
    }

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startHandsFreeListening()
        } else {
            Toast.makeText(this, "Microphone permission is required for voice", Toast.LENGTH_LONG).show()
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AppPreferences(this)
        chatStore = ChatHistoryStore(this)
        val memoryStore = MemoryStore(this)
        val notesStore = NotesStore(this)
        val expenseStore = ExpenseStore(this)
        val todoStore = TodoStore(this)
        val habitStore = HabitStore(this)
        val countdownStore = CountdownStore(this)

        aiRouter = AiRouter(prefs, memoryStore)
        dualOrchestrator = DualAgentOrchestrator(aiRouter)
        commandProcessor = CommandProcessor(
            context = this,
            prefs = prefs,
            memoryStore = memoryStore,
            notesStore = notesStore,
            expenseStore = expenseStore,
            todoStore = todoStore,
            habitStore = habitStore,
            countdownStore = countdownStore,
            aiRouter = aiRouter
        )

        voicePlayer = NeuralVoicePlayer(this)
        voiceController = ContinuousVoiceController(this, this)
        audioCue = AudioCuePlayer(this)
        sleepTimer = SleepTimerManager {
            runOnUiThread {
                goToSleep()
                Toast.makeText(this, "Sleep timer finished", Toast.LENGTH_SHORT).show()
            }
        }
        shakeDetector = ShakeToWakeDetector(this) {
            runOnUiThread {
                if (!prefs.shakeToWakeEnabled) return@runOnUiThread
                if (voicePlayer.isSpeaking()) {
                    // Real barge-in on shake
                    voicePlayer.stop()
                    ensureMicAndListen()
                } else if (currentState == AssistantState.SLEEP || !voiceController.isRunning() || voiceController.isWakeStandby()) {
                    ensureMicAndListen()
                }
            }
        }

        activePersona = prefs.activePersona
        setupUi()
        applyKeepScreenOn(prefs.keepScreenOn)
        requestNotificationPermissionIfNeeded()

        if (intent?.getBooleanExtra(EXTRA_START_VOICE, false) == true) {
            ensureMicAndListen()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_VOICE, false)) {
            ensureMicAndListen()
        }
    }

    private fun setupUi() {
        chatAdapter = ChatAdapter()
        binding.rvChat.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.rvChat.adapter = chatAdapter

        binding.btnSwitchPersona.setOnClickListener {
            switchPersona(activePersona.opposite())
        }

        binding.orbView.setOnClickListener { toggleHandsFree() }
        binding.btnMic.setOnClickListener {
            val nextAuto = !prefs.continuousHandsFree
            prefs.continuousHandsFree = nextAuto
            updateQuickActionPills()
            if (nextAuto) {
                Toast.makeText(this, "Hands-Free ON: Say Jarvis or Friday", Toast.LENGTH_SHORT).show()
                if (PermissionHelper.hasRecordAudio(this)) {
                    enterWakeStandbyOrIdle()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            } else {
                Toast.makeText(this, "Hands-Free OFF", Toast.LENGTH_SHORT).show()
                if (voiceController.isWakeStandby()) {
                    voiceController.stopLoop()
                    updateStateUi(AssistantState.IDLE)
                }
            }
        }

        binding.btnDiscuss.setOnClickListener {
            val typed = binding.etMessage.text?.toString()?.trim().orEmpty()
            val topic = typed.ifBlank { "Aaj zindagi aur focus ke liye kya karna chahiye?" }
            binding.etMessage.setText("")
            handleUserInput(topic, forceDualDiscussion = true)
        }

        binding.btnSendOrMic.setOnClickListener {
            val typed = binding.etMessage.text?.toString()?.trim().orEmpty()
            if (typed.isNotBlank()) {
                submitTypedMessage()
            } else {
                toggleHandsFree()
            }
        }

        binding.etMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateActionCircleIcon()
            }
        })

        binding.etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTypedMessage()
                true
            } else {
                false
            }
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnToggleOrb.setOnClickListener {
            toggleFloatingOrbService()
            updateQuickActionPills()
        }

        applyPersonaTheme()
        updateStateUi(AssistantState.IDLE)
        refreshChatList()
    }

    private fun submitTypedMessage() {
        val text = binding.etMessage.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        binding.etMessage.setText("")
        handleUserInput(text, forceDualDiscussion = false)
    }

    private fun switchPersona(persona: Persona) {
        activePersona = persona
        prefs.activePersona = persona
        applyPersonaTheme()
        if (FloatingJarvisService.isRunning) {
            val intent = Intent(this, FloatingJarvisService::class.java).apply {
                action = FloatingJarvisService.ACTION_SWITCH_PERSONA
            }
            startService(intent)
        }
    }

    private fun applyPersonaTheme() {
        binding.orbView.setPersona(activePersona)
        binding.tvPersonaTitle.text = activePersona.displayName
        binding.etMessage.hint = "Ask ${activePersona.displayName} anything..."

        val opposite = activePersona.opposite()
        binding.tvSwitchPersonaLabel.text = opposite.displayName
        binding.switchPersonaDot.background = circleDrawable(opposite.accentColor)

        updateStateUi(currentState)
        updateActionCircleIcon()
        updateQuickActionPills()
    }

    private fun updateActionCircleIcon() {
        val hasText = !binding.etMessage.text?.toString()?.trim().isNullOrEmpty()
        binding.ivSendOrMic.setImageResource(if (hasText) R.drawable.ic_send else R.drawable.ic_mic)
        val circleColor = if (!hasText && currentState == AssistantState.LISTENING) {
            AssistantState.LISTENING.colorFor(activePersona)
        } else {
            activePersona.accentColor
        }
        binding.btnSendOrMic.background = circleDrawable(circleColor)
    }

    private fun updateQuickActionPills() {
        val autoActive = prefs.continuousHandsFree
        val autoColor = if (autoActive) Color.parseColor("#00E676") else Color.parseColor("#64748B")
        binding.autoDot.background = circleDrawable(autoColor)
        binding.tvAutoLabel.text = if (autoActive) "AUTO ON" else "AUTO OFF"
        binding.tvAutoLabel.setTextColor(
            if (autoActive) Color.parseColor("#00E676") else Color.parseColor("#94A3B8")
        )
        binding.btnToggleOrb.setTextColor(
            if (FloatingJarvisService.isRunning) activePersona.accentColor else Color.parseColor("#94A3B8")
        )
    }

    private fun circleDrawable(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun toggleHandsFree() {
        if (voicePlayer.isSpeaking()) {
            // Real Barge-In: stop speaking immediately and open mic
            voicePlayer.stop()
            ensureMicAndListen()
            return
        }
        if (voiceController.isRunning() && !voiceController.isWakeStandby()) {
            mainHandler.removeCallbacks(activeWindowExpiryRunnable)
            activeConversationUntil = 0L
            voiceController.stopLoop()
            enterWakeStandbyOrIdle()
        } else {
            ensureMicAndListen()
        }
    }

    private fun ensureMicAndListen() {
        if (PermissionHelper.hasRecordAudio(this)) {
            startHandsFreeListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startHandsFreeListening() {
        if (FloatingJarvisService.isRunning) {
            val pauseIntent = Intent(this, FloatingJarvisService::class.java).apply {
                action = FloatingJarvisService.ACTION_PAUSE_VOICE
            }
            startService(pauseIntent)
        }
        if (voicePlayer.isSpeaking()) {
            voicePlayer.stop()
        }
        activeConversationUntil = System.currentTimeMillis() + ACTIVE_CONVERSATION_WINDOW_MS
        audioCue.playWakeTone()
        updateStateUi(AssistantState.LISTENING)
        voiceController.startLoop(continuous = false, suppressBeep = false)
        scheduleActiveWindowExpiry()
    }

    private fun enterWakeStandbyOrIdle() {
        mainHandler.removeCallbacks(activeWindowExpiryRunnable)
        if (isActivityResumed && prefs.continuousHandsFree && PermissionHelper.hasRecordAudio(this)) {
            if (FloatingJarvisService.isRunning) {
                val pauseIntent = Intent(this, FloatingJarvisService::class.java).apply {
                    action = FloatingJarvisService.ACTION_PAUSE_VOICE
                }
                startService(pauseIntent)
            }
            updateStateUi(AssistantState.IDLE)
            voiceController.startWakeStandby()
        } else {
            voiceController.stopLoop()
            updateStateUi(AssistantState.IDLE)
        }
    }

    private fun scheduleActiveWindowExpiry() {
        mainHandler.removeCallbacks(activeWindowExpiryRunnable)
        val remaining = (activeConversationUntil - System.currentTimeMillis()).coerceIn(1000L, ACTIVE_CONVERSATION_WINDOW_MS)
        mainHandler.postDelayed(activeWindowExpiryRunnable, remaining)
    }

    private fun goToSleep() {
        mainHandler.removeCallbacks(activeWindowExpiryRunnable)
        activeConversationUntil = 0L
        ConversationTaskManager.clearAll()
        voiceController.stopLoop()
        voicePlayer.stop()
        audioCue.playSleepTone()
        updateStateUi(AssistantState.SLEEP)
    }

    private fun notifyOrbExecuting() {
        if (FloatingJarvisService.isRunning) {
            val intent = Intent(this, FloatingJarvisService::class.java).apply {
                action = FloatingJarvisService.ACTION_SET_EXECUTING
            }
            startService(intent)
        }
    }

    private fun toggleFloatingOrbService() {
        if (!PermissionHelper.hasOverlayPermission(this)) {
            Toast.makeText(this, "Please allow Display over other apps for Edge Orb", Toast.LENGTH_LONG).show()
            PermissionHelper.openOverlaySettings(this)
            return
        }
        val intent = Intent(this, FloatingJarvisService::class.java)
        if (FloatingJarvisService.isRunning) {
            intent.action = FloatingJarvisService.ACTION_STOP
            startService(intent)
            Toast.makeText(this, "Edge Orb closed", Toast.LENGTH_SHORT).show()
        } else {
            intent.action = FloatingJarvisService.ACTION_START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Toast.makeText(this, "Edge Orb active!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ensureFloatingOrbIfAllowed() {
        if (!prefs.autoOrbOnAppLaunch || !PermissionHelper.hasOverlayPermission(this)) return
        if (FloatingJarvisService.isRunning) return
        val intent = Intent(this, FloatingJarvisService::class.java).apply {
            action = FloatingJarvisService.ACTION_START
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun handleUserInput(text: String, forceDualDiscussion: Boolean) {
        mainHandler.removeCallbacks(activeWindowExpiryRunnable)
        voiceController.pauseForSpeech()

        val lower = text.lowercase().trim()
        if (lower.contains("hands free on") || lower.contains("hands-free on") || lower.contains("hands free chalu")) {
            prefs.continuousHandsFree = true
            updateQuickActionPills()
            speakReply("Hands-Free Mode ON kar diya! Jarvis ya Friday bol ke bula lena.", allowFollowUp = true)
            return
        }
        if (lower.contains("hands free off") || lower.contains("hands-free off") || lower.contains("hands free band")) {
            prefs.continuousHandsFree = false
            updateQuickActionPills()
            speakReply("Hands-Free Mode OFF kar diya.", allowFollowUp = false)
            return
        }

        val userMsg = ChatMessage(role = "user", content = text, persona = activePersona)
        chatStore.addMessage(userMsg)
        chatAdapter.appendMessage(userMsg)
        scrollToBottom()

        updateStateUi(AssistantState.THINKING)

        lifecycleScope.launch {
            val history = chatStore.getRecentApiHistory(10)
            if (forceDualDiscussion) {
                runDualDiscussion(text, history)
                return@launch
            }

            val result = commandProcessor.process(
                rawInput = text,
                activePersona = activePersona,
                history = history,
                onAppTaskExecuting = {
                    runOnUiThread {
                        ensureFloatingOrbIfAllowed()
                        updateStateUi(AssistantState.EXECUTING)
                        notifyOrbExecuting()
                    }
                }
            )
            result.personaOverride?.let {
                activePersona = it
                prefs.activePersona = it
                applyPersonaTheme()
            }
            result.keepScreenOnChanged?.let { applyKeepScreenOn(it) }
            result.sleepTimerMinutes?.let { sleepTimer.startTimerMinutes(it) }

            if (result.launchedExternalApp) {
                ensureFloatingOrbIfAllowed()
            }

            if (!result.triggerDualDiscussionTopic.isNullOrBlank()) {
                runDualDiscussion(result.triggerDualDiscussionTopic, history)
                return@launch
            }

            if (result.reply.isNotBlank()) {
                val botMsg = ChatMessage(role = "assistant", content = result.reply, persona = activePersona)
                chatStore.addMessage(botMsg)
                chatAdapter.appendMessage(botMsg)
                scrollToBottom()
            }

            val shouldFollowUp = !result.shouldSleep

            // If MainActivity went to background (e.g. external app opened), delegate speech & 8s follow-up to FloatingJarvisService
            if (!isActivityResumed && FloatingJarvisService.isRunning) {
                val speakIntent = Intent(this@MainActivity, FloatingJarvisService::class.java).apply {
                    action = FloatingJarvisService.ACTION_SPEAK_RESULT
                    putExtra(FloatingJarvisService.EXTRA_SPEAK_TEXT, result.reply)
                    putExtra(FloatingJarvisService.EXTRA_AUDIO_B64, result.audioBase64)
                    putExtra(FloatingJarvisService.EXTRA_SHOULD_SLEEP, result.shouldSleep)
                    putExtra(FloatingJarvisService.EXTRA_FOLLOW_UP, shouldFollowUp)
                }
                startService(speakIntent)
                return@launch
            }

            if (result.shouldSleep) {
                voiceController.pauseForSpeech()
                voicePlayer.speak(
                    text = result.reply,
                    persona = activePersona,
                    audioBase64 = result.audioBase64,
                    onStart = {
                        voiceController.pauseForSpeech()
                        updateStateUi(AssistantState.SPEAKING)
                    },
                    onComplete = { goToSleep() }
                )
                return@launch
            }

            speakReply(result.reply, result.audioBase64, allowFollowUp = shouldFollowUp)
        }
    }

    private fun speakReply(
        reply: String,
        audioBase64: String? = null,
        allowFollowUp: Boolean
    ) {
        if (reply.isBlank()) {
            if (isActivityResumed && (ConversationTaskManager.isAwaitingInput() || allowFollowUp)) {
                activeConversationUntil = System.currentTimeMillis() + ACTIVE_CONVERSATION_WINDOW_MS
                voiceController.resumeAfterSpeech(350L, suppressBeep = false)
                scheduleActiveWindowExpiry()
            } else {
                enterWakeStandbyOrIdle()
            }
            return
        }

        voiceController.pauseForSpeech()
        voicePlayer.speak(
            text = reply,
            persona = activePersona,
            audioBase64 = audioBase64,
            onStart = {
                voiceController.pauseForSpeech()
                updateStateUi(AssistantState.SPEAKING)
            },
            onComplete = {
                val reopenNow = ConversationTaskManager.isAwaitingInput() || allowFollowUp
                if (reopenNow && isActivityResumed) {
                    activeConversationUntil = System.currentTimeMillis() + ACTIVE_CONVERSATION_WINDOW_MS
                    voiceController.setFollowUpMode(false)
                    voiceController.resumeAfterSpeech(350L, suppressBeep = false)
                    scheduleActiveWindowExpiry()
                } else {
                    enterWakeStandbyOrIdle()
                }
            }
        )
    }

    private suspend fun runDualDiscussion(topic: String, history: List<Pair<String, String>>) {
        val turns = mutableListOf<DiscussionTurn>()
        dualOrchestrator.runDiscussion(topic, history) { turn ->
            turns.add(turn)
            val botMsg = ChatMessage(role = "assistant", content = turn.text, persona = turn.persona)
            chatStore.addMessage(botMsg)
            chatAdapter.appendMessage(botMsg)
            scrollToBottom()
        }
        playDiscussionTurnsSequentially(turns, 0)
    }

    private fun playDiscussionTurnsSequentially(turns: List<DiscussionTurn>, index: Int) {
        if (index >= turns.size) {
            activePersona = prefs.activePersona
            applyPersonaTheme()
            if (isActivityResumed) {
                activeConversationUntil = System.currentTimeMillis() + ACTIVE_CONVERSATION_WINDOW_MS
                voiceController.resumeAfterSpeech(350L, suppressBeep = false)
                scheduleActiveWindowExpiry()
            } else {
                enterWakeStandbyOrIdle()
            }
            return
        }
        val turn = turns[index]
        binding.orbView.setPersona(turn.persona)
        voiceController.pauseForSpeech()
        voicePlayer.speak(
            text = turn.text,
            persona = turn.persona,
            audioBase64 = turn.audioBase64,
            onStart = {
                voiceController.pauseForSpeech()
                updateStateUi(AssistantState.SPEAKING)
            },
            onComplete = { playDiscussionTurnsSequentially(turns, index + 1) }
        )
    }

    private fun updateStateUi(state: AssistantState) {
        currentState = state
        binding.orbView.setAssistantState(state)
        val stateColor = state.colorFor(activePersona)
        binding.statusDot.background = circleDrawable(stateColor)
        binding.tvState.text = when (state) {
            AssistantState.IDLE -> if (prefs.continuousHandsFree) {
                if (prefs.phoneControlEnabled) "Say '${activePersona.displayName}' to wake • Control ON" else "Say '${activePersona.displayName}' to wake • Control OFF"
            } else if (prefs.phoneControlEnabled) {
                "Hey! Bolo aaj kya karein?"
            } else {
                "Phone control OFF • Chat mode"
            }
            AssistantState.LISTENING -> if (activePersona == Persona.JARVIS) "Main sun raha hoon..." else "Main sun rahi hoon..."
            AssistantState.THINKING -> if (activePersona == Persona.JARVIS) "Soch raha hoon..." else "Soch rahi hoon..."
            AssistantState.EXECUTING -> if (activePersona == Persona.JARVIS) "Task execute kar raha hoon..." else "Task execute kar rahi hoon..."
            AssistantState.SPEAKING -> "${activePersona.displayName} bol ${if (activePersona == Persona.JARVIS) "raha hai" else "rahi hai"}..."
            AssistantState.SLEEP -> "Sleeping • Tap orb to wake"
        }
        binding.tvState.setTextColor(
            if (state == AssistantState.IDLE) Color.WHITE else stateColor
        )
        updateActionCircleIcon()
        updateQuickActionPills()
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun refreshChatList() {
        val messages = chatStore.getMessages()
        chatAdapter.submitList(messages)
        if (messages.isEmpty()) {
            val welcome = ChatMessage(
                role = "assistant",
                content = if (activePersona == Persona.JARVIS) {
                    "Namaste! Main JARVIS hoon. Mic ya Orb tap karo, ya 'Jarvis' bol ke bulao!"
                } else {
                    "Hey! Main FRIDAY hoon. Mic ya Orb tap karo, ya 'Friday' bol ke bulao!"
                },
                persona = activePersona
            )
            chatAdapter.appendMessage(welcome)
        }
        scrollToBottom()
    }

    private fun scrollToBottom() {
        val count = chatAdapter.itemCount
        if (count > 0) {
            binding.rvChat.post { binding.rvChat.smoothScrollToPosition(count - 1) }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onListeningStarted() {
        runOnUiThread {
            if (voicePlayer.isSpeaking()) {
                voicePlayer.stop()
            }
            updateStateUi(AssistantState.LISTENING)
        }
    }

    override fun onPartialResult(text: String) {
        runOnUiThread {
            if (voicePlayer.isSpeaking() || WakeWordDetector.isInstantBargeIn(text)) {
                voicePlayer.stop()
                if (WakeWordDetector.isInstantBargeIn(text)) {
                    com.jarvisfriday.app.automation.JarvisAccessibilityService.instance?.cancelActiveAgent("Task rok diya.")
                }
            }
            if (text.isNotBlank()) {
                binding.tvState.text = "\"$text\""
            }
        }
    }

    override fun onFinalResult(text: String) {
        runOnUiThread {
            val wasStandby = voiceController.isWakeStandby()
            if (wasStandby) {
                val wake = WakeWordDetector.detect(text)
                if (!wake.matched) {
                    enterWakeStandbyOrIdle()
                    return@runOnUiThread
                }
                wake.targetPersona?.let { switchPersona(it) }
                if (wake.trailingCommand.isBlank()) {
                    audioCue.playWakeTone()
                    val greeting = if (activePersona == Persona.JARVIS) "Haan bolo?" else "Haan bolo, sun rahi hoon?"
                    speakReply(greeting, allowFollowUp = true)
                    return@runOnUiThread
                }
                handleUserInput(wake.trailingCommand, forceDualDiscussion = false)
                return@runOnUiThread
            }

            val wakeCheck = WakeWordDetector.detect(text)
            val effectiveInput = if (wakeCheck.matched && wakeCheck.trailingCommand.isNotBlank()) {
                wakeCheck.targetPersona?.let { switchPersona(it) }
                wakeCheck.trailingCommand
            } else {
                text
            }
            handleUserInput(effectiveInput, forceDualDiscussion = false)
        }
    }

    override fun onListeningError(message: String, recoverable: Boolean) {
        runOnUiThread {
            if (!recoverable) {
                mainHandler.removeCallbacks(activeWindowExpiryRunnable)
                activeConversationUntil = 0L
                updateStateUi(AssistantState.SLEEP)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            } else if (ConversationTaskManager.isAwaitingInput() && System.currentTimeMillis() < activeConversationUntil) {
                voiceController.resumeAfterSpeech(450L, suppressBeep = true)
            } else {
                activeConversationUntil = 0L
                enterWakeStandbyOrIdle()
            }
        }
    }

    override fun onRmsChanged(rmsdB: Float) {
        runOnUiThread { binding.orbView.setAudioLevel(rmsdB) }
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        activePersona = prefs.activePersona
        applyPersonaTheme()
        applyKeepScreenOn(prefs.keepScreenOn)
        refreshChatList()
        if (prefs.shakeToWakeEnabled) shakeDetector.start()
        if (!isBatteryReceiverRegistered) {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            isBatteryReceiverRegistered = true
        }
        if (prefs.continuousHandsFree && !voiceController.isRunning()) {
            enterWakeStandbyOrIdle()
        }
    }

    override fun onPause() {
        isActivityResumed = false
        mainHandler.removeCallbacks(activeWindowExpiryRunnable)
        shakeDetector.stop()

        // Strict single-owner handoff: destroy MainActivity SpeechRecognizer and pass ownership to FloatingJarvisService
        val hadActiveConversation = voiceController.isRunning() && !voiceController.isWakeStandby()
        voiceController.pauseAndReleaseRecognizer()
        updateStateUi(AssistantState.IDLE)

        if (FloatingJarvisService.isRunning) {
            if (hadActiveConversation || ConversationTaskManager.isAwaitingInput()) {
                startService(Intent(this, FloatingJarvisService::class.java).apply {
                    action = FloatingJarvisService.ACTION_HANDOFF_LISTEN
                })
            } else if (prefs.continuousHandsFree) {
                startService(Intent(this, FloatingJarvisService::class.java).apply {
                    action = FloatingJarvisService.ACTION_SYNC_HANDS_FREE
                })
            }
        }

        if (isBatteryReceiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: Exception) {
            }
            isBatteryReceiverRegistered = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        sleepTimer.cancel()
        shakeDetector.stop()
        voiceController.destroy()
        voicePlayer.destroy()
        audioCue.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_START_VOICE = "extra_start_voice"
        private const val ACTIVE_CONVERSATION_WINDOW_MS = 8000L
    }
}
