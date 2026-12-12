package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureAlarmTest {

    private val watched = WatchedDeparture(
        id = "1",
        source = Constants.ALARM_SOURCE_NAHSH,
        stopName = "Hauptbahnhof",
        lat = 54.31,
        lon = 10.13,
        line = "91",
        direction = "Kiel Hassee",
        plannedTime = "18:05",
        days = setOf(2, 3, 4, 5, 6),
    )

    @Test
    fun onTimeWhenDelayIsSmall() {
        val board = listOf(BoardEntry("91", 30, "18:05"))
        assertEquals(AlarmStatus.ON_TIME, evaluateDeparture(board, watched, nowMinutes = 17 * 60 + 50, horizonMinutes = 60))
    }

    @Test
    fun minorWhenSlightlyDelayed() {
        val board = listOf(BoardEntry("91", 240, "18:05"))
        assertEquals(AlarmStatus.MINOR, evaluateDeparture(board, watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun severeWhenHeavilyDelayedOrCancelled() {
        val board = listOf(BoardEntry("91", 900, "18:05"))
        assertEquals(AlarmStatus.SEVERE, evaluateDeparture(board, watched, nowMinutes = 18 * 60, horizonMinutes = 60))
        assertEquals(AlarmStatus.SEVERE, evaluateDeparture(emptyList(), watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun noneOutsideTheHorizon() {
        val board = listOf(BoardEntry("91", 0, "18:05"))
        assertEquals(AlarmStatus.NONE, evaluateDeparture(board, watched, nowMinutes = 16 * 60, horizonMinutes = 60))
        assertEquals(AlarmStatus.NONE, evaluateDeparture(board, watched, nowMinutes = 18 * 60 + 6, horizonMinutes = 60))
    }

    @Test
    fun worstStatusWins() {
        assertEquals(
            AlarmStatus.SEVERE,
            worstStatus(listOf(AlarmStatus.ON_TIME, AlarmStatus.MINOR, AlarmStatus.SEVERE)),
        )
        assertEquals(AlarmStatus.NONE, worstStatus(emptyList()))
    }

    @Test
    fun codecRoundTrip() {
        val decoded = DepartureAlarmCodec.decode(DepartureAlarmCodec.encode(listOf(watched)))
        assertEquals(listOf(watched), decoded)
        assertTrue(DepartureAlarmCodec.decode("").isEmpty())
        assertTrue(DepartureAlarmCodec.decode("not json").isEmpty())
    }
}
