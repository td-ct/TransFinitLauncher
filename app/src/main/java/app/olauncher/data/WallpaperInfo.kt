package app.olauncher.data

import org.json.JSONObject

data class WallpaperInfo(
    val title: String = "",
    val creator: String = "",
    val license: String = "",
    val sourcePage: String = "",
    val provider: String = "",
    val imageUrl: String = "",
) {
    val details: String
        get() = listOf(creator, license, provider)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

    val hasSourcePage: Boolean
        get() = sourcePage.startsWith("http")
}

object WallpaperInfoCodec {

    private const val KEY_TITLE = "title"
    private const val KEY_CREATOR = "creator"
    private const val KEY_LICENSE = "license"
    private const val KEY_SOURCE_PAGE = "sourcePage"
    private const val KEY_PROVIDER = "provider"
    private const val KEY_IMAGE_URL = "imageUrl"

    fun encode(info: WallpaperInfo): String = JSONObject()
        .put(KEY_TITLE, info.title)
        .put(KEY_CREATOR, info.creator)
        .put(KEY_LICENSE, info.license)
        .put(KEY_SOURCE_PAGE, info.sourcePage)
        .put(KEY_PROVIDER, info.provider)
        .put(KEY_IMAGE_URL, info.imageUrl)
        .toString()

    fun decode(raw: String?): WallpaperInfo? {
        if (raw.isNullOrBlank()) return null
        return try {
            val json = JSONObject(raw)
            val info = WallpaperInfo(
                title = json.optString(KEY_TITLE),
                creator = json.optString(KEY_CREATOR),
                license = json.optString(KEY_LICENSE),
                sourcePage = json.optString(KEY_SOURCE_PAGE),
                provider = json.optString(KEY_PROVIDER),
                imageUrl = json.optString(KEY_IMAGE_URL),
            )
            if (info.title.isBlank() && info.details.isBlank()) null else info
        } catch (e: Exception) {
            null
        }
    }
}
