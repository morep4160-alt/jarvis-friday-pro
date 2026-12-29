package com.jarvisfriday.app.service

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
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
import com.jarvisfriday.app.model.AssistantState
import com.jarvisfriday.app.model.ChatMessage
import com.jarvisfriday.app.model.DiscussionTurn
import com.jarvisfriday.app.model.Persona
import com.jarvisfriday.app.receiver.BatteryMonitorReceiver
import com.jarvisfriday.app.ui.MainActivity
import com.jarvisfriday.app.ui.OrbView
import com.jarvisfriday.app.voice.AudioCuePlayer
import com.jarvisfriday.app.voice.ContinuousVoiceController
import com.jarvisfriday.app.voice.NeuralVoicePlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingJarvisService : Service(), ContinuousVoiceController.Listener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: AppPreferences
    private lateinit var chatStore: ChatHistoryStore
    private lateinit var aiRouter: AiRouter
    private lateinit var dualOrchestrator: DualAgentOrchestrator
    private lateinit var commandProcessor: CommandProcessor
    private lateinit var voicePlayer: NeuralVoicePlayer
    private lateinit var voiceController: ContinuousVoiceController
    private lateinit var audioCue: AudioCuePlayer
    private val batteryReceiver = BatteryMonitorReceiver()

    private var bubbleContainer: FrameLayout? = null
    private var orbView: OrbView? = null
    private var edgeGlowView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var activePersona: Persona = Persona.JARVIS
    private var currentState: AssistantState = AssistantState.IDLE
    private var explicitFollowUpActive: Boolean = false

    private var lastTapTimeMillis: Long = 0L
    private var pendingSingleTapRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        NotificationHelper.createChannels(this)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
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
        audioCue = AudioCuePlayer()
        activePersona = prefs.activePersona
        try {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
        }

        startForeground(
            NotificationHelper.NOTIFICATION_ID_ORB,
            NotificationHelper.buildOrbNotification(this, activePersona, currentState)
        )

        if (Settings.canDrawOverlays(this)) {
            createEdgeGlowOverlay()
            createFloatingBubble()
        } else {
            Toast.makeText(this, "Enable Overlay permission for Edge Orb", Toast.LENGTH_SHORT).show()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        activePersona = prefs.activePersona

        when (intent?.action) {
            ACTION_STOP -> {
                stopHandsFreeAndSleep()
                stopSelf()
            }
            ACTION_WAKE_LISTEN, ACTION_START_AND_LISTEN, ACTION_HANDOFF_LISTEN -> {
                explicitFollowUpActive = prefs.continuousHandsFree
                startOrbListening()
            }
            ACTION_SWITCH_PERSONA -> {
                activePersona = prefs.activePersona
                updateVisualState(currentState)
            }
            ACTION_PAUSE_VOICE -> {
                explicitFollowUpActive = false
                voiceController.pauseAndReleaseRecognizer()
                voicePlayer.stop()
                updateVisualState(AssistantState.IDLE)
            }
            ACTION_SET_EXECUTING -> {
                voiceController.pauseForSpeech()
                updateVisualState(AssistantState.EXECUTING)
            }
            ACTION_SPEAK_RESULT -> {
                val text = intent.getStringExtra(EXTRA_SPEAK_TEXT).orEmpty()
                val audioB64 = intent.getStringExtra(EXTRA_AUDIO_B64)
                val shouldSleep = intent.getBooleanExtra(EXTRA_SHOULD_SLEEP, false)
                val followUp = intent.getBooleanExtra(EXTRA_FOLLOW_UP, false)
                speakAndConditionallyReopen(
                    text = text,
                    persona = activePersona,
                    audioBase64 = audioB64,
                    shouldSleep = shouldSleep,
                    allowFollowUp = followUp
                )
            }
            else -> {
                updateVisualState(currentState)
            }
        }
        return START_STICKY
    }

    private fun createEdgeGlowOverlay() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val view = View(this).apply {
            visibility = View.GONE
            background = buildEdgeGlowDrawable(activePersona.accentColor)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            windowManager.addView(view, params)
            edgeGlowView = view
        } catch (_: Exception) {
        }
    }

    private fun buildEdgeGlowDrawable(color: Int): GradientDrawable {
        val strokePx = dpToPx(5)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.TRANSPARENT)
            setStroke(strokePx, Color.argb(190, Color.red(color), Color.green(color), Color.blue(color)))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createFloatingBubble() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val sizePx = dpToPx(74)
        val container = FrameLayout(this)

        val orb = OrbView(this).apply {
            setPersona(activePersona)
            setAssistantState(AssistantState.IDLE)
        }
        val orbParams = FrameLayout.LayoutParams(dpToPx(64), dpToPx(64), Gravity.CENTER)
        container.addView(orb, orbParams)

        // Close X button
        val closeBtn = TextView(this).apply {
            text = "×"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(230, 30, 30, 38))
                setStroke(dpToPx(1), Color.argb(160, 255, 255, 255))
            }
            setOnClickListener {
                ConversationTaskManager.clearAll()
                stopHandsFreeAndSleep()
                stopSelf()
            }
        }
        val closeParams = FrameLayout.LayoutParams(dpToPx(22), dpToPx(22), Gravity.TOP or Gravity.END)
        container.addView(closeBtn, closeParams)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(16)
            y = dpToPx(260)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        try {
                            windowManager.updateViewLayout(container, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        handleOrbTap()
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(container, params)
            bubbleContainer = container
            orbView = orb
            bubbleParams = params
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun handleOrbTap() {
        val now = System.currentTimeMillis()
        if (now - lastTapTimeMillis < 300L) {
            pendingSingleTapRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingSingleTapRunnable = null
            lastTapTimeMillis = 0L
            ConversationTaskManager.clearAll()
            stopHandsFreeAndSleep()
            audioCue.playSleepTone()
            Toast.makeText(this, "${activePersona.displayName}: Sleeping", Toast.LENGTH_SHORT).show()
            return
        }

        lastTapTimeMillis = now
        val runnable = Runnable {
            if (voicePlayer.isSpeaking()) {
                voicePlayer.stop()
                explicitFollowUpActive = true
                startOrbListening()
            } else if (voiceController.isRunning()) {
                explicitFollowUpActive = false
                voiceController.stopLoop()
                updateVisualState(AssistantState.IDLE)
            } else {
                explicitFollowUpActive = true
                startOrbListening()
            }
        }
        pendingSingleTapRunnable = runnable
        mainHandler.postDelayed(runnable, 310L)
    }

    private fun startOrbListening() {
        mainHandler.post {
            if (!voiceController.hasAudioPermission()) {
                Toast.makeText(this, "Mic permission required", Toast.LENGTH_SHORT).show()
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
                return@post
            }
            if (voicePlayer.isSpeaking()) {
                voicePlayer.stop()
            }
            audioCue.playWakeTone()
            updateVisualState(AssistantState.LISTENING)
            voiceController.startLoop(continuous = explicitFollowUpActive)
        }
    }

    private fun stopHandsFreeAndSleep() {
        explicitFollowUpActive = false
        mainHandler.post {
            voiceController.stopLoop()
            voicePlayer.stop()
            updateVisualState(AssistantState.SLEEP)
        }
    }

    private fun updateVisualState(state: AssistantState) {
        currentState = state
        mainHandler.post {
            orbView?.setPersona(activePersona)
            orbView?.setAssistantState(state)

            edgeGlowView?.let { glow ->
                when (state) {
                    AssistantState.LISTENING,
                    AssistantState.SPEAKING -> {
                        glow.background = buildEdgeGlowDrawable(activePersona.accentColor)
                        glow.visibility = View.VISIBLE
                    }
                    AssistantState.THINKING,
                    AssistantState.EXECUTING -> {
                        glow.background = buildEdgeGlowDrawable(Color.parseColor("#FFB300"))
                        glow.visibility = View.VISIBLE
                    }
                    AssistantState.IDLE,
                    AssistantState.SLEEP -> {
                        glow.visibility = View.GONE
                    }
                }
            }

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(
                NotificationHelper.NOTIFICATION_ID_ORB,
                NotificationHelper.buildOrbNotification(this, activePersona, state)
            )
        }
    }

    override fun onListeningStarted() {
        updateVisualState(AssistantState.LISTENING)
    }

    override fun onPartialResult(text: String) = Unit

    override fun onRmsChanged(rmsdB: Float) {
        mainHandler.post { orbView?.setAudioLevel(rmsdB) }
    }

    override fun onListeningError(message: String, recoverable: Boolean) {
        // Half-duplex: never loop endlessly on silence/error; return cleanly to Dim/Idle (mic OFF)
        if (!recoverable) {
            explicitFollowUpActive = false
            updateVisualState(AssistantState.SLEEP)
        } else {
            explicitFollowUpActive = false
            updateVisualState(AssistantState.IDLE)
        }
    }

    override fun onFinalResult(text: String) {
        // Immediately mute/cancel SpeechRecognizer before processing/speaking
        voiceController.pauseForSpeech()
        updateVisualState(AssistantState.THINKING)
        chatStore.addMessage(ChatMessage(role = "user", content = text, persona = activePersona))

        serviceScope.launch {
            val history = chatStore.getRecentApiHistory(10)
            val result = commandProcessor.process(
                rawInput = text,
                activePersona = activePersona,
                history = history,
                onAppTaskExecuting = { updateVisualState(AssistantState.EXECUTING) }
            )

            result.personaOverride?.let {
                activePersona = it
                prefs.activePersona = it
            }

            if (!result.triggerDualDiscussionTopic.isNullOrBlank()) {
                runDualDiscussion(result.triggerDualDiscussionTopic, history)
                return@launch
            }

            if (result.reply.isNotBlank()) {
                chatStore.addMessage(
                    ChatMessage(role = "assistant", content = result.reply, persona = activePersona)
                )
            }

            speakAndConditionallyReopen(
                text = result.reply,
                persona = activePersona,
                audioBase64 = result.audioBase64,
                shouldSleep = result.shouldSleep,
                allowFollowUp = result.awaitingSlotInput ||
                    ConversationTaskManager.isAwaitingInput() ||
                    (explicitFollowUpActive && result.shouldContinueListening)
            )
        }
    }

    private fun speakAndConditionallyReopen(
        text: String,
        persona: Persona,
        audioBase64: String?,
        shouldSleep: Boolean,
        allowFollowUp: Boolean
    ) {
        if (text.isBlank()) {
            if (shouldSleep) {
                stopHandsFreeAndSleep()
            } else if (ConversationTaskManager.isAwaitingInput() || allowFollowUp) {
                voiceController.resumeAfterSpeech(350L)
            } else {
                explicitFollowUpActive = false
                updateVisualState(AssistantState.IDLE)
            }
            return
        }

        // Half-duplex: immediately cancel recognizer when TTS begins
        voiceController.pauseForSpeech()
        voicePlayer.speak(
            text = text,
            persona = persona,
            audioBase64 = audioBase64,
            onStart = {
                voiceController.pauseForSpeech()
                updateVisualState(AssistantState.SPEAKING)
            },
            onComplete = {
                if (shouldSleep) {
                    stopHandsFreeAndSleep()
                    return@speak
                }
                val shouldReopenMic = ConversationTaskManager.isAwaitingInput() ||
                    (explicitFollowUpActive && allowFollowUp) ||
                    allowFollowUp
                if (shouldReopenMic) {
                    voiceController.setFollowUpMode(explicitFollowUpActive)
                    voiceController.resumeAfterSpeech(350L)
                } else {
                    explicitFollowUpActive = false
                    updateVisualState(AssistantState.IDLE)
                }
            }
        )
    }

    private suspend fun runDualDiscussion(topic: String, history: List<Pair<String, String>>) {
        val turns = mutableListOf<DiscussionTurn>()
        dualOrchestrator.runDiscussion(topic, history) { turn ->
            turns.add(turn)
            chatStore.addMessage(
                ChatMessage(role = "assistant", content = turn.text, persona = turn.persona)
            )
        }
        playTurnsSequentially(turns, 0)
    }

    private fun playTurnsSequentially(turns: List<DiscussionTurn>, index: Int) {
        if (index >= turns.size) {
            activePersona = prefs.activePersona
            if (ConversationTaskManager.isAwaitingInput() || explicitFollowUpActive) {
                voiceController.resumeAfterSpeech(350L)
            } else {
                updateVisualState(AssistantState.IDLE)
            }
            return
        }
        val turn = turns[index]
        activePersona = turn.persona
        voiceController.pauseForSpeech()
        voicePlayer.speak(
            text = turn.text,
            persona = turn.persona,
            audioBase64 = turn.audioBase64,
            onStart = {
                voiceController.pauseForSpeech()
                updateVisualState(AssistantState.SPEAKING)
            },
            onComplete = { playTurnsSequentially(turns, index + 1) }
        )
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacksAndMessages(null)
        voiceController.destroy()
        voicePlayer.destroy()
        audioCue.release()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        bubbleContainer?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        edgeGlowView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        const val ACTION_START = "com.jarvisfriday.app.action.START_ORB"
        const val ACTION_START_AND_LISTEN = "com.jarvisfriday.app.action.START_AND_LISTEN"
        const val ACTION_WAKE_LISTEN = "com.jarvisfriday.app.action.WAKE_LISTEN"
        const val ACTION_HANDOFF_LISTEN = "com.jarvisfriday.app.action.HANDOFF_LISTEN"
        const val ACTION_STOP = "com.jarvisfriday.app.action.STOP_ORB"
        const val ACTION_SWITCH_PERSONA = "com.jarvisfriday.app.action.SWITCH_PERSONA"
        const val ACTION_PAUSE_VOICE = "com.jarvisfriday.app.action.PAUSE_VOICE"
        const val ACTION_SET_EXECUTING = "com.jarvisfriday.app.action.SET_EXECUTING"
        const val ACTION_SPEAK_RESULT = "com.jarvisfriday.app.action.SPEAK_RESULT"

        const val EXTRA_SPEAK_TEXT = "extra_speak_text"
        const val EXTRA_AUDIO_B64 = "extra_audio_b64"
        const val EXTRA_SHOULD_SLEEP = "extra_should_sleep"
        const val EXTRA_FOLLOW_UP = "extra_follow_up"
    }
}
