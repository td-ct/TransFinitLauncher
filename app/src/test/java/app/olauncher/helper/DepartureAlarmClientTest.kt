package app.olauncher.helper

import app.olauncher.data.AlarmStatus
import app.olauncher.data.Constants
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.departureStatusNowMinutes
import app.olauncher.data.evaluateDeparture
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DepartureAlarmClientTest {

    @Test
    fun kvgIdsComeFromLocalGeoserviceInsteadOfDelfiPlatformNumbers() {
        val stops = JSONArray().put(JSONObject().apply {
            put("shortName", "1564")
            put("latitude", 195678765)
            put("longitude", 36257583)
        })
        val points = JSONArray()
            .put(JSONObject().apply {
                put("stopPoint", "156401")
                put("latitude", 195678792)
                put("longitude", 36258018)
            })
            .put(JSONObject().apply {
                put("stopPoint", "156402")
                put("latitude", 195678738)
                put("longitude", 36257148)
            })
        val ids = DepartureAlarmClient.parseKvgStopIds(stops, points, 54.3552, 10.07154)
        assertEquals(listOf("1564"), ids.stops)
        assertEquals(listOf("156401", "156402"), ids.points)
        assertFalse(ids.stops.contains("48969"))
        assertFalse(ids.points.contains("305204"))
    }

    @Test
    fun kvgRegionalRoutesUseDisplayNamesAndBusRoutes() {
        val json = JSONObject().put("routes", JSONArray()
            .put(JSONObject().apply {
                put("name", "X30")
                put("shortName", "30")
                put("routeType", "bus")
            })
            .put(JSONObject().apply {
                put("name", "22")
                put("routeType", "bus")
            })
            .put(JSONObject().apply {
                put("name", "RE7")
                put("routeType", "rail")
            }))

        assertEquals(setOf("X30", "22"), DepartureAlarmClient.parseKvgRegionalLines(json))
    }

    @Test
    fun kvgBoardParsesDelayDirectionAndTripId() {
        val json = JSONObject().put("actual", JSONArray().put(JSONObject().apply {
            put("patternText", "22")
            put("plannedTime", "20:54")
            put("actualTime", "20:53")
            put("direction", "Schwentinental")
            put("tripId", "1610077840774826261")
            put("status", "PREDICTED")
        }))
        val entry = DepartureAlarmClient.parseKvgBoard(json).single()
        assertEquals("22", entry.line)
        assertEquals("20:54", entry.plannedTime)
        assertEquals(-60, entry.delaySeconds)
        assertEquals("Schwentinental", entry.direction)
        assertEquals("1610077840774826261", entry.trip)
        assertFalse(entry.cancelled)
    }

    @Test
    fun kvgBoardKeepsRecentlyDepartedEarlyTrip() {
        val json = JSONObject().put("old", JSONArray().put(JSONObject().apply {
            put("patternText", "22")
            put("plannedTime", "20:54")
            put("actualTime", "20:53")
            put("direction", "Schwentinental")
            put("tripId", "1610077840774826261")
            put("status", "DEPARTED")
        }))
        val entry = DepartureAlarmClient.parseKvgBoard(json).single()
        assertEquals(-60, entry.delaySeconds)
        assertFalse(entry.cancelled)
    }

    @Test
    fun kvgBoardKeepsExplicitCancellation() {
        val json = JSONObject().put("actual", JSONArray().put(JSONObject().apply {
            put("patternText", "22")
            put("plannedTime", "20:54")
            put("direction", "Schwentinental")
            put("tripId", "1610077840774826261")
            put("status", "CANCELLED")
        }))
        assertTrue(DepartureAlarmClient.parseKvgBoard(json).single().cancelled)
    }

    @Test
    fun kvgTripTerminalUsesFinalStopAcrossOldAndActualPassages() {
        val json = JSONObject()
            .put("old", JSONArray().put(JSONObject().apply {
                put("stop_seq_num", "1")
                put("stop", JSONObject().put("name", "Rungholtplatz"))
            }))
            .put("actual", JSONArray()
                .put(JSONObject().apply {
                    put("stop_seq_num", "36")
                    put("stop", JSONObject().put("name", "Klausdorf, Ritzebeker Weg"))
                })
                .put(JSONObject().apply {
                    put("stop_seq_num", "5")
                    put("stop", JSONObject().put("name", "An der Au"))
                }))
        assertEquals(
            "Klausdorf, Ritzebeker Weg",
            DepartureAlarmClient.parseKvgTripTerminal(json),
        )
    }

    @Test
    fun plannedBoardWindowsUsePreviousServiceDayForNightTrips() {
        val windows = DepartureAlarmClient.plannedBoardWindows("20261221")

        assertEquals(
            DepartureAlarmClient.PlannedBoardWindow("20261221", "00:00", 1440, false),
            windows[0],
        )
        assertEquals(
            DepartureAlarmClient.PlannedBoardWindow("20261220", "24:00", 360, true),
            windows[1],
        )
        assertEquals("20251231", DepartureAlarmClient.plannedBoardWindows("20260101")[1].day)
    }

    @Test
    fun liveBoardWindowsIncludePreviousServiceDayForNightTrips() {
        assertEquals(
            listOf(
                DepartureAlarmClient.PlannedBoardWindow("20261225", "00:00", 180, false),
                DepartureAlarmClient.PlannedBoardWindow("20261224", "24:00", 180, true),
            ),
            DepartureAlarmClient.delfiLiveBoardWindows("20261225", 1, 180),
        )
        assertEquals(
            listOf(DepartureAlarmClient.PlannedBoardWindow("20261225", "18:00", 180, false)),
            DepartureAlarmClient.delfiLiveBoardWindows("20261225", 18 * 60 + 4, 180),
        )
        assertEquals(
            "20251231",
            DepartureAlarmClient.delfiLiveBoardWindows("20260101", 1, 180)[1].day,
        )
    }

    @Test
    fun previousNightBoardMapsAfterMidnightTimesToCurrentDay() {
        val json = JSONObject().put("deps", JSONArray()
            .put(JSONObject().apply {
                put("line", "N22")
                put("depMin", 1467)
                put("dep", "24:27")
                put("dir", "Kiel Rungholtplatz")
                put("trip", "2957523")
            })
            .put(JSONObject().apply {
                put("line", "N22")
                put("depMin", 1702)
                put("dep", "28:22")
                put("dir", "Kiel Rungholtplatz")
                put("trip", "2957527")
            }))

        val passages = DepartureAlarmClient.parseBoard(json, afterMidnight = true)

        assertEquals(listOf("00:27", "04:22"), passages.map { it.time })
        assertEquals(listOf("2957523", "2957527"), passages.map { it.trip })
        assertTrue(passages.all { it.direction == "Kiel Rungholtplatz" })
        assertTrue(passages.all { it.afterMidnight })
    }

    @Test
    fun catalogMapsNightTripsToNextDayAndMarksThem() {
        val json = JSONObject().put("days", JSONArray()
            .put(JSONObject().put("day", "20261222").put("deps", JSONArray()
                .put(JSONObject().apply {
                    put("line", "N22")
                    put("depMin", 1420)
                    put("dir", "Klausdorf Ritzebeker Weg")
                    put("trip", "3344582")
                })
                .put(JSONObject().apply {
                    put("line", "N22")
                    put("depMin", 1480)
                    put("dir", "Klausdorf Ritzebeker Weg")
                    put("trip", "3344584")
                })))
            .put(JSONObject().put("day", "20261223").put("deps", JSONArray())))

        val days = DepartureAlarmClient.parseCatalogDays(json)

        assertEquals(listOf("23:40"), days.getValue("20261222").map { it.time })
        assertEquals(listOf("00:40"), days.getValue("20261223").map { it.time })
        assertFalse(days.getValue("20261222").single().afterMidnight)
        assertTrue(days.getValue("20261223").single().afterMidnight)
    }

    @Test
    fun currentDayBoardDropsTripsBelongingToTheNextDay() {
        val json = JSONObject().put("deps", JSONArray().put(JSONObject().apply {
            put("line", "N22")
            put("depMin", 1467)
            put("dep", "24:27")
            put("dir", "Kiel Rungholtplatz")
        }))

        assertTrue(DepartureAlarmClient.parseBoard(json, afterMidnight = false).isEmpty())
    }

    @Test
    fun directDestinationRequiresSameTripAndLaterSequenceOnSameDay() {
        fun passage(trip: String, seq: Int, time: String) = DepartureAlarmClient.Passage(
            line = "RE7",
            direction = "Hamburg Hbf",
            time = time,
            trip = trip,
            seq = seq,
        )
        val direct = passage("A", 1, "08:00")
        val wrongDirection = passage("B", 2, "09:00")
        val blankTrip = passage("", 1, "10:00")
        val otherDay = passage("C", 1, "11:00")
        val departure = mapOf("20261221" to listOf(direct, wrongDirection, blankTrip, otherDay))
        val destination = mapOf(
            "20261221" to listOf(passage("A", 2, "09:00"), passage("B", 1, "08:00")),
            "20261222" to listOf(passage("C", 2, "12:00")),
        )

        val result = DepartureAlarmClient.directPassagesToDestination(departure, destination)

        assertEquals(listOf(direct), result.getValue("20261221"))
    }

    @Test
    fun catalogFiltersEncodeDestinationAndLines() {
        assertEquals(
            "&destination=53.5,10.0&lines=RE+7,N22",
            DepartureAlarmClient.catalogFilters(53.5 to 10.0, listOf("RE 7", "N22")),
        )
        assertEquals("", DepartureAlarmClient.catalogFilters(null, emptyList()))
    }

    @Test
    fun catalogLineFilterUsesOnlyLinesFromFirstStation() {
        fun passage(line: String) = DepartureAlarmClient.Passage(
            line = line,
            direction = "Kiel Hauptbahnhof",
            time = "08:00",
        )
        val days = mapOf(
            "20261222" to listOf(passage("N22"), passage("22"), passage(" ")),
            "20261223" to listOf(passage("n22"), passage("RE7")),
        )

        assertEquals(
            listOf("22", "N22", "RE7"),
            DepartureAlarmClient.catalogLineFilter(days),
        )
    }

    @Test
    fun n42PreviousServiceDayMapsToNextDayWithoutInventingRealtime() {
        fun response(delay: Any?) = JSONObject().put("deps", JSONArray().put(JSONObject().apply {
            put("line", "N42")
            put("dir", "Kiel Rungholtplatz")
            put("dep", "24:01")
            put("depMin", 1441)
            put("trip", 3344479)
            put("dly", delay)
            put("depRT", if (delay == JSONObject.NULL) JSONObject.NULL else "24:01")
        }))
        val watched = WatchedDeparture(
            id = "n42",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Kiel Schneiderkamp",
            stopId = "de:01002:49230::1",
            lat = 54.35312,
            lon = 10.08899,
            line = "N42",
            direction = "Kiel Rungholtplatz",
            plannedTime = "00:01",
            days = setOf(Calendar.FRIDAY),
            tripId = "3344479",
        )
        val evaluationNow = departureStatusNowMinutes(
            watched,
            Calendar.THURSDAY,
            23 * 60 + 40,
            60,
        )!!

        val realtime = DepartureAlarmClient.parseDelfiLiveBoard(response(0), true).single()
        assertEquals("00:01", realtime.plannedTime)
        assertTrue(realtime.hasRealtime)
        assertEquals(
            AlarmStatus.ON_TIME,
            evaluateDeparture(listOf(realtime), watched, evaluationNow, 60),
        )

        val plannedOnly = DepartureAlarmClient.parseDelfiLiveBoard(
            response(JSONObject.NULL),
            true,
        ).single()
        assertEquals("00:01", plannedOnly.plannedTime)
        assertFalse(plannedOnly.hasRealtime)
        assertEquals(
            AlarmStatus.NONE,
            evaluateDeparture(listOf(plannedOnly), watched, evaluationNow, 60),
        )
    }

    @Test
    fun delfiLiveBoardMatchesRe7TripAndUsesRealtimeDelay() {
        val json = JSONObject().put("deps", JSONArray()
            .put(JSONObject().apply {
                put("line", "RE7")
                put("dir", "Hamburg Hbf")
                put("dep", "18:04")
                put("trip", 935196)
                put("dly", 0)
                put("depRT", "18:04")
            })
            .put(JSONObject().apply {
                put("line", "RE7")
                put("dir", "Kiel Hbf")
                put("dep", "18:55")
                put("trip", 935558)
                put("dly", 2)
                put("depRT", "18:57")
            })
            .put(JSONObject().apply {
                put("line", "RE7")
                put("dir", "Kiel Hbf")
                put("dep", "18:39")
                put("trip", 935562)
                put("dly", JSONObject.NULL)
                put("depRT", JSONObject.NULL)
            }))

        val board = DepartureAlarmClient.parseDelfiLiveBoard(json)

        assertEquals(3, board.size)
        assertEquals("935196", board[0].trip)
        assertEquals(0, board[0].delaySeconds)
        assertEquals("18:04", board[0].plannedTime)
        assertEquals(120, board[1].delaySeconds)
        assertFalse(board[2].hasRealtime)
        val watched = WatchedDeparture(
            id = "re7",
            source = Constants.ALARM_SOURCE_KVG,
            stopName = "Kiel Hbf (DB)",
            lat = 54.31499,
            lon = 10.13198,
            line = "RE7",
            direction = "Hamburg Hbf",
            plannedTime = "18:04",
            days = setOf(2),
            tripId = "935196",
        )
        assertEquals(
            AlarmStatus.ON_TIME,
            evaluateDeparture(board, watched, nowMinutes = 17 * 60 + 52),
        )
        val plannedOnly = watched.copy(
            direction = "Kiel Hbf",
            plannedTime = "18:39",
            tripId = "935562",
        )
        assertEquals(
            AlarmStatus.NONE,
            evaluateDeparture(board, plannedOnly, nowMinutes = 18 * 60 + 6),
        )
    }

    @Test
    fun catalogKeepsRouteLineAndReadsOptionalTrainNumber() {
        val json = JSONObject().put("days", JSONArray().put(JSONObject()
            .put("day", "20261226")
            .put("deps", JSONArray()
                .put(JSONObject().apply {
                    put("line", "ICE 43")
                    put("dir", "Hamburg-Altona")
                    put("dep", "17:33")
                    put("depMin", 1053)
                    put("trip", 1007555)
                    put("trainNumber", "000104")
                })
                .put(JSONObject().apply {
                    put("line", "IC 20")
                    put("dir", "Hamburg Hbf")
                    put("dep", "17:04")
                    put("depMin", 1024)
                    put("trip", 1012710)
                }))))

        val passages = DepartureAlarmClient.parseCatalogDays(json).getValue("20261226").associateBy { it.trip }

        assertEquals("ICE 43", passages.getValue("1007555").line)
        assertEquals("000104", passages.getValue("1007555").trainNumber)
        assertEquals("ICE 43 (104)", passages.getValue("1007555").displayLine)
        assertEquals("IC 20", passages.getValue("1012710").line)
        assertEquals("", passages.getValue("1012710").trainNumber)
        assertEquals("IC 20", passages.getValue("1012710").displayLine)
    }

    @Test
    fun catalogKeepsPublicRouteNumberSeparateFromLine() {
        val json = JSONObject().put("days", JSONArray().put(JSONObject()
            .put("day", "20261226")
            .put("deps", JSONArray()
                .put(JSONObject().apply {
                    put("line", "Frankfurt - Lyon")
                    put("routeNumber", "122")
                    put("dir", "Basel SBB")
                    put("dep", "09:20")
                    put("depMin", 560)
                    put("trip", 2807371)
                })
                .put(JSONObject().apply {
                    put("line", "ICE 43")
                    put("routeNumber", "43")
                    put("trainNumber", "000104")
                    put("dir", "Hamburg-Altona")
                    put("dep", "17:33")
                    put("depMin", 1053)
                    put("trip", 1007555)
                }))))

        val passages = DepartureAlarmClient.parseCatalogDays(json).getValue("20261226").associateBy { it.trip }
        val bus = passages.getValue("2807371")
        val rail = passages.getValue("1007555")

        assertEquals("Frankfurt - Lyon", bus.line)
        assertEquals("122", bus.routeNumber)
        assertEquals("122", bus.displayLine)
        assertEquals("ICE 43", rail.line)
        assertEquals("43", rail.routeNumber)
        assertEquals("ICE 43 (104)", rail.displayLine)
    }

    @Test
    fun liveBoardReadsOptionalRouteNumber() {
        val json = JSONObject().put("deps", JSONArray().put(JSONObject().apply {
            put("line", "Frankfurt - Lyon")
            put("routeNumber", "122")
            put("dir", "Basel SBB")
            put("dep", "09:20")
            put("depMin", 560)
            put("trip", 2807371)
            put("dly", JSONObject.NULL)
        }))

        val entry = DepartureAlarmClient.parseDelfiLiveBoard(json).single()

        assertEquals("122", entry.routeNumber)
        assertEquals("Frankfurt - Lyon", entry.line)
    }

    @Test
    fun stationSearchKeepsDistantHamburgStationsSeparate() {
        val airport = DepartureAlarmClient.StopInfo(
            id = "airport",
            name = "Hamburg Airport (Flughafen)",
            lat = 53.63235,
            lon = 10.00665,
        )
        val hbf = DepartureAlarmClient.StopInfo(
            id = "hbf",
            name = "Hamburg Hbf",
            lat = 53.55285,
            lon = 10.00716,
        )
        val altona = DepartureAlarmClient.StopInfo(
            id = "altona",
            name = "Hamburg-Altona",
            lat = 53.5527,
            lon = 9.93518,
        )

        val result = DepartureAlarmClient.mergeStations(
            listOf(airport, hbf, altona),
            sortByName = false,
        )

        assertEquals(listOf("airport", "hbf", "altona"), result.map { it.id })
        assertEquals(53.55285, result[1].lat, 0.0)
        assertEquals(10.00716, result[1].lon, 0.0)
    }

    @Test
    fun stationSearchStillMergesNearbyRelatedStationHalves() {
        val kiel = DepartureAlarmClient.StopInfo(
            id = "kiel",
            name = "Kiel Schneiderkamp",
            lat = 54.35312,
            lon = 10.08899,
        )
        val split = DepartureAlarmClient.StopInfo(
            id = "split",
            name = "Schneiderkamp",
            lat = 54.35294,
            lon = 10.08804,
        )

        val result = DepartureAlarmClient.mergeStations(listOf(kiel, split), sortByName = false)

        assertEquals(1, result.size)
        assertEquals("kiel", result.single().id)
    }

    @Test
    fun stationNamesNormalizeDbSuffixAndHauptbahnhof() {
        assertTrue(DepartureAlarmClient.sameStationName("Kiel Hbf (DB)", "Kiel Hbf"))
        assertTrue(DepartureAlarmClient.sameStationName("Kiel Hbf", "Kiel Hauptbahnhof"))
        assertTrue(DepartureAlarmClient.sameStationName("Hamburg Hbf", "Hamburg Hauptbahnhof"))
        assertFalse(DepartureAlarmClient.sameStationName("Hamburg Hbf", "HBF/Spitalerstraße"))
        assertFalse(DepartureAlarmClient.sameStationName("Kiel Hbf", "Kiel Hbf/Kaistraße"))
    }

    @Test
    fun tripStopsParseTimesAndSortBySequence() {
        val json = JSONObject().put("stops", JSONArray()
            .put(JSONObject().apply {
                put("seq", 2)
                put("name", "Hamburg Hbf")
                put("lat", 53.55285)
                put("lon", 10.00716)
                put("arr", "10:05")
                put("dep", "10:07")
            })
            .put(JSONObject().apply {
                put("seq", 1)
                put("name", "Kiel Hbf")
                put("lat", 54.31499)
                put("lon", 10.13198)
                put("arr", "08:00")
                put("dep", "08:00")
            }))

        val stops = DepartureAlarmClient.parseTripStops(json)

        assertEquals(listOf(1, 2), stops.map { it.seq })
        assertEquals("08:00", stops[0].arrival)
        assertEquals("08:00", stops[0].departure)
        assertEquals("10:05", stops[1].arrival)
        assertEquals("10:07", stops[1].departure)
    }

    @Test
    fun tripStopsNormalizeMissingCoordinates() {
        val json = JSONObject().put("stops", JSONArray().put(JSONObject().apply {
            put("seq", 1)
            put("name", "Ohne Koordinaten")
            put("lat", JSONObject.NULL)
            put("lon", JSONObject.NULL)
        }))

        val stop = DepartureAlarmClient.parseTripStops(json).single()

        assertEquals(0.0, stop.lat, 0.0)
        assertEquals(0.0, stop.lon, 0.0)
    }

    @Test
    fun statusFallbackKeepsOnlySelectedStationPlatforms() {
        val departure = WatchedDeparture(
            id = "re7",
            source = Constants.ALARM_SOURCE_DELFI,
            stopName = "Hamburg Hbf",
            stopId = "hbf",
            lat = 53.55285,
            lon = 10.00716,
            line = "RE7",
            direction = "Kiel Hbf",
            plannedTime = "18:39",
            days = setOf(4),
            tripId = "935562",
        )
        val hbf = DepartureAlarmClient.StopInfo(
            id = "hbf",
            name = "Hamburg Hbf",
            lat = 53.55285,
            lon = 10.00716,
            points = listOf(53.55274 to 10.00691),
            pointNrs = mapOf(134749L to (53.55281 to 10.00792)),
        )
        val other = DepartureAlarmClient.StopInfo(
            id = "other",
            name = "HBF/Kirchenallee",
            lat = 53.55363,
            lon = 10.00831,
        )

        val coordinates = DepartureAlarmClient.statusFallbackCoordinates(departure, listOf(other, hbf))

        assertEquals(
            listOf(
                53.55285 to 10.00716,
                53.55274 to 10.00691,
                53.55281 to 10.00792,
            ),
            coordinates,
        )
    }
}
