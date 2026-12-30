package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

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
    fun earlyDepartureIsOnTime() {
        val board = listOf(BoardEntry("91", -60, "18:05"))
        assertEquals(AlarmStatus.ON_TIME, evaluateDeparture(board, watched, nowMinutes = 18 * 60 + 5, horizonMinutes = 60))
    }

    @Test
    fun minorWhenSlightlyDelayed() {
        val board = listOf(BoardEntry("91", 240, "18:05"))
        assertEquals(AlarmStatus.MINOR, evaluateDeparture(board, watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun severeWhenHeavilyDelayed() {
        val board = listOf(BoardEntry("91", 900, "18:05"))
        assertEquals(AlarmStatus.SEVERE, evaluateDeparture(board, watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun routeNumberDisambiguatesLiveBoardEntries() {
        val departure = watched.copy(
            line = "Prague - Paris",
            direction = "Zurich",
            routeNumber = "N7109",
        )
        val board = listOf(
            BoardEntry(
                line = "Prague - Paris",
                delaySeconds = 0,
                plannedTime = "18:05",
                direction = "Zurich",
                routeNumber = "109",
            ),
            BoardEntry(
                line = "Prague - Paris",
                delaySeconds = 0,
                plannedTime = "18:05",
                direction = "Zurich",
                cancelled = true,
                routeNumber = "N7109",
            ),
            BoardEntry(
                line = "Prague - Paris",
                delaySeconds = 0,
                plannedTime = "18:05",
                direction = "Zurich",
            ),
        )

        assertEquals(
            AlarmStatus.SEVERE,
            evaluateDeparture(board, departure, nowMinutes = 18 * 60, horizonMinutes = 60),
        )
        assertEquals(
            AlarmStatus.ON_TIME,
            evaluateDeparture(board, departure.copy(routeNumber = "109"), nowMinutes = 18 * 60, horizonMinutes = 60),
        )
        assertEquals(
            AlarmStatus.ON_TIME,
            evaluateDeparture(
                listOf(BoardEntry("Prague - Paris", 0, "18:05", direction = "Zurich")),
                departure,
                nowMinutes = 18 * 60,
                horizonMinutes = 60,
            ),
        )
    }

    @Test
    fun emptyBoardIsUnknownInsteadOfCancelled() {
        assertEquals(AlarmStatus.NONE, evaluateDeparture(emptyList(), watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun ambiguousOppositeDirectionsAreNotGuessed() {
        val board = listOf(
            BoardEntry("91", 900, "18:05", direction = "Kiel Rungholtplatz"),
            BoardEntry("91", 0, "18:05", direction = "Kiel Suchsdorf"),
        )
        assertEquals(AlarmStatus.NONE, evaluateDeparture(board, watched, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun tripIdSelectsLine22DespiteDifferentDirectionNames() {
        val line22 = watched.copy(
            line = "22",
            direction = "Klausdorf Ritzebeker Weg",
            plannedTime = "20:54",
            tripId = "2963063",
        )
        val board = listOf(
            BoardEntry("22", 900, "20:54", direction = "Suchsdorf", trip = "2963149"),
            BoardEntry("22", 0, "20:54", direction = "Schwentinental", trip = "2963063"),
        )
        assertEquals(AlarmStatus.ON_TIME, evaluateDeparture(board, line22, nowMinutes = 20 * 60 + 52, horizonMinutes = 60))
    }

    @Test
    fun tripTerminalDirectionSelectsLine22DespiteShortLiveDirection() {
        val line22 = watched.copy(
            line = "22",
            direction = "Klausdorf Ritzebeker Weg",
            plannedTime = "20:54",
            tripId = "2963063",
        )
        val board = listOf(
            BoardEntry(
                line = "22",
                delaySeconds = 900,
                plannedTime = "20:54",
                direction = "Suchsdorf",
                trip = "1610077840775006480",
                tripDirection = "Rungholtplatz",
            ),
            BoardEntry(
                line = "22",
                delaySeconds = 0,
                plannedTime = "20:54",
                direction = "Schwentinental",
                trip = "1610077840774826261",
                tripDirection = "Klausdorf, Ritzebeker Weg",
            ),
        )
        assertEquals(AlarmStatus.ON_TIME, evaluateDeparture(board, line22, nowMinutes = 20 * 60 + 52, horizonMinutes = 60))
    }

    @Test
    fun missingLineIsUnknownInsteadOfCancelled() {
        val board = listOf(BoardEntry("91", 0, "18:04", direction = "Holtenau"))
        val re7 = watched.copy(line = "RE7", direction = "Hamburg Hbf", plannedTime = "18:04")

        assertEquals(AlarmStatus.NONE, evaluateDeparture(board, re7, nowMinutes = 17 * 60 + 52))
    }

    @Test
    fun trainNumberLabelsStripZeroesWithoutInventingAPrefix() {
        assertEquals("ICE 43 (104)", alarmLineLabel("ICE 43", "000104"))
        assertEquals("IC 20 (4)", alarmLineLabel("IC 20", "000004"))
        assertEquals("ICE 4 (574)", alarmLineLabel("ICE 4", "000574"))
        assertEquals("RE70", alarmLineLabel("RE70", "000070"))
        assertEquals("ICE 43", alarmLineLabel("ICE 43", ""))
        assertEquals("104", alarmLineLabel("", "000104"))
        assertEquals("ICE 43 (ICE104)", alarmLineLabel("ICE 43", "ICE104"))
        assertEquals("122", alarmLineLabel("Frankfurt - Lyon", "", "122"))
        assertEquals("027", alarmLineLabel("Amsterdam/Groningen/Essen - Mun", "", "027"))
        assertEquals("109", alarmLineLabel("Prague - Paris", "", "109"))
        assertEquals("N7109", alarmLineLabel("Prague - Paris", "", "N7109"))
        assertEquals("ICE 43 (104)", alarmLineLabel("ICE 43", "000104", "43"))
        assertEquals("17:04 (4)", alarmTimeLabel("17:04", "000004"))
        assertEquals("17:04", alarmTimeLabel("17:04", ""))
    }

    @Test
    fun serviceTimeLabelsKeepTheNextDayOffset() {
        assertEquals("23:59", formatServiceTime("23:59"))
        assertEquals("00:00 +1", formatServiceTime("24:00"))
        assertEquals("00:07 +1", formatServiceTime("24:07"))
        assertEquals("01:09 +1", formatServiceTime("25:09"))
        assertEquals("23:59 +1", formatServiceTime("47:59"))
        assertEquals("01:09 +1 (9)", alarmTimeLabel("25:09", "000009"))
        assertEquals(1509, parseHhMm("25:09"))
    }

    @Test
    fun railLineDetectionSeparatesTrainsFromBuses() {
        assertTrue(isRailLine("RE7"))
        assertTrue(isRailLine("RE 7"))
        assertTrue(isRailLine("ICE 28"))
        assertTrue(isRailLine("ECE 4"))
        assertFalse(isRailLine("22"))
        assertFalse(isRailLine("N22"))
    }

    @Test
    fun automaticSourceUsesRailAndRegionalDefaults() {
        assertEquals(Constants.ALARM_SOURCE_DELFI, automaticSourceForLine("RE7", Constants.ALARM_SOURCE_KVG))
        assertEquals(Constants.ALARM_SOURCE_DELFI, automaticSourceForLine("ICE 28", Constants.ALARM_SOURCE_VBB))
        assertEquals(Constants.ALARM_SOURCE_KVG, automaticSourceForLine("22", Constants.ALARM_SOURCE_KVG))
        assertEquals(Constants.ALARM_SOURCE_VBB, automaticSourceForLine("22", Constants.ALARM_SOURCE_VBB))
        assertEquals(Constants.ALARM_SOURCE_DELFI, automaticSourceForLine("22", ""))
    }

    @Test
    fun kvgRoutesDecideBusSourceAndNormalizeLineNames() {
        val routes = setOf("22", "X30", "N22")
        assertEquals(Constants.ALARM_SOURCE_KVG, kvgSourceForLine("22", routes))
        assertEquals(Constants.ALARM_SOURCE_KVG, kvgSourceForLine("X 30", routes))
        assertEquals(Constants.ALARM_SOURCE_KVG, kvgSourceForLine(" Bus N22 ", routes))
        assertEquals(Constants.ALARM_SOURCE_DELFI, kvgSourceForLine("Krakow - Berlin - Kiel", routes))
        assertEquals(Constants.ALARM_SOURCE_DELFI, kvgSourceForLine("N73", routes))
    }

    @Test
    fun observationWindowUsesEachDepartureDayAndHorizon() {
        val departure = watched.copy(
            plannedTime = "18:00",
            days = setOf(Calendar.MONDAY),
        )

        assertTrue(isDepartureInObservationWindow(departure, Calendar.MONDAY, 17 * 60, 60))
        assertFalse(isDepartureInObservationWindow(departure, Calendar.MONDAY, 16 * 60 + 59, 60))
        assertTrue(isDepartureInObservationWindow(departure, Calendar.MONDAY, 18 * 60, 60))
        assertFalse(isDepartureInObservationWindow(departure, Calendar.MONDAY, 18 * 60 + 1, 60))
        assertFalse(isDepartureInObservationWindow(departure, Calendar.TUESDAY, 17 * 60, 60))
    }

    @Test
    fun statusWindowIncludesNextDayDepartureBeforeMidnight() {
        val n42 = watched.copy(
            line = "N42",
            direction = "Kiel Rungholtplatz",
            plannedTime = "00:01",
            days = setOf(Calendar.FRIDAY),
            tripId = "3344479",
        )

        val remaining = departureStatusRemainingMinutes(
            n42,
            Calendar.THURSDAY,
            23 * 60 + 40,
            60,
        )
        val evaluationNow = departureStatusNowMinutes(
            n42,
            Calendar.THURSDAY,
            23 * 60 + 40,
            60,
        )

        assertEquals(21, remaining)
        assertEquals(-20, evaluationNow)
        assertNull(departureStatusRemainingMinutes(n42, Calendar.THURSDAY, 23 * 60 + 40, 20))
        assertEquals(1, departureStatusRemainingMinutes(n42, Calendar.FRIDAY, 0, 60))
        assertEquals(
            17 * 60 + 50,
            departureStatusNowMinutes(watched, Calendar.MONDAY, 17 * 60 + 50, 60),
        )

        val kvgBoard = listOf(
            BoardEntry(
                line = "N42",
                delaySeconds = 0,
                plannedTime = "00:01",
                direction = "Suchsdorf",
                trip = "1610077840776846609",
                tripDirection = "Rungholtplatz",
            ),
        )
        assertEquals(
            AlarmStatus.ON_TIME,
            evaluateDeparture(kvgBoard, n42, evaluationNow!!, 60),
        )
    }

    @Test
    fun alarmListGroupsSeparateUpcomingTrackingAndOtherDepartures() {
        val departure = watched.copy(plannedTime = "18:00", days = setOf(Calendar.MONDAY))

        assertEquals(AlarmListGroup.UPCOMING, alarmListGroup(departure, Calendar.MONDAY, 17 * 60, 60))
        assertEquals(AlarmListGroup.UPCOMING, alarmListGroup(departure, Calendar.MONDAY, 18 * 60, 60))
        assertEquals(AlarmListGroup.TRACKING, alarmListGroup(departure, Calendar.MONDAY, 18 * 60 + 1, 60))
        assertEquals(AlarmListGroup.TRACKING, alarmListGroup(departure, Calendar.MONDAY, 18 * 60 + 30, 60))
        assertEquals(AlarmListGroup.OTHER, alarmListGroup(departure, Calendar.MONDAY, 18 * 60 + 31, 60))
        assertEquals(AlarmListGroup.OTHER, alarmListGroup(departure, Calendar.MONDAY, 16 * 60 + 59, 60))
    }

    @Test
    fun trackingIncludesPreviousDayAfterMidnight() {
        val departure = watched.copy(plannedTime = "23:50", days = setOf(Calendar.SUNDAY))

        assertEquals(AlarmListGroup.TRACKING, alarmListGroup(departure, Calendar.MONDAY, 5, 60))
        assertEquals(AlarmListGroup.OTHER, alarmListGroup(departure, Calendar.MONDAY, 21, 60))
    }

    @Test
    fun activeStatusesAreDistinctAndLimitedToTheObservationWindow() {
        val first = watched.copy(id = "first", plannedTime = "18:00", days = setOf(Calendar.MONDAY))
        val second = watched.copy(id = "second", plannedTime = "18:10", days = setOf(Calendar.MONDAY))
        val later = watched.copy(id = "later", plannedTime = "20:00", days = setOf(Calendar.MONDAY))
        val statuses = mapOf(
            "first" to AlarmStatus.ON_TIME,
            "second" to AlarmStatus.MINOR,
            "later" to AlarmStatus.SEVERE,
        )

        assertEquals(
            listOf(AlarmStatus.ON_TIME, AlarmStatus.MINOR),
            activeAlarmStatuses(listOf(first, second, later), statuses, Calendar.MONDAY, 17 * 60 + 30, 60),
        )
    }

    @Test
    fun countdownUsesMinutesAndSecondsAndRoundsUpPartialSeconds() {
        assertEquals("15 min 00 s", formatAlarmCountdown(15 * 60_000L))
        assertEquals("14 min 59 s", formatAlarmCountdown(14 * 60_000L + 59_000L))
        assertEquals("00 min 01 s", formatAlarmCountdown(1L))
        assertEquals("00 min 00 s", formatAlarmCountdown(0L))
    }

    @Test
    fun nextDepartureMillisHandlesSecondsAndWeeklyRollover() {
        val departure = watched.copy(plannedTime = "18:00", days = setOf(Calendar.MONDAY))
        val now = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 21)
            set(Calendar.HOUR_OF_DAY, 17)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 30)
            set(Calendar.MILLISECOND, 0)
        }
        val remaining = nextDepartureMillis(departure, now)!! - now.timeInMillis
        assertEquals(30_000L, remaining)

        now.set(Calendar.HOUR_OF_DAY, 18)
        now.set(Calendar.MINUTE, 1)
        now.set(Calendar.SECOND, 0)
        val nextWeek = nextDepartureMillis(departure, now)!! - now.timeInMillis
        assertEquals(7 * 24 * 60 * 60_000L - 60_000L, nextWeek)
    }

    @Test
    fun lampColorIndexCyclesThroughAllColors() {
        assertEquals(0, alarmColorIndex(0L, 2_000L, 3))
        assertEquals(1, alarmColorIndex(2_000L, 2_000L, 3))
        assertEquals(2, alarmColorIndex(4_000L, 2_000L, 3))
        assertEquals(0, alarmColorIndex(6_000L, 2_000L, 3))
    }

    @Test
    fun explicitCancellationIsSevere() {
        val board = listOf(BoardEntry("91", 0, "18:05", trip = "trip-1", cancelled = true))
        val watchedTrip = watched.copy(tripId = "trip-1")
        assertEquals(AlarmStatus.SEVERE, evaluateDeparture(board, watchedTrip, nowMinutes = 18 * 60, horizonMinutes = 60))
    }

    @Test
    fun statusCacheKeepsEachAlarmStatus() {
        val raw = alarmStatusCacheJson(mapOf("on-time" to AlarmStatus.ON_TIME, "late" to AlarmStatus.SEVERE))
        val json = org.json.JSONObject(raw)
        assertEquals(AlarmStatus.ON_TIME.name, json.optString("on-time"))
        assertEquals(AlarmStatus.SEVERE.name, json.optString("late"))
        assertEquals(
            mapOf("on-time" to AlarmStatus.ON_TIME, "late" to AlarmStatus.SEVERE),
            alarmStatusCacheMap(raw),
        )
        assertTrue(alarmStatusCacheMap("not json").isEmpty())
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
    fun routeNumberCodecPreservesRawValue() {
        val departure = watched.copy(
            line = "Amsterdam/Groningen/Essen - Mun",
            routeNumber = "027",
            trainNumber = "000104",
        )

        val decoded = DepartureAlarmCodec.decode(DepartureAlarmCodec.encode(listOf(departure)))

        assertEquals(listOf(departure), decoded)
        assertEquals("027", decoded.single().routeNumber)
        assertEquals("027 (104)", decoded.single().displayLine)
    }

    @Test
    fun codecRoundTrip() {
        val decoded = DepartureAlarmCodec.decode(DepartureAlarmCodec.encode(listOf(watched)))
        assertEquals(listOf(watched), decoded)
        assertTrue(DepartureAlarmCodec.decode("").isEmpty())
        assertTrue(DepartureAlarmCodec.decode("not json").isEmpty())
    }
}
