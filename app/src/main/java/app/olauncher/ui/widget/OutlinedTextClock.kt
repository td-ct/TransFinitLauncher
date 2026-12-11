package app.olauncher.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.widget.TextClock
import app.olauncher.helper.TextOutline

class OutlinedTextClock @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle,
) : TextClock(context, attrs, defStyleAttr), OutlinedText {

    override var textOutline: TextOutline? = null
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        drawTextWithOutline(this, canvas, textOutline) { super.onDraw(canvas) }
    }
}
