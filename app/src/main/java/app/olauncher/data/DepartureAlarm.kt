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
)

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
) {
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

/**
 * Status of [watched] against the current [entries] of its departure board.
 * NONE when the departure is outside the horizon or already gone; SEVERE when
 * the planned departure is no longer on the board (cancelled) or heavily
 * delayed, MINOR for a slight delay, ON_TIME otherwise.
 */
fun evaluateDeparture(
    entries: List<BoardEntry>,
    watched: WatchedDeparture,
    nowMinutes: Int = currentMinutesNow(),
    horizonMinutes: Int = Constants.ALARM_DEFAULT_HORIZON_MINUTES,
): AlarmStatus {
    val planned = parseHhMm(watched.plannedTime) ?: return AlarmStatus.NONE
    if (planned - nowMinutes > horizonMinutes || planned < nowMinutes) return AlarmStatus.NONE
    val wantedLine = watched.line.replace(Regex("[^A-Za-z0-9]"), "").uppercase()
    fun lineOf(e: BoardEntry) = e.line.replace(Regex("[^A-Za-z0-9]"), "").uppercase()
    val candidates = entries.filter { lineOf(it) == wantedLine }
        .mapNotNull { e -> parseHhMm(e.plannedTime)?.let { t -> kotlin.math.abs(t - planned) to e } }
        .filter { (delta, _) -> delta <= 5 }
    val exact = candidates.firstOrNull { (delta, e) -> delta == 0 && tripMatches(watched.tripId, e.trip) }
        ?: candidates.firstOrNull { (delta, e) -> delta == 0 && dirMatches(watched.direction, e.direction) }
    val match = exact?.second ?: candidates
        .filter { (_, e) -> tripMatches(watched.tripId, e.trip) || dirMatches(watched.direction, e.direction) }
        .minByOrNull { (delta, _) -> delta }?.second
        ?: candidates.minByOrNull { (delta, _) -> delta }?.second
        ?: return AlarmStatus.SEVERE
    return when {
        match.delaySeconds <= Constants.ALARM_ON_TIME_SECONDS -> AlarmStatus.ON_TIME
        match.delaySeconds <= Constants.ALARM_MINOR_DELAY_SECONDS -> AlarmStatus.MINOR
        else -> AlarmStatus.SEVERE
    }
}

private fun tripMatches(want: String, have: String): Boolean =
    want.isNotBlank() && have.isNotBlank() && want == have

private fun dirMatches(want: String, have: String): Boolean {
    val a = want.lowercase().trim()
    val b = have.lowercase().trim()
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
                    days = days,
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
