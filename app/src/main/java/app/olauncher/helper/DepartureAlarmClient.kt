package app.olauncher.helper

import android.content.Context
import app.olauncher.data.AlarmStatus
import app.olauncher.data.BoardEntry
import app.olauncher.data.Constants
import app.olauncher.data.DepartureAlarmCodec
import app.olauncher.data.Prefs
import app.olauncher.data.WatchedDeparture
import app.olauncher.data.alarmLineLabel
import app.olauncher.data.alarmStatusCacheJson
import app.olauncher.data.alarmStatusCacheMap
import app.olauncher.data.currentMinutesNow
import app.olauncher.data.departureCandidates
import app.olauncher.data.departureStatusNowMinutes
import app.olauncher.data.departureStatusRemainingMinutes
import app.olauncher.data.evaluateDeparture
import app.olauncher.data.isRailLine
import app.olauncher.data.parseHhMm
import app.olauncher.data.todayCalendarDay
import app.olauncher.data.worstStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object DepartureAlarmClient {

    /** Ring buffer of the last routing requests WITH full (truncated) response bodies - shareable via settings. */
    val requestLog = ArrayDeque<String>()

    private fun logRequest(url: String, method: String, detail: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        synchronized(requestLog) {
            requestLog.addLast("$time $method $url\n$detail")
            while (requestLog.size > 100) requestLog.removeFirst()
        }
    }

    private fun responseDetail(code: Int, raw: String?): String {
        if (raw == null) return "HTTP $code (no body)"
        val body = raw.take(8000) + if (raw.length > 8000) "\n… [${raw.length} chars total]" else ""
        return "HTTP $code\n$body"
    }

    data class StopInfo(
        val id: String,
        val name: String,
        val lat: Double,
        val lon: Double,
        val points: List<Pair<Double, Double>> = emptyList(),
        val stopNr: Long = 0,
        val platformNrs: List<Long> = emptyList(),
        val platformNames: Map<Long, String> = emptyMap(),
        val pointNrs: Map<Long, Pair<Double, Double>> = emptyMap(),
    ) {
        fun allPoints(): List<Pair<Double, Double>> = (listOf(lat to lon) + points).distinct()
    }

    internal data class KvgStopIds(val stops: List<String>, val points: List<String>)

    internal fun coordinateDistanceMeters(
        firstLat: Double,
        firstLon: Double,
        secondLat: Double,
        secondLon: Double,
    ): Double {
        val meanLat = (firstLat + secondLat) / 2.0
        val dx = (firstLon - secondLon) * 111320.0 *
            kotlin.math.cos(Math.toRadians(meanLat))
        val dy = (firstLat - secondLat) * 111320.0
        return kotlin.math.hypot(dx, dy)
    }

    internal fun prioritizeStops(
        stops: List<StopInfo>,
        origin: Pair<Double, Double>?,
    ): List<StopInfo> {
        if (origin == null) return stops
        return stops.sortedBy {
            coordinateDistanceMeters(it.lat, it.lon, origin.first, origin.second)
        }
    }

    internal fun statusFallbackCoordinates(
        departure: WatchedDeparture,
        nearbyStops: List<StopInfo>,
    ): List<Pair<Double, Double>> {
        val stationPoints = nearbyStops.filter { stop ->
            (departure.stopId.isNotBlank() && stop.id == departure.stopId) ||
                sameStationName(stop.name, departure.stopName)
        }.flatMap { stop ->
            stop.allPoints() + stop.pointNrs.values
        }
        return (listOf(departure.lat to departure.lon) + stationPoints).distinct()
    }

    fun urlFor(source: String): String = when (source) {
        Constants.ALARM_SOURCE_GTFSDE -> Constants.ALARM_URL_GTFSDE
        Constants.ALARM_SOURCE_DELFI -> Constants.ALARM_BOARD_URL
        else -> Constants.ALARM_URL_NAHSH
    }

    /** Regional live provider for a stop, like CitySurfers' svcForCoords: KVG in Kiel, VBB in Berlin/Brandenburg. */
    fun regionSourceFor(lat: Double, lon: Double, stopId: String = ""): String {
        if (stopId.startsWith("de:01002")) return Constants.ALARM_SOURCE_KVG
        if (lat in 54.15..54.55 && lon in 9.85..10.45) return Constants.ALARM_SOURCE_KVG
        if (lat in 51.2..53.7 && lon in 11.1..14.9) return Constants.ALARM_SOURCE_VBB
        return ""
    }

    private fun getJson(url: String, connectMs: Int = 10000, readMs: Int = 12000): JSONObject? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectMs
            readTimeout = readMs
            requestMethod = "GET"
        }
        return try {
            val code = connection.responseCode
            val raw = if (code != 200) null else connection.inputStream.bufferedReader().readText()
            logRequest(url, "GET", responseDetail(code, raw))
            if (raw != null) JSONObject(raw) else null
        } catch (e: Exception) {
            logRequest(url, "GET", "error ${e.javaClass.simpleName}")
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun getJsonArray(url: String, connectMs: Int = 10000, readMs: Int = 12000): JSONArray? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectMs
            readTimeout = readMs
            requestMethod = "GET"
        }
        return try {
            val code = connection.responseCode
            val raw = if (code != 200) null else connection.inputStream.bufferedReader().readText()
            logRequest(url, "GET", responseDetail(code, raw))
            if (raw != null) JSONArray(raw) else null
        } catch (e: Exception) {
            logRequest(url, "GET", "error ${e.javaClass.simpleName}")
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun postJson(url: String, body: String, contentType: String = "application/json"): JSONObject? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 12000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", contentType)
        }
        return try {
            connection.outputStream.bufferedWriter().use { it.write(body) }
            val code = connection.responseCode
            val raw = if (code != 200) null else connection.inputStream.bufferedReader().readText()
            logRequest(url, "POST", responseDetail(code, raw))
            if (raw != null) JSONObject(raw) else null
        } catch (e: Exception) {
            logRequest(url, "POST", "error ${e.javaClass.simpleName}")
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

    private fun stopMergeKey(name: String): String =
        name.lowercase().replace(Regex("[^a-z\u00e0-\u00f6\u00f8-\u00ff]"), "")

    internal fun stationNameKey(name: String): String = name
        .replace(Regex("\\s*\\([^)]*\\)\\s*$"), "")
        .lowercase()
        .replace("hauptbahnhof", "hbf")
        .replace(Regex("[^a-z0-9\\u00e4\\u00f6\\u00fc\\u00df]"), "")

    internal fun sameStationName(a: String, b: String): Boolean =
        stationNameKey(a).isNotBlank() && stationNameKey(a) == stationNameKey(b)

    /** Bundled DB stations matching [query]; instant, no network. */
    fun searchStopsLocal(context: Context, query: String): List<StopInfo> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val stops = dbStops(context).filter { it.name.lowercase().contains(needle) }
        val origin = AlarmLocationCatalog.resolve(context, Prefs(context).alarmSearchLocation)
        return prioritizeStops(stops, origin)
    }

    /**
     * Nationwide stop search via the NAH.SH HAFAS gate (LocMatch, stations only),
     * as CitySurfers does for Fern-Stationen (e.g. Berlin). Needs >= 3 chars.
     */
    suspend fun searchStopsRemote(query: String): List<StopInfo> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        val body = JSONObject().apply {
            put("ver", "1.94")
            put("lang", "deu")
            put("ext", JSONObject.NULL)
            put("client", JSONObject().put("id", "NAHSH").put("type", "WEB")
                .put("name", "webapp").put("l", "vs_webapp"))
            put("auth", JSONObject().put("type", "AID").put("aid", "nahsh"))
            put("svcReqL", JSONArray().put(JSONObject()
                .put("meth", "LocMatch")
                .put("req", JSONObject().put("input", JSONObject()
                    .put("field", "S")
                    .put("loc", JSONObject().put("name", q).put("type", "S"))))))
        }
        val json = postJson(Constants.ALARM_HAFAS_GATE, body.toString()) ?: return emptyList()
        val res = json.optJSONArray("svcResL")?.optJSONObject(0)?.optJSONObject("res")
            ?: return emptyList()
        val locL = res.optJSONObject("match")?.optJSONArray("locL") ?: return emptyList()
        val knownExt = dbStopsCache
            ?.mapNotNull { it.id.removePrefix("DB:").takeIf(String::isNotEmpty) }?.toSet()
            ?: emptySet()
        val fold = Regex("[^a-z0-9\u00e4\u00f6\u00fc\u00df]")
        val qFold = q.lowercase().replace(fold, "")
        val out = mutableListOf<StopInfo>()
        val seen = mutableSetOf<String>()
        for (i in 0 until locL.length()) {
            val x = locL.optJSONObject(i) ?: continue
            if (x.optString("type") != "S") continue
            val lid = x.optString("lid")
            val ext = Regex("@L=(\\d+)").find(lid)?.groupValues?.get(1) ?: continue
            if (seen.contains(lid)) continue
            seen.add(lid)
            val crd = x.optJSONObject("crd") ?: continue
            val y = crd.optDouble("y")
            val xx = crd.optDouble("x")
            if (y == 0.0 || xx == 0.0) continue
            val name = x.optString("name").replace("\u2026", "").trim()
            if (name.isEmpty()) continue
            if (qFold.isNotEmpty() && name.lowercase().replace(fold, "").contains(qFold).not()) continue
            if (ext in knownExt) continue
            out.add(StopInfo(id = "RS:$ext", name = name, lat = y / 1e6, lon = xx / 1e6))
            if (out.size >= 10) break
        }
        return out
    }

    /**
     * Online stop search: the KVG geoservice stop AND stopPoint lists are queried
     * in parallel (one request each), plus the nationwide NAH.SH LocMatch for stops
     * outside Schleswig-Holstein, merged with the bundled DB station list (the
     * geoservice lists do not contain the DB stations), filtered client-side.
     */
    suspend fun searchStopsOnline(context: Context, query: String): List<StopInfo> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        val origin = AlarmLocationCatalog.resolve(context, Prefs(context).alarmSearchLocation)
        val viaCatalog = searchStopsCatalogQuery(needle)
        if (viaCatalog != null) {
            val grouped = mutableMapOf<String, MutableList<Pair<Boolean, StopInfo>>>()
            fun addEntry(isStopList: Boolean, entry: StopInfo) {
                grouped.getOrPut(stopMergeKey(entry.name)) { mutableListOf() }.add(isStopList to entry)
            }
            searchStopsLocal(context, query).forEach { addEntry(true, it) }
            viaCatalog.forEach { addEntry(false, it) }
            return prioritizeStops(
                mergeStations(grouped.values.map { mergeGroup(it) }, sortByName = false),
                origin,
            ).take(50)
        }
        val grouped = mutableMapOf<String, MutableList<Pair<Boolean, StopInfo>>>()
        fun addEntry(isStopList: Boolean, entry: StopInfo) {
            grouped.getOrPut(stopMergeKey(entry.name)) { mutableListOf() }.add(isStopList to entry)
        }
        searchStopsLocal(context, query).forEach { addEntry(true, it) }
        val collected = coroutineScope {
            (listOf(Constants.ALARM_STOPS_URL to true, Constants.ALARM_STOPPOINTS_URL to false)
                .map { (url, isStopList) ->
                    async {
                        val json = getJson(url) ?: return@async emptyList<Pair<Boolean, StopInfo>>()
                        val out = mutableListOf<Pair<Boolean, StopInfo>>()
                        for (key in listOf("stops", "stopPoints")) {
                            val array = json.optJSONArray(key) ?: continue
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
                                out.add(isStopList to entry)
                            }
                        }
                        out
                    }.await()
                } + listOf(async { searchStopsRemote(query).map { false to it } }.await()))
                .flatten()
        }
        collected.forEach { (isStopList, entry) -> addEntry(isStopList, entry) }
        return prioritizeStops(
            mergeStations(grouped.values.map { mergeGroup(it) }).sortedBy { it.name.lowercase() },
            origin,
        ).take(50)
    }

    private fun mergeGroup(entries: List<Pair<Boolean, StopInfo>>): StopInfo {
        val rep = entries.firstOrNull { it.second.id.startsWith("DB:") }?.second
            ?: entries.firstOrNull { it.first }?.second
            ?: entries.first().second
        val points = entries.flatMap { listOf(it.second.lat to it.second.lon) + it.second.points }
            .distinct()
            .sortedBy { kotlin.math.hypot(it.first - rep.lat, it.second - rep.lon) }
        val nrs = entries.flatMap { it.second.platformNrs + it.second.stopNr }.filter { it > 0 }.distinct()
        val names = entries.flatMap { it.second.platformNames.entries }.associate { it.key to it.value }
        val pn = entries.flatMap { it.second.pointNrs.entries }.associate { it.key to it.value }
        return rep.copy(points = points, platformNrs = nrs, platformNames = names, pointNrs = pn)
    }

    private fun namesRelated(a: String, b: String): Boolean {
        if (a.endsWith(b) || b.endsWith(a)) return true
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        if (shorter.length < 7) return false
        for (i in 0..shorter.length - 7)
            if (longer.contains(shorter.substring(i, i + 7))) return true
        return false
    }

    /** Merge split station entries (e.g. "Kiel Schneiderkamp" + "Schneiderkamp") that are close and name-related. */
    internal fun mergeStations(list: List<StopInfo>, sortByName: Boolean = true): List<StopInfo> {
        val merged = mutableListOf<StopInfo>()
        for (entry in if (sortByName) list.sortedBy { it.name.lowercase() } else list) {
            val key = stopMergeKey(entry.name)
            val existing = merged.firstOrNull { other ->
                val ok = stopMergeKey(other.name)
                key != ok && namesRelated(key, ok) &&
                    coordinateDistanceMeters(entry.lat, entry.lon, other.lat, other.lon) < 300
            }
            if (existing != null) {
                val i = merged.indexOf(existing)
                merged[i] = existing.copy(
                    name = if (entry.name.length < existing.name.length) entry.name else existing.name,
                    points = (existing.points + entry.points + listOf(entry.lat to entry.lon)).distinct(),
                    platformNrs = (existing.platformNrs + entry.platformNrs).distinct(),
                    platformNames = existing.platformNames + entry.platformNames,
                    pointNrs = existing.pointNrs + entry.pointNrs,
                )
            } else merged.add(entry)
        }
        return merged
    }

    /**
     * Nationwide stop search via the new delfirouting ?stopsearch= endpoint
     * (folded matching over the whole DELFI index, station objects with
     * platforms). Returns null when the endpoint failed (caller falls back
     * to the legacy KVG/HAFAS chain), an empty list when it answered ok.
     */
    suspend fun searchStopsCatalogQuery(query: String): List<StopInfo>? {
        if (query.trim().length < 2) return emptyList()
        val url = "${Constants.ALARM_BOARD_URL}?stopsearch=" +
            java.net.URLEncoder.encode(query.trim(), "UTF-8") + "&limit=50"
        val json = getJson(url) ?: return null
        if (!json.optBoolean("ok", true)) return null
        val out = mutableListOf<StopInfo>()
        for (key in listOf("exact", "similar")) {
            val arr = json.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(parseStation(o))
            }
        }
        val qFold = query.trim().lowercase().replace(Regex("[^a-z0-9\\u00e4\\u00f6\\u00fc\\u00df]"), "")
        return out.distinctBy { it.id + "|" + it.name }.sortedWith(
            compareBy<StopInfo>(
                { stopMergeKey(it.name).endsWith(qFold).not() },
                { stopMergeKey(it.name).length },
                { it.name.lowercase() },
            )
        )
    }

    /**
     * All stations/platforms within [r] metres of a point via ?stopnear= -
     * used to resolve every platform nr of a stop (e.g. a bundled DB station
     * that has no platform list of its own).
     */
    suspend fun searchStopsNear(lat: Double, lon: Double, r: Int = 600, limit: Int = 50): List<StopInfo> {
        val url = "${Constants.ALARM_BOARD_URL}?stopnear=$lat,$lon&r=$r&limit=$limit"
        val json = getJson(url) ?: return emptyList()
        if (!json.optBoolean("ok", true)) return emptyList()
        val arr = json.optJSONArray("stations") ?: return emptyList()
        val out = mutableListOf<StopInfo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(parseStation(o))
        }
        return out
    }

    private fun parseStation(o: JSONObject): StopInfo {
        val platforms = o.optJSONArray("platforms")
        val points = mutableListOf<Pair<Double, Double>>()
        val nrs = mutableListOf<Long>()
        val names = mutableMapOf<Long, String>()
        val pointNrs = mutableMapOf<Long, Pair<Double, Double>>()
        if (platforms != null) {
            for (i in 0 until platforms.length()) {
                val pl = platforms.optJSONObject(i) ?: continue
                val la = pl.optDouble("lat")
                val lo = pl.optDouble("lon")
                if (la != 0.0 && lo != 0.0) points.add(la to lo)
                val nr = pl.optLong("nr", 0)
                if (nr > 0) {
                    nrs.add(nr)
                    val pn = pl.optString("name")
                    if (pn.isNotBlank()) names[nr] = pn
                    if (la != 0.0 && lo != 0.0) pointNrs[nr] = la to lo
                }
            }
        }
        return StopInfo(
            id = o.optString("id"),
            name = o.optString("name"),
            lat = o.optDouble("lat"),
            lon = o.optDouble("lon"),
            points = points,
            stopNr = nrs.firstOrNull() ?: o.optString("id").toLongOrNull() ?: 0,
            platformNrs = nrs,
            platformNames = names,
            pointNrs = pointNrs,
        )
    }

    /**
     * Steig/Gleis labels (e.g. "A1", "C2", "6a") from the KVG geoservice stopPoints:
     * the parenthetical suffix of each stopPoint name is matched to the nearest DELFI
     * platform coordinate (pointNrs) within ~55 m.
     */
    suspend fun kvgPlatformLabels(
        lat: Double,
        lon: Double,
        pointNrs: Map<Long, Pair<Double, Double>>,
    ): Map<Long, String> {
        if (pointNrs.isEmpty() || lat == 0.0) return emptyMap()
        val dLat = 0.0016
        val dLon = 0.0028
        val bbox = "top=${((lat + dLat) * 3600000).toInt()}&bottom=${((lat - dLat) * 3600000).toInt()}" +
            "&left=${((lon - dLon) * 3600000).toInt()}&right=${((lon + dLon) * 3600000).toInt()}"
        val json = getJson("${Constants.ALARM_KVG_BASE}/geoserviceDispatcher/services/stopinfo/stopPoints?$bbox")
            ?: return emptyMap()
        val arr = json.optJSONArray("stopPoints") ?: return emptyMap()
        val points = mutableListOf<Triple<Double, Double, String>>()
        for (i in 0 until arr.length()) {
            val sp = arr.optJSONObject(i) ?: continue
            val la = normalizeCoord(sp.optDouble("latitude"), sp.optDouble("lat"))
            val lo = normalizeCoord(sp.optDouble("longitude"), sp.optDouble("lon"))
            val label = Regex("""\(([^)]+)\)\s*$""").find(sp.optString("name"))?.groupValues?.get(1)?.trim().orEmpty()
            if (label.isNotEmpty() && la != 0.0 && lo != 0.0) points.add(Triple(la, lo, label))
        }
        if (points.isEmpty()) return emptyMap()
        return pointNrs.mapNotNull { (nr, coord) ->
            val best = points.minByOrNull { kotlin.math.hypot(it.first - coord.first, it.second - coord.second) }
            if (best != null && kotlin.math.hypot(best.first - coord.first, best.second - coord.second) < 0.0005)
                nr to best.third else null
        }.toMap()
    }

    data class Passage(
        val line: String,
        val direction: String,
        val time: String,
        val platform: String = "",
        val trip: String = "",
        val seq: Int = -1,
        val afterMidnight: Boolean = false,
        val trainNumber: String = "",
        val routeNumber: String = "",
    ) {
        val displayLine: String get() = alarmLineLabel(line, trainNumber, routeNumber)
    }

    data class TripStop(
        val seq: Int,
        val name: String,
        val lat: Double,
        val lon: Double,
        val arrival: String = "",
        val departure: String = "",
    )

    internal fun parseTripStops(json: JSONObject): List<TripStop> {
        val arr = json.optJSONArray("stops") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            TripStop(
                seq = o.optInt("seq", -1),
                name = o.optString("name"),
                lat = o.optDouble("lat").let { if (it.isFinite()) it else 0.0 },
                lon = o.optDouble("lon").let { if (it.isFinite()) it else 0.0 },
                arrival = o.optString("arr"),
                departure = o.optString("dep"),
            )
        }.sortedBy { it.seq }
    }

    /** Full stop sequence (with coordinates) of one trip via ?trip=<id>. */
    suspend fun fetchTripStops(tripId: String): List<TripStop> {
        if (tripId.isBlank()) return emptyList()
        return try {
            val json = getJson("${Constants.ALARM_BOARD_URL}?trip=$tripId") ?: return emptyList()
            parseTripStops(json)
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    /**
     * Planned (timetable) departures of the stop nearest to [lat]/[lon] for one day
     * (`day` as YYYYMMDD, today when null): the whole day via t=00:00&dur=1440.
     * Board endpoint of delfirouting.php, response deps[]: line, dir, dep (HH:MM).
     */
    @Volatile
    var lastBoardError: String? = null

    internal data class PlannedBoardWindow(
        val day: String,
        val time: String,
        val durationMinutes: Int,
        val afterMidnight: Boolean,
    )

    internal fun previousServiceDay(effectiveDay: String): String = run {
        val c = java.util.Calendar.getInstance()
        c.set(
            effectiveDay.substring(0, 4).toInt(),
            effectiveDay.substring(4, 6).toInt() - 1,
            effectiveDay.substring(6, 8).toInt()
        )
        c.add(java.util.Calendar.DAY_OF_YEAR, -1)
        "%04d%02d%02d".format(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
    }

    internal fun plannedBoardWindows(effectiveDay: String): List<PlannedBoardWindow> =
        listOf(
            PlannedBoardWindow(effectiveDay, "00:00", 1440, false),
            PlannedBoardWindow(previousServiceDay(effectiveDay), "24:00", 360, true),
        )

    internal fun delfiLiveBoardWindows(
        effectiveDay: String,
        plannedMinutes: Int,
        durationMinutes: Int,
    ): List<PlannedBoardWindow> {
        val start = plannedMinutes / 180 * 180
        val current = PlannedBoardWindow(
            effectiveDay,
            "%02d:%02d".format(start / 60, start % 60),
            durationMinutes,
            false,
        )
        if (plannedMinutes >= 360) return listOf(current)
        val previousStart = 1440 + start
        return listOf(
            current,
            PlannedBoardWindow(
                previousServiceDay(effectiveDay),
                "%02d:%02d".format(previousStart / 60, previousStart % 60),
                durationMinutes,
                true,
            ),
        )
    }

    suspend fun fetchPlannedDepartures(
        lat: Double,
        lon: Double,
        day: String? = null,
        extraPoints: List<Pair<Double, Double>> = emptyList(),
    ): List<Passage> {
        lastBoardError = null
        if (lat == 0.0 && lon == 0.0) {
            lastBoardError = "no coordinates"
            return emptyList()
        }
        val effectiveDay = day ?: run {
            val c = java.util.Calendar.getInstance()
            "%04d%02d%02d".format(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
        }
        val dayParam = "&day=$effectiveDay"
        val requestWindows = plannedBoardWindows(effectiveDay)
        val coords = (listOf(lat to lon) + extraPoints).distinct().filter { (la, lo) ->
            la in 47.0..55.6 && lo in 5.8..15.2
        }
        if (coords.isEmpty()) {
            lastBoardError = "invalid coordinates"
            return emptyList()
        }
        val windows = coroutineScope {
            coords.flatMap { (la, lo) ->
                requestWindows.map { window ->
                    val url = "${Constants.ALARM_BOARD_URL}?dep=$la,$lo&t=${window.time}" +
                        "&dur=${window.durationMinutes}&limit=200&day=${window.day}&trainNumbers=1&routeNumbers=1"
                    async {
                        val json = getJson(url)
                        if (json != null && json.optBoolean("ok", true) == false)
                            lastBoardError = json.optString("msg").ifBlank { json.optString("code") }
                        parseBoard(json, window.afterMidnight)
                    }
                }
            }.awaitAll()
        }.flatten()
        val result = windows.toMutableList()
        if (result.isEmpty()) {
            val swapped = getJson("${Constants.ALARM_BOARD_URL}?dep=$lon,$lat&t=00:00&dur=1440&limit=200$dayParam&trainNumbers=1&routeNumbers=1")
            result.addAll(parseBoard(swapped))
        }
        return result.distinct()
    }

    suspend fun fetchPreviousNightDepartures(
        lat: Double,
        lon: Double,
        day: String,
        extraPoints: List<Pair<Double, Double>> = emptyList(),
    ): List<Passage> {
        lastBoardError = null
        val window = plannedBoardWindows(day).last()
        val coords = (listOf(lat to lon) + extraPoints).distinct().filter { (la, lo) ->
            la in 47.0..55.6 && lo in 5.8..15.2
        }
        if (coords.isEmpty()) {
            lastBoardError = "invalid coordinates"
            return emptyList()
        }
        return coroutineScope {
            coords.map { (la, lo) ->
                async {
                    val url = "${Constants.ALARM_BOARD_URL}?dep=$la,$lo&t=${window.time}" +
                        "&dur=${window.durationMinutes}&limit=200&day=${window.day}&trainNumbers=1&routeNumbers=1"
                    val json = getJson(url)
                    if (json == null) {
                        lastBoardError = "catalog failed"
                    } else if (json.optBoolean("ok", true) == false) {
                        lastBoardError = json.optString("msg").ifBlank { json.optString("code") }
                    }
                    parseBoard(json, true)
                }
            }.awaitAll()
        }.flatten().distinct()
    }

    data class CatalogResult(
        val days: Map<String, List<Passage>>,
        val destinationFiltered: Boolean = false,
        val error: String? = null,
    )

    internal fun catalogLineFilter(days: Map<String, List<Passage>>): List<String> =
        days.values.flatten().map { it.line.trim() }.filter { it.isNotBlank() }
            .distinctBy { it.uppercase() }.sortedBy { it.lowercase() }

    internal fun directPassagesToDestination(
        departure: Map<String, List<Passage>>,
        destination: Map<String, List<Passage>>,
    ): Map<String, List<Passage>> = departure.mapValues { (day, passages) ->
        val destinationByTrip = destination[day].orEmpty()
            .filter { it.trip.isNotBlank() }
            .groupBy { it.trip }
        passages.filter { passage ->
            passage.trip.isNotBlank() && destinationByTrip[passage.trip]
                ?.any { it.seq > passage.seq } == true
        }
    }

    internal fun catalogFilters(
        destination: Pair<Double, Double>?,
        lines: List<String>,
    ): String {
        val destinationPart = destination?.let { "&destination=${it.first},${it.second}" }.orEmpty()
        val linesPart = lines.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { selected ->
            "&lines=" + selected.joinToString(",") {
                java.net.URLEncoder.encode(it.trim(), "UTF-8")
            }
        }.orEmpty()
        return destinationPart + linesPart
    }

    /**
     * Whole-week planned timetable of a stop in ONE request via the new
     * ?stopcatalog / ?stopnr endpoint (days are consecutive calendar days from
     * today; post-midnight departures depMin>=1440 are mapped onto the next day).
     * Returns day(YYYYMMDD) -> passages, empty map on failure.
     */
    suspend fun fetchStopCatalog(
        lat: Double,
        lon: Double,
        stopNr: Long = 0,
        platformNrs: List<Long> = emptyList(),
        days: Int = 7,
        platformNames: Map<Long, String> = emptyMap(),
        pointNrs: Map<Long, Pair<Double, Double>> = emptyMap(),
        stationCenters: List<Pair<Double, Double>> = emptyList(),
        destination: Pair<Double, Double>? = null,
        lines: List<String> = emptyList(),
    ): CatalogResult {
        lastBoardError = null
        if (lat == 0.0 && lon == 0.0) {
            lastBoardError = "no coordinates"
            return CatalogResult(emptyMap(), error = lastBoardError)
        }
        val nameByNr = platformNames.toMutableMap().apply {
            pointNrs.keys.forEach { nr -> if (!containsKey(nr)) put(nr, nr.toString()) }
        }
        fun mergeInto(out: MutableMap<String, MutableList<Passage>>, map: Map<String, List<Passage>>) {
            map.forEach { (day, passages) -> out.getOrPut(day) { mutableListOf() }.addAll(passages) }
        }
        fun finish(out: MutableMap<String, MutableList<Passage>>) =
            out.mapValues { it.value.distinct().sortedBy { p -> p.time } }
        // delfirouting v0.2.24+: ONE coordinate query per station center aggregates ALL
        // platforms of that station (stop.platforms[], per-dep stop_nr/stop_name).
        // At big stations (Kiel Hbf) train and bus halves are separate parent stations,
        // so every station center found via ?stopnear=250m gets its own request.
        val centers = (listOf(lat to lon) + stationCenters)
            .filter { (la, lo) -> la != 0.0 || lo != 0.0 }.distinct().take(8)
        val out = mutableMapOf<String, MutableList<Passage>>()
        val filters = catalogFilters(destination, lines)
        var anyAggregated = false
        var destinationFiltered = destination != null
        for ((cla, clo) in centers) {
            val json = getJson(
                "${Constants.ALARM_BOARD_URL}?stopcatalog=$cla,$clo&days=$days$filters&trainNumbers=1&routeNumbers=1"
            )
            if (json == null) {
                lastBoardError = "catalog failed"
                return CatalogResult(finish(out), false, lastBoardError)
            }
            if (json.optBoolean("ok", true) == false) {
                lastBoardError = json.optString("msg").ifBlank { json.optString("code") }
                return CatalogResult(finish(out), false, lastBoardError)
            }
            if (destination != null && !json.optBoolean("destinationFiltered", false)) {
                destinationFiltered = false
            }
            if (json.optJSONObject("stop")?.optJSONArray("platforms") != null) anyAggregated = true
            mergeInto(out, parseCatalogDays(json, nameByNr))
        }
        if (anyAggregated) return CatalogResult(finish(out), destinationFiltered)
        // legacy server without platform aggregation: one query per platform coordinate
        val nrs = (listOf(stopNr) + platformNrs).filter { it > 0 }.distinct()
        val entries = nrs.mapNotNull { nr ->
            val coord = pointNrs[nr] ?: (if (nr == stopNr) lat to lon else null)
            coord?.let { "stopcatalog=${it.first},${it.second}" to (platformNames[nr] ?: nr.toString()) }
        }.distinctBy { it.first }
        var legacyError: String? = null
        val results = coroutineScope {
            entries.map { (entry, label) ->
                async {
                    val json = getJson("${Constants.ALARM_BOARD_URL}?$entry&days=$days$filters&trainNumbers=1&routeNumbers=1")
                    if (json == null || json.optBoolean("ok", true) == false) {
                        lastBoardError = json?.optString("msg")?.ifBlank { json.optString("code") } ?: "catalog failed"
                        legacyError = lastBoardError
                        emptyMap()
                    } else {
                        parseCatalogDays(json, nameByNr).mapValues { (_, ps) ->
                            ps.map { it.copy(platform = it.platform.ifBlank { label }) }
                        }
                    }
                }
            }.awaitAll()
        }
        results.forEach { mergeInto(out, it) }
        return CatalogResult(finish(out), destinationFiltered, legacyError)
    }

    internal fun parseCatalogDays(json: JSONObject, nameByNr: Map<Long, String> = emptyMap()): Map<String, List<Passage>> {
        val daysArr = json.optJSONArray("days") ?: return emptyMap()
        val out = mutableMapOf<String, MutableList<Passage>>()
        for (i in 0 until daysArr.length()) {
            val d = daysArr.optJSONObject(i) ?: continue
            val day = d.optString("day")
            if (day.length != 8) continue
            val deps = d.optJSONArray("deps") ?: continue
            for (j in 0 until deps.length()) {
                val e = deps.optJSONObject(j) ?: continue
                val depMin = e.optInt("depMin", -1)
                if (depMin >= 1440) {
                    if (i + 1 >= daysArr.length()) continue
                    val nextDay = daysArr.optJSONObject(i + 1)?.optString("day") ?: continue
                    if (nextDay.length != 8) continue
                    val p = parsePassage(e, true, nameByNr) ?: continue
                    out.getOrPut(nextDay) { mutableListOf() }.add(p)
                } else {
                    val p = parsePassage(e, false, nameByNr) ?: continue
                    out.getOrPut(day) { mutableListOf() }.add(p)
                }
            }
        }
        return out.mapValues { it.value.distinct().sortedBy { p -> p.time } }
    }

    private fun parsePassage(d: JSONObject, afterMidnight: Boolean, nameByNr: Map<Long, String> = emptyMap()): Passage? {
        val line = d.optString("line")
        val depMin = d.optInt("depMin", -1)
        val time = when {
            afterMidnight && depMin >= 1440 ->
                "%02d:%02d".format((depMin - 1440) / 60, (depMin - 1440) % 60)
            depMin >= 0 -> "%02d:%02d".format(depMin / 60, depMin % 60)
            else -> normalizeHhMm(d.optString("dep"))
        }
        if (line.isBlank() || time.isBlank()) return null
        val stopNr = d.optLong("stop_nr", 0)
        val platform = if (stopNr > 0) nameByNr[stopNr]?.takeIf { it.isNotBlank() } ?: "" else ""
        return Passage(
            line = line,
            direction = d.optString("dir"),
            time = time,
            platform = platform,
            trip = d.optString("trip"),
            seq = d.optInt("seq", -1),
            afterMidnight = afterMidnight,
            trainNumber = d.optString("trainNumber"),
            routeNumber = d.optString("routeNumber"),
        )
    }

    internal fun parseBoard(json: JSONObject?, afterMidnight: Boolean = false): List<Passage> {
        if (json == null) return emptyList()
        val deps = json.optJSONArray("deps") ?: return emptyList()
        return (0 until deps.length()).mapNotNull { index ->
            val d = deps.optJSONObject(index) ?: return@mapNotNull null
            if (!afterMidnight && d.optInt("depMin", -1) >= 1440) return@mapNotNull null
            parsePassage(d, afterMidnight)
        }.distinct().sortedBy { it.time }
    }


    private fun normalizeCoord(a: Double, b: Double): Double {
        fun norm(v: Double): Double =
            if (v != 0.0 && kotlin.math.abs(v) > 180.0) v / 3600000.0 else v
        val na = norm(a)
        val nb = norm(b)
        return when {
            na in -90.0..90.0 && na != 0.0 -> na
            nb in -90.0..90.0 && nb != 0.0 -> nb
            na != 0.0 -> na
            else -> nb
        }
    }

    private fun normalizeHhMm(value: String): String {
        val match = Regex("(\\d{1,2}:\\d{2})").find(value) ?: return ""
        return match.groupValues[1].padStart(5, '0')
    }

    private fun parseHhMmSafe(value: String): Int? {
        val match = Regex("(\\d{1,2}):(\\d{2})").find(value) ?: return null
        return match.groupValues[1].toIntOrNull()?.times(60)?.plus(match.groupValues[2].toIntOrNull() ?: 0)
    }

    /** Live departure board of a stop; the timetable behind every picker list. */
    suspend fun fetchBoard(
        source: String,
        lat: Double,
        lon: Double,
        stopId: String = "",
        durationMinutes: Int = 180,
    ): List<BoardEntry> {
        if (source == Constants.ALARM_SOURCE_KVG) return fetchKvgBoard(lat, lon, stopId)
        if (source == Constants.ALARM_SOURCE_VBB) return fetchVbbBoard(lat, lon)
        if (source == Constants.ALARM_SOURCE_DELFI) {
            val now = java.util.Calendar.getInstance()
            val day = "%04d%02d%02d".format(
                now.get(java.util.Calendar.YEAR),
                now.get(java.util.Calendar.MONTH) + 1,
                now.get(java.util.Calendar.DAY_OF_MONTH),
            )
            val start = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
            return fetchDelfiLiveBoard(lat, lon, day, start, durationMinutes)
        }
        val json = getJson(urlFor(source) + "?lat=$lat&lon=$lon") ?: return emptyList()
        val at = json.optJSONArray("at") ?: return emptyList()
        return (0 until at.length()).mapNotNull { index ->
            val entry = at.optJSONObject(index) ?: return@mapNotNull null
            BoardEntry(
                line = entry.optString("l"),
                delaySeconds = entry.optInt("d"),
                plannedTime = entry.optString("p"),
                direction = entry.optString("dir", entry.optString("direction")),
                trip = entry.optString("trip", entry.optString("t")),
                tripDirection = entry.optString("tripDir", entry.optString("terminal")),
                cancelled = entry.optBoolean("cancelled", entry.optBoolean("c", false)) ||
                    entry.optString("status").contains("cancel", ignoreCase = true),
            )
        }
    }

    internal fun parseDelfiLiveBoard(
        json: JSONObject?,
        afterMidnight: Boolean = false,
    ): List<BoardEntry> {
        if (json == null) return emptyList()
        val deps = json.optJSONArray("deps") ?: return emptyList()
        return (0 until deps.length()).mapNotNull { index ->
            val departure = deps.optJSONObject(index) ?: return@mapNotNull null
            val rawPlanned = normalizeHhMm(departure.optString("dep"))
            if (rawPlanned.isBlank()) return@mapNotNull null
            val plannedMinutes = parseHhMmSafe(rawPlanned)
            val normalizedMinutes = if (afterMidnight) {
                when {
                    departure.optInt("depMin", -1) >= 1440 -> departure.optInt("depMin") - 1440
                    plannedMinutes != null && plannedMinutes >= 1440 -> plannedMinutes - 1440
                    else -> null
                }
            } else {
                null
            }
            val planned = normalizedMinutes?.let {
                "%02d:%02d".format(it / 60, it % 60)
            } ?: rawPlanned
            val direction = departure.optString("dir")
            val hasRealtime = departure.has("dly") && !departure.isNull("dly")
            BoardEntry(
                line = departure.optString("line"),
                delaySeconds = if (hasRealtime) departure.optInt("dly") * 60 else 0,
                plannedTime = planned,
                direction = direction,
                trip = departure.optString("trip"),
                tripDirection = direction,
                cancelled = departure.optBoolean("cancelled", false) ||
                    departure.optString("status").contains("cancel", ignoreCase = true),
                hasRealtime = hasRealtime,
                routeNumber = departure.optString("routeNumber"),
            )
        }.distinct()
    }

    private suspend fun fetchDelfiLiveBoard(
        lat: Double,
        lon: Double,
        day: String,
        startMinutes: Int,
        durationMinutes: Int = 180,
        afterMidnight: Boolean = false,
    ): List<BoardEntry> {
        val start = startMinutes.coerceIn(0, 47 * 60)
        val time = "%02d:%02d".format(start / 60, start % 60)
        val json = getJson(
            "${Constants.ALARM_BOARD_URL}?dep=$lat,$lon&t=$time&dur=$durationMinutes" +
                "&limit=200&day=$day&routeNumbers=1"
        )
        return parseDelfiLiveBoard(json, afterMidnight)
    }

    private val kvgStopIdsCache = java.util.concurrent.ConcurrentHashMap<String, KvgStopIds>()
    private val kvgRegionalLinesCache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    internal fun parseKvgStopIds(
        stops: JSONArray?,
        stopPoints: JSONArray?,
        lat: Double,
        lon: Double,
    ): KvgStopIds {
        fun near(objectLat: Double, objectLon: Double): Boolean {
            if (objectLat == 0.0 || objectLon == 0.0) return false
            val dx = (objectLon - lon) * 111320.0 * kotlin.math.cos(Math.toRadians(lat))
            val dy = (objectLat - lat) * 111320.0
            return kotlin.math.hypot(dx, dy) <= 250.0
        }
        val stopIds = (0 until (stops?.length() ?: 0)).mapNotNull { index ->
            val stop = stops?.optJSONObject(index) ?: return@mapNotNull null
            val id = stop.optString("shortName")
            val objectLat = normalizeCoord(stop.optDouble("latitude"), stop.optDouble("lat"))
            val objectLon = normalizeCoord(stop.optDouble("longitude"), stop.optDouble("lon"))
            id.takeIf { it.isNotBlank() && near(objectLat, objectLon) }
        }.distinct()
        val pointIds = (0 until (stopPoints?.length() ?: 0)).mapNotNull { index ->
            val point = stopPoints?.optJSONObject(index) ?: return@mapNotNull null
            val id = point.optString("stopPoint")
            val objectLat = normalizeCoord(point.optDouble("latitude"), point.optDouble("lat"))
            val objectLon = normalizeCoord(point.optDouble("longitude"), point.optDouble("lon"))
            id.takeIf { it.isNotBlank() && near(objectLat, objectLon) }
        }.distinct()
        return KvgStopIds(stopIds, pointIds)
    }

    private suspend fun resolveKvgStopIds(lat: Double, lon: Double, stopId: String): KvgStopIds {
        val legacyId = stopId.takeIf { it.matches(Regex("\\d+")) }.orEmpty()
        val fallback = KvgStopIds(listOfNotNull(legacyId.takeIf(String::isNotEmpty)), emptyList())
        if (lat == 0.0 || lon == 0.0) return fallback
        val cacheKey = "$lat,$lon"
        kvgStopIdsCache[cacheKey]?.let { return it }
        val dLat = 0.0016
        val dLon = 0.0028
        val bbox = "top=${((lat + dLat) * 3600000).toInt()}&bottom=${((lat - dLat) * 3600000).toInt()}" +
            "&left=${((lon - dLon) * 3600000).toInt()}&right=${((lon + dLon) * 3600000).toInt()}"
        val ids = coroutineScope {
            val stops = async { getJson("${Constants.ALARM_KVG_BASE}/geoserviceDispatcher/services/stopinfo/stops?$bbox") }
            val points = async { getJson("${Constants.ALARM_KVG_BASE}/geoserviceDispatcher/services/stopinfo/stopPoints?$bbox") }
            parseKvgStopIds(
                stops.await()?.optJSONArray("stops"),
                points.await()?.optJSONArray("stopPoints"),
                lat,
                lon,
            )
        }
        if (ids.stops.isEmpty() && ids.points.isEmpty()) return fallback
        kvgStopIdsCache[cacheKey] = ids
        return ids
    }

    internal fun parseKvgRegionalLines(json: JSONObject?): Set<String> {
        val routes = json?.optJSONArray("routes") ?: return emptySet()
        return (0 until routes.length()).mapNotNull { index ->
            val route = routes.optJSONObject(index) ?: return@mapNotNull null
            val type = route.optString("routeType")
            if (type.isNotBlank() && !type.equals("bus", ignoreCase = true)) return@mapNotNull null
            route.optString("name").ifBlank { route.optString("shortName") }.takeIf { it.isNotBlank() }
        }.toSet()
    }

    suspend fun fetchKvgRegionalLines(lat: Double, lon: Double, stopId: String): Set<String>? {
        val key = "$lat,$lon|$stopId"
        kvgRegionalLinesCache[key]?.let { return it }
        val ids = resolveKvgStopIds(lat, lon, stopId)
        val usePoints = ids.stops.isEmpty()
        val routeIds = if (usePoints) ids.points else ids.stops
        if (routeIds.isEmpty()) return emptySet()
        val responses = coroutineScope {
            routeIds.map { id ->
                async {
                    val encoded = java.net.URLEncoder.encode(id, "UTF-8")
                    val url = if (usePoints) {
                        "${Constants.ALARM_STOPPOINT_PASSAGES_URL}?stopPoint=$encoded&mode=departure"
                    } else {
                        "${Constants.ALARM_PASSAGES_URL}?stop=$encoded&mode=departure"
                    }
                    getJson(url)
                }
            }.awaitAll()
        }
        if (responses.all { it == null }) return null
        val lines = responses.filterNotNull().flatMap { parseKvgRegionalLines(it) }.toSet()
        kvgRegionalLinesCache[key] = lines
        return lines
    }

    private suspend fun fetchKvgBoard(lat: Double, lon: Double, stopId: String): List<BoardEntry> {
        val ids = resolveKvgStopIds(lat, lon, stopId)
        return coroutineScope {
            val requests = ids.stops.map { id ->
                async {
                    val encoded = java.net.URLEncoder.encode(id, "UTF-8")
                    getJson("${Constants.ALARM_PASSAGES_URL}?stop=$encoded&mode=departure")
                }
            } + ids.points.map { id ->
                async {
                    val encoded = java.net.URLEncoder.encode(id, "UTF-8")
                    getJson("${Constants.ALARM_STOPPOINT_PASSAGES_URL}?stopPoint=$encoded&mode=departure")
                }
            }
            requests.awaitAll().flatMap { parseKvgBoard(it) }.distinct()
        }
    }

    internal fun parseKvgBoard(json: JSONObject?): List<BoardEntry> {
        if (json == null) return emptyList()
        return listOf("actual", "old", "oldActual").flatMap { key ->
            val array = json.optJSONArray(key) ?: return@flatMap emptyList<BoardEntry>()
            (0 until array.length()).mapNotNull { index ->
                val departure = array.optJSONObject(index) ?: return@mapNotNull null
                val planned = normalizeHhMm(departure.optString("plannedTime"))
                if (planned.isBlank()) return@mapNotNull null
                val actualTime = normalizeHhMm(departure.optString("actualTime"))
                val delay = if (actualTime.isBlank()) 0 else {
                    val plannedMinutes = parseHhMmSafe(planned)
                    val actualMinutes = parseHhMmSafe(actualTime)
                    if (plannedMinutes != null && actualMinutes != null) (actualMinutes - plannedMinutes) * 60 else 0
                }
                BoardEntry(
                    line = departure.optString("patternText"),
                    delaySeconds = delay,
                    plannedTime = planned,
                    direction = departure.optString("direction"),
                    trip = departure.optString("tripId", departure.optString("trip")),
                    cancelled = departure.optBoolean("cancelled", false) ||
                        departure.optString("status").contains("cancel", ignoreCase = true),
                )
            }
        }.distinct()
    }

    internal fun parseKvgTripTerminal(json: JSONObject?): String {
        if (json == null) return ""
        return listOf("old", "actual").flatMap { key ->
            val array = json.optJSONArray(key) ?: return@flatMap emptyList<JSONObject>()
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index) }
        }.sortedBy { passage -> passage.optString("stop_seq_num").toIntOrNull() ?: Int.MAX_VALUE }
            .lastOrNull()?.optJSONObject("stop")?.optString("name").orEmpty()
    }

    private fun fetchKvgTripTerminal(tripId: String): String {
        if (tripId.isBlank()) return ""
        val encoded = java.net.URLEncoder.encode(tripId, "UTF-8")
        return parseKvgTripTerminal(getJson("${Constants.ALARM_TRIP_PASSAGES_URL}?tripId=$encoded&mode=departure"))
    }

    /** VBB/BVG live board (Berlin/Brandenburg): stops/nearby by coordinate, then departures of the first stop. */
    private fun fetchVbbBoard(lat: Double, lon: Double): List<BoardEntry> {
        val nearby = getJsonArray("${Constants.ALARM_VBB_BASE}/stops/nearby?latitude=$lat&longitude=$lon&distance=400&results=5")
            ?: return emptyList()
        val stopId = (0 until (nearby.length())).mapNotNull { nearby.optJSONObject(it) }
            .firstOrNull { it.optString("type") == "stop" }?.optString("id")
            ?: return emptyList()
        val json = getJson("${Constants.ALARM_VBB_BASE}/stops/${java.net.URLEncoder.encode(stopId, "UTF-8")}/departures?results=40&duration=90&remarks=false")
            ?: return emptyList()
        val deps = json.optJSONArray("departures") ?: return emptyList()
        return (0 until deps.length()).mapNotNull { index ->
            val d = deps.optJSONObject(index) ?: return@mapNotNull null
            val plannedIso = d.optString("plannedWhen").ifBlank { d.optString("when") }
            if (plannedIso.length < 16) return@mapNotNull null
            BoardEntry(
                line = (d.optJSONObject("line")?.optString("name") ?: "").removePrefix("Bus ").trim(),
                delaySeconds = d.optInt("delay", 0),
                plannedTime = plannedIso.substring(11, 16),
                direction = d.optString("direction"),
                trip = d.optString("tripId", d.optString("trip")),
                cancelled = d.optBoolean("cancelled", false),
            )
        }
    }

    /** Refreshes the cached status of every watched departure that runs today. */
    suspend fun refreshStatuses(context: Context, onlyId: String? = null): AlarmStatus {
        val prefs = Prefs(context)
        val allWatched = prefs.getWatchedDepartures()
        val watched = if (onlyId == null) allWatched else allWatched.filter { it.id == onlyId }
        if (watched.isEmpty()) return AlarmStatus.NONE
        val today = todayCalendarDay()
        val nowMinutes = currentMinutesNow()
        val horizonMinutes = prefs.alarmHorizonMinutes
        val liveDuration = (horizonMinutes + 30).coerceAtLeast(180)
        val statusById = watched.associate { it.id to AlarmStatus.NONE }.toMutableMap()
        val plannedTerminals = mutableMapOf<String, String>()
        val liveTerminals = mutableMapOf<String, String>()
        val nearCache = mutableMapOf<Pair<Double, Double>, List<StopInfo>>()
        val delfiLiveBoards = java.util.concurrent.ConcurrentHashMap<String, List<BoardEntry>>()
        val requestGate = Semaphore(4)

        fun remainingMinutes(departure: WatchedDeparture): Int? =
            departureStatusRemainingMinutes(departure, today, nowMinutes, horizonMinutes)

        fun evaluationNowMinutes(departure: WatchedDeparture): Int? =
            departureStatusNowMinutes(departure, today, nowMinutes, horizonMinutes)

        fun evaluateForOccurrence(
            departure: WatchedDeparture,
            board: List<BoardEntry>,
        ): AlarmStatus {
            val evaluationNow = evaluationNowMinutes(departure) ?: return AlarmStatus.NONE
            return evaluateDeparture(board, departure, evaluationNow, horizonMinutes)
        }

        fun preferStatus(current: AlarmStatus, alternative: AlarmStatus): AlarmStatus = when {
            current == AlarmStatus.NONE -> alternative
            current == AlarmStatus.SEVERE && alternative == AlarmStatus.ON_TIME -> alternative
            current == AlarmStatus.SEVERE && alternative == AlarmStatus.MINOR -> alternative
            else -> current
        }

        suspend fun plannedTerminal(tripId: String): String {
            if (tripId.isBlank()) return ""
            plannedTerminals[tripId]?.let { return it }
            val terminal = fetchTripStops(tripId).lastOrNull()?.name.orEmpty()
            plannedTerminals[tripId] = terminal
            return terminal
        }

        suspend fun evaluateBoard(
            source: String,
            board: List<BoardEntry>,
            departure: WatchedDeparture,
        ): AlarmStatus {
            val planned = parseHhMm(departure.plannedTime) ?: return AlarmStatus.NONE
            val evaluationNow = evaluationNowMinutes(departure) ?: return AlarmStatus.NONE
            if (board.isEmpty()) {
                return evaluateDeparture(board, departure, evaluationNow, horizonMinutes)
            }
            if (source != Constants.ALARM_SOURCE_KVG) {
                return evaluateDeparture(board, departure, evaluationNow, horizonMinutes)
            }
            val plannedDirection = plannedTerminal(departure.tripId)
            val candidates = departureCandidates(board, departure, planned)
            val missingTrips = candidates.map { it.second.trip }.filter(String::isNotBlank).distinct()
                .filterNot(liveTerminals::containsKey)
            val fetched = coroutineScope {
                missingTrips.map { tripId ->
                    async { tripId to fetchKvgTripTerminal(tripId) }
                }.awaitAll()
            }
            fetched.forEach { (tripId, terminal) -> liveTerminals[tripId] = terminal }
            val enriched = board.map { entry ->
                val terminal = liveTerminals[entry.trip]
                if (terminal.isNullOrBlank()) entry else entry.copy(tripDirection = terminal)
            }
            val effectiveDeparture = if (plannedDirection.isBlank()) departure
            else departure.copy(direction = plannedDirection)
            return evaluateDeparture(enriched, effectiveDeparture, evaluationNow, horizonMinutes)
        }

        suspend fun delfiLiveBoard(
            departure: WatchedDeparture,
            lat: Double = departure.lat,
            lon: Double = departure.lon,
        ): List<BoardEntry> {
            val planned = parseHhMm(departure.plannedTime) ?: return emptyList()
            val remaining = remainingMinutes(departure) ?: return emptyList()
            val target = java.util.Calendar.getInstance().apply {
                add(java.util.Calendar.MINUTE, remaining)
            }
            val day = "%04d%02d%02d".format(
                target.get(java.util.Calendar.YEAR),
                target.get(java.util.Calendar.MONTH) + 1,
                target.get(java.util.Calendar.DAY_OF_MONTH),
            )
            val result = mutableListOf<BoardEntry>()
            for (window in delfiLiveBoardWindows(day, planned, liveDuration)) {
                val start = parseHhMm(window.time) ?: continue
                val key = "$lat,$lon|${window.day}|$start|${window.durationMinutes}|${window.afterMidnight}"
                val board = delfiLiveBoards[key] ?: fetchDelfiLiveBoard(
                    lat,
                    lon,
                    window.day,
                    start,
                    window.durationMinutes,
                    window.afterMidnight,
                ).also { delfiLiveBoards[key] = it }
                result.addAll(board)
            }
            return result.distinct()
        }

        suspend fun nearStops(departure: WatchedDeparture): List<StopInfo> {
            val key = departure.lat to departure.lon
            nearCache[key]?.let { return it }
            val near = searchStopsNear(departure.lat, departure.lon, r = 250)
            nearCache[key] = near
            return near
        }

        val bySource = watched.groupBy { Triple(it.source, it.stopId, it.lat to it.lon) }
        bySource.forEach { (_, group) ->
            val first = group.first()
            val active = group.filter { remainingMinutes(it) != null }
            if (active.isEmpty()) return@forEach
            val boardRequired = first.source != Constants.ALARM_SOURCE_DELFI && active.any {
                first.source != Constants.ALARM_SOURCE_KVG || !isRailLine(it.line)
            }
            val board = if (boardRequired) {
                fetchBoard(first.source, first.lat, first.lon, first.stopId, liveDuration)
            } else {
                emptyList()
            }
            active.forEach { departure ->
                val railOnKvg = first.source == Constants.ALARM_SOURCE_KVG && isRailLine(departure.line)
                var status = when {
                    railOnKvg -> AlarmStatus.NONE
                    first.source == Constants.ALARM_SOURCE_DELFI -> evaluateBoard(
                        first.source,
                        delfiLiveBoard(departure),
                        departure,
                    )
                    else -> evaluateBoard(first.source, board, departure)
                }
                if (isRailLine(departure.line) &&
                    (status == AlarmStatus.NONE || status == AlarmStatus.SEVERE)
                ) {
                    val alternative = evaluateForOccurrence(
                        departure,
                        delfiLiveBoard(departure),
                    )
                    status = preferStatus(status, alternative)
                }
                if ((status == AlarmStatus.NONE || status == AlarmStatus.SEVERE) &&
                    first.source != Constants.ALARM_SOURCE_KVG && first.lat != 0.0 && first.lon != 0.0
                ) {
                    val coordinates = statusFallbackCoordinates(departure, nearStops(first))
                    val platformBoards = coroutineScope {
                        coordinates.map { (lat, lon) ->
                            async {
                                requestGate.withPermit {
                                    if (first.source == Constants.ALARM_SOURCE_DELFI) {
                                        delfiLiveBoard(departure, lat, lon)
                                    } else {
                                        fetchBoard(first.source, lat, lon, first.stopId, liveDuration)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    for (platformBoard in platformBoards) {
                        if (platformBoard.isEmpty()) continue
                        val combinedBoard = if (first.source == Constants.ALARM_SOURCE_DELFI) {
                            platformBoard
                        } else {
                            (board + platformBoard).distinct()
                        }
                        val alternative = evaluateBoard(
                            first.source,
                            combinedBoard,
                            departure,
                        )
                        status = preferStatus(status, alternative)
                        if (status == AlarmStatus.ON_TIME || status == AlarmStatus.MINOR) break
                    }
                }
                if (status == AlarmStatus.NONE || status == AlarmStatus.SEVERE) {
                    val regional = regionSourceFor(first.lat, first.lon, first.stopId)
                    val alternatives = listOf(
                        regional,
                        Constants.ALARM_SOURCE_DELFI,
                        Constants.ALARM_SOURCE_GTFSDE,
                        Constants.ALARM_SOURCE_NAHSH,
                    ).filter(String::isNotBlank).distinct().filterNot { it == first.source }
                    val alternativeBoards = coroutineScope {
                        alternatives.map { source ->
                            async {
                                source to requestGate.withPermit {
                                    if (source == Constants.ALARM_SOURCE_DELFI) {
                                        delfiLiveBoard(departure)
                                    } else {
                                        fetchBoard(source, first.lat, first.lon, first.stopId, liveDuration)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                    for ((source, alternativeBoard) in alternativeBoards) {
                        if (alternativeBoard.isEmpty()) continue
                        val alternative = evaluateBoard(source, alternativeBoard, departure)
                        status = preferStatus(status, alternative)
                        if (status == AlarmStatus.ON_TIME || status == AlarmStatus.MINOR) break
                    }
                }
                statusById[departure.id] = status
            }
        }
        val statusesToStore = if (onlyId == null) {
            statusById
        } else {
            alarmStatusCacheMap(prefs.alarmStatusCache) + statusById
        }
        prefs.alarmStatusCache = alarmStatusCacheJson(statusesToStore)
        return worstStatus(statusById.values)
    }
}
