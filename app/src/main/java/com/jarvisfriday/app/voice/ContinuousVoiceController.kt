package com.jarvisfriday.app.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
    private var speechRecognizer: SpeechRecognizer? = null
    private var isActive = false
    private var isListeningNow = false
    private var autoRestart = true
    private var consecutiveErrors = 0

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRunning(): Boolean = isActive

    fun startLoop(continuous: Boolean = true) {
        if (!hasAudioPermission()) {
            listener.onListeningError("Microphone permission needed", recoverable = false)
            return
        }
        autoRestart = continuous
        isActive = true
        consecutiveErrors = 0
        mainHandler.post { beginListeningInternal() }
    }

    fun stopLoop() {
        isActive = false
        isListeningNow = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun resumeAfterSpeech(delayMs: Long = 350L) {
        if (!isActive || !autoRestart) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isActive && autoRestart) {
                beginListeningInternal()
            }
        }, delayMs)
    }

    fun pauseForSpeech() {
        isListeningNow = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }

        try {
            recognizer.cancel()
            recognizer.startListening(intent)
            isListeningNow = true
            listener.onListeningStarted()
        } catch (e: Exception) {
            isListeningNow = false
            scheduleRestartIfNeeded(900L)
        }
    }

    private fun scheduleRestartIfNeeded(delayMs: Long) {
        if (!isActive || !autoRestart) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (isActive && autoRestart) {
                beginListeningInternal()
            }
        }, delayMs)
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isListeningNow = true
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            listener.onRmsChanged(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            isListeningNow = false
        }

        override fun onError(error: Int) {
            isListeningNow = false
            val isTimeoutOrNoMatch = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

            if (!isActive) return

            if (isTimeoutOrNoMatch) {
                consecutiveErrors = 0
                if (autoRestart) {
                    scheduleRestartIfNeeded(450L)
                } else {
                    listener.onListeningError("No speech detected", recoverable = true)
                }
                return
            }

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                isActive = false
                listener.onListeningError("Microphone permission denied", recoverable = false)
                return
            }

            consecutiveErrors++
            val backoff = (600L * consecutiveErrors.coerceAtMost(5))
            if (autoRestart && consecutiveErrors <= 8) {
                scheduleRestartIfNeeded(backoff)
            } else {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Network error during voice capture"
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy, retrying..."
                    else -> "Voice recognition paused"
                }
                listener.onListeningError(msg, recoverable = true)
                if (autoRestart) {
                    consecutiveErrors = 0
                    scheduleRestartIfNeeded(1800L)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            isListeningNow = false
            consecutiveErrors = 0
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                listener.onFinalResult(best)
            } else if (isActive && autoRestart) {
                scheduleRestartIfNeeded(350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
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
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }
}
