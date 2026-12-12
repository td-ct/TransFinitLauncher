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
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object DepartureAlarmClient {

    data class StopInfo(val name: String, val lat: Double, val lon: Double)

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

    /**
     * Stop catalog of the KVG geoservice (the stop list CitySurfers uses), cached in
     * prefs for [Constants.ALARM_STOP_CACHE_HOURS]. Parsed defensively: GeoJSON-style
     * features with properties.name and geometry.coordinates [lon, lat].
     */
    fun fetchStopCatalog(context: Context): List<StopInfo> {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        if (prefs.alarmStopCache.isNotBlank() &&
            now - prefs.alarmStopCacheTime < Constants.ALARM_STOP_CACHE_HOURS * Constants.ONE_HOUR_IN_MILLIS
        ) {
            return parseStopCatalog(prefs.alarmStopCache)
        }
        val json = getJson(Constants.ALARM_STOP_CATALOG_URL) ?: return parseStopCatalog(prefs.alarmStopCache)
        val raw = json.toString()
        val parsed = parseStopCatalog(raw)
        if (parsed.isNotEmpty()) {
            prefs.alarmStopCache = raw
            prefs.alarmStopCacheTime = now
        }
        return parsed
    }

    private fun parseStopCatalog(raw: String): List<StopInfo> {
        if (raw.isBlank()) return emptyList()
        return try {
            val features = JSONObject(raw).optJSONArray("features") ?: return emptyList()
            (0 until features.length()).mapNotNull { index ->
                val feature = features.optJSONObject(index) ?: return@mapNotNull null
                val props = feature.optJSONObject("properties") ?: return@mapNotNull null
                val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
                if (coords.length() < 2) return@mapNotNull null
                StopInfo(
                    name = props.optString("name"),
                    lat = coords.optDouble(1),
                    lon = coords.optDouble(0),
                )
            }.filter { it.name.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun searchStops(catalog: List<StopInfo>, query: String): List<StopInfo> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return catalog.filter { it.name.lowercase().contains(needle) }
            .sortedBy { it.name.lowercase() }
            .take(30)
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
