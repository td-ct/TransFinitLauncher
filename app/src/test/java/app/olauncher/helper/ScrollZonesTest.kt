package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollZonesTest {

    private val width = 72f
    private val dead = 20f
    private val section = 28f

    @Test
    fun rightmostBandLeavesTouchesToTheList() {
        assertEquals(ScrollZone.DEAD, scrollZoneFor(72f, width, dead, section))
        assertEquals(ScrollZone.DEAD, scrollZoneFor(53f, width, dead, section))
    }

    @Test
    fun sectionLaneSitsLeftOfTheDeadBand() {
        assertEquals(ScrollZone.SECTION, scrollZoneFor(51f, width, dead, section))
        assertEquals(ScrollZone.SECTION, scrollZoneFor(30f, width, dead, section))
        assertEquals(ScrollZone.SECTION, scrollZoneFor(24f, width, dead, section))
    }

    @Test
    fun fineLaneIsLeftOfTheSectionLane() {
        assertEquals(ScrollZone.FINE, scrollZoneFor(23f, width, dead, section))
        assertEquals(ScrollZone.FINE, scrollZoneFor(0f, width, dead, section))
    }

    @Test
    fun shippedLayoutGrabsTheRailAtTheScreenEdge() {
        assertEquals(ScrollZone.SECTION, scrollZoneFor(55f, 56f, 0f, 28f))
        assertEquals(ScrollZone.SECTION, scrollZoneFor(28f, 56f, 0f, 28f))
        assertEquals(ScrollZone.FINE, scrollZoneFor(27f, 56f, 0f, 28f))
        assertEquals(ScrollZone.FINE, scrollZoneFor(0f, 56f, 0f, 28f))
    }

    @Test
    fun boundaryValuesBelongToTheInnerZone() {
        assertEquals(ScrollZone.DEAD, scrollZoneFor(52.0001f, width, dead, section))
        assertEquals(ScrollZone.SECTION, scrollZoneFor(24.0001f, width, dead, section))
    }
}
