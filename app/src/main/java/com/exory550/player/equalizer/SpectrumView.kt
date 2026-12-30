package com.exory550.player.equalizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.exory550.player.extensions.accentColor
import com.exory550.player.helper.MusicPlayerRemote
import com.exory550.player.util.PreferenceUtil

/** Spectrum bars over the album cover, moving with the music. */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private companion object {
        const val BARS = 24
        const val FRAME_MS = 33L
        const val IDLE_MS = 400L
    }

    private val settings = EqualizerSettings(context)
    private val spectrum = Spectrum(BARS)
    private val samples = FloatArray(Spectrum.SIZE)
    private val target = FloatArray(BARS)
    private val shown = FloatArray(BARS)
    private var lastPosition = -1L

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val accent = context.accentColor()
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

    override fun onDraw(canvas: Canvas) {
        val playing = MusicPlayerRemote.isPlaying
        val visible = settings.visualizer && !PreferenceUtil.showLyrics
        val position = SpectrumTap.position
        target.fill(0f)
        if (visible && playing && position != lastPosition && SpectrumTap.read(samples)) {
            spectrum.analyze(samples, SpectrumTap.sampleRate, target)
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
            val step = width.toFloat() / BARS
            val bar = step * 0.55f
            val bottom = height - bar
            for (i in 0 until BARS) {
                val x = step * (i + 0.5f)
                val top = bottom - (height - 2 * bar) * shown[i]
                // A dark edge keeps the bars readable on light covers
                paint.color = 0x66000000
                paint.strokeWidth = bar + 2 * density
                canvas.drawLine(x, bottom, x, top, paint)
                paint.color = accent
                paint.strokeWidth = bar
                canvas.drawLine(x, bottom, x, top, paint)
            }
        }
        // Keep animating while there is something to show, otherwise just check now and then
        delayMs = if (visible && (playing || moving)) FRAME_MS else IDLE_MS
    }
}
