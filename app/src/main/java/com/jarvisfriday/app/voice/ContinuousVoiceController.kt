package com.jarvisfriday.app.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

class ContinuousVoiceController(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onListeningStarted()
        fun onPartialResult(text: String)
        fun onFinalResult(text: String)
        fun onListeningError(message: String, recoverable: Boolean)
        fun onRmsChanged(rmsdB: Float)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var speechRecognizer: SpeechRecognizer? = null
    private var isActive = false
    private var isListeningNow = false
    private var followUpMode = false
    private var wakeStandbyMode = false
    private var suppressBeepNext = false
    private var systemMutedByUs = false

    private val unmuteRunnable = Runnable { restoreSystemStream() }
    private val wakeRestartRunnable = Runnable {
        if (isActive && wakeStandbyMode && !isListeningNow) {
            beginListeningInternal()
        }
    }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRunning(): Boolean = isActive

    fun isListeningNow(): Boolean = isListeningNow

    fun isWakeStandby(): Boolean = isActive && wakeStandbyMode

    fun setFollowUpMode(enabled: Boolean) {
        followUpMode = enabled
    }

    fun startLoop(continuous: Boolean = false, suppressBeep: Boolean = false) {
        if (!hasAudioPermission()) {
            listener.onListeningError("Microphone permission needed", recoverable = false)
            return
        }
        wakeStandbyMode = false
        followUpMode = continuous
        suppressBeepNext = suppressBeep
        isActive = true
        runOnMain {
            mainHandler.removeCallbacks(wakeRestartRunnable)
            beginListeningInternal()
        }
    }

    fun startWakeStandby() {
        if (!hasAudioPermission()) {
            listener.onListeningError("Microphone permission needed", recoverable = false)
            return
        }
        wakeStandbyMode = true
        followUpMode = true
        suppressBeepNext = true
        isActive = true
        runOnMain {
            mainHandler.removeCallbacks(wakeRestartRunnable)
            beginListeningInternal()
        }
    }

    fun stopLoop() {
        isActive = false
        isListeningNow = false
        followUpMode = false
        wakeStandbyMode = false
        suppressBeepNext = false
        runOnMain {
            mainHandler.removeCallbacksAndMessages(null)
            restoreSystemStream()
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun pauseForSpeech() {
        isListeningNow = false
        runOnMain {
            mainHandler.removeCallbacks(wakeRestartRunnable)
            mainHandler.removeCallbacksAndMessages(null)
            restoreSystemStream()
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun pauseAndReleaseRecognizer() {
        isActive = false
        isListeningNow = false
        wakeStandbyMode = false
        suppressBeepNext = false
        runOnMain {
            mainHandler.removeCallbacksAndMessages(null)
            restoreSystemStream()
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }

    fun resumeAfterSpeech(delayMs: Long = 350L, suppressBeep: Boolean = false) {
        if (!hasAudioPermission()) return
        wakeStandbyMode = false
        suppressBeepNext = suppressBeep
        isActive = true
        runOnMain {
            mainHandler.removeCallbacksAndMessages(null)
            mainHandler.postDelayed({
                if (isActive) {
                    beginListeningInternal()
                }
            }, delayMs)
        }
    }

    private fun scheduleWakeRestart(delayMs: Long) {
        if (!isActive || !wakeStandbyMode) return
        runOnMain {
            mainHandler.removeCallbacks(wakeRestartRunnable)
            mainHandler.postDelayed(wakeRestartRunnable, delayMs)
        }
    }

    private fun muteSystemBrieflyIfRequested() {
        if (!suppressBeepNext && !wakeStandbyMode) return
        try {
            if (!audioManager.isStreamMute(AudioManager.STREAM_SYSTEM)) {
                audioManager.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
                systemMutedByUs = true
            }
            mainHandler.removeCallbacks(unmuteRunnable)
            mainHandler.postDelayed(unmuteRunnable, 420L)
        } catch (_: Exception) {
        }
    }

    private fun restoreSystemStream() {
        if (!systemMutedByUs) return
        try {
            audioManager.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
        } catch (_: Exception) {
        } finally {
            systemMutedByUs = false
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            isActive = false
            wakeStandbyMode = false
            listener.onListeningError("Speech recognition not available on this device", false)
            return null
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            speechRecognizer?.setRecognitionListener(recognitionListener)
        }
        return speechRecognizer
    }

    private fun beginListeningInternal() {
        if (!isActive || !hasAudioPermission()) return
        if (isListeningNow) return

        val recognizer = ensureRecognizer() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(
                RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES,
                arrayListOf("hi-IN", "en-IN", "en-US")
            )
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
        }

        try {
            muteSystemBrieflyIfRequested()
            recognizer.cancel()
            recognizer.startListening(intent)
            isListeningNow = true
            if (!wakeStandbyMode) {
                listener.onListeningStarted()
            }
        } catch (_: Exception) {
            restoreSystemStream()
            isListeningNow = false
            if (wakeStandbyMode) {
                scheduleWakeRestart(1200L)
            } else {
                isActive = false
                listener.onListeningError("Mic start nahi ho paaya", recoverable = true)
            }
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isListeningNow = true
            mainHandler.removeCallbacks(unmuteRunnable)
            mainHandler.postDelayed(unmuteRunnable, 160L)
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!wakeStandbyMode) {
                listener.onRmsChanged(rmsdB)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            isListeningNow = false
        }

        override fun onError(error: Int) {
            isListeningNow = false
            restoreSystemStream()
            if (!isActive) return

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                isActive = false
                followUpMode = false
                wakeStandbyMode = false
                listener.onListeningError("Microphone permission denied", recoverable = false)
                return
            }

            if (wakeStandbyMode) {
                val backoff = if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                ) {
                    600L
                } else {
                    1200L
                }
                scheduleWakeRestart(backoff)
                return
            }

            // Active listening mode: stop cleanly on timeout/no-match instead of infinite random looping
            isActive = false
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Mic off (no speech)"
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice capture"
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
                else -> "Mic off"
            }
            listener.onListeningError(msg, recoverable = true)
        }

        override fun onResults(results: Bundle?) {
            isListeningNow = false
            restoreSystemStream()
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                if (!followUpMode) {
                    isActive = false
                }
                listener.onFinalResult(best)
            } else if (wakeStandbyMode && isActive) {
                scheduleWakeRestart(600L)
            } else {
                isActive = false
                listener.onListeningError("Mic off (no speech)", recoverable = true)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (wakeStandbyMode) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                listener.onPartialResult(best)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun destroy() {
        stopLoop()
        runOnMain {
            restoreSystemStream()
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }
}
