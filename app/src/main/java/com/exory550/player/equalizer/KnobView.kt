package com.exory550.player.equalizer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.exory550.player.extensions.accentColor
import com.exory550.player.extensions.textColorPrimary
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A 0..100 knob. Drag up or right to raise it; a tap never makes it jump. */
class KnobView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onValueChanged: (Int) -> Unit = {}

    var value = 0
        set(v) {
            field = v.coerceIn(0, 100)
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val accent = context.accentColor()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.textColorPrimary()
        textSize = 18 * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }
    private var startX = 0f
    private var startY = 0f
    private var startValue = 0

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f - 10 * density

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 8 * density
        paint.color = accent
        paint.alpha = 40
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135f, 270f, false, paint)
        paint.alpha = 255
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135f, 2.7f * value, false, paint)

        val angle = Math.toRadians(135.0 + 2.7 * value)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(
            cx + radius * cos(angle).toFloat(),
            cy + radius * sin(angle).toFloat(),
            8 * density,
            paint
        )
        canvas.drawText("$value%", cx, cy - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                startValue = value
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val distance = (event.x - startX) - (event.y - startY)
                val newValue = (startValue + distance / (2 * density)).roundToInt().coerceIn(0, 100)
                if (newValue != value) {
                    value = newValue
                    onValueChanged(newValue)
                }
            }
        }
        return true
    }
}
