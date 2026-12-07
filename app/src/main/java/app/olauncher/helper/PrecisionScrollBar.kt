package app.olauncher.helper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class PrecisionScrollBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val thumbRect = RectF()

    private var recyclerView: RecyclerView? = null
    private var dragging = false
    private var lastY = 0f
    private var lastTime = 0L
    private var pendingScroll = 0f

    private val density = resources.displayMetrics.density
    private val edgeInset = 10f * density
    private val trackWidth = 2f * density
    private val thumbWidth = 3f * density
    private val activeThumbWidth = 6f * density
    private val minThumbHeight = 28f * density

    init {
        val color = TypedValue().let {
            context.theme.resolveAttribute(R.attr.primaryColor, it, true)
            it.data
        }
        trackPaint.color = color
        trackPaint.alpha = 45
        thumbPaint.color = color
        thumbPaint.alpha = 120
        isClickable = true
    }

    fun attach(recyclerView: RecyclerView) {
        this.recyclerView = recyclerView
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                invalidate()
            }
        })
        invalidate()
    }

    private fun scrollable(): Boolean {
        val view = recyclerView ?: return false
        return view.computeVerticalScrollRange() > view.computeVerticalScrollExtent()
    }

    private fun gainFor(speed: Float): Float = when {
        speed >= 3.5f -> 4f
        speed >= 1.8f -> 2f
        speed >= 0.9f -> 1f
        speed >= 0.4f -> 0.4f
        else -> 0.15f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val view = recyclerView ?: return
        val range = view.computeVerticalScrollRange()
        val extent = view.computeVerticalScrollExtent()
        if (range <= extent) return

        val available = height - 2 * edgeInset
        val thumbHeight = max(minThumbHeight, available * extent / range)
        val offset = view.computeVerticalScrollOffset().toFloat()
        val maxOffset = (range - extent).toFloat()
        val top = edgeInset + (available - thumbHeight) * (offset / maxOffset)
        val thumbW = if (dragging) activeThumbWidth else thumbWidth
        val centerX = width - edgeInset

        trackRect.set(centerX - trackWidth / 2, edgeInset, centerX + trackWidth / 2, height - edgeInset)
        canvas.drawRoundRect(trackRect, trackWidth / 2, trackWidth / 2, trackPaint)

        thumbRect.set(centerX - thumbW / 2, top, centerX + thumbW / 2, top + thumbHeight)
        canvas.drawRoundRect(thumbRect, thumbW / 2, thumbW / 2, thumbPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val view = recyclerView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scrollable()) return false
                dragging = true
                lastY = event.y
                lastTime = event.eventTime
                pendingScroll = 0f
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val dy = event.y - lastY
                val elapsed = max(1L, event.eventTime - lastTime)
                val speed = abs(dy) / elapsed
                pendingScroll += dy * gainFor(speed)
                val step = pendingScroll.toInt()
                if (step != 0) {
                    view.scrollBy(0, step)
                    pendingScroll -= step
                }
                lastY = event.y
                lastTime = event.eventTime
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                pendingScroll = 0f
                invalidate()
                return true
            }
        }
        return false
    }

    override fun onDetachedFromWindow() {
        recyclerView = null
        super.onDetachedFromWindow()
    }
}
