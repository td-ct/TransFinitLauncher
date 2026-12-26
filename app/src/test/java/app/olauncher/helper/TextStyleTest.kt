package app.olauncher.helper

import android.graphics.Color
import app.olauncher.R
import app.olauncher.data.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextStyleTest {

    @Test
    fun automaticTextKeepsTheThemeColor() {
        val spec = textStyleSpec(Constants.TEXT_COLOR_AUTO, Constants.TEXT_OUTLINE_OFF, 0f, 2f)

        assertNull(spec.textColor)
        assertNull(spec.outline)
    }

    @Test
    fun aChosenTextColorIsApplied() {
        val spec = textStyleSpec(Color.WHITE, Constants.TEXT_OUTLINE_OFF, 0f, 2f)

        assertEquals(Color.WHITE, spec.textColor)
        assertNull(spec.outline)
    }

    @Test
    fun theOutlineWidthIsConvertedToPixels() {
        val spec = textStyleSpec(Color.BLACK, Color.WHITE, 1.2f, 3f)

        assertEquals(Color.BLACK, spec.textColor)
        assertEquals(Color.WHITE, spec.outline?.color)
        assertEquals(3.6f, spec.outline?.width ?: 0f, 0.001f)
    }

    @Test
    fun anOutlineNeedsColorAndWidth() {
        assertNull(textStyleSpec(Constants.TEXT_COLOR_AUTO, Color.WHITE, 0f, 2f).outline)
        assertNull(
            textStyleSpec(
                Constants.TEXT_COLOR_AUTO,
                Constants.TEXT_OUTLINE_OFF,
                2.5f,
                2f,
            ).outline
        )
    }

    @Test
    fun statusColorsGetADarkerOutline() {
        val outline = darkOutlineForColor(0xFFFF0000.toInt(), 2f)

        assertEquals(0xFF720000.toInt(), outline.color)
        assertEquals(3f, outline.width, 0.001f)
    }

    @Test
    fun colorsAndOutlinesKeepTheirLabels() {
        assertEquals(R.string.text_color_auto, textColorLabelRes(Constants.TEXT_COLOR_AUTO))
        assertEquals(R.string.text_color_white, textColorLabelRes(Color.WHITE))
        assertEquals(R.string.text_color_light_green, textColorLabelRes(0xFF8BC34A.toInt()))

        assertEquals(R.string.text_outline_black_thick, textOutlineLabelRes(Color.BLACK, 2.5f))
        assertEquals(R.string.text_outline_off, textOutlineLabelRes(Constants.TEXT_OUTLINE_OFF, 0f))
    }

    @Test
    fun colorsOutsideThePaletteAreMarkedAsCustom() {
        assertEquals(R.string.text_color_custom, textColorLabelRes(Color.MAGENTA))
        assertEquals(R.string.text_outline_custom, textOutlineLabelRes(Color.CYAN, 1.2f))
        assertEquals(R.string.text_outline_custom, textOutlineLabelRes(Color.WHITE, 4f))
    }
}
