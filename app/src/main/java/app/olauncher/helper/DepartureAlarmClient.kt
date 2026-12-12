package app.olauncher.helper

import android.content.Context
import app.olauncher.data.AlarmStatus
import app.olauncher.data.BoardEntry
import app.olauncher.data.Constants
import app.olauncher.data.DepartureAlarmCodec
import app.olauncher.data.Prefs
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.evaluateDeparture
import app.olauncher.data.todayCalendarDay
import app.olauncher.data.worstStatus
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object DepartureAlarmClient {

    data class StopInfo(val id: String, val name: String, val lat: Double, val lon: Double)

    fun urlFor(source: String): String = when (source) {
        Constants.ALARM_SOURCE_GTFSDE -> Constants.ALARM_URL_GTFSDE
        else -> Constants.ALARM_URL_NAHSH
    }

    private fun getJson(url: String): JSONObject? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            requestMethod = "GET"
        }
        return try {
            if (connection.responseCode != 200) return null
            JSONObject(connection.inputStream.bufferedReader().readText())
        } catch (e: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Online stop search (EFA stopfinder, one request per query, nothing cached). */
    fun searchStopsOnline(query: String): List<StopInfo> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val json = getJson(Constants.ALARM_STOPFINDER_URL + java.net.URLEncoder.encode(needle, "UTF-8"))
            ?: return emptyList()
        val locations = json.optJSONArray("locations") ?: return emptyList()
        return (0 until locations.length()).mapNotNull { index ->
            val loc = locations.optJSONObject(index) ?: return@mapNotNull null
            val id = loc.optString("id")
            if (loc.optString("type").equals("stop", ignoreCase = true).not() && id.isBlank()) return@mapNotNull null
            StopInfo(
                id = loc.optString("id"),
                name = loc.optString("name"),
                lat = loc.optDouble("lat", Double.NaN),
                lon = loc.optDouble("lon", Double.NaN),
            )
        }.filter { it.name.isNotBlank() }.take(30)
    }

    data class Passage(val line: String, val direction: String, val time: String)

    /**
     * Online departures of a stop for a date (today when null), parsed tolerantly from
     * the EFA rapidJSON stopPassages response.
     */
    fun fetchPassages(stopId: String, date: String?): List<Passage> {
        if (stopId.isBlank()) return emptyList()
        var url = "${Constants.ALARM_PASSAGES_URL}?id=$stopId&max=500&mode=passage&outputFormat=rapidJSON"
        if (date != null) url += "&date=$date"
        val json = getJson(url) ?: return emptyList()
        val passages = findPassages(json) ?: return emptyList()
        return (0 until passages.length()).mapNotNull { index ->
            val p = passages.optJSONObject(index) ?: return@mapNotNull null
            val line = p.optJSONObject("line")?.optString("name")
                ?: p.optString("line").ifBlank { p.optString("route") }
            val direction = p.optString("direction").ifBlank { p.optJSONObject("destination")?.optString("name").orEmpty() }
            val time = p.optString("plannedTime").ifBlank {
                p.optString("time").ifBlank { p.optJSONObject("planned")?.optString("time").orEmpty() }
            }
            if (line.isBlank() || time.isBlank()) null else Passage(line, direction, time)
        }.distinct()
    }

    private fun findPassages(json: JSONObject): JSONArray? {
        val direct = json.optJSONObject("stopPassages")?.optJSONArray("passages")
            ?: json.optJSONObject("stopPassages")?.optJSONArray("departures")
            ?: json.optJSONArray("passages")
            ?: json.optJSONArray("departures")
        if (direct != null) return direct
        for (key in json.keys()) {
            val nested = json.optJSONObject(key)?.let { findPassages(it) }
            if (nested != null) return nested
        }
        return null
    }

    /** Live departure board of a stop; the timetable behind every picker list. */
    fun fetchBoard(source: String, lat: Double, lon: Double): List<BoardEntry> {
        val json = getJson(urlFor(source) + "?lat=$lat&lon=$lon") ?: return emptyList()
        val at = json.optJSONArray("at") ?: return emptyList()
        return (0 until at.length()).mapNotNull { index ->
            val entry = at.optJSONObject(index) ?: return@mapNotNull null
            BoardEntry(
                line = entry.optString("l"),
                delaySeconds = entry.optInt("d"),
                plannedTime = entry.optString("p"),
            )
        }
    }

    /** Refreshes the cached status of every watched departure that runs today. */
    fun refreshStatuses(context: Context): AlarmStatus {
        val prefs = Prefs(context)
        val watched = prefs.getWatchedDepartures()
        if (watched.isEmpty()) return AlarmStatus.NONE
        val today = todayCalendarDay()
        val bySource = watched.filter { it.runsOn(today) }.groupBy { it.source }
        val statuses = mutableListOf<AlarmStatus>()
        bySource.forEach { (source, group) ->
            val first = group.first()
            val board = fetchBoard(source, first.lat, first.lon)
            group.forEach { watchedDeparture ->
                statuses.add(
                    evaluateDeparture(board, watchedDeparture, horizonMinutes = prefs.alarmHorizonMinutes)
                )
            }
        }
        val worst = worstStatus(statuses)
        val cache = JSONObject()
        watched.forEach { cache.put(it.id, worst.name) }
        prefs.alarmStatusCache = cache.toString()
        return worst
    }
}
