package com.exory550.player.equalizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.exory550.player.extensions.accentColor
import com.exory550.player.helper.MusicPlayerRemote
import com.exory550.player.util.PreferenceUtil
import kotlin.math.roundToInt

/** Spectrum bars over the album cover, moving with the music. */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private companion object {
        const val BARS = 48
        const val OPACITY = 190
        const val FRAME_MS = 33L
        const val IDLE_MS = 400L
    }

    private val settings = EqualizerSettings(context)
    private val spectrum = Spectrum(BARS)
    private val longBlock = FloatArray(Spectrum.LONG_SIZE)
    private val shortBlock = FloatArray(Spectrum.SHORT_SIZE)
    private val target = FloatArray(BARS)
    private val shown = FloatArray(BARS)
    private var lastPosition = -1L

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val accent = context.accentColor()
    private val path = Path()
    private var shader: Shader? = null
    private var shaderChoice = -1
    private var shaderWidth = 0
    private var delayMs = IDLE_MS

    // A timer of its own, so the animation resumes after the player was hidden
    private val ticker = object : Runnable {
        override fun run() {
            if (isShown) invalidate()
            postDelayed(this, if (isShown) delayMs else IDLE_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    /** A left to right gradient, or null to use the theme colour. */
    private fun shaderFor(choice: Int): Shader? {
        if (choice != shaderChoice || width != shaderWidth) {
            shaderChoice = choice
            shaderWidth = width
            val colors = when (choice) {
                1 -> intArrayOf(0xFF9C4DFF.toInt(), 0xFF1DE9B6.toInt())
                2 -> intArrayOf(0xFFFF8A3D.toInt(), 0xFFFF4D9D.toInt())
                3 -> intArrayOf(
                    0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF69F0AE.toInt(),
                    0xFF40C4FF.toInt(), 0xFFB388FF.toInt()
                )
                4 -> intArrayOf(Color.WHITE, Color.WHITE)
                else -> null
            }
            shader = colors?.let {
                LinearGradient(0f, 0f, width.toFloat(), 0f, it, null, Shader.TileMode.CLAMP)
            }
        }
        return shader
    }

    private fun drawBars(canvas: Canvas) {
        val step = width.toFloat() / BARS
        val bar = step * 0.65f
        val bottom = height - bar
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeWidth = bar
        for (i in 0 until BARS) {
            val x = step * (i + 0.5f)
            canvas.drawLine(x, bottom, x, bottom - (height - 2 * bar) * shown[i], paint)
        }
    }

    private fun drawMirror(canvas: Canvas) {
        val step = width.toFloat() / BARS
        val bar = step * 0.65f
        val middle = height / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeWidth = bar
        for (i in 0 until BARS) {
            val x = step * (i + 0.5f)
            val half = (middle - bar) * shown[i]
            canvas.drawLine(x, middle - half, x, middle + half, paint)
        }
    }

    private fun drawWave(canvas: Canvas) {
        val step = width.toFloat() / BARS
        val bottom = height - 2 * density
        fun x(i: Int) = step * (i + 0.5f)
        fun y(i: Int) = bottom - (height - 6 * density) * shown[i]
        path.reset()
        path.moveTo(x(0), y(0))
        for (i in 1 until BARS) {
            val middle = (x(i - 1) + x(i)) / 2
            path.cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2 * density
        canvas.drawPath(path, paint)
        path.lineTo(x(BARS - 1), bottom)
        path.lineTo(x(0), bottom)
        path.close()
        paint.style = Paint.Style.FILL
        paint.alpha = 60
        canvas.drawPath(path, paint)
    }

    private fun drawDots(canvas: Canvas) {
        val step = width.toFloat() / BARS
        val radius = step * 0.32f
        val gap = radius * 2.4f
        val rows = ((height - 2 * radius) / gap).toInt() + 1
        paint.style = Paint.Style.FILL
        for (i in 0 until BARS) {
            val lit = maxOf(1, (shown[i] * rows).roundToInt())
            for (row in 0 until lit) {
                canvas.drawCircle(step * (i + 0.5f), height - radius - row * gap, radius, paint)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val playing = MusicPlayerRemote.isPlaying
        val visible = settings.visualizer && !PreferenceUtil.showLyrics
        val position = SpectrumTap.position
        target.fill(0f)
        if (visible && playing && position != lastPosition &&
            SpectrumTap.read(longBlock) && SpectrumTap.read(shortBlock)
        ) {
            spectrum.analyze(longBlock, shortBlock, SpectrumTap.sampleRate, target)
        } else if (visible && playing) {
            // No new audio since the last frame: hold the bars
            shown.copyInto(target)
            if (position == 0L) target.fill(0f)
        }
        lastPosition = position

        var moving = false
        for (i in 0 until BARS) {
            // Rise quickly, fall gently
            shown[i] = if (target[i] > shown[i]) {
                shown[i] + (target[i] - shown[i]) * 0.6f
            } else {
                maxOf(target[i], shown[i] - 0.05f)
            }
            if (shown[i] > 0.001f) moving = true
        }

        if (visible && moving) {
            paint.shader = shaderFor(settings.visualizerColor)
            paint.color = accent
            paint.alpha = OPACITY
            when (settings.visualizerShape) {
                1 -> drawMirror(canvas)
                2 -> drawWave(canvas)
                3 -> drawDots(canvas)
                else -> drawBars(canvas)
            }
        }
        // Keep animating while there is something to show, otherwise just check now and then
        delayMs = if (visible && (playing || moving)) FRAME_MS else IDLE_MS
    }
}
