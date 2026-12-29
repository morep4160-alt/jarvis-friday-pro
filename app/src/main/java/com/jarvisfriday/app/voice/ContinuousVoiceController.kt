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
    private var followUpMode = false

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isRunning(): Boolean = isActive

    fun isListeningNow(): Boolean = isListeningNow

    fun setFollowUpMode(enabled: Boolean) {
        followUpMode = enabled
    }

    fun startLoop(continuous: Boolean = false) {
        if (!hasAudioPermission()) {
            listener.onListeningError("Microphone permission needed", recoverable = false)
            return
        }
        followUpMode = continuous
        isActive = true
        runOnMain { beginListeningInternal() }
    }

    fun stopLoop() {
        isActive = false
        isListeningNow = false
        followUpMode = false
        runOnMain {
            mainHandler.removeCallbacksAndMessages(null)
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
            mainHandler.removeCallbacksAndMessages(null)
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun pauseAndReleaseRecognizer() {
        isActive = false
        isListeningNow = false
        runOnMain {
            mainHandler.removeCallbacksAndMessages(null)
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }

    fun resumeAfterSpeech(delayMs: Long = 350L) {
        if (!hasAudioPermission()) return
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
        } catch (_: Exception) {
            isListeningNow = false
            isActive = false
            listener.onListeningError("Mic start nahi ho paaya", recoverable = true)
        }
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
            if (!isActive) return

            // Strict half-duplex discipline: NEVER auto-loop infinitely on timeout/no-match/idle!
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                isActive = false
                followUpMode = false
                listener.onListeningError("Microphone permission denied", recoverable = false)
                return
            }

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
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                if (!followUpMode) {
                    isActive = false
                }
                listener.onFinalResult(best)
            } else {
                isActive = false
                listener.onListeningError("Mic off (no speech)", recoverable = true)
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
        runOnMain {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
        }
    }
}
