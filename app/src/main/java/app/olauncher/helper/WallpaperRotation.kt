package app.olauncher.helper

import android.app.WallpaperManager
import android.content.Context
import android.net.Uri
import android.os.Build
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun rotateWallpaper(context: Context): Boolean {
    val prefs = Prefs(context)
    when (prefs.wallpaperSource) {
        Constants.WALLPAPER_SOURCE_COLOR -> return setSolidWallpaper(context, prefs.wallpaperColor)
        Constants.WALLPAPER_SOURCE_CUSTOM -> return setCustomWallpaper(context, prefs.wallpaperCustomUri)
    }
    val frameColor = context.wallpaperFrameColor(prefs.wallpaperFrame)
    val candidates = PublicDomainWallpaper.getCandidates(
        source = prefs.wallpaperSource,
        categoryId = prefs.wallpaperCategory,
        keyword = prefs.wallpaperKeyword,
        skipImageUrl = prefs.dailyWallpaperUrl,
        brightness = prefs.wallpaperBrightness,
        brightnessAttempts = prefs.wallpaperBrightnessAttempts,
        brightnessThreshold = prefs.wallpaperBrightnessThreshold,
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

suspend fun setSolidWallpaper(context: Context, color: Int): Boolean = withContext(Dispatchers.IO) {
    try {
        val wallpaperManager = WallpaperManager.getInstance(context)
        val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        wallpaperManager.setBitmap(bitmap, null, true, WallpaperManager.FLAG_SYSTEM)
        wallpaperManager.setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
        bitmap.recycle()
        true
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}

suspend fun setCustomWallpaper(context: Context, uriString: String): Boolean = withContext(Dispatchers.IO) {
    if (uriString.isBlank()) return@withContext false
    try {
        val wallpaperManager = WallpaperManager.getInstance(context)
        val uri = Uri.parse(uriString)
        context.contentResolver.openInputStream(uri)?.use { wallpaperManager.setStream(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1)
            context.contentResolver.openInputStream(uri)?.use {
                wallpaperManager.setStream(it, null, false, WallpaperManager.FLAG_LOCK)
            }
        true
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
}

suspend fun reapplyWallpaperFrame(context: Context): Boolean {
    val prefs = Prefs(context)
    val url = prefs.dailyWallpaperUrl
    if (url.isBlank()) return false
    return setWallpaper(context, url, context.wallpaperFrameColor(prefs.wallpaperFrame))
}
