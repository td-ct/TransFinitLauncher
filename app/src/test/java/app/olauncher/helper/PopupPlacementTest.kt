package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupPlacementTest {

    @Test
    fun `menu at bottom opens upwards and stays on screen`() {
        val p = computePopupPlacement(
            anchorLeft = 900, anchorTop = 2300, anchorWidth = 100, anchorHeight = 80,
            menuWidth = 400, menuHeight = 600, itemHeight = 100, contentHeight = 600,
            screenLeft = 0, screenTop = 0, screenRight = 1080, screenBottom = 2400,
        )
        assertTrue(p.openUp)
        assertTrue(p.y >= 0)
        assertTrue(p.y + p.height <= 2400)
        assertTrue(p.x >= 0 && p.x + p.width <= 1080)
    }

    @Test
    fun `menu near left edge is shifted right into the screen`() {
        val p = computePopupPlacement(
            anchorLeft = 10, anchorTop = 1000, anchorWidth = 60, anchorHeight = 60,
            menuWidth = 500, menuHeight = 300, itemHeight = 100, contentHeight = 300,
            screenLeft = 0, screenTop = 0, screenRight = 1080, screenBottom = 2400,
        )
        assertTrue(p.x >= 0)
        assertTrue(p.x + p.width <= 1080)
        assertEquals(0, p.x)
    }

    @Test
    fun `tall menu is clamped to available space with room for scroll`() {
        val p = computePopupPlacement(
            anchorLeft = 500, anchorTop = 2000, anchorWidth = 80, anchorHeight = 80,
            menuWidth = 300, menuHeight = 2000, itemHeight = 100, contentHeight = 2000,
            screenLeft = 0, screenTop = 0, screenRight = 1080, screenBottom = 2400,
        )
        assertTrue(p.height <= 2400 - 2080 + 80 || p.openUp)
        assertTrue(p.y >= 0 && p.y + p.height <= 2400)
    }

    @Test
    fun `menu with enough space below opens downwards unclamped`() {
        val p = computePopupPlacement(
            anchorLeft = 100, anchorTop = 200, anchorWidth = 100, anchorHeight = 60,
            menuWidth = 300, menuHeight = 300, itemHeight = 100, contentHeight = 300,
            screenLeft = 0, screenTop = 0, screenRight = 1080, screenBottom = 2400,
        )
        assertEquals(false, p.openUp)
        assertEquals(300, p.height)
        assertEquals(260, p.y)
    }
}
