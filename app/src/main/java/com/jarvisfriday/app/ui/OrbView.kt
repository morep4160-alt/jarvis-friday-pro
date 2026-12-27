package com.jarvisfriday.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.jarvisfriday.app.model.AssistantState
import com.jarvisfriday.app.model.Persona
import kotlin.math.min
import kotlin.math.sin

class OrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var persona: Persona = Persona.JARVIS
    private var state: AssistantState = AssistantState.IDLE
    private var phase: Float = 0f
    private var audioLevel: Float = 0f

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()

    private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 3200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            audioLevel *= 0.90f
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!animator.isRunning) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    fun setPersona(newPersona: Persona) {
        persona = newPersona
        invalidate()
    }

    fun setAssistantState(newState: AssistantState) {
        state = newState
        animator.duration = when (state) {
            AssistantState.LISTENING -> 1800L
            AssistantState.THINKING -> 1200L
            AssistantState.SPEAKING -> 1400L
            AssistantState.SLEEP -> 5000L
            AssistantState.IDLE -> 3200L
        }
        invalidate()
    }

    fun setAudioLevel(rmsdB: Float) {
        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        if (normalized > audioLevel) {
            audioLevel = normalized
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f
        if (maxR <= 0f) return

        val baseColor = state.colorFor(persona)
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        val pulseBase = when (state) {
            AssistantState.SLEEP -> 0.03f
            AssistantState.LISTENING -> 0.08f + audioLevel * 0.14f
            AssistantState.SPEAKING -> 0.09f + (0.04f * sin(phase * 2.5f))
            AssistantState.THINKING -> 0.06f
            AssistantState.IDLE -> 0.04f
        }
        val pulse = (sin(phase) * pulseBase)
        val coreRadius = maxR * (0.44f + pulse)
        val glowRadius = maxR * (0.94f + pulse * 0.5f)

        // Outer ambient radial glow
        glowPaint.shader = RadialGradient(
            cx, cy, glowRadius,
            intArrayOf(
                Color.argb(if (state == AssistantState.SLEEP) 55 else 135, r, g, b),
                Color.argb(if (state == AssistantState.SLEEP) 22 else 55, r, g, b),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.25f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowRadius, glowPaint)

        // Rotating orbital ring 1
        val ring1R = maxR * (0.64f + audioLevel * 0.05f)
        arcRect.set(cx - ring1R, cy - ring1R, cx + ring1R, cy + ring1R)
        ringPaint.color = Color.argb(if (state == AssistantState.SLEEP) 65 else 165, r, g, b)
        ringPaint.strokeWidth = maxR * 0.035f
        val deg1 = Math.toDegrees(phase.toDouble()).toFloat()
        canvas.drawArc(arcRect, deg1, 110f, false, ringPaint)
        canvas.drawArc(arcRect, deg1 + 180f, 80f, false, ringPaint)

        // Rotating orbital ring 2 (opposite direction)
        val ring2R = maxR * 0.78f
        arcRect.set(cx - ring2R, cy - ring2R, cx + ring2R, cy + ring2R)
        ringPaint.color = Color.argb(if (state == AssistantState.SLEEP) 35 else 95, r, g, b)
        ringPaint.strokeWidth = maxR * 0.02f
        val deg2 = -deg1 * 1.3f
        canvas.drawArc(arcRect, deg2, 130f, false, ringPaint)
        canvas.drawArc(arcRect, deg2 + 200f, 70f, false, ringPaint)

        // Inner radiant core sphere
        corePaint.shader = RadialGradient(
            cx - coreRadius * 0.22f,
            cy - coreRadius * 0.22f,
            coreRadius * 1.15f,
            intArrayOf(
                Color.argb(if (state == AssistantState.SLEEP) 150 else 255, 255, 255, 255),
                Color.argb(if (state == AssistantState.SLEEP) 130 else 245, r, g, b),
                Color.argb(if (state == AssistantState.SLEEP) 100 else 210, (r * 0.28f).toInt(), (g * 0.28f).toInt(), (b * 0.28f).toInt())
            ),
            floatArrayOf(0.0f, 0.45f, 1.0f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreRadius, corePaint)
    }
}
