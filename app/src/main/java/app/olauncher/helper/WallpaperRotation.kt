package app.olauncher.helper

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import app.olauncher.data.Constants
import app.olauncher.data.Prefs

suspend fun rotateWallpaper(context: Context): Boolean {
    val prefs = Prefs(context)
    if (prefs.wallpaperSource == Constants.WALLPAPER_SOURCE_DEFAULT)
        return applyDailyWallpaper(context, prefs)

    val frameColor = context.wallpaperFrameColor(prefs.wallpaperFrame)
    val candidates = PublicDomainWallpaper.getCandidates(
        source = prefs.wallpaperSource,
        categoryId = prefs.wallpaperCategory,
        keyword = prefs.wallpaperKeyword,
        skipImageUrl = prefs.dailyWallpaperUrl,
    )
    for (candidate in candidates) {
        if (!setWallpaper(context, candidate.imageUrl, frameColor)) continue
        PublicDomainWallpaper.rememberUsed(candidate.imageUrl)
        prefs.dailyWallpaperUrl = candidate.imageUrl
        prefs.setWallpaperInfo(candidate.info)
        prefs.lastWallpaperChange = System.currentTimeMillis()
        return true
    }
    return false
}

suspend fun reapplyWallpaperFrame(context: Context): Boolean {
    val prefs = Prefs(context)
    val url = prefs.dailyWallpaperUrl
    if (url.isBlank()) return false
    return setWallpaper(context, url, context.wallpaperFrameColor(prefs.wallpaperFrame))
}

private suspend fun applyDailyWallpaper(context: Context, prefs: Prefs): Boolean {
    if (prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES && isOlauncherDefault(context).not())
        return true

    val wallpaperUrl = getTodaysWallpaper(wallpaperType(context, prefs), prefs.firstOpenTime)
    if (prefs.dailyWallpaperUrl == wallpaperUrl) return true
    if (!setWallpaper(context, wallpaperUrl, context.wallpaperFrameColor(prefs.wallpaperFrame))) return false

    prefs.dailyWallpaperUrl = wallpaperUrl
    prefs.setWallpaperInfo(null)
    prefs.lastWallpaperChange = System.currentTimeMillis()
    return true
}

private fun wallpaperType(context: Context, prefs: Prefs): String = when (prefs.appTheme) {
    AppCompatDelegate.MODE_NIGHT_YES -> Constants.WALL_TYPE_DARK
    AppCompatDelegate.MODE_NIGHT_NO -> Constants.WALL_TYPE_LIGHT
    else -> if (context.isDarkThemeOn()) Constants.WALL_TYPE_DARK else Constants.WALL_TYPE_LIGHT
}
