package com.exory550.player.equalizer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.exory550.player.extensions.accentColor
import com.exory550.player.extensions.textColorSecondary
import java.util.Locale
import kotlin.math.roundToInt

/** Vertical band sliders joined by a curve that shows the shape of the sound. */
class BandSlidersView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onLevelsChanged: (IntArray) -> Unit = {}

    private var centersHz = IntArray(0)
    private var levels = IntArray(0)
    private var limit = 1000
    private var activeBand = -1

    private val density = resources.displayMetrics.density
    private val accent = context.accentColor()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val curve = Path()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.textColorSecondary()
        textSize = 12 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }

    fun setBands(centers: IntArray, values: IntArray, maxLevel: Int) {
        centersHz = centers
        levels = IntArray(centers.size) { values.getOrElse(it) { 0 } }
        limit = maxLevel
        invalidate()
    }

    private val trackTop get() = 28 * density
    private val trackBottom get() = height - 28 * density
    private fun columnX(band: Int) = width * (band + 0.5f) / levels.size
    private fun levelY(level: Int) = trackTop + (trackBottom - trackTop) * (limit - level) / (2f * limit)

    override fun onDraw(canvas: Canvas) {
        if (levels.isEmpty()) return
        val middle = levelY(0)

        curve.reset()
        curve.moveTo(columnX(0), levelY(levels[0]))
        for (i in 1 until levels.size) {
            val half = (columnX(i) - columnX(i - 1)) / 2
            curve.cubicTo(
                columnX(i - 1) + half, levelY(levels[i - 1]),
                columnX(i) - half, levelY(levels[i]),
                columnX(i), levelY(levels[i])
            )
        }

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (i in levels.indices) {
            val x = columnX(i)
            paint.strokeWidth = 6 * density
            paint.color = accent
            paint.alpha = 40
            canvas.drawLine(x, trackTop, x, trackBottom, paint)
            paint.alpha = 130
            canvas.drawLine(x, middle, x, levelY(levels[i]), paint)
        }

        paint.alpha = 255
        paint.strokeWidth = 2 * density
        canvas.drawPath(curve, paint)

        paint.style = Paint.Style.FILL
        for (i in levels.indices) {
            val x = columnX(i)
            canvas.drawCircle(x, levelY(levels[i]), 9 * density, paint)
            val db = levels[i] / 100f
            canvas.drawText(String.format(Locale.getDefault(), "%+.0f dB", db), x, 14 * density, textPaint)
            val hz = centersHz[i]
            val label = if (hz >= 1000) {
                String.format(Locale.getDefault(), "%.1f kHz", hz / 1000f)
            } else {
                "$hz Hz"
            }
            canvas.drawText(label, x, height - 6 * density, textPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || levels.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeBand = (event.x * levels.size / width).toInt().coerceIn(0, levels.lastIndex)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeBand = -1
                return true
            }
        }
        if (activeBand < 0) return true
        val ratio = ((event.y - trackTop) / (trackBottom - trackTop)).coerceIn(0f, 1f)
        // Steps of 0.5 dB
        val level = ((limit - ratio * 2 * limit) / 50).roundToInt() * 50
        if (level != levels[activeBand]) {
            levels[activeBand] = level
            invalidate()
            onLevelsChanged(levels.copyOf())
        }
        return true
    }
}
