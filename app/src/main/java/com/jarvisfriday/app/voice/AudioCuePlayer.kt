package com.jarvisfriday.app.voice

import android.media.AudioManager
import android.media.ToneGenerator

class AudioCuePlayer {
    private var toneGenerator: ToneGenerator? = null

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

    fun release() {
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }
}
