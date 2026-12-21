package com.frequentapps.widget.drawer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Right-edge A-Z quick-jump index bar matching Microsoft Launcher's App Drawer scroller.
 */
class AlphabetIndexBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onSectionSelected: ((section: String, touchCenterY: Float) -> Unit)? = null
    var onScrubEnd: (() -> Unit)? = null

    private var sections = AppDrawerOrganizer.INDEX_SECTIONS
    private var activeIndex = -1

    fun setShowRecent(showRecent: Boolean) {
        val next = if (showRecent) {
            AppDrawerOrganizer.INDEX_SECTIONS
        } else {
            AppDrawerOrganizer.INDEX_SECTIONS.filterNot { it == AppDrawerOrganizer.RECENT_SECTION }
        }
        if (next != sections) {
            sections = next
            activeIndex = -1
            invalidate()
        }
    }

    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAAFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, resources.displayMetrics)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.5f, resources.displayMetrics)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = sections.size
        if (count == 0) return

        val availH = (height - paddingTop - paddingBottom).toFloat().coerceAtLeast(1f)
        val step = availH / count
        val cx = width / 2f

        for (i in 0 until count) {
            val paint = if (i == activeIndex) activePaint else idlePaint
            val fm = paint.fontMetrics
            val baselineOffset = -(fm.ascent + fm.descent) / 2f
            val cy = paddingTop + step * (i + 0.5f) + baselineOffset
            canvas.drawText(sections[i], cx, cy, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val count = sections.size
        if (count == 0) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val availH = (height - paddingTop - paddingBottom).toFloat().coerceAtLeast(1f)
                val relY = (event.y - paddingTop).coerceIn(0f, availH - 1f)
                val idx = ((relY / availH) * count).toInt().coerceIn(0, count - 1)
                if (idx != activeIndex) {
                    activeIndex = idx
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
                val step = availH / count
                val centerY = top + paddingTop + step * (idx + 0.5f)
                onSectionSelected?.invoke(sections[idx], centerY)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeIndex = -1
                invalidate()
                onScrubEnd?.invoke()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
