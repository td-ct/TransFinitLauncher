package app.olauncher.helper

import androidx.annotation.StringRes
import app.olauncher.R
import app.olauncher.data.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WallpaperCategory(val id: String, @StringRes val label: Int, val apiValue: String)

object PublicDomainWallpaper {

    const val ANY_CATEGORY = ""

    private const val CONNECT_TIMEOUT_MS = 15000
    private const val READ_TIMEOUT_MS = 20000
    private const val IMAGES_PER_REQUEST = 20
    private const val MAX_CANDIDATES = 6
    private const val USER_AGENT = "Olauncher (https://github.com/tanujnotes/Olauncher)"

    private val metFallbackQueries = listOf(
        "landscape", "portrait", "flowers", "sea", "mountains", "birds", "garden", "winter",
    )

    private val openverseCategories = listOf(
        WallpaperCategory(ANY_CATEGORY, R.string.wallpaper_any, ""),
        WallpaperCategory("photograph", R.string.wallpaper_category_photographs, "photograph"),
        WallpaperCategory("illustration", R.string.wallpaper_category_illustrations, "illustration"),
        WallpaperCategory("digitized_artwork", R.string.wallpaper_category_digitized_artwork, "digitized_artwork"),
    )

    private val metCategories = listOf(
        WallpaperCategory(ANY_CATEGORY, R.string.wallpaper_any, ""),
        WallpaperCategory("european_paintings", R.string.wallpaper_category_european_paintings, "11"),
        WallpaperCategory("modern_art", R.string.wallpaper_category_modern_art, "21"),
        WallpaperCategory("photographs", R.string.wallpaper_category_photographs, "19"),
        WallpaperCategory("drawings_and_prints", R.string.wallpaper_category_drawings_and_prints, "9"),
        WallpaperCategory("asian_art", R.string.wallpaper_category_asian_art, "6"),
        WallpaperCategory("greek_and_roman_art", R.string.wallpaper_category_greek_and_roman_art, "13"),
        WallpaperCategory("egyptian_art", R.string.wallpaper_category_egyptian_art, "10"),
        WallpaperCategory("islamic_art", R.string.wallpaper_category_islamic_art, "14"),
        WallpaperCategory("medieval_art", R.string.wallpaper_category_medieval_art, "17"),
        WallpaperCategory("arms_and_armor", R.string.wallpaper_category_arms_and_armor, "4"),
        WallpaperCategory("musical_instruments", R.string.wallpaper_category_musical_instruments, "18"),
        WallpaperCategory("american_decorative_arts", R.string.wallpaper_category_american_decorative_arts, "1"),
    )

    @StringRes
    fun sourceLabel(source: String): Int = when (source) {
        Constants.WALLPAPER_SOURCE_OPENVERSE -> R.string.wallpaper_source_openverse
        Constants.WALLPAPER_SOURCE_MET -> R.string.wallpaper_source_met
        else -> R.string.wallpaper_source_default
    }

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

    suspend fun getImageUrls(source: String, categoryId: String, keyword: String): List<String> {
        val urls = requestImageUrls(source, categoryFor(source, categoryId), keyword)
        if (urls.isNotEmpty() || categoryId == ANY_CATEGORY) return urls
        return requestImageUrls(source, categoryFor(source, ANY_CATEGORY), keyword)
    }

    private suspend fun requestImageUrls(
        source: String,
        category: WallpaperCategory,
        keyword: String,
    ): List<String> = try {
        when (source) {
            Constants.WALLPAPER_SOURCE_OPENVERSE -> openverseImageUrls(category, keyword)
            Constants.WALLPAPER_SOURCE_MET -> metImageUrls(category, keyword)
            else -> emptyList()
        }
    } catch (e: Exception) {
        e.printStackTrace()
        emptyList()
    }

    private suspend fun openverseImageUrls(category: WallpaperCategory, keyword: String): List<String> {
        val params = mutableMapOf(
            "license" to "cc0,pdm",
            "page_size" to IMAGES_PER_REQUEST.toString(),
            "q" to keyword.trim(),
        )
        if (category.apiValue.isNotEmpty()) params["category"] = category.apiValue
        val json = JSONObject(getResponseText(Constants.URL_OPENVERSE_IMAGES, params))
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length())
            .mapNotNull { index ->
                results.optJSONObject(index)?.optString("url")?.takeIf { it.startsWith("http") }
            }
            .shuffled()
            .take(MAX_CANDIDATES)
    }

    private suspend fun metImageUrls(category: WallpaperCategory, keyword: String): List<String> {
        val params = mutableMapOf(
            "hasImages" to "true",
            "isPublicDomain" to "true",
            "q" to keyword.trim().ifBlank { metFallbackQueries.random() },
        )
        if (category.apiValue.isNotEmpty()) params["departmentId"] = category.apiValue
        val search = JSONObject(getResponseText(Constants.URL_MET_SEARCH, params))
        val objectIds = search.optJSONArray("objectIDs") ?: return emptyList()
        val ids = (0 until objectIds.length())
            .mapNotNull { index -> objectIds.optInt(index, 0).takeIf { it > 0 } }
            .shuffled()
            .take(MAX_CANDIDATES)
        val imageUrls = mutableListOf<String>()
        for (id in ids) {
            val imageUrl = metImageUrl(id) ?: continue
            imageUrls.add(imageUrl)
        }
        return imageUrls
    }

    private suspend fun metImageUrl(objectId: Int): String? = try {
        val json = JSONObject(getResponseText(Constants.URL_MET_OBJECT + objectId, emptyMap()))
        json.optString("primaryImage")
            .ifBlank { json.optString("primaryImageSmall") }
            .takeIf { it.startsWith("http") }
    } catch (e: Exception) {
        e.printStackTrace()
        null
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
