package com.exory550.player.equalizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.exory550.player.extensions.accentColor
import com.exory550.player.helper.MusicPlayerRemote
import com.exory550.player.util.PreferenceUtil
import kotlin.math.pow
import kotlin.math.roundToInt

/** Spectrum bars over the album cover, moving with the music. */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private companion object {
        const val BARS = 44

        // Sizes in dp
        const val BAR = 4.5f
        const val GAP = 2.5f
        const val DOT_GAP = 1.5f
        const val MIN_HEIGHT = 5f
        const val MAX_HEIGHT = 44f
        const val CORNER = 2f
        const val FRAME_MS = 16L
        const val IDLE_MS = 400L
    }

    private val settings = EqualizerSettings(context)
    private val spectrum = Spectrum(BARS)
    private val longBlock = FloatArray(Spectrum.LONG_SIZE)
    private val shortBlock = FloatArray(Spectrum.SHORT_SIZE)
    private val target = FloatArray(BARS)
    private val shown = FloatArray(BARS)
    private var lastPosition = -1L
    private var recentPeak = 0f

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    // A thin dark edge gives contrast on light covers
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x73000000
    }
    private val corner = CORNER * resources.displayMetrics.density
    private val backdrop = Paint()
    private var backdropHeight = 0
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
                1 -> null
                2 -> intArrayOf(0xFFFF8A3D.toInt(), 0xFFFF4D9D.toInt())
                3 -> intArrayOf(
                    0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF69F0AE.toInt(),
                    0xFF40C4FF.toInt(), 0xFFB388FF.toInt()
                )
                4 -> intArrayOf(Color.WHITE, Color.WHITE)
                // Exory: purple, blue, teal
                else -> intArrayOf(0xFF9875E8.toInt(), 0xFF568FEF.toInt(), 0xFF42C9BD.toInt())
            }
            shader = colors?.let {
                val start = (width - totalWidth()) / 2
                LinearGradient(start, 0f, start + totalWidth(), 0f, it, null, Shader.TileMode.CLAMP)
            }
        }
        return shader
    }

    /** Distance from one bar to the next; shrinks only if the view is too narrow. */
    private fun step() = minOf((BAR + GAP) * density, width.toFloat() / BARS)

    private fun barWidth() = step() * BAR / (BAR + GAP)

    private fun totalWidth() = step() * BARS - (step() - barWidth())

    private fun left(i: Int) = (width - totalWidth()) / 2 + step() * i

    private fun barHeight(i: Int) = (MIN_HEIGHT + (MAX_HEIGHT - MIN_HEIGHT) * shown[i]) * density

    private val floor get() = height - 2 * density

    private fun drawPill(canvas: Canvas, x: Float, top: Float, bottom: Float) {
        val o = density * 0.75f
        val w = barWidth()
        canvas.drawRoundRect(x - o, top - o, x + w + o, bottom + o, corner, corner, edge)
        canvas.drawRoundRect(x, top, x + w, bottom, corner, corner, paint)
    }

    /** A soft shade behind the spectrum, fading out upwards and to the sides. */
    private fun drawBackdrop(canvas: Canvas) {
        if (height != backdropHeight) {
            backdropHeight = height
            backdrop.shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(0xB0000000.toInt(), 0x80000000.toInt(), 0x00000000),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.translate(width / 2f, height * 0.6f)
        canvas.scale(totalWidth() * 0.62f, height * 0.6f)
        canvas.drawCircle(0f, 0f, 1f, backdrop)
        canvas.restore()
    }

    private fun drawBars(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        for (i in 0 until BARS) drawPill(canvas, left(i), floor - barHeight(i), floor)
    }

    private fun drawMirror(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        val middle = floor - MAX_HEIGHT * density / 2
        for (i in 0 until BARS) {
            val half = barHeight(i) / 2
            drawPill(canvas, left(i), middle - half, middle + half)
        }
    }

    private fun drawWave(canvas: Canvas) {
        val points = BARS / 2
        fun x(i: Int) = left(0) + totalWidth() * i / (points - 1)
        fun y(i: Int): Float {
            val level = maxOf(shown[2 * i], shown[2 * i + 1]).pow(1.6f)
            return floor - (MIN_HEIGHT + (MAX_HEIGHT - MIN_HEIGHT) * level) * density
        }
        path.reset()
        path.moveTo(x(0), y(0))
        for (i in 1 until points) {
            val middle = (x(i - 1) + x(i)) / 2
            path.cubicTo(middle, y(i - 1), middle, y(i), x(i), y(i))
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 3 * density
        canvas.drawPath(path, paint)
        path.lineTo(x(points - 1), floor)
        path.lineTo(x(0), floor)
        path.close()
        paint.style = Paint.Style.FILL
        paint.alpha = 130
        canvas.drawPath(path, paint)
    }

    private fun drawDots(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        val size = barWidth()
        val pitch = size + DOT_GAP * density
        val rows = (MAX_HEIGHT * density / pitch).toInt()
        for (i in 0 until BARS) {
            val lit = maxOf(1, (shown[i] * rows).roundToInt())
            for (row in 0 until lit) {
                val bottom = floor - row * pitch
                drawPill(canvas, left(i), bottom - size, bottom)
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
        val fresh = position != lastPosition
        lastPosition = position
        if (fresh && playing) {
            var peak = 0f
            for (level in target) peak = maxOf(peak, level)
            recentPeak = maxOf(peak, recentPeak * 0.99f)
            val boost = 1f / recentPeak.coerceIn(0.55f, 1f)
            for (i in 0 until BARS) target[i] = minOf(1f, target[i] * boost)
        }

        var moving = false
        for (i in 0 until BARS) {
            // Rise quickly, fall gently
            val speed = if (target[i] > shown[i]) 0.65f else 0.25f
            shown[i] += (target[i] - shown[i]) * speed
            if (shown[i] > 0.005f) moving = true
        }

        if (visible && moving) {
            drawBackdrop(canvas)
            paint.shader = shaderFor(settings.visualizerColor)
            paint.color = accent
            paint.alpha = 255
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
