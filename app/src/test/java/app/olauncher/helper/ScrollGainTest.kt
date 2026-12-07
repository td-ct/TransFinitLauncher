package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ScrollGainTest {

    private val width = 64f
    private val height = 2000f
    private val scrollRange = 40000

    @Test
    fun theRailIsTheFastEnd() {
        val gain = scrollGainFor(width, width, height, scrollRange)

        assertEquals(scrollRange / height * FAST_SCROLL_FACTOR, gain, 0.5f)
    }

    @Test
    fun theFastEndSitsOnTheVisibleRailNotOnTheViewEdge() {
        val railInset = 12f
        val railX = width - railInset
        val fast = scrollGainFor(width, width, height, scrollRange)

        assertEquals(fast, scrollGainFor(railX, width, height, scrollRange, railInset), 0.001f)
        assertEquals(fast, scrollGainFor(width, width, height, scrollRange, railInset), 0.001f)
        assertTrue(
            "without the inset the rail is already much slower",
            scrollGainFor(railX, width, height, scrollRange) < fast * 0.5f,
        )
    }

    @Test
    fun aShortMoveToTheLeftReachesTheSlowerBand() {
        val fast = scrollGainFor(width, width, height, scrollRange)
        val slower = scrollGainFor(width * (1f - FAST_BAND_KNEE), width, height, scrollRange)

        assertEquals(scrollRange / height * MEDIUM_SCROLL_FACTOR, slower, 0.5f)
        assertTrue("the knee must be much slower than the rail", slower < fast * 0.5f)
        assertTrue("the knee must still cover ground", slower > 1f)
    }

    @Test
    fun theDropFromFastToSlowerIsContinuous() {
        val kneeX = width * (1f - FAST_BAND_KNEE)
        val atKnee = scrollGainFor(kneeX, width, height, scrollRange)
        val justBefore = scrollGainFor(kneeX + 0.5f, width, height, scrollRange)
        val justAfter = scrollGainFor(kneeX - 0.5f, width, height, scrollRange)

        assertTrue(abs(atKnee - justBefore) < atKnee * 0.1f)
        assertTrue(abs(justAfter - atKnee) < atKnee * 0.1f)
    }

    @Test
    fun returningToTheRailRestoresTheFastGain() {
        val start = scrollGainFor(width, width, height, scrollRange)
        val slowed = scrollGainFor(0f, width, height, scrollRange)

        assertTrue(slowed < start)
        assertEquals(start, scrollGainFor(width, width, height, scrollRange), 0.001f)
    }

    @Test
    fun theLeftEdgeIsTheFinest() {
        val gain = scrollGainFor(0f, width, height, scrollRange)

        assertEquals(DEFAULT_MIN_SCROLL_GAIN, gain, 0.001f)
    }

    @Test
    fun theGainNeverGrowsTowardsTheLeft() {
        var previous = scrollGainFor(width, width, height, scrollRange)
        for (step in 1..64) {
            val gain = scrollGainFor(width - step, width, height, scrollRange)
            assertTrue("gain grew at step $step", gain <= previous + 0.0001f)
            previous = gain
        }
        assertEquals(DEFAULT_MIN_SCROLL_GAIN, previous, 0.001f)
    }

    @Test
    fun veryLongListsStayCapped() {
        assertEquals(150f, scrollGainFor(width, width, height, 2_000_000), 0.5f)
    }

    @Test
    fun shortListsStillScrollFastOnTheRail() {
        val fast = scrollGainFor(width, width, height, 600)
        val slower = scrollGainFor(width * (1f - FAST_BAND_KNEE), width, height, 600)

        assertEquals(2f, fast, 0.01f)
        assertTrue(slower < fast)
        assertTrue(slower >= 0.5f)
    }

    @Test
    fun unusableInputFallsBackToPlainScrolling() {
        assertEquals(1f, scrollGainFor(10f, 0f, height, scrollRange), 0.001f)
        assertEquals(1f, scrollGainFor(10f, width, 0f, scrollRange), 0.001f)
        assertEquals(1f, scrollGainFor(10f, width, height, 0), 0.001f)
    }
}
