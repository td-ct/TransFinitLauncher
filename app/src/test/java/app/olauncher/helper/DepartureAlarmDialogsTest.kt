package app.olauncher.helper

import android.graphics.Color
import app.olauncher.data.AlarmStatus
import app.olauncher.data.Constants
import app.olauncher.data.WatchedDeparture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class DepartureAlarmDialogsTest {

    private fun passage(line: String, time: String, direction: String) =
        DepartureAlarmClient.Passage(line = line, direction = direction, time = time)

    @Test
    fun timesUseOnlySelectedLineAndDirection() {
        val passages = listOf(
            passage("N22", "00:27", "Kiel Rungholtplatz"),
            passage("N22", "23:40", "Klausdorf Ritzebeker Weg"),
            passage("22", "18:31", "Kiel Rungholtplatz"),
            passage("N22", "01:27", "Kiel Rungholtplatz"),
        )

        val times = passageTimesForDay(passages, "N22", "Kiel Rungholtplatz")

        assertEquals(listOf("00:27", "01:27"), times)
    }

    @Test
    fun timeChoicesKeepIndividualTrainNumbersOnTheSameRoute() {
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "IC 20",
                direction = "Hamburg Hbf",
                time = "17:04",
                trip = "ece4",
                trainNumber = "000004",
            ),
            DepartureAlarmClient.Passage(
                line = "IC 20",
                direction = "Hamburg Hbf",
                time = "18:04",
                trip = "other",
                trainNumber = "000004",
            ),
            DepartureAlarmClient.Passage(
                line = "IC 20",
                direction = "Hamburg Hbf",
                time = "19:03",
                trip = "ece70",
                trainNumber = "000070",
            ),
            DepartureAlarmClient.Passage(
                line = "IC 20",
                direction = "Hamburg Hbf",
                time = "19:03",
                trip = "ice104",
                trainNumber = "000104",
            ),
        )

        val choices = timeChoicesForDay(passages, "IC 20", "Hamburg Hbf")
        assertEquals(
            listOf("17:04 (4)", "18:04 (4)", "19:03 (70)", "19:03 (104)"),
            choices.map { it.label },
        )
        assertEquals(listOf("000004", "000004", "000070", "000104"), choices.map { it.trainNumber })
        assertEquals(
            listOf("17:04", "18:04", "19:03"),
            passageTimesForDay(passages, "IC 20", "Hamburg Hbf"),
        )
        val original = WatchedDeparture(
            id = "alarm",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Mannheim Hauptbahnhof",
            lat = 49.47949,
            lon = 8.47037,
            line = "IC 20",
            trainNumber = "000004",
            direction = "Hamburg Hbf",
            plannedTime = "17:04",
            days = setOf(Calendar.FRIDAY),
            tripId = "old",
        )
        assertEquals(
            "ece4",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "17:04", passages, "000004"),
        )
        assertEquals(
            "ece70",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "19:03", passages, "000070"),
        )
        assertEquals(
            "",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "19:03", emptyList(), "000070"),
        )
        assertEquals(
            "",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "17:04", emptyList(), "000070"),
        )
        assertEquals(
            "old",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "17:04", emptyList()),
        )
        assertEquals(
            "",
            editedTripId(original, Calendar.FRIDAY, "IC 20", "Hamburg Hbf", "17:04", emptyList(), ""),
        )
    }

    @Test
    fun routeLabelsGroupAllTrainNumbersAfterTheRoute() {
        assertEquals(
            "IC 20 (4, 70, 104)",
            alarmRouteLabel("IC 20", listOf("000070", "000004", "000104", "000004", "")),
        )
        assertEquals("RE70", alarmRouteLabel("RE70", emptyList()))
        assertEquals("RE70 (70)", alarmRouteLabel("RE70", listOf("000070")))
    }

    @Test
    fun routeDetailsSupportExpandAndCollapse() {
        val lines = listOf(
            "IC 20" to alarmRouteNumbers(listOf("000070", "000004", "000104", "000004", "")),
            "RE70" to emptyList<String>(),
        )

        assertEquals(mapOf(0 to "(4, 70, 104)"), alarmRouteDetails(lines))
        val expanded = mutableSetOf<Int>()
        assertFalse(0 in expanded)
        toggleExpandedIndex(expanded, 0)
        assertTrue(0 in expanded)
        toggleExpandedIndex(expanded, 0)
        assertFalse(0 in expanded)
    }

    @Test
    fun routeChoicesUsePublicNumbersWithoutReplacingRawLines() {
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "109-trip",
                routeNumber = "109",
            ),
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "N7109-trip",
                routeNumber = "N7109",
            ),
            DepartureAlarmClient.Passage(
                line = "Frankfurt - Lyon",
                direction = "Basel SBB",
                time = "09:20",
                trip = "122-trip",
                trainNumber = "000007",
                routeNumber = "122",
            ),
        )

        val choices = alarmRouteChoices(passages)
        val prague = choices.filter { it.line == "Prague - Paris" }
        val frankfurt = choices.single { it.line == "Frankfurt - Lyon" }

        assertEquals(setOf("109", "N7109"), prague.map { it.routeNumber }.toSet())
        assertEquals(setOf("109", "N7109"), prague.map { it.label }.toSet())
        assertEquals("122", frankfurt.label)
        assertEquals(listOf("7"), frankfurt.trainNumbers)
    }

    @Test
    fun timeChoicesKeepDifferentRouteNumbersAtTheSameTime() {
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "109-trip",
                routeNumber = "109",
            ),
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "N7109-trip",
                routeNumber = "N7109",
            ),
        )

        val choices = timeChoicesForDay(passages, "Prague - Paris", "Zurich")

        assertEquals(setOf("109", "N7109"), choices.map { it.routeNumber }.toSet())
        assertEquals(setOf("109-trip", "N7109-trip"), choices.map { it.trip }.toSet())
        assertEquals(setOf("15:40 (109)", "15:40 (N7109)"), choices.map { it.label }.toSet())
        assertEquals(
            listOf("N7109-trip"),
            timeChoicesForDay(passages, "Prague - Paris", "Zurich", "N7109").map { it.trip },
        )
    }

    @Test
    fun routeNumberBackfillRejectsAmbiguousPassages() {
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "109-trip",
                routeNumber = "109",
            ),
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "N7109-trip",
                routeNumber = "N7109",
            ),
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "16:40",
                trip = "later-N7109-trip",
                routeNumber = "N7109",
            ),
        )

        assertEquals(
            "",
            inferAlarmRouteNumber(passages, "Prague - Paris", "Zurich", "15:40"),
        )
        assertEquals(
            "109",
            inferAlarmRouteNumber(passages, "Prague - Paris", "Zurich", "15:40", routeNumber = "109"),
        )
        assertEquals(
            "N7109",
            inferAlarmRouteNumber(passages, "Prague - Paris", "Zurich", "16:40"),
        )
    }

    @Test
    fun editedTripUsesRouteNumberToDisambiguateSameLongName() {
        val original = WatchedDeparture(
            id = "prague",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Mannheim Hbf",
            lat = 49.47949,
            lon = 8.47037,
            line = "Prague - Paris",
            direction = "Zurich",
            plannedTime = "15:40",
            days = setOf(Calendar.FRIDAY),
            tripId = "old",
            routeNumber = "109",
        )
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "109-trip",
                routeNumber = "109",
            ),
            DepartureAlarmClient.Passage(
                line = "Prague - Paris",
                direction = "Zurich",
                time = "15:40",
                trip = "N7109-trip",
                routeNumber = "N7109",
            ),
        )

        assertEquals(
            "109-trip",
            editedTripId(original, Calendar.FRIDAY, "Prague - Paris", "Zurich", "15:40", passages, "", "109"),
        )
        assertEquals(
            "N7109-trip",
            editedTripId(original, Calendar.FRIDAY, "Prague - Paris", "Zurich", "15:40", passages, "", "N7109"),
        )
        assertEquals(
            "",
            editedTripId(original, Calendar.FRIDAY, "Prague - Paris", "Zurich", "15:40", emptyList(), "", "N7109"),
        )
    }

    @Test
    fun listFilterIsCaseInsensitiveAndKeepsOriginalIndices() {
        val items = listOf("ICE 43 (104)", "IC 20 (4, 70)", "ICE 22", "RE70")

        assertEquals(listOf(0, 2), filterItemIndices(items, "ice"))
        assertEquals(listOf(1), filterItemIndices(items, "ic 20"))
        assertEquals(items.indices.toList(), filterItemIndices(items, "  "))
    }

    @Test
    fun missingDirectionDoesNotFallBackToAnotherDirection() {
        val passages = listOf(passage("N22", "23:40", "Klausdorf Ritzebeker Weg"))

        assertTrue(passageTimesForDay(passages, "N22", "Kiel Rungholtplatz").isEmpty())
    }

    @Test
    fun incompleteSelectionDoesNotInventTimes() {
        val passages = listOf(passage("N22", "00:27", "Kiel Rungholtplatz"))

        assertTrue(passageTimesForDay(passages, "", "Kiel Rungholtplatz").isEmpty())
        assertTrue(passageTimesForDay(passages, "N22", "").isEmpty())
    }

    @Test
    fun editedTextClearsOnlyADifferentStopSelection() {
        assertFalse(stopSelectionNeedsClear("Kiel Rungholtplatz", " Kiel Rungholtplatz "))
        assertFalse(stopSelectionNeedsClear("Kiel Rungholtplatz", "kiel rungholtplatz"))
        assertFalse(stopSelectionNeedsClear(null, "Kiel An der Au"))

        assertTrue(stopSelectionNeedsClear("Kiel Rungholtplatz", "Kiel An der Au"))
        assertTrue(stopSelectionNeedsClear("Kiel Rungholtplatz", ""))
    }

    @Test
    fun catalogRetriesOnlyOneNetworkFailure() {
        assertTrue(shouldRetryCatalogRequest(0, "HTTP 502"))
        assertFalse(shouldRetryCatalogRequest(1, "HTTP 502"))
        assertFalse(shouldRetryCatalogRequest(0, null))
        assertFalse(shouldRetryCatalogRequest(0, ""))
    }

    @Test
    fun entryColorsAreBlackOutsideWindowAndStatusColoredInside() {
        assertEquals(Color.BLACK, colorForAlarmEntry(AlarmStatus.ON_TIME, false))
        assertEquals(Color.BLACK, colorForAlarmEntry(AlarmStatus.NONE, true))
        assertEquals(Color.GREEN, colorForAlarmEntry(AlarmStatus.ON_TIME, true))
        assertEquals(0xFFFFC107.toInt(), colorForAlarmEntry(AlarmStatus.MINOR, true))
        assertEquals(Color.RED, colorForAlarmEntry(AlarmStatus.SEVERE, true))
    }

    @Test
    fun sourceOptionsPutRegionalProviderThenDelfiGtfsAndNahsh() {
        assertEquals(
            listOf(
                Constants.ALARM_SOURCE_KVG,
                Constants.ALARM_SOURCE_DELFI,
                Constants.ALARM_SOURCE_GTFSDE,
                Constants.ALARM_SOURCE_NAHSH,
            ),
            alarmSourceOptions(Constants.ALARM_SOURCE_KVG).map { it.first },
        )
        assertEquals(
            listOf(
                Constants.ALARM_SOURCE_DELFI,
                Constants.ALARM_SOURCE_GTFSDE,
                Constants.ALARM_SOURCE_NAHSH,
            ),
            alarmSourceOptions("").map { it.first },
        )
    }

    @Test
    fun editPrefillRestoresStopDestinationAndTrip() {
        val original = WatchedDeparture(
            id = "alarm",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Kiel Schneiderkamp",
            stopId = "stop",
            lat = 54.35312,
            lon = 10.08899,
            line = "N22",
            direction = "Kiel Rungholtplatz",
            plannedTime = "18:27",
            days = setOf(4),
            tripId = "3344593",
            destination = "Kiel Hbf",
            destLat = 54.31499,
            destLon = 10.13198,
        )

        val stop = departureStopInfo(original)
        val destination = departureDestinationInfo(original)!!

        assertEquals("stop", stop.id)
        assertEquals("Kiel Schneiderkamp", stop.name)
        assertEquals(54.35312, stop.lat, 0.0)
        assertEquals(10.08899, stop.lon, 0.0)
        assertEquals("Kiel Hbf", destination.name)
        assertEquals(54.31499, destination.lat, 0.0)
        assertEquals(10.13198, destination.lon, 0.0)
        assertNull(departureDestinationInfo(original.copy(destLat = 0.0, destLon = 0.0)))
        assertEquals(
            "3344593",
            editedTripId(original, 4, "N22", "Kiel Rungholtplatz", "18:27", emptyList()),
        )
    }

    @Test
    fun editedTripPrefersCatalogAndDoesNotReuseOldTripForChangedTime() {
        val original = WatchedDeparture(
            id = "alarm",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Hamburg Hbf",
            lat = 53.55285,
            lon = 10.00716,
            line = "RE7",
            direction = "Kiel Hbf",
            plannedTime = "18:39",
            days = setOf(4),
            tripId = "935562",
        )
        val catalog = listOf(
            DepartureAlarmClient.Passage(
                line = "RE7",
                direction = "Kiel Hbf",
                time = "18:39",
                trip = "new-trip",
            ),
        )

        assertEquals(
            "new-trip",
            editedTripId(original, 4, "RE7", "Kiel Hbf", "18:39", catalog),
        )
        assertEquals(
            "",
            editedTripId(original, 4, "RE7", "Kiel Hbf", "18:40", emptyList()),
        )
        assertEquals(
            "",
            editedTripId(original, 5, "RE7", "Kiel Hbf", "18:39", emptyList()),
        )
    }

    @Test
    fun upsertAppendsNewAlarmsAndReplacesExistingInPlace() {
        val first = WatchedDeparture(
            id = "first",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Kiel Hbf",
            lat = 54.31499,
            lon = 10.13198,
            line = "RE7",
            direction = "Hamburg Hbf",
            plannedTime = "18:04",
            days = setOf(4),
        )
        val second = first.copy(id = "second", line = "N22")
        val replacement = first.copy(line = "RE70")

        assertEquals(
            listOf("first", "second"),
            upsertWatchedDepartures(listOf(first), listOf(second), null).map { it.id },
        )
        val replaced = upsertWatchedDepartures(listOf(first, second), listOf(replacement), "first")
        assertEquals(listOf("first", "second"), replaced.map { it.id })
        assertEquals("RE70", replaced.first().line)
        assertEquals(
            listOf("first", "second"),
            upsertWatchedDepartures(listOf(first), listOf(second), "missing").map { it.id },
        )
    }

    @Test
    fun dayLabelsUseTwoLocalizedLetters() {
        assertEquals("Fr", dayLabel(Calendar.FRIDAY, Locale.GERMAN))
        assertEquals("Fr", dayLabel(Calendar.FRIDAY, Locale.ENGLISH))
        assertEquals("Ve", dayLabel(Calendar.FRIDAY, Locale.FRENCH))
        assertEquals("Mo", dayLabel(Calendar.MONDAY, Locale.GERMAN))
        assertEquals("Th", dayLabel(Calendar.THURSDAY, Locale.ENGLISH))
        listOf(
            Calendar.MONDAY,
            Calendar.TUESDAY,
            Calendar.WEDNESDAY,
            Calendar.THURSDAY,
            Calendar.FRIDAY,
            Calendar.SATURDAY,
            Calendar.SUNDAY,
        ).forEach { day ->
            assertEquals(2, dayLabel(day, Locale.GERMAN).length)
            assertEquals(2, dayLabel(day, Locale.ENGLISH).length)
            assertEquals(2, dayLabel(day, Locale.FRENCH).length)
        }
        assertEquals("", dayLabel(0, Locale.GERMAN))
    }

    @Test
    fun journeyRolesHighlightOriginAndOnlyExplicitDestination() {
        val departure = WatchedDeparture(
            id = "journey",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Hamburg Hbf",
            lat = 53.55285,
            lon = 10.00716,
            line = "RE7",
            direction = "Berlin Hbf",
            plannedTime = "08:00",
            days = setOf(Calendar.MONDAY),
            destination = "Berlin Hbf",
            destLat = 52.52549,
            destLon = 13.36945,
        )
        val stops = listOf(
            DepartureAlarmClient.TripStop(0, "Hamburg Hauptbahnhof", 53.55285, 10.00716),
            DepartureAlarmClient.TripStop(1, "Zwischenhalt", 53.0, 11.0),
            DepartureAlarmClient.TripStop(2, "Berlin Hauptbahnhof", 52.52549, 13.36945),
        )

        assertEquals(
            listOf(JourneyStopRole.ORIGIN, JourneyStopRole.NONE, JourneyStopRole.DESTINATION),
            journeyStopRoles(stops, departure),
        )
        assertEquals(
            listOf(JourneyStopRole.ORIGIN, JourneyStopRole.NONE, JourneyStopRole.NONE),
            journeyStopRoles(stops, departure.copy(destLat = 0.0, destLon = 0.0)),
        )
    }

    @Test
    fun journeyStopTimeUsesArrivalAndDepartureWithoutDuplicateTimes() {
        assertEquals(
            "08:05 – 08:07",
            journeyStopTime(DepartureAlarmClient.TripStop(0, "A", 0.0, 0.0, "08:05", "08:07")),
        )
        assertEquals(
            "08:07",
            journeyStopTime(DepartureAlarmClient.TripStop(0, "A", 0.0, 0.0, "08:07", "08:07")),
        )
        assertEquals(
            "08:05",
            journeyStopTime(DepartureAlarmClient.TripStop(0, "A", 0.0, 0.0, "08:05", "")),
        )
        assertEquals(
            "01:36 +1 – 01:40 +1",
            journeyStopTime(DepartureAlarmClient.TripStop(0, "A", 0.0, 0.0, "25:36", "25:40")),
        )
        assertEquals(
            "01:40 +1",
            journeyStopTime(DepartureAlarmClient.TripStop(0, "A", 0.0, 0.0, "25:40", "01:40")),
        )
        assertEquals("23:59", journeyClockTime("23:59"))
        assertEquals("00:00 +1", journeyClockTime("24:00"))
        assertEquals("00:07 +1", journeyClockTime("24:07"))
        assertEquals("04:22 +1", journeyClockTime("28:22"))
    }

    @Test
    fun journeyFallbackMatchesDayLineDirectionTimeAndTrainNumber() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 26, 12, 0)
        }
        assertEquals("20261228", journeyDayParam(Calendar.MONDAY, now))
        val departure = WatchedDeparture(
            id = "fallback",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Hamburg Hbf",
            lat = 53.55285,
            lon = 10.00716,
            line = "IC 20",
            direction = "Hamburg Hbf",
            plannedTime = "17:04",
            days = setOf(Calendar.MONDAY),
            trainNumber = "000004",
        )
        val matching = DepartureAlarmClient.Passage(
            line = "IC 20",
            direction = "Hamburg Hbf",
            time = "17:04",
            trainNumber = "000004",
        )
        assertTrue(journeyPassageMatches(matching, departure))
        assertFalse(journeyPassageMatches(matching.copy(trainNumber = "000070"), departure))
        assertFalse(journeyPassageMatches(matching.copy(time = "17:05"), departure))
        assertTrue(journeyPassageMatches(matching.copy(routeNumber = "109"), departure.copy(routeNumber = "109")))
        assertFalse(journeyPassageMatches(matching.copy(routeNumber = "109"), departure.copy(routeNumber = "N7109")))
    }

    @Test
    fun nightSupplementRequiresConnectionAndCurrentDayButNoCatalogNightEntry() {
        assertTrue(shouldLoadNightSupplement("N22", "Klausdorf Ritzebeker Weg", false, 1, 1))
        assertTrue(shouldLoadNightSupplement("ICE 43", "Hamburg-Altona", false, 1, 1))
        assertFalse(shouldLoadNightSupplement("", "Klausdorf Ritzebeker Weg", false, 1, 1))
        assertFalse(shouldLoadNightSupplement("N22", "", false, 1, 1))
        assertFalse(shouldLoadNightSupplement("N22", "Klausdorf Ritzebeker Weg", true, 1, 1))
        assertFalse(shouldLoadNightSupplement("N22", "Klausdorf Ritzebeker Weg", false, 2, 1))
    }

    @Test
    fun nightTimeChoicesKeepAllDeparturesWithBlankTrainNumbers() {
        val passages = listOf(
            DepartureAlarmClient.Passage(
                line = "N22",
                direction = "Klausdorf Ritzebeker Weg",
                time = "23:40",
                trip = "3344582",
                routeNumber = "N22",
            ),
            DepartureAlarmClient.Passage(
                line = "N22",
                direction = "Klausdorf Ritzebeker Weg",
                time = "00:40",
                trip = "3344584",
                afterMidnight = true,
                routeNumber = "N22",
            ),
            DepartureAlarmClient.Passage(
                line = "N22",
                direction = "Klausdorf Ritzebeker Weg",
                time = "01:40",
                trip = "3344586",
                afterMidnight = true,
                routeNumber = "N22",
            ),
            DepartureAlarmClient.Passage(
                line = "N22",
                direction = "Klausdorf Ritzebeker Weg",
                time = "02:40",
                trip = "3344588",
                afterMidnight = true,
                routeNumber = "N22",
            ),
            DepartureAlarmClient.Passage(
                line = "N22",
                direction = "Klausdorf Ritzebeker Weg",
                time = "03:35",
                trip = "3344590",
                afterMidnight = true,
                routeNumber = "N22",
            ),
        )

        val choices = timeChoicesForDay(passages, "N22", "Klausdorf Ritzebeker Weg", "N22")

        assertEquals(listOf("00:40", "01:40", "02:40", "03:35", "23:40"), choices.map { it.time })
        assertEquals(listOf("3344584", "3344586", "3344588", "3344590", "3344582"), choices.map { it.trip })
        assertTrue(choices.all { it.trainNumber.isBlank() })
    }
}
