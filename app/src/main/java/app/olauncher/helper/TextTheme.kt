package app.olauncher.helper

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.ui.widget.OutlinedText

private const val PLACEHOLDER_ALPHA = 128
private const val PANEL_ALPHA = 0.88f
private const val PANEL_TINT = 0.14f
private const val PANEL_STROKE_ALPHA = 0.32f
private const val PANEL_CORNER_RADIUS_DP = 16f

fun Prefs.textStyle(context: Context): TextStyleSpec = textStyleSpec(
    textColor = textColor,
    outlineColor = textOutlineColor,
    outlineWidthDp = textOutlineWidthDp,
    density = context.resources.displayMetrics.density,
)

@AttrRes
private fun Context.themeColor(@AttrRes attr: Int): Int {
    val value = TypedValue()
    if (!theme.resolveAttribute(attr, value, true)) return Color.WHITE
    return if (value.resourceId != 0) ContextCompat.getColor(this, value.resourceId) else value.data
}

/** Text colour of menus and dialogs: the chosen colour, or the theme colour for "auto". */
fun Context.menuTextColor(spec: TextStyleSpec): Int = spec.textColor ?: themeColor(R.attr.primaryColor)

/**
 * Translucent panel behind menus and dialogs. A custom text colour tints the panel and
 * flips it to the side that keeps that colour readable.
 */
fun Context.menuPanel(spec: TextStyleSpec): GradientDrawable {
    val density = resources.displayMetrics.density
    val textColor = menuTextColor(spec)
    val base = if (ColorUtils.calculateLuminance(textColor) > 0.5) Color.BLACK else Color.WHITE
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = PANEL_CORNER_RADIUS_DP * density
        setColor(blend(base, textColor, PANEL_TINT, PANEL_ALPHA))
        setStroke((density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(textColor, (PANEL_STROKE_ALPHA * 255).toInt()))
    }
}

private fun blend(base: Int, tint: Int, ratio: Float, alpha: Float): Int {
    fun channel(first: Int, second: Int) = (first * (1f - ratio) + second * ratio).toInt().coerceIn(0, 255)
    return Color.argb(
        (alpha * 255).toInt(),
        channel(Color.red(base), Color.red(tint)),
        channel(Color.green(base), Color.green(tint)),
        channel(Color.blue(base), Color.blue(tint)),
    )
}

/**
 * Search icon in the chosen menu colour; with an outline set, a slightly enlarged
 * copy in the outline colour sits behind the tinted icon.
 */
fun Context.searchIconDrawable(spec: TextStyleSpec): Drawable {
    val base = ContextCompat.getDrawable(this, R.drawable.ic_search)!!.mutate()
    base.setTint(menuTextColor(spec))
    val outline = spec.outline ?: return base
    val back = ContextCompat.getDrawable(this, R.drawable.ic_search)!!.mutate()
    back.setTint(outline.color)
    val grow = (-outline.width).toInt()
    return LayerDrawable(arrayOf(InsetDrawable(back, grow, grow, grow, grow), base))
}

/** Applies the chosen text colour and outline to every [android.widget.TextView] below [this]. */
fun View.applyTextStyleRecursively(spec: TextStyleSpec) {
    if (this is TextView) applyTextStyle(spec)
    if (this is ViewGroup) {
        for (index in 0 until childCount) getChildAt(index).applyTextStyleRecursively(spec)
    }
}

fun TextView.applyTextStyle(spec: TextStyleSpec) {
    val original = getTag(R.id.original_text_color) as? Int ?: currentTextColor
    setTag(R.id.original_text_color, original)
    val originalHint = getTag(R.id.original_hint_color) as? Int ?: currentHintTextColor
    setTag(R.id.original_hint_color, originalHint)
    setTextColor(spec.textColor ?: original)
    setHintTextColor(
        if (spec.textColor == null) originalHint
        else ColorUtils.setAlphaComponent(spec.textColor, PLACEHOLDER_ALPHA)
    )
    (this as? OutlinedText)?.textOutline = spec.outline
}

/** Recolours the titles of every existing item; new items have to be recoloured again. */
fun Menu.applyMenuTextColor(color: Int) {
    for (index in 0 until size()) {
        val item = getItem(index)
        val title = item.title ?: continue
        item.title = SpannableString(title).apply {
            setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
