package com.jarvisfriday.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import com.jarvisfriday.app.R

class AudioCuePlayer(private val context: Context? = null) {
    private var toneGenerator: ToneGenerator? = null
    private var wakePlayer: MediaPlayer? = null

    private fun getTone(): ToneGenerator? {
        if (toneGenerator == null) {
            toneGenerator = try {
                ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            } catch (_: Exception) {
                null
            }
        }
        return toneGenerator
    }

    fun playWakeTone() {
        val ctx = context
        if (ctx != null) {
            try {
                releaseWakePlayer()
                wakePlayer = MediaPlayer.create(ctx.applicationContext, R.raw.kairo_wake)?.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setOnCompletionListener { releaseWakePlayer() }
                    start()
                }
                if (wakePlayer != null) return
            } catch (_: Exception) {
                releaseWakePlayer()
            }
        }
        try {
            getTone()?.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
        } catch (_: Exception) {
        }
    }

    fun playSleepTone() {
        try {
            getTone()?.startTone(ToneGenerator.TONE_PROP_BEEP2, 110)
        } catch (_: Exception) {
        }
    }

    private fun releaseWakePlayer() {
        try {
            wakePlayer?.release()
        } catch (_: Exception) {
        }
        wakePlayer = null
    }

    fun release() {
        releaseWakePlayer()
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }
}
