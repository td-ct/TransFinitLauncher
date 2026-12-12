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

    fun urlFor(source: String): String = when (source) {
        Constants.ALARM_SOURCE_GTFSDE -> Constants.ALARM_URL_GTFSDE
        else -> Constants.ALARM_URL_NAHSH
    }

    fun fetchBoard(source: String, lat: Double, lon: Double): List<BoardEntry> {
        val url = URL(urlFor(source) + "?lat=$lat&lon=$lon")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            requestMethod = "GET"
        }
        return try {
            if (connection.responseCode != 200) return emptyList()
            val body = connection.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val at = json.optJSONArray("at") ?: return emptyList()
            (0 until at.length()).mapNotNull { index ->
                val entry = at.optJSONObject(index) ?: return@mapNotNull null
                BoardEntry(
                    line = entry.optString("l"),
                    delaySeconds = entry.optInt("d"),
                    plannedTime = entry.optString("p"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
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
        prefs.alarmStatusCache = DepartureAlarmCodec.encodeStatuses(watched.map { it.id to worst })
        return worst
    }
}

private fun DepartureAlarmCodec.Companion.encodeStatuses(pairs: List<Pair<String, AlarmStatus>>): String {
    val json = JSONObject()
    pairs.forEach { (id, status) -> json.put(id, status.name) }
    return json.toString()
}
