package com.jarvisfriday.app.ui

import android.Manifest
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.jarvisfriday.app.ai.AiRouter
import com.jarvisfriday.app.ai.DualAgentOrchestrator
import com.jarvisfriday.app.automation.CommandProcessor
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

    private var activePersona: Persona = Persona.JARVIS
    private var currentState: AssistantState = AssistantState.IDLE
    private var isBatteryReceiverRegistered = false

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
        audioCue = AudioCuePlayer()
        sleepTimer = SleepTimerManager {
            runOnUiThread {
                goToSleep()
                Toast.makeText(this, "Sleep timer finished", Toast.LENGTH_SHORT).show()
            }
        }
        shakeDetector = ShakeToWakeDetector(this) {
            runOnUiThread {
                if (prefs.shakeToWakeEnabled && currentState == AssistantState.SLEEP) {
                    startHandsFreeListening()
                } else if (prefs.shakeToWakeEnabled && !voiceController.isRunning()) {
                    startHandsFreeListening()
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

    private fun setupUi() {
        chatAdapter = ChatAdapter()
        binding.rvChat.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.rvChat.adapter = chatAdapter

        binding.btnJarvis.setOnClickListener { switchPersona(Persona.JARVIS) }
        binding.btnFriday.setOnClickListener { switchPersona(Persona.FRIDAY) }

        binding.orbView.setOnClickListener { toggleHandsFree() }
        binding.btnMic.setOnClickListener { toggleHandsFree() }

        binding.btnDiscuss.setOnClickListener {
            val typed = binding.etMessage.text?.toString()?.trim().orEmpty()
            val topic = typed.ifBlank { "Aaj zindagi aur focus ke liye kya karna chahiye?" }
            binding.etMessage.setText("")
            handleUserInput(topic, forceDualDiscussion = true)
        }

        binding.btnSend.setOnClickListener { submitTypedMessage() }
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
        val density = resources.displayMetrics.density

        val jarvisSelected = activePersona == Persona.JARVIS
        binding.btnJarvis.background = pillDrawable(
            selected = jarvisSelected,
            accent = Persona.JARVIS.accentColor,
            density = density
        )
        binding.btnJarvis.setTextColor(if (jarvisSelected) Color.BLACK else Color.parseColor("#94A3B8"))

        val fridaySelected = activePersona == Persona.FRIDAY
        binding.btnFriday.background = pillDrawable(
            selected = fridaySelected,
            accent = Persona.FRIDAY.accentColor,
            density = density
        )
        binding.btnFriday.setTextColor(if (fridaySelected) Color.BLACK else Color.parseColor("#94A3B8"))

        binding.tvPersonaTagline.text = "${activePersona.displayName} • ${activePersona.tagline}"
        binding.tvPersonaTagline.setTextColor(activePersona.accentColor)
        updateStateUi(currentState)
    }

    private fun pillDrawable(selected: Boolean, accent: Int, density: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f
            if (selected) {
                setColor(accent)
            } else {
                setColor(Color.parseColor("#11161F"))
                setStroke((1 * density).toInt(), Color.parseColor("#253042"))
            }
        }
    }

    private fun toggleHandsFree() {
        if (voicePlayer.isSpeaking()) {
            voicePlayer.stop()
            ensureMicAndListen()
            return
        }
        if (voiceController.isRunning()) {
            goToSleep()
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
        audioCue.playWakeTone()
        updateStateUi(AssistantState.LISTENING)
        voiceController.startLoop(continuous = prefs.continuousHandsFree)
    }

    private fun goToSleep() {
        voiceController.stopLoop()
        voicePlayer.stop()
        audioCue.playSleepTone()
        updateStateUi(AssistantState.SLEEP)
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
        voiceController.pauseForSpeech()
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

            val result = commandProcessor.process(text, activePersona, history)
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

            if (result.shouldSleep) {
                voicePlayer.speak(
                    text = result.reply,
                    persona = activePersona,
                    audioBase64 = result.audioBase64,
                    onStart = { updateStateUi(AssistantState.SPEAKING) },
                    onComplete = { goToSleep() }
                )
                return@launch
            }

            if (result.reply.isNotBlank()) {
                voicePlayer.speak(
                    text = result.reply,
                    persona = activePersona,
                    audioBase64 = result.audioBase64,
                    onStart = { updateStateUi(AssistantState.SPEAKING) },
                    onComplete = {
                        if (voiceController.isRunning() && result.shouldContinueListening) {
                            updateStateUi(AssistantState.LISTENING)
                            voiceController.resumeAfterSpeech(380L)
                        } else {
                            updateStateUi(AssistantState.IDLE)
                        }
                    }
                )
            } else {
                updateStateUi(AssistantState.IDLE)
            }
        }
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
            if (voiceController.isRunning()) {
                updateStateUi(AssistantState.LISTENING)
                voiceController.resumeAfterSpeech(420L)
            } else {
                updateStateUi(AssistantState.IDLE)
            }
            return
        }
        val turn = turns[index]
        binding.orbView.setPersona(turn.persona)
        voicePlayer.speak(
            text = turn.text,
            persona = turn.persona,
            audioBase64 = turn.audioBase64,
            onStart = { updateStateUi(AssistantState.SPEAKING) },
            onComplete = { playDiscussionTurnsSequentially(turns, index + 1) }
        )
    }

    private fun updateStateUi(state: AssistantState) {
        currentState = state
        binding.orbView.setAssistantState(state)
        binding.tvState.text = when (state) {
            AssistantState.IDLE -> "Tap orb to talk hands-free"
            AssistantState.LISTENING -> "Listening... (say 'so jao' to sleep)"
            AssistantState.THINKING -> "Thinking..."
            AssistantState.SPEAKING -> "${activePersona.displayName} speaking..."
            AssistantState.SLEEP -> "Sleeping • Tap or shake to wake"
        }
        binding.tvState.setTextColor(state.colorFor(activePersona))
        binding.btnMic.text = if (voiceController.isRunning()) "Stop" else "Hands-Free"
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
                    "Namaste! Main JARVIS hoon. Mic ya Orb tap karo — baat karte hain!"
                } else {
                    "Hey! Main FRIDAY hoon. Tap karo aur bolo, main sun rahi hoon!"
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
        runOnUiThread { updateStateUi(AssistantState.LISTENING) }
    }

    override fun onPartialResult(text: String) {
        runOnUiThread {
            if (text.isNotBlank()) {
                binding.tvState.text = "\"$text\""
            }
        }
    }

    override fun onFinalResult(text: String) {
        runOnUiThread { handleUserInput(text, forceDualDiscussion = false) }
    }

    override fun onListeningError(message: String, recoverable: Boolean) {
        runOnUiThread {
            if (!recoverable) {
                updateStateUi(AssistantState.SLEEP)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            } else {
                binding.tvState.text = message
            }
        }
    }

    override fun onRmsChanged(rmsdB: Float) {
        runOnUiThread { binding.orbView.setAudioLevel(rmsdB) }
    }

    override fun onResume() {
        super.onResume()
        activePersona = prefs.activePersona
        applyPersonaTheme()
        applyKeepScreenOn(prefs.keepScreenOn)
        refreshChatList()
        if (prefs.shakeToWakeEnabled) shakeDetector.start()
        if (!isBatteryReceiverRegistered) {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            isBatteryReceiverRegistered = true
        }
    }

    override fun onPause() {
        shakeDetector.stop()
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
        sleepTimer.cancel()
        shakeDetector.stop()
        voiceController.destroy()
        voicePlayer.destroy()
        audioCue.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_START_VOICE = "extra_start_voice"
    }
}
