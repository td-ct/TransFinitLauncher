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

    private var dbStopsCache: List<StopInfo>? = null

    private fun dbStops(context: Context): List<StopInfo> {
        if (dbStopsCache == null) {
            dbStopsCache = try {
                val raw = context.assets.open("db_stops.json").bufferedReader().readText()
                val array = JSONArray(raw)
                (0 until array.length()).map { index ->
                    val s = array.getJSONObject(index)
                    StopInfo(s.optString("sn"), s.optString("name"), s.optDouble("lat"), s.optDouble("lon"))
                }
            } catch (e: Exception) {
                emptyList()
            }
        }
        return dbStopsCache!!
    }

    /**
     * Online stop search: one request per query against the KVG geoservice stop AND
     * stopPoint lists, merged with the bundled DB station list (the geoservice lists
     * do not contain the DB stations), filtered client-side; nothing is cached.
     */
    fun searchStopsOnline(context: Context, query: String): List<StopInfo> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val all = dbStops(context).filter { it.name.lowercase().contains(needle) }.toMutableList()
        val byName = all.associateBy { it.name.lowercase() }.toMutableMap()
        for (url in listOf(Constants.ALARM_STOPS_URL, Constants.ALARM_STOPPOINTS_URL)) {
            val json = getJson(url) ?: continue
            for (key in listOf("stops", "stopPoints")) {
                val array = json.optJSONArray(key) ?: continue
                val isStopList = key == "stops"
                for (index in 0 until array.length()) {
                    val stop = array.optJSONObject(index) ?: continue
                    var name = stop.optString("name")
                    if (name.isBlank()) continue
                    name = name.replace(Regex("""[\\s\\u00A0]*\\([^)]*\\)[\\s\\u00A0]*$"""), "")
                    if (!name.lowercase().contains(needle)) continue
                    val entry = StopInfo(
                        id = stop.optString("shortName").ifBlank { stop.optString("id") },
                        name = name,
                        lat = normalizeCoord(stop.optDouble("latitude"), stop.optDouble("lat")),
                        lon = normalizeCoord(stop.optDouble("longitude"), stop.optDouble("lon")),
                    )
                    val key = name.lowercase().replace(Regex("[^a-zà-öø-ÿ]"), "")
                    val existing = byName[key]
                    if (existing == null || (isStopList && !existing.id.startsWith("DB:") && entry.id.isNotBlank()))
                        byName[key] = entry
                }
            }
        }
        return byName.values.sortedBy { it.name.lowercase() }.take(50)
    }

    data class Passage(val line: String, val direction: String, val time: String)

    /**
     * Planned (timetable) departures of the stop nearest to [lat]/[lon] for one day
     * (`day` as YYYYMMDD, today when null): the whole day via t=00:00&dur=1440.
     * Board endpoint of delfirouting.php, response deps[]: line, dir, dep (HH:MM).
     */
    fun fetchPlannedDepartures(lat: Double, lon: Double, day: String? = null): List<Passage> {
        if (lat == 0.0 && lon == 0.0) return emptyList()
        var url = "${Constants.ALARM_BOARD_URL}?dep=$lat,$lon&t=00:00&dur=1440&limit=200"
        if (day != null) url += "&day=$day"
        var result = parseBoard(getJson(url))
        if (result.isEmpty()) result = parseBoard(getJson(url.replace("dep=$lat,$lon", "dep=$lon,$lat")))
        return result
    }

    private fun parseBoard(json: JSONObject?): List<Passage> {
        if (json == null) return emptyList()
        val deps = json.optJSONArray("deps") ?: return emptyList()
        return (0 until deps.length()).mapNotNull { index ->
            val d = deps.optJSONObject(index) ?: return@mapNotNull null
            val line = d.optString("line")
            val time = normalizeHhMm(d.optString("dep"))
            if (line.isBlank() || time.isBlank()) null
            else Passage(line, d.optString("dir"), time)
        }.distinct().sortedBy { it.time }
    }

    /** KVG stopPassages fallback (POST stop=<shortName>): live-ish board of the stop. */
    fun fetchKvgPassages(stop: String): List<Passage> {
        if (stop.isBlank()) return emptyList()
        val body = "stop=" + java.net.URLEncoder.encode(stop, "UTF-8") + "&limit=500"
        val connection = (URL(Constants.ALARM_PASSAGES_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 15000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        return try {
            connection.outputStream.bufferedWriter().use { it.write(body) }
            if (connection.responseCode != 200) return emptyList()
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val combined = JSONArray()
            for (key in listOf("actual", "oldActual")) {
                val array = json.optJSONArray(key) ?: continue
                for (i in 0 until array.length()) combined.put(array.opt(i))
            }
            (0 until combined.length()).mapNotNull { index ->
                val d = combined.optJSONObject(index) ?: return@mapNotNull null
                val line = d.optString("patternText")
                val time = normalizeHhMm(d.optString("plannedTime"))
                if (line.isBlank() || time.isBlank()) null else Passage(line, d.optString("direction"), time)
            }.distinct().sortedBy { it.time }
        } catch (e: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeCoord(scaled: Double, plain: Double): Double {
        val value = if (scaled != 0.0) scaled / 3600000.0 else plain
        return if (kotlin.math.abs(value) < 1.0 && scaled != 0.0) scaled else value
    }

    private fun normalizeHhMm(value: String): String {
        val match = Regex("(\\d{1,2}:\\d{2})").find(value) ?: return ""
        return match.groupValues[1].padStart(5, '0')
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
