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
    fun colorsAndOutlinesKeepTheirLabels() {
        assertEquals(R.string.text_color_auto, textColorChoice(Constants.TEXT_COLOR_AUTO).label)
        assertEquals(R.string.text_color_white, textColorChoice(Color.WHITE).label)
        assertEquals(R.string.text_color_auto, textColorChoice(Color.MAGENTA).label)

        assertEquals(
            R.string.text_outline_black_thick,
            textOutlineChoice(Color.BLACK, 2.5f).label,
        )
        assertEquals(
            R.string.text_outline_off,
            textOutlineChoice(Constants.TEXT_OUTLINE_OFF, 0f).label,
        )
        assertEquals(R.string.text_outline_off, textOutlineChoice(Color.CYAN, 9f).label)
    }
}
