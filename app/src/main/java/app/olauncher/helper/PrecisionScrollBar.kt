package app.olauncher.helper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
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
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val thumbRect = RectF()

    private var recyclerView: RecyclerView? = null
    private var labelAt: ((Int) -> String)? = null
    private var sections: List<ScrollSection> = emptyList()

    private var dragging = false
    private var sectionMode = false
    private var activeSection = 0
    private var lastY = 0f
    private var lastTime = 0L
    private var pendingScroll = 0f

    private val density = resources.displayMetrics.density
    private val edgeInset = 10f * density
    private val trackWidth = 2f * density
    private val thumbWidth = 3f * density
    private val activeThumbWidth = 6f * density
    private val minThumbHeight = 28f * density
    private val deadWidth = 20f * density
    private val sectionLaneWidth = 28f * density

    private val dataObserver = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = rebuildSections()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = rebuildSections()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = rebuildSections()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = rebuildSections()
    }

    init {
        val color = TypedValue().let {
            context.theme.resolveAttribute(R.attr.primaryColor, it, true)
            it.data
        }
        trackPaint.color = color
        trackPaint.alpha = 45
        thumbPaint.color = color
        thumbPaint.alpha = 120
        labelPaint.color = color
        labelPaint.alpha = 150
        labelPaint.textSize = 14f * resources.displayMetrics.scaledDensity
        labelPaint.textAlign = Paint.Align.RIGHT
        isClickable = true
    }

    fun attach(recyclerView: RecyclerView, labelAt: (Int) -> String) {
        this.recyclerView = recyclerView
        this.labelAt = labelAt
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                invalidate()
            }
        })
        recyclerView.adapter?.registerAdapterDataObserver(dataObserver)
        rebuildSections()
    }

    private fun rebuildSections() {
        val provider = labelAt ?: return
        val count = recyclerView?.adapter?.itemCount ?: 0
        sections = scrollSections((0 until count).map(provider))
        invalidate()
    }

    private fun scrollable(): Boolean {
        val view = recyclerView ?: return false
        return view.computeVerticalScrollRange() > view.computeVerticalScrollExtent()
    }

    private fun sectionLaneStart(): Float = width - deadWidth - sectionLaneWidth

    private fun trackCenterX(): Float = width - deadWidth - sectionLaneWidth / 2f

    private fun zoneAt(x: Float): ScrollZone =
        scrollZoneFor(x, width.toFloat(), deadWidth, sectionLaneWidth)

    private fun gainFor(speed: Float): Float = when {
        speed >= 3.5f -> 4f
        speed >= 1.8f -> 2f
        speed >= 0.9f -> 1f
        speed >= 0.4f -> 0.4f
        else -> 0.15f
    }

    private fun precisionFor(x: Float): Float {
        val laneStart = sectionLaneStart()
        if (laneStart <= 0f) return 1f
        val depth = ((laneStart - x) / laneStart).coerceIn(0f, 1f)
        return 1f - 0.85f * depth
    }

    private fun jumpToSection(y: Float) {
        val list = sections
        if (list.isEmpty()) return
        val available = (height - 2 * edgeInset).coerceAtLeast(1f)
        val fraction = ((y - edgeInset) / available).coerceIn(0f, 0.999f)
        activeSection = (fraction * list.size).toInt().coerceIn(0, list.lastIndex)
        val layoutManager = recyclerView?.layoutManager as? LinearLayoutManager ?: return
        layoutManager.scrollToPositionWithOffset(list[activeSection].position, 0)
        invalidate()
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
        val centerX = trackCenterX()

        trackRect.set(centerX - trackWidth / 2, edgeInset, centerX + trackWidth / 2, height - edgeInset)
        canvas.drawRoundRect(trackRect, trackWidth / 2, trackWidth / 2, trackPaint)

        thumbRect.set(centerX - thumbW / 2, top, centerX + thumbW / 2, top + thumbHeight)
        canvas.drawRoundRect(thumbRect, thumbW / 2, thumbW / 2, thumbPaint)

        if (dragging && sectionMode && sections.isNotEmpty()) {
            val label = sections[activeSection].label
            val baseline = (top + min(thumbHeight, labelPaint.textSize)).coerceAtMost(height - edgeInset)
            canvas.drawText(label, centerX - thumbW - 8f * density, baseline, labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val view = recyclerView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scrollable()) return false
                if (zoneAt(event.x) == ScrollZone.DEAD) return false
                dragging = true
                sectionMode = sections.isNotEmpty() && zoneAt(event.x) == ScrollZone.SECTION
                lastY = event.y
                lastTime = event.eventTime
                pendingScroll = 0f
                if (sectionMode) jumpToSection(event.y)
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val inSectionLane = sections.isNotEmpty() && zoneAt(event.x) != ScrollZone.FINE
                if (inSectionLane) {
                    sectionMode = true
                    jumpToSection(event.y)
                } else {
                    if (sectionMode) {
                        sectionMode = false
                        lastY = event.y
                        lastTime = event.eventTime
                        pendingScroll = 0f
                    }
                    val dy = event.y - lastY
                    val elapsed = max(1L, event.eventTime - lastTime)
                    val speed = abs(dy) / elapsed
                    pendingScroll += dy * gainFor(speed) * precisionFor(event.x)
                    val step = pendingScroll.toInt()
                    if (step != 0) {
                        view.scrollBy(0, step)
                        pendingScroll -= step
                    }
                    lastY = event.y
                    lastTime = event.eventTime
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                sectionMode = false
                pendingScroll = 0f
                invalidate()
                return true
            }
        }
        return false
    }

    override fun onDetachedFromWindow() {
        try {
            recyclerView?.adapter?.unregisterAdapterDataObserver(dataObserver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        recyclerView = null
        sections = emptyList()
        super.onDetachedFromWindow()
    }
}
