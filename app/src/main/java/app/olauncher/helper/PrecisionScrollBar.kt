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
import kotlin.math.max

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
    private var activeSection = 0
    private var lastY = 0f
    private var pendingScroll = 0f

    private val density = resources.displayMetrics.density
    private val edgeInset = 10f * density
    private val trackInset = 12f * density
    private val trackWidth = 2f * density
    private val thumbWidth = 3f * density
    private val activeThumbWidth = 6f * density
    private val minThumbHeight = 28f * density
    private val labelGap = 18f * density
    private val labelInset = 2f * density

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
        applyTextColor(color)
        labelPaint.textSize = 40f * resources.displayMetrics.scaledDensity
        labelPaint.textAlign = Paint.Align.RIGHT
        isClickable = true
    }

    /** Follows the chosen text colour, keeping the rail and its label translucent. */
    fun applyTextColor(color: Int) {
        trackPaint.color = color
        trackPaint.alpha = 45
        thumbPaint.color = color
        thumbPaint.alpha = 130
        labelPaint.color = color
        labelPaint.alpha = 225
        invalidate()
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

    private fun trackCenterX(): Float = width - trackInset

    private fun gainFor(x: Float): Float {
        val view = recyclerView ?: return 1f
        val scrollRange = view.computeVerticalScrollRange() - view.computeVerticalScrollExtent()
        return scrollGainFor(x, width.toFloat(), height.toFloat(), scrollRange, trackInset)
    }

    private fun updateActiveSection() {
        if (sections.isEmpty()) return
        val layoutManager = recyclerView?.layoutManager as? LinearLayoutManager ?: return
        val first = layoutManager.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        val index = sections.indexOfLast { it.position <= first }
        activeSection = index.coerceIn(0, sections.lastIndex)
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
        val thumbTop = edgeInset + (available - thumbHeight) * (offset / maxOffset)
        val thumbW = if (dragging) activeThumbWidth else thumbWidth
        val centerX = trackCenterX()

        trackRect.set(centerX - trackWidth / 2, edgeInset, centerX + trackWidth / 2, height - edgeInset)
        canvas.drawRoundRect(trackRect, trackWidth / 2, trackWidth / 2, trackPaint)

        thumbRect.set(centerX - thumbW / 2, thumbTop, centerX + thumbW / 2, thumbTop + thumbHeight)
        canvas.drawRoundRect(thumbRect, thumbW / 2, thumbW / 2, thumbPaint)

        if (!dragging || sections.isEmpty()) return
        val anchor = centerX - thumbW - labelGap
        val label = sections[activeSection].label
        val fullSize = labelPaint.textSize
        val measured = labelPaint.measureText(label)
        val labelSpace = anchor - labelInset
        if (labelSpace > 0f && measured > labelSpace)
            labelPaint.textSize = fullSize * labelSpace / measured
        val baseline = thumbTop + thumbHeight / 2 + labelPaint.textSize / 3f
        canvas.drawText(label, anchor, baseline, labelPaint)
        labelPaint.textSize = fullSize
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val view = recyclerView ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scrollable()) return false
                dragging = true
                lastY = event.y
                pendingScroll = 0f
                updateActiveSection()
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val dy = event.y - lastY
                if (dy != 0f) {
                    pendingScroll += dy * gainFor(event.x)
                    val step = pendingScroll.toInt()
                    if (step != 0) {
                        view.scrollBy(0, step)
                        pendingScroll -= step
                    }
                }
                lastY = event.y
                updateActiveSection()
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
