package app.olauncher.helper

import androidx.annotation.StringRes
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.WallpaperInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

data class WallpaperCategory(val id: String, @StringRes val label: Int, val apiValue: String)

data class WallpaperCandidate(val imageUrl: String, val info: WallpaperInfo)

object PublicDomainWallpaper {

    const val ANY_CATEGORY = ""

    private const val CONNECT_TIMEOUT_MS = 15000
    private const val READ_TIMEOUT_MS = 20000
    private const val IMAGES_PER_REQUEST = 20
    private const val MAX_CANDIDATES = 6
    private const val MAX_OPENVERSE_PAGE = 100
    private const val RECENT_IMAGE_LIMIT = 40
    private const val USER_AGENT = "TransFinitLauncher (https://github.com/td-ct/TransFinitLauncher)"
    private const val OPENVERSE_PROVIDER = "Openverse"
    private const val MET_PROVIDER = "The Metropolitan Museum of Art"

    private val metFallbackQueries = listOf(
        "landscape", "portrait", "flowers", "sea", "mountains", "birds", "garden", "winter",
    )

    private val knownPageCounts = ConcurrentHashMap<String, Int>()
    private val knownTotalCounts = ConcurrentHashMap<String, Int>()
    private val recentImageUrls = ConcurrentLinkedQueue<String>()

    data class OpenversePage(val pageCount: Int, val candidates: List<WallpaperCandidate>, val totalCount: Int = 0)

    fun rememberUsed(imageUrl: String) {
        if (imageUrl.isBlank()) return
        recentImageUrls.add(imageUrl)
        while (recentImageUrls.size > RECENT_IMAGE_LIMIT) recentImageUrls.poll()
    }

    private val openverseCategories = listOf(
        WallpaperCategory(ANY_CATEGORY, R.string.wallpaper_any, ""),
        WallpaperCategory("photograph", R.string.wallpaper_category_photographs, "photograph"),
        WallpaperCategory("illustration", R.string.wallpaper_category_illustrations, "illustration"),
        WallpaperCategory("digitized_artwork", R.string.wallpaper_category_digitized_artwork, "digitized_artwork"),
    )

    private val metCategories = listOf(
        WallpaperCategory(ANY_CATEGORY, R.string.wallpaper_any, ""),
        WallpaperCategory("european_paintings", R.string.wallpaper_category_european_paintings, "10"),
        WallpaperCategory("european_sculpture_decorative", R.string.wallpaper_category_european_sculpture_decorative, "11"),
        WallpaperCategory("modern_art", R.string.wallpaper_category_modern_art, "21"),
        WallpaperCategory("photographs", R.string.wallpaper_category_photographs, "19"),
        WallpaperCategory("drawings_and_prints", R.string.wallpaper_category_drawings_and_prints, "8"),
        WallpaperCategory("asian_art", R.string.wallpaper_category_asian_art, "6"),
        WallpaperCategory("greek_and_roman_art", R.string.wallpaper_category_greek_and_roman_art, "12"),
        WallpaperCategory("egyptian_art", R.string.wallpaper_category_egyptian_art, "9"),
        WallpaperCategory("ancient_near_eastern_art", R.string.wallpaper_category_ancient_near_eastern, "3"),
        WallpaperCategory("islamic_art", R.string.wallpaper_category_islamic_art, "13"),
        WallpaperCategory("medieval_art", R.string.wallpaper_category_medieval_art, "15"),
        WallpaperCategory("arms_and_armor", R.string.wallpaper_category_arms_and_armor, "4"),
        WallpaperCategory("musical_instruments", R.string.wallpaper_category_musical_instruments, "16"),
        WallpaperCategory("costume_institute", R.string.wallpaper_category_costume_institute, "7"),
        WallpaperCategory("arts_africa_oceania_americas", R.string.wallpaper_category_arts_africa_oceania_americas, "5"),
        WallpaperCategory("american_decorative_arts", R.string.wallpaper_category_american_decorative_arts, "1"),
    )

    @StringRes
    fun sourceLabel(source: String): Int = when (source) {
        Constants.WALLPAPER_SOURCE_SYSTEM,
        Constants.WALLPAPER_SOURCE_NONE -> R.string.wallpaper_source_system
        Constants.WALLPAPER_SOURCE_MET -> R.string.wallpaper_source_met
        Constants.WALLPAPER_SOURCE_COLOR -> R.string.wallpaper_source_color
        Constants.WALLPAPER_SOURCE_CUSTOM -> R.string.wallpaper_source_custom
        else -> R.string.wallpaper_source_openverse
    }

    @StringRes
    fun brightnessLabel(mode: String): Int = when (mode) {
        Constants.WALLPAPER_BRIGHTNESS_LIGHT -> R.string.wallpaper_brightness_light
        Constants.WALLPAPER_BRIGHTNESS_DARK -> R.string.wallpaper_brightness_dark
        else -> R.string.wallpaper_brightness_any
    }

    fun isPublicDomainSource(source: String): Boolean =
        source == Constants.WALLPAPER_SOURCE_OPENVERSE || source == Constants.WALLPAPER_SOURCE_MET

    fun categoriesFor(source: String): List<WallpaperCategory> = when (source) {
        Constants.WALLPAPER_SOURCE_OPENVERSE -> openverseCategories
        Constants.WALLPAPER_SOURCE_MET -> metCategories
        else -> emptyList()
    }

    fun categoryFor(source: String, categoryId: String): WallpaperCategory {
        val categories = categoriesFor(source)
        return categories.firstOrNull { it.id == categoryId }
            ?: categories.firstOrNull()
            ?: WallpaperCategory(ANY_CATEGORY, R.string.wallpaper_any, "")
    }

    suspend fun getCandidates(
        source: String,
        categoryId: String,
        keyword: String,
        skipImageUrl: String = "",
        brightness: String = Constants.WALLPAPER_BRIGHTNESS_ANY,
        brightnessAttempts: Int = 5,
        brightnessThreshold: Int = 128,
    ): List<WallpaperCandidate> {
        if (brightness == Constants.WALLPAPER_BRIGHTNESS_LIGHT ||
            brightness == Constants.WALLPAPER_BRIGHTNESS_DARK
        ) {
            val wantLight = brightness == Constants.WALLPAPER_BRIGHTNESS_LIGHT
            repeat(brightnessAttempts.coerceIn(1, 20)) {
                val batch = requestCandidates(source, categoryFor(source, categoryId), keyword)
                for (candidate in withoutCurrent(batch, skipImageUrl)) {
                    val mean = meanBrightness(candidate.imageUrl) ?: continue
                    val ok = if (wantLight) mean >= brightnessThreshold else mean <= brightnessThreshold
                    if (ok) return listOf(candidate)
                }
                if (categoryId != ANY_CATEGORY) {
                    val anyBatch = requestCandidates(source, categoryFor(source, ANY_CATEGORY), keyword)
                    for (candidate in withoutCurrent(anyBatch, skipImageUrl)) {
                        val mean = meanBrightness(candidate.imageUrl) ?: continue
                        val ok = if (wantLight) mean >= brightnessThreshold else mean <= brightnessThreshold
                        if (ok) return listOf(candidate)
                    }
                }
            }
            return emptyList()
        }
        val candidates = requestCandidates(source, categoryFor(source, categoryId), keyword)
        if (candidates.isNotEmpty() || categoryId == ANY_CATEGORY)
            return withoutCurrent(candidates, skipImageUrl)
        return withoutCurrent(requestCandidates(source, categoryFor(source, ANY_CATEGORY), keyword), skipImageUrl)
    }

    internal suspend fun meanBrightness(url: String): Int? = try {
        val bmp = getBitmapFromURL(url, 48) ?: return null
        var sum = 0L
        var n = 0
        for (x in 0 until bmp.width step 2) {
            for (y in 0 until bmp.height step 2) {
                val p = bmp.getPixel(x, y)
                sum += (0.299 * android.graphics.Color.red(p) +
                    0.587 * android.graphics.Color.green(p) +
                    0.114 * android.graphics.Color.blue(p)).toLong()
                n++
            }
        }
        bmp.recycle()
        if (n == 0) null else (sum / n).toInt()
    } catch (e: Exception) {
        null
    }

    internal fun withoutCurrent(
        candidates: List<WallpaperCandidate>,
        skipImageUrl: String,
    ): List<WallpaperCandidate> {
        if (candidates.isEmpty()) return candidates
        val fresh = candidates.filter { candidate ->
            candidate.imageUrl != skipImageUrl && candidate.imageUrl !in recentImageUrls
        }
        if (fresh.isNotEmpty()) return fresh
        val others = candidates.filter { it.imageUrl != skipImageUrl }
        return if (others.isEmpty()) candidates else others
    }

    private suspend fun requestCandidates(
        source: String,
        category: WallpaperCategory,
        keyword: String,
    ): List<WallpaperCandidate> = try {
        when (source) {
            Constants.WALLPAPER_SOURCE_OPENVERSE -> openverseCandidates(category, keyword)
            Constants.WALLPAPER_SOURCE_MET -> metCandidates(category, keyword)
            else -> emptyList()
        }
    } catch (e: Exception) {
        e.printStackTrace()
        emptyList()
    }

    private suspend fun openverseCandidates(
        category: WallpaperCategory,
        keyword: String,
    ): List<WallpaperCandidate> {
        val cacheKey = openverseCacheKey(category, keyword)
        val total = knownTotalCounts[cacheKey] ?: queryOpenverseTotal(category, keyword)
        if (total <= 0) return emptyList()
        val index = Random.Default.nextInt(0, total)
        val page = index / IMAGES_PER_REQUEST + 1
        val offset = index % IMAGES_PER_REQUEST
        val response = try {
            openversePage(category, keyword, page)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
        if (response != null) {
            rememberTotalCount(cacheKey, response.totalCount)
            val at = response.candidates.getOrNull(offset)
            if (at != null) return listOf(at)
            if (response.candidates.isNotEmpty()) return response.candidates
        }
        return try {
            openversePage(category, keyword, 1).candidates
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private suspend fun queryOpenverseTotal(category: WallpaperCategory, keyword: String): Int {
        val params = mutableMapOf(
            "license" to "cc0,pdm",
            "page_size" to "1",
            "page" to "1",
        )
        if (keyword.isNotBlank()) params["q"] = keyword.trim()
        if (category.apiValue.isNotEmpty()) params["category"] = category.apiValue
        return try {
            val json = JSONObject(getResponseText(Constants.URL_OPENVERSE_IMAGES, params))
            val total = json.optInt("result_count", 0)
            if (total > 0) rememberTotalCount(openverseCacheKey(category, keyword), total)
            total
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }

    private suspend fun openversePage(
        category: WallpaperCategory,
        keyword: String,
        page: Int,
    ): OpenversePage {
        val params = mutableMapOf(
            "license" to "cc0,pdm",
            "page_size" to IMAGES_PER_REQUEST.toString(),
            "page" to page.toString(),
        )
        if (keyword.isNotBlank()) params["q"] = keyword.trim()
        if (category.apiValue.isNotEmpty()) params["category"] = category.apiValue
        val json = JSONObject(getResponseText(Constants.URL_OPENVERSE_IMAGES, params))
        return OpenversePage(parsePageCount(json), parseOpenverse(json), json.optInt("result_count", 0))
    }

    internal fun openverseCacheKey(category: WallpaperCategory, keyword: String): String =
        category.apiValue + "|" + keyword.trim().lowercase()

    private fun rememberPageCount(cacheKey: String, pageCount: Int) {
        if (pageCount > 0) knownPageCounts[cacheKey] = pageCount
    }

    private fun rememberTotalCount(cacheKey: String, total: Int) {
        if (total > 0) knownTotalCounts[cacheKey] = total
    }

    /** Total number of matching images for the settings display. */
    suspend fun resultCount(source: String, categoryId: String, keyword: String): Int {
        val category = categoryFor(source, categoryId)
        val cacheKey = if (source == Constants.WALLPAPER_SOURCE_OPENVERSE) openverseCacheKey(category, keyword) else "met|" + category.apiValue + "|" + keyword.trim().lowercase()
        knownTotalCounts[cacheKey]?.let { return it }
        val total = when (source) {
            Constants.WALLPAPER_SOURCE_OPENVERSE -> queryOpenverseTotal(category, keyword)
            Constants.WALLPAPER_SOURCE_MET -> queryMetTotal(category, keyword)
            else -> 0
        }
        if (total > 0) rememberTotalCount(cacheKey, total)
        return total
    }

    private suspend fun queryMetTotal(category: WallpaperCategory, keyword: String): Int {
        val params = mutableMapOf(
            "hasImages" to "true",
            "isPublicDomain" to "true",
            "q" to keyword.trim().ifBlank { "art" },
        )
        if (category.apiValue.isNotEmpty()) params["departmentIds"] = category.apiValue
        return try {
            val search = JSONObject(getResponseText(Constants.URL_MET_SEARCH, params))
            val total = search.optInt("total", -1)
            if (total >= 0) total else search.optJSONArray("objectIDs")?.length() ?: 0
        } catch (e: Exception) {
            e.printStackTrace()
            0
        }
    }

    internal fun randomOpenversePage(pageCount: Int, random: Random = Random.Default): Int {
        val lastPage = pageCount.coerceIn(0, MAX_OPENVERSE_PAGE)
        if (lastPage <= 1) return 1
        return random.nextInt(1, lastPage + 1)
    }

    internal fun parsePageCount(json: JSONObject): Int = json.optInt("page_count", 0)

    private suspend fun metCandidates(
        category: WallpaperCategory,
        keyword: String,
    ): List<WallpaperCandidate> {
        val params = mutableMapOf(
            "hasImages" to "true",
            "isPublicDomain" to "true",
            "q" to keyword.trim().ifBlank { metFallbackQueries.random() },
        )
        if (category.apiValue.isNotEmpty()) params["departmentIds"] = category.apiValue
        params["limit"] = "20"
        val first = JSONObject(getResponseText(Constants.URL_MET_SEARCH, params))
        val total = first.optInt("total", -1).let { if (it >= 0) it else first.optJSONArray("objectIDs")?.length() ?: 0 }
        if (total <= 0) return emptyList()
        val maxOffset = minOf(total, 10000) - 1
        val offset = if (maxOffset > 0) Random.Default.nextInt(0, maxOffset + 1) else 0
        params["offset"] = offset.toString()
        val search = JSONObject(getResponseText(Constants.URL_MET_SEARCH, params))
        val objectIds = search.optJSONArray("objectIDs") ?: return emptyList()
        val ids = (0 until objectIds.length())
            .mapNotNull { index -> objectIds.optInt(index, 0).takeIf { it > 0 } }
        if (ids.isEmpty()) return emptyList()
        val start = Random.Default.nextInt(0, ids.size)
        val candidates = mutableListOf<WallpaperCandidate>()
        for (offset in 0 until minOf(MAX_CANDIDATES, ids.size)) {
            val candidate = metCandidate(ids[(start + offset) % ids.size]) ?: continue
            candidates.add(candidate)
            if (candidates.size >= 3) break
        }
        return candidates
    }

    private suspend fun metCandidate(objectId: Int): WallpaperCandidate? = try {
        val json = JSONObject(getResponseText(Constants.URL_MET_OBJECT + objectId, emptyMap()))
        parseMetObject(json, objectId)
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    internal fun parseOpenverse(json: JSONObject): List<WallpaperCandidate> {
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length())
            .mapNotNull { index -> results.optJSONObject(index)?.let { parseOpenverseResult(it) } }
            .shuffled()
            .take(MAX_CANDIDATES)
    }

    internal fun parseOpenverseResult(item: JSONObject): WallpaperCandidate? {
        val imageUrl = item.optString("url")
        if (!imageUrl.startsWith("http")) return null
        val page = item.optString("foreign_landing_url").ifBlank { item.optString("detail_url") }
        val license = listOf(item.optString("license").uppercase(), item.optString("license_version"))
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return WallpaperCandidate(
            imageUrl = imageUrl,
            info = WallpaperInfo(
                title = item.optString("title").ifBlank { item.optString("id") },
                creator = item.optString("creator"),
                license = license,
                sourcePage = page,
                provider = item.optString("source").ifBlank { OPENVERSE_PROVIDER },
                imageUrl = imageUrl,
            ),
        )
    }

    internal fun parseMetObject(json: JSONObject, objectId: Int): WallpaperCandidate? {
        val imageUrl = json.optString("primaryImage").ifBlank { json.optString("primaryImageSmall") }
        if (!imageUrl.startsWith("http")) return null
        val page = json.optString("objectURL").ifBlank {
            "https://www.metmuseum.org/art/collection/search/$objectId"
        }
        val creator = listOf(json.optString("artistDisplayName"), json.optString("objectDate"))
            .filter { it.isNotBlank() }
            .joinToString(", ")
        return WallpaperCandidate(
            imageUrl = imageUrl,
            info = WallpaperInfo(
                title = json.optString("title").ifBlank { json.optString("objectName") },
                creator = creator,
                license = if (json.optBoolean("isPublicDomain")) "Public domain" else "",
                sourcePage = page,
                provider = MET_PROVIDER,
                imageUrl = imageUrl,
            ),
        )
    }

    private suspend fun getResponseText(baseUrl: String, params: Map<String, String>): String =
        withContext(Dispatchers.IO) {
            val connection = URL(buildUrl(baseUrl, params)).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.setRequestProperty("Accept", "application/json")
                connection.doInput = true
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }

    private fun buildUrl(baseUrl: String, params: Map<String, String>): String {
        val query = params.entries.joinToString("&") { (key, value) ->
            String.format("%s=%s", key, URLEncoder.encode(value, "UTF-8"))
        }
        return if (query.isEmpty()) baseUrl else "$baseUrl?$query"
    }
}
