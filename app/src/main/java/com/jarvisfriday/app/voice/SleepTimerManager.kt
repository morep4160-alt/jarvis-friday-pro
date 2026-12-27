package com.jarvisfriday.app.voice

import android.os.Handler
import android.os.Looper

class SleepTimerManager(private val onTimerExpired: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var endTimeMillis: Long = 0L

    private val expireRunnable = Runnable {
        endTimeMillis = 0L
        onTimerExpired()
    }

    fun startTimerMinutes(minutes: Int) {
        cancel()
        val safeMinutes = minutes.coerceIn(1, 240)
        val delayMs = safeMinutes * 60_000L
        endTimeMillis = System.currentTimeMillis() + delayMs
        handler.postDelayed(expireRunnable, delayMs)
    }

    fun cancel() {
        endTimeMillis = 0L
        handler.removeCallbacks(expireRunnable)
    }

    fun isActive(): Boolean = endTimeMillis > System.currentTimeMillis()

    fun remainingMinutes(): Int {
        if (!isActive()) return 0
        val diffMs = endTimeMillis - System.currentTimeMillis()
        return ((diffMs + 59_999L) / 60_000L).toInt()
    }
}
