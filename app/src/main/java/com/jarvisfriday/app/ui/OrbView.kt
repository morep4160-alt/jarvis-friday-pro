package com.jarvisfriday.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.jarvisfriday.app.model.AssistantState
import com.jarvisfriday.app.model.Persona
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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
    private val concentricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ribbonGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val waveBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ribbonPath = Path()
    private val barRect = RectF()

    private val animator = ValueAnimator.ofFloat(0f, (PI * 2.0).toFloat()).apply {
        duration = 3600L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            audioLevel *= 0.88f
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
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
            AssistantState.LISTENING -> 2000L
            AssistantState.THINKING -> 1400L
            AssistantState.SPEAKING -> 1700L
            AssistantState.SLEEP -> 5200L
            AssistantState.IDLE -> 3600L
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

        val (primary, secondary, highlight) = paletteForState()
        val pr = Color.red(primary)
        val pg = Color.green(primary)
        val pb = Color.blue(primary)

        val sr = Color.red(secondary)
        val sg = Color.green(secondary)
        val sb = Color.blue(secondary)

        val isSleep = state == AssistantState.SLEEP
        val activeBoost = when (state) {
            AssistantState.LISTENING -> 0.06f + audioLevel * 0.12f
            AssistantState.SPEAKING -> 0.06f + 0.03f * sin(phase * 3f)
            AssistantState.THINKING -> 0.04f
            AssistantState.IDLE -> 0.025f
            AssistantState.SLEEP -> 0.01f
        }
        val baseOrbR = maxR * (0.48f + sin(phase) * activeBoost * 0.45f)

        // 1. Outer ambient radial glow
        val glowR = maxR * 0.96f
        glowPaint.shader = RadialGradient(
            cx, cy, glowR,
            intArrayOf(
                Color.argb(if (isSleep) 42 else 115, pr, pg, pb),
                Color.argb(if (isSleep) 16 else 48, sr, sg, sb),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.22f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowR, glowPaint)

        // 2. Concentric outer ripple rings
        val ringScales = floatArrayOf(0.68f, 0.80f, 0.91f)
        ringScales.forEachIndexed { idx, scale ->
            val drift = sin(phase + idx * 1.1f) * maxR * 0.012f
            val r = maxR * scale + drift
            concentricPaint.strokeWidth = maxR * (0.012f - idx * 0.002f)
            val alpha = if (isSleep) 24 else (75 - idx * 20)
            concentricPaint.color = Color.argb(alpha, pr, pg, pb)
            canvas.drawCircle(cx, cy, r, concentricPaint)
        }

        // 3. Inner luminous core backdrop
        corePaint.shader = RadialGradient(
            cx, cy, baseOrbR * 1.08f,
            intArrayOf(
                Color.argb(if (isSleep) 65 else 155, sr, sg, sb),
                Color.argb(if (isSleep) 45 else 120, pr, pg, pb),
                Color.argb(12, 0, 0, 0)
            ),
            floatArrayOf(0.0f, 0.58f, 1.0f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, baseOrbR * 1.05f, corePaint)

        // 4. Flowing plasma / energy ribbons
        drawPlasmaRibbon(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = baseOrbR * 0.96f,
            color = primary,
            freq = 3,
            amp = baseOrbR * (0.09f + activeBoost * 0.55f),
            phaseOffset = phase,
            strokePx = maxR * 0.022f,
            alpha = if (isSleep) 90 else 210
        )
        drawPlasmaRibbon(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = baseOrbR * 0.90f,
            color = secondary,
            freq = 4,
            amp = baseOrbR * (0.08f + activeBoost * 0.45f),
            phaseOffset = -phase * 1.25f + 1.1f,
            strokePx = maxR * 0.019f,
            alpha = if (isSleep) 70 else 190
        )
        drawPlasmaRibbon(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = baseOrbR * 0.84f,
            color = highlight,
            freq = 5,
            amp = baseOrbR * (0.06f + activeBoost * 0.35f),
            phaseOffset = phase * 1.6f + 2.4f,
            strokePx = maxR * 0.013f,
            alpha = if (isSleep) 55 else 165
        )

        // 5. Floating luminous micro-particles along outer aura
        if (!isSleep) {
            for (i in 0 until 8) {
                val angle = phase * (if (i % 2 == 0) 0.7f else -0.5f) + i * (PI.toFloat() * 2f / 8f)
                val dist = baseOrbR * (1.06f + 0.14f * sin(phase * 2f + i))
                val px = cx + cos(angle) * dist
                val py = cy + sin(angle) * dist
                dotPaint.color = if (i % 2 == 0) highlight else primary
                dotPaint.alpha = (120 + 100 * abs(sin(phase + i))).toInt().coerceIn(60, 230)
                canvas.drawCircle(px, py, maxR * 0.016f, dotPaint)
            }
        }

        // 6. Central audio waveform bars
        drawWaveformBars(canvas, cx, cy, baseOrbR, primary, highlight, isSleep)
    }

    private fun drawPlasmaRibbon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        freq: Int,
        amp: Float,
        phaseOffset: Float,
        strokePx: Float,
        alpha: Int
    ) {
        ribbonPath.reset()
        val steps = 72
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (PI.toFloat() * 2f)
            val wave1 = sin(theta * freq + phaseOffset) * amp
            val wave2 = cos(theta * (freq - 1) - phaseOffset * 0.8f) * (amp * 0.45f)
            val r = radius + wave1 + wave2
            val x = cx + cos(theta) * r
            val y = cy + sin(theta) * r
            if (i == 0) {
                ribbonPath.moveTo(x, y)
            } else {
                ribbonPath.lineTo(x, y)
            }
        }
        ribbonPath.close()

        ribbonGlowPaint.color = Color.argb((alpha * 0.42f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        ribbonGlowPaint.strokeWidth = strokePx * 2.8f
        ribbonGlowPaint.maskFilter = BlurMaskFilter(strokePx * 2.4f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(ribbonPath, ribbonGlowPaint)

        ribbonPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        ribbonPaint.strokeWidth = strokePx
        canvas.drawPath(ribbonPath, ribbonPaint)
    }

    private fun drawWaveformBars(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        orbR: Float,
        primary: Int,
        highlight: Int,
        isSleep: Boolean
    ) {
        val barCount = 13
        val barWidth = orbR * 0.042f
        val gap = orbR * 0.048f
        val totalW = barCount * barWidth + (barCount - 1) * gap
        val startX = cx - totalW / 2f
        val halfCount = barCount / 2

        for (i in 0 until barCount) {
            val distFromCenter = abs(i - halfCount).toFloat() / halfCount
            val envelope = 1f - distFromCenter * 0.68f
            val dynamicAmp = when (state) {
                AssistantState.LISTENING -> (0.28f + audioLevel * 0.72f) * abs(sin(phase * 3.5f + i * 0.65f))
                AssistantState.SPEAKING -> (0.35f + 0.65f * abs(sin(phase * 4.2f + i * 0.8f)))
                AssistantState.THINKING -> (0.20f + 0.35f * abs(sin(phase * 2.5f + i * 0.5f)))
                AssistantState.IDLE -> (0.14f + 0.16f * abs(sin(phase * 1.4f + i * 0.6f)))
                AssistantState.SLEEP -> 0.08f
            }
            val barH = orbR * (0.10f + 0.62f * envelope * dynamicAmp)
            val left = startX + i * (barWidth + gap)
            val right = left + barWidth
            barRect.set(left, cy - barH / 2f, right, cy + barH / 2f)

            val useHighlight = i in (halfCount - 2)..(halfCount + 2)
            val color = if (useHighlight) highlight else primary
            waveBarPaint.color = Color.argb(
                if (isSleep) 70 else 225,
                Color.red(color),
                Color.green(color),
                Color.blue(color)
            )
            canvas.drawRoundRect(barRect, barWidth / 2f, barWidth / 2f, waveBarPaint)
        }
    }

    private fun paletteForState(): Triple<Int, Int, Int> {
        return when (state) {
            AssistantState.LISTENING -> Triple(
                Color.parseColor("#00E676"),
                Color.parseColor("#06B6D4"),
                Color.parseColor("#A7F3D0")
            )
            AssistantState.THINKING -> Triple(
                Color.parseColor("#FFB300"),
                Color.parseColor("#F97316"),
                Color.parseColor("#FDE68A")
            )
            AssistantState.SLEEP -> Triple(
                Color.parseColor("#475569"),
                Color.parseColor("#334155"),
                Color.parseColor("#94A3B8")
            )
            AssistantState.IDLE, AssistantState.SPEAKING -> {
                if (persona == Persona.JARVIS) {
                    Triple(
                        Color.parseColor("#00E5FF"),
                        Color.parseColor("#3B82F6"),
                        Color.parseColor("#BAE6FD")
                    )
                } else {
                    Triple(
                        Color.parseColor("#FF2E93"),
                        Color.parseColor("#F59E0B"),
                        Color.parseColor("#FBCFE8")
                    )
                }
            }
        }
    }
}
