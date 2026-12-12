package app.olauncher.helper

import android.content.Context
import app.olauncher.data.Prefs

suspend fun rotateWallpaper(context: Context): Boolean {
    val prefs = Prefs(context)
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
