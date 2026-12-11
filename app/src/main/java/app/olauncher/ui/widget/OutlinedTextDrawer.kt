package app.olauncher.ui.widget

import android.graphics.Canvas
import android.graphics.Paint
import android.widget.TextView
import app.olauncher.helper.TextOutline

internal inline fun drawTextWithOutline(
    view: TextView,
    canvas: Canvas,
    outline: TextOutline?,
    draw: () -> Unit,
) {
    if (outline == null || outline.width <= 0f) {
        draw()
        return
    }
    val textPaint = view.paint
    val style = textPaint.style
    val color = textPaint.color
    textPaint.style = Paint.Style.STROKE
    textPaint.strokeJoin = Paint.Join.ROUND
    textPaint.strokeCap = Paint.Cap.ROUND
    textPaint.strokeWidth = outline.width
    textPaint.color = outline.color
    draw()
    textPaint.style = style
    textPaint.color = color
    draw()
}
