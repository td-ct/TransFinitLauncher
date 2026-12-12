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

    /** Stop list of a schedule source, if the proxy offers one (`?stops=1`). */
    fun fetchStops(source: String): List<StopInfo> {
        val json = getJson(urlFor(source) + "?stops=1") ?: return emptyList()
        val array = json.optJSONArray("s") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val stop = array.optJSONObject(index) ?: return@mapNotNull null
            StopInfo(
                name = stop.optString("n"),
                lat = stop.optDouble("lat"),
                lon = stop.optDouble("lon"),
            )
        }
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
