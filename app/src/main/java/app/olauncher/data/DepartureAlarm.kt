package app.olauncher.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class AlarmStatus { NONE, ON_TIME, MINOR, SEVERE }

data class BoardEntry(
    val line: String,
    val delaySeconds: Int,
    val plannedTime: String,
    val direction: String = "",
    val trip: String = "",
    val tripDirection: String = "",
    val cancelled: Boolean = false,
    val hasRealtime: Boolean = true,
    val routeNumber: String = "",
)

fun displayTrainNumber(trainNumber: String): String {
    val rawNumber = trainNumber.trim()
    return if (rawNumber.isNotEmpty() && rawNumber.all { it.isDigit() }) {
        rawNumber.trimStart('0').ifEmpty { "0" }
    } else {
        rawNumber
    }
}

fun alarmLineLabel(line: String, trainNumber: String, routeNumber: String = ""): String {
    val publicRoute = routeNumber.trim()
    val route = if (publicRoute.isNotEmpty() && !isRailLine(line)) publicRoute else line.trim()
    val number = displayTrainNumber(trainNumber)
    if (number.isEmpty()) return route
    if (route.isEmpty()) return number
    val compactRoute = route.replace(" ", "")
    val compactNumber = number.replace(" ", "")
    if (compactRoute.equals(compactNumber, ignoreCase = true)) return route
    val routeDigits = Regex("(\\d+)[A-Za-z]?$").find(compactRoute)?.groupValues?.get(1)
    val numberDigits = Regex("(\\d+)").find(compactNumber)?.groupValues?.get(1)
    if (routeDigits != null && numberDigits != null &&
        routeDigits.trimStart('0') == numberDigits.trimStart('0')
    ) return route
    return "$route ($number)"
}

fun formatServiceTime(value: String): String {
    val trimmed = value.trim()
    val totalMinutes = parseHhMm(trimmed) ?: return trimmed
    val dayOffset = totalMinutes / 1440
    val clock = "%02d:%02d".format((totalMinutes / 60) % 24, totalMinutes % 60)
    return if (dayOffset == 0) clock else "$clock +$dayOffset"
}

fun alarmTimeLabel(time: String, trainNumber: String): String {
    val number = displayTrainNumber(trainNumber)
    val formattedTime = formatServiceTime(time)
    return if (number.isEmpty()) formattedTime else "$formattedTime ($number)"
}

data class WatchedDeparture(
    val id: String,
    val source: String,
    val stopName: String,
    val stopId: String = "",
    val lat: Double,
    val lon: Double,
    val line: String,
    val direction: String,
    val plannedTime: String,
    val days: Set<Int>,
    val tripId: String = "",
    val destination: String = "",
    val destLat: Double = 0.0,
    val destLon: Double = 0.0,
    val trainNumber: String = "",
    val routeNumber: String = "",
) {
    val displayLine: String get() = alarmLineLabel(line, trainNumber, routeNumber)

    fun runsOn(calendarDay: Int): Boolean = days.contains(calendarDay)
}

fun parseHhMm(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val hours = parts[0].toIntOrNull() ?: return null
    val minutes = parts[1].toIntOrNull() ?: return null
    if (hours !in 0..47 || minutes !in 0..59) return null
    return hours * 60 + minutes
}

fun currentMinutesNow(): Int {
    val calendar = Calendar.getInstance()
    return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
}

fun todayCalendarDay(): Int = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)

internal fun departureRemainingMinutes(
    departure: WatchedDeparture,
    nowDay: Int,
    nowMinutes: Int,
): List<Int> {
    val planned = parseHhMm(departure.plannedTime) ?: return emptyList()
    return departure.days.flatMap { day ->
        val delta = (day - nowDay + 7) % 7
        listOf(
            delta * 1440 + planned - nowMinutes,
            (delta - 7) * 1440 + planned - nowMinutes,
        )
    }
}

internal fun departureStatusRemainingMinutes(
    departure: WatchedDeparture,
    nowDay: Int,
    nowMinutes: Int,
    horizonMinutes: Int,
): Int? {
    val remaining = departureRemainingMinutes(departure, nowDay, nowMinutes)
        .filter { it >= 0 }
        .minOrNull() ?: return null
    return remaining.takeIf { it <= horizonMinutes.coerceAtLeast(0) }
}

internal fun departureStatusNowMinutes(
    departure: WatchedDeparture,
    nowDay: Int,
    nowMinutes: Int,
    horizonMinutes: Int,
): Int? {
    val planned = parseHhMm(departure.plannedTime) ?: return null
    val remaining = departureStatusRemainingMinutes(departure, nowDay, nowMinutes, horizonMinutes)
        ?: return null
    return planned - remaining
}

internal fun isDepartureInObservationWindow(
    departure: WatchedDeparture,
    nowDay: Int,
    nowMinutes: Int,
    horizonMinutes: Int,
): Boolean = departureRemainingMinutes(departure, nowDay, nowMinutes)
    .any { it in 0..horizonMinutes.coerceAtLeast(0) }

enum class AlarmListGroup { UPCOMING, TRACKING, OTHER }

internal fun alarmListGroup(
    departure: WatchedDeparture,
    nowDay: Int,
    nowMinutes: Int,
    horizonMinutes: Int,
    graceMinutes: Int = Constants.ALARM_LIST_GRACE_MINUTES,
): AlarmListGroup {
    val grace = graceMinutes.coerceAtLeast(0)
    val remaining = departureRemainingMinutes(departure, nowDay, nowMinutes)
    return when {
        remaining.any { it in 0..horizonMinutes.coerceAtLeast(0) } -> AlarmListGroup.UPCOMING
        remaining.any { it in -grace until 0 } -> AlarmListGroup.TRACKING
        else -> AlarmListGroup.OTHER
    }
}

internal fun activeAlarmStatuses(
    departures: List<WatchedDeparture>,
    statuses: Map<String, AlarmStatus>,
    nowDay: Int,
    nowMinutes: Int,
    horizonMinutes: Int,
): List<AlarmStatus> = departures
    .filter { isDepartureInObservationWindow(it, nowDay, nowMinutes, horizonMinutes) }
    .mapNotNull { statuses[it.id] }
    .filter { it != AlarmStatus.NONE }
    .distinct()

internal fun nextDepartureMillis(departure: WatchedDeparture, now: Calendar): Long? {
    val planned = parseHhMm(departure.plannedTime) ?: return null
    val nowMillis = now.timeInMillis
    return departure.days.map { day ->
        val candidate = now.clone() as Calendar
        val delta = (day - now.get(Calendar.DAY_OF_WEEK) + 7) % 7
        candidate.add(Calendar.DAY_OF_YEAR, delta)
        candidate.set(Calendar.HOUR_OF_DAY, planned / 60)
        candidate.set(Calendar.MINUTE, planned % 60)
        candidate.set(Calendar.SECOND, 0)
        candidate.set(Calendar.MILLISECOND, 0)
        if (candidate.timeInMillis < nowMillis) candidate.add(Calendar.DAY_OF_YEAR, 7)
        candidate.timeInMillis
    }.minOrNull()
}

internal fun formatAlarmCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis.coerceAtLeast(0) + 999L) / 1000L
    val minutes = (totalSeconds / 60L).toString().padStart(2, '0')
    val seconds = (totalSeconds % 60L).toString().padStart(2, '0')
    return "$minutes min $seconds s"
}

internal fun alarmColorIndex(nowMillis: Long, intervalMillis: Long, colorCount: Int): Int {
    if (colorCount <= 0) return 0
    return ((nowMillis / intervalMillis.coerceAtLeast(1L)) % colorCount).toInt()
}

fun isRailLine(line: String): Boolean =
    Regex("^(ICE|ECE|IC|EC|RJ|TGV|THA|EN|NJ|RE|RB|IR|S|U)M?\\d*$").matches(line.uppercase().replace(Regex("\\s+"), ""))

internal fun alarmLineKey(line: String): String =
    line.trim().uppercase().replace(Regex("^BUS\\s+"), "").replace(Regex("[^A-Z0-9]"), "")

internal fun automaticSourceForLine(line: String, regionalSource: String): String =
    if (isRailLine(line)) Constants.ALARM_SOURCE_DELFI
    else regionalSource.ifBlank { Constants.ALARM_SOURCE_DELFI }

internal fun kvgSourceForLine(line: String, routes: Set<String>): String {
    val wanted = alarmLineKey(line)
    return if (wanted.isNotBlank() && routes.any { alarmLineKey(it) == wanted }) {
        Constants.ALARM_SOURCE_KVG
    } else {
        Constants.ALARM_SOURCE_DELFI
    }
}

/**
 * Status of [watched] against the current [entries] of its departure board.
 * NONE when the departure is outside the horizon, already gone, or cannot be
 * matched unambiguously; SEVERE for a cancellation or heavy delay.
 */
fun evaluateDeparture(
    entries: List<BoardEntry>,
    watched: WatchedDeparture,
    nowMinutes: Int = currentMinutesNow(),
    horizonMinutes: Int = Constants.ALARM_DEFAULT_HORIZON_MINUTES,
): AlarmStatus {
    val planned = parseHhMm(watched.plannedTime) ?: return AlarmStatus.NONE
    if (planned - nowMinutes > horizonMinutes || planned < nowMinutes) return AlarmStatus.NONE
    if (entries.isEmpty()) return AlarmStatus.NONE
    val candidates = departureCandidates(entries, watched, planned)
        .filter { it.second.hasRealtime || it.second.cancelled }
    if (candidates.isEmpty()) return AlarmStatus.NONE
    fun directionMatches(entry: BoardEntry) =
        dirMatches(watched.direction, entry.direction) || dirMatches(watched.direction, entry.tripDirection)
    val match = candidates.firstOrNull { (delta, entry) ->
        delta == 0 && tripMatches(watched.tripId, entry.trip)
    }?.second
        ?: candidates.firstOrNull { (_, entry) -> tripMatches(watched.tripId, entry.trip) }?.second
        ?: candidates.firstOrNull { (delta, entry) -> delta == 0 && directionMatches(entry) }?.second
        ?: candidates.filter { (_, entry) -> directionMatches(entry) }
            .minByOrNull { (delta, _) -> delta }?.second
        ?: run {
            val watchedHasIdentity = watched.tripId.isNotBlank() || watched.direction.isNotBlank()
            val entriesHaveIdentity = candidates.any { (_, entry) ->
                entry.trip.isNotBlank() || entry.direction.isNotBlank() || entry.tripDirection.isNotBlank()
            }
            if (watchedHasIdentity && entriesHaveIdentity) null
            else candidates.minByOrNull { (delta, _) -> delta }?.second
        }
        ?: return AlarmStatus.NONE
    if (match.cancelled) return AlarmStatus.SEVERE
    return when {
        match.delaySeconds <= Constants.ALARM_ON_TIME_SECONDS -> AlarmStatus.ON_TIME
        match.delaySeconds <= Constants.ALARM_MINOR_DELAY_SECONDS -> AlarmStatus.MINOR
        else -> AlarmStatus.SEVERE
    }
}

internal fun departureCandidates(
    entries: List<BoardEntry>,
    watched: WatchedDeparture,
    planned: Int,
): List<Pair<Int, BoardEntry>> {
    val wantedLine = watched.line.replace(Regex("[^A-Za-z0-9]"), "").uppercase()
    fun lineOf(entry: BoardEntry) = entry.line.replace(Regex("[^A-Za-z0-9]"), "").uppercase()
    val lineMatches = entries.filter { lineOf(it) == wantedLine }
    val wantedRoute = watched.routeNumber.trim()
    val routeMatches = if (wantedRoute.isEmpty()) {
        lineMatches
    } else {
        val exact = lineMatches.filter { it.routeNumber.trim() == wantedRoute }
        if (exact.isNotEmpty()) exact else lineMatches.filter { it.routeNumber.isBlank() }
    }
    return routeMatches
        .mapNotNull { entry -> parseHhMm(entry.plannedTime)?.let { time -> kotlin.math.abs(time - planned) to entry } }
        .filter { (delta, _) -> delta <= 5 }
}

private fun tripMatches(want: String, have: String): Boolean =
    want.isNotBlank() && have.isNotBlank() && want == have

private fun dirMatches(want: String, have: String): Boolean {
    fun normalize(value: String) = value.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
    val a = normalize(want)
    val b = normalize(have)
    if (a.isEmpty() || b.isEmpty()) return false
    return a.contains(b) || b.contains(a)
}

fun worstStatus(statuses: Collection<AlarmStatus>): AlarmStatus {
    var worst = AlarmStatus.NONE
    for (status in statuses) {
        if (status.ordinal > worst.ordinal) worst = status
    }
    return worst
}

fun alarmStatusCacheJson(statuses: Map<String, AlarmStatus>): String {
    val cache = JSONObject()
    statuses.forEach { (id, status) -> cache.put(id, status.name) }
    return cache.toString()
}

fun alarmStatusCacheMap(raw: String?): Map<String, AlarmStatus> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
        val json = JSONObject(raw)
        val result = mutableMapOf<String, AlarmStatus>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val status = runCatching { AlarmStatus.valueOf(json.optString(key)) }.getOrNull()
            if (status != null) result[key] = status
        }
        result
    } catch (e: Exception) {
        emptyMap()
    }
}

object DepartureAlarmCodec {

    private const val KEY_ID = "id"
    private const val KEY_SOURCE = "source"
    private const val KEY_STOP = "stop"
    private const val KEY_STOPID = "stopid"
    private const val KEY_LAT = "lat"
    private const val KEY_LON = "lon"
    private const val KEY_LINE = "line"
    private const val KEY_DIRECTION = "direction"
    private const val KEY_TIME = "time"
    private const val KEY_DAYS = "days"
    private const val KEY_TRIP = "trip"
    private const val KEY_DEST = "dest"
    private const val KEY_DEST_LAT = "destlat"
    private const val KEY_DEST_LON = "destlon"
    private const val KEY_TRAIN_NUMBER = "trainnumber"
    private const val KEY_ROUTE_NUMBER = "routenumber"

    fun encode(list: List<WatchedDeparture>): String {
        val array = JSONArray()
        list.forEach { watched ->
            array.put(JSONObject().apply {
                put(KEY_ID, watched.id)
                put(KEY_SOURCE, watched.source)
                put(KEY_STOP, watched.stopName)
                put(KEY_STOPID, watched.stopId)
                put(KEY_LAT, watched.lat)
                put(KEY_LON, watched.lon)
                put(KEY_LINE, watched.line)
                put(KEY_DIRECTION, watched.direction)
                put(KEY_TIME, watched.plannedTime)
                put(KEY_DAYS, JSONArray(watched.days.sorted()))
                if (watched.tripId.isNotBlank()) put(KEY_TRIP, watched.tripId)
                if (watched.destination.isNotBlank()) put(KEY_DEST, watched.destination)
                if (watched.destLat != 0.0) put(KEY_DEST_LAT, watched.destLat)
                if (watched.destLon != 0.0) put(KEY_DEST_LON, watched.destLon)
                if (watched.trainNumber.isNotBlank()) put(KEY_TRAIN_NUMBER, watched.trainNumber)
                if (watched.routeNumber.isNotBlank()) put(KEY_ROUTE_NUMBER, watched.routeNumber)
            })
        }
        return array.toString()
    }

    fun decode(raw: String?): List<WatchedDeparture> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val json = array.optJSONObject(index) ?: return@mapNotNull null
                val days = json.optJSONArray(KEY_DAYS)?.let { daysJson ->
                    (0 until daysJson.length()).mapNotNull { daysJson.optInt(it) }.toSet()
                } ?: emptySet()
                WatchedDeparture(
                    id = json.optString(KEY_ID),
                    source = json.optString(KEY_SOURCE),
                    stopName = json.optString(KEY_STOP),
                    stopId = json.optString(KEY_STOPID),
                    lat = json.optDouble(KEY_LAT),
                    lon = json.optDouble(KEY_LON),
                    line = json.optString(KEY_LINE),
                    direction = json.optString(KEY_DIRECTION),
                    plannedTime = json.optString(KEY_TIME),
                    tripId = json.optString(KEY_TRIP),
                    destination = json.optString(KEY_DEST),
                    destLat = json.optDouble(KEY_DEST_LAT, 0.0),
                    destLon = json.optDouble(KEY_DEST_LON, 0.0),
                    trainNumber = json.optString(KEY_TRAIN_NUMBER),
                    routeNumber = json.optString(KEY_ROUTE_NUMBER),
                    days = days,
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
