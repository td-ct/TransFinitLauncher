package app.olauncher.helper

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.olauncher.R
import app.olauncher.data.Constants

data class TextOutline(val color: Int, val width: Float)

fun darkOutlineForColor(color: Int, density: Float): TextOutline {
    val factor = 0.45f
    val alpha = color and 0xFF000000.toInt()
    val red = (((color shr 16) and 0xFF) * factor).toInt()
    val green = (((color shr 8) and 0xFF) * factor).toInt()
    val blue = ((color and 0xFF) * factor).toInt()
    return TextOutline(
        alpha or (red shl 16) or (green shl 8) or blue,
        1.5f * density,
    )
}

data class TextStyleSpec(val textColor: Int?, val outline: TextOutline?)

data class TextColorChoice(val color: Int, @StringRes val label: Int)

data class TextOutlineChoice(val color: Int, val widthDp: Float, @StringRes val label: Int)

private val LIGHT_GREEN = 0xFF8BC34A.toInt()
private val DARK_GREEN = 0xFF1B5E20.toInt()

val textColorChoices = listOf(
    TextColorChoice(Constants.TEXT_COLOR_AUTO, R.string.text_color_auto),
    TextColorChoice(Color.WHITE, R.string.text_color_white),
    TextColorChoice(Color.BLACK, R.string.text_color_black),
    TextColorChoice(Color.LTGRAY, R.string.text_color_light_grey),
    TextColorChoice(Color.DKGRAY, R.string.text_color_dark_grey),
    TextColorChoice(Color.YELLOW, R.string.text_color_yellow),
    TextColorChoice(Color.RED, R.string.text_color_red),
    TextColorChoice(Color.GREEN, R.string.text_color_green),
    TextColorChoice(LIGHT_GREEN, R.string.text_color_light_green),
    TextColorChoice(DARK_GREEN, R.string.text_color_dark_green),
    TextColorChoice(Color.BLUE, R.string.text_color_blue),
)

val textOutlineChoices = listOf(
    TextOutlineChoice(Constants.TEXT_OUTLINE_OFF, 0f, R.string.text_outline_off),
    TextOutlineChoice(Color.WHITE, 1.2f, R.string.text_outline_white_thin),
    TextOutlineChoice(Color.WHITE, 2.5f, R.string.text_outline_white_thick),
    TextOutlineChoice(Color.BLACK, 1.2f, R.string.text_outline_black_thin),
    TextOutlineChoice(Color.BLACK, 2.5f, R.string.text_outline_black_thick),
    TextOutlineChoice(LIGHT_GREEN, 1.2f, R.string.text_outline_light_green_thin),
    TextOutlineChoice(LIGHT_GREEN, 2.5f, R.string.text_outline_light_green_thick),
    TextOutlineChoice(DARK_GREEN, 1.2f, R.string.text_outline_dark_green_thin),
    TextOutlineChoice(DARK_GREEN, 2.5f, R.string.text_outline_dark_green_thick),
)

fun textColorLabelRes(color: Int): Int =
    textColorChoices.firstOrNull { it.color == color }?.label ?: R.string.text_color_custom

fun textOutlineLabelRes(color: Int, widthDp: Float): Int = when {
    color == Constants.TEXT_OUTLINE_OFF -> R.string.text_outline_off
    else -> textOutlineChoices.firstOrNull { it.color == color && it.widthDp == widthDp }?.label
        ?: R.string.text_outline_custom
}

fun textStyleSpec(textColor: Int, outlineColor: Int, outlineWidthDp: Float, density: Float): TextStyleSpec {
    val color = textColor.takeIf { it != Constants.TEXT_COLOR_AUTO }
    val outline = outlineColor
        .takeIf { it != Constants.TEXT_OUTLINE_OFF && outlineWidthDp > 0f }
        ?.let { TextOutline(it, outlineWidthDp * density) }
    return TextStyleSpec(color, outline)
}
