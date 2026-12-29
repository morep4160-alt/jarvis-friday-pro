package com.jarvisfriday.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.jarvisfriday.app.ai.PromptSanitizer
import com.jarvisfriday.app.model.Persona
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

class NeuralVoicePlayer(private val context: Context) : TextToSpeech.OnInitListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var activeTempFile: File? = null
    private var currentOnComplete: (() -> Unit)? = null
    private var pendingFallbackSpeak: Triple<String, Persona, (() -> Unit)?>? = null

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.let { engine ->
                val hiLocale = Locale("hi", "IN")
                val langResult = engine.setLanguage(hiLocale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                    langResult == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine.setLanguage(Locale("en", "IN"))
                }
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        notifyCompleted()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        notifyCompleted()
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        notifyCompleted()
                    }
                })
                ttsReady = true
                pendingFallbackSpeak?.let { (text, persona, onDone) ->
                    pendingFallbackSpeak = null
                    speakWithAndroidTts(text, persona, onDone)
                }
            }
        }
    }

    fun speak(
        text: String,
        persona: Persona,
        audioBase64: String? = null,
        onStart: (() -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    ) {
        stop()
        val speechText = PromptSanitizer.stripEmojisAndSymbolsForSpeech(text)
        if (speechText.isBlank() && audioBase64.isNullOrBlank()) {
            mainHandler.post { onComplete?.invoke() }
            return
        }

        currentOnComplete = onComplete
        mainHandler.post { onStart?.invoke() }

        if (!audioBase64.isNullOrBlank()) {
            val played = playBase64Mp3(audioBase64)
            if (played) return
        }

        speakWithAndroidTts(speechText, persona, onComplete)
    }

    private fun playBase64Mp3(audioBase64: String): Boolean {
        return try {
            val cleaned = audioBase64
                .substringAfter("base64,", audioBase64)
                .replace("\n", "")
                .replace("\r", "")
                .trim()
            val bytes = Base64.decode(cleaned, Base64.DEFAULT)
            if (bytes.isEmpty()) return false

            val tempFile = File.createTempFile("jf_voice_", ".mp3", context.cacheDir)
            FileOutputStream(tempFile).use { it.write(bytes) }
            activeTempFile = tempFile

            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    releasePlayer()
                    notifyCompleted()
                }
                setOnErrorListener { _, _, _ ->
                    releasePlayer()
                    notifyCompleted()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = player
            true
        } catch (_: Exception) {
            releasePlayer()
            false
        }
    }

    private fun speakWithAndroidTts(text: String, persona: Persona, onComplete: (() -> Unit)?) {
        val cleanSpeech = PromptSanitizer.stripEmojisAndSymbolsForSpeech(text)
        if (cleanSpeech.isBlank()) {
            notifyCompleted()
            return
        }
        currentOnComplete = onComplete
        val engine = tts
        if (engine == null || !ttsReady) {
            pendingFallbackSpeak = Triple(cleanSpeech, persona, onComplete)
            // Safety timeout if TTS never initializes
            mainHandler.postDelayed({
                if (pendingFallbackSpeak != null) {
                    pendingFallbackSpeak = null
                    notifyCompleted()
                }
            }, 2500L)
            return
        }

        try {
            selectBestVoiceForPersona(engine, persona)
            engine.setPitch(persona.ttsPitch)
            engine.setSpeechRate(persona.ttsSpeechRate)
            val utteranceId = UUID.randomUUID().toString()
            val res = engine.speak(cleanSpeech, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (res == TextToSpeech.ERROR) {
                notifyCompleted()
            }
        } catch (_: Exception) {
            notifyCompleted()
        }
    }

    private fun selectBestVoiceForPersona(engine: TextToSpeech, persona: Persona) {
        try {
            val voices = engine.voices ?: return
            val hindiVoices = voices.filter {
                it.locale.language.equals("hi", ignoreCase = true) ||
                    (it.locale.language.equals("en", ignoreCase = true) &&
                        it.locale.country.equals("IN", ignoreCase = true))
            }
            if (hindiVoices.isEmpty()) return

            val match = if (persona == Persona.FRIDAY) {
                hindiVoices.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("female") || n.contains("hin-x-hie") || n.contains("hia") || n.contains("hid")
                }
            } else {
                hindiVoices.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("male") || n.contains("hib") || n.contains("hie") || n.contains("enc")
                }
            }
            if (match != null) {
                engine.voice = match
            }
        } catch (_: Exception) {
        }
    }

    private fun notifyCompleted() {
        val cb = currentOnComplete
        currentOnComplete = null
        mainHandler.post { cb?.invoke() }
    }

    private fun releasePlayer() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        try {
            activeTempFile?.delete()
        } catch (_: Exception) {
        }
        activeTempFile = null
    }

    fun stop() {
        currentOnComplete = null
        pendingFallbackSpeak = null
        mainHandler.removeCallbacksAndMessages(null)
        releasePlayer()
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun isSpeaking(): Boolean {
        val mpPlaying = try {
            mediaPlayer?.isPlaying == true
        } catch (_: Exception) {
            false
        }
        val ttsPlaying = try {
            tts?.isSpeaking == true
        } catch (_: Exception) {
            false
        }
        return mpPlaying || ttsPlaying
    }

    fun destroy() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
