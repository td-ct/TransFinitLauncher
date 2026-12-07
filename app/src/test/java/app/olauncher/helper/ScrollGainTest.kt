package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollGainTest {

    private val width = 64f
    private val height = 2000f

    @Test
    fun railTraversesTheWholeListOverOneScreenHeight() {
        val gain = scrollGainFor(width, width, height, 40000)

        assertEquals(20f, gain, 0.01f)
    }

    @Test
    fun railGainIsCappedForVeryLongLists() {
        val gain = scrollGainFor(width, width, height, 2000000)

        assertEquals(DEFAULT_MAX_SCROLL_GAIN, gain, 0.01f)
    }

    @Test
    fun leftEdgeIsFinest() {
        val gain = scrollGainFor(0f, width, height, 40000)

        assertEquals(DEFAULT_MIN_SCROLL_GAIN, gain, 0.001f)
    }

    @Test
    fun gainDropsContinuouslyTowardsTheLeft() {
        var previous = scrollGainFor(width, width, height, 40000)
        for (step in 1..64) {
            val x = width - step
            val gain = scrollGainFor(x, width, height, 40000)
            assertTrue("gain grew at x=$x", gain <= previous + 0.0001f)
            previous = gain
        }
        assertEquals(DEFAULT_MIN_SCROLL_GAIN, previous, 0.001f)
    }

    @Test
    fun smallMovementsChangeTheGainOnlySlightly() {
        val a = scrollGainFor(40f, width, height, 40000)
        val b = scrollGainFor(41f, width, height, 40000)

        assertTrue(kotlin.math.abs(a - b) < a * 0.1f)
    }

    @Test
    fun unusableInputFallsBackToPlainScrolling() {
        assertEquals(1f, scrollGainFor(10f, 0f, height, 40000), 0.001f)
        assertEquals(1f, scrollGainFor(10f, width, 0f, 40000), 0.001f)
        assertEquals(1f, scrollGainFor(10f, width, height, 0), 0.001f)
    }
}
