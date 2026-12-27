package app.olauncher.helper

import android.app.WallpaperManager
import android.content.Context
import android.net.Uri
import android.os.Build
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.WallpaperInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

private val wallpaperRotationMutex = Mutex()
private val wallpaperRotationGeneration = AtomicLong(0)

fun invalidateWallpaperRotations() {
    wallpaperRotationGeneration.incrementAndGet()
}

internal fun wallpaperInfoVisible(
    source: String,
    currentImageUrl: String,
    info: WallpaperInfo?,
    onDemand: Boolean = false,
): Boolean = PublicDomainWallpaper.isPublicDomainSource(source) &&
    (onDemand || currentImageUrl.isNotBlank() && info?.imageUrl == currentImageUrl)

private fun clearWallpaperMetadata(prefs: Prefs) {
    prefs.dailyWallpaperUrl = ""
    prefs.setWallpaperInfo(null)
}

suspend fun rotateWallpaper(context: Context): Boolean {
    val generation = wallpaperRotationGeneration.get()
    return wallpaperRotationMutex.withLock {
        if (generation != wallpaperRotationGeneration.get()) return@withLock false
        val applied = rotateWallpaperLocked(context)
        if (generation != wallpaperRotationGeneration.get()) {
            val prefs = Prefs(context)
            prefs.dailyWallpaperUrl = ""
            prefs.setWallpaperInfo(null)
            false
        } else {
            applied
        }
    }
}

private suspend fun rotateWallpaperLocked(context: Context): Boolean {
    val prefs = Prefs(context)
    when (prefs.wallpaperSource) {
        Constants.WALLPAPER_SOURCE_SYSTEM,
        Constants.WALLPAPER_SOURCE_NONE -> {
            val applied = restoreSystemWallpaper(context)
            clearWallpaperMetadata(prefs)
            prefs.lastWallpaperChange = 0L
            return applied
        }
        Constants.WALLPAPER_SOURCE_COLOR -> {
            clearWallpaperMetadata(prefs)
            return setSolidWallpaper(context, prefs.wallpaperColor).also {
                if (it) prefs.lastWallpaperChange = System.currentTimeMillis()
            }
        }
        Constants.WALLPAPER_SOURCE_CUSTOM -> {
            clearWallpaperMetadata(prefs)
            return setCustomWallpaper(context, prefs.wallpaperCustomUri).also {
                if (it) prefs.lastWallpaperChange = System.currentTimeMillis()
            }
        }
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
        prefs.setWallpaperInfo(candidate.info.copy(imageUrl = candidate.imageUrl))
        prefs.lastWallpaperChange = System.currentTimeMillis()
        return true
    }
    return false
}

suspend fun restoreSystemWallpaper(context: Context): Boolean = withContext(Dispatchers.IO) {
    try {
        WallpaperManager.getInstance(context).clear(
            WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        )
        true
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }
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
    val generation = wallpaperRotationGeneration.get()
    return wallpaperRotationMutex.withLock {
        if (generation != wallpaperRotationGeneration.get()) return@withLock false
        val prefs = Prefs(context)
        val url = prefs.dailyWallpaperUrl
        if (url.isBlank()) false else setWallpaper(context, url, context.wallpaperFrameColor(prefs.wallpaperFrame))
    }
}

suspend fun reapplyCurrentWallpaper(context: Context): Boolean {
    val generation = wallpaperRotationGeneration.get()
    return wallpaperRotationMutex.withLock {
        if (generation != wallpaperRotationGeneration.get()) return@withLock false
        val prefs = Prefs(context)
        val applied = when (prefs.wallpaperSource) {
            Constants.WALLPAPER_SOURCE_SYSTEM,
            Constants.WALLPAPER_SOURCE_NONE -> {
                val applied = restoreSystemWallpaper(context)
                clearWallpaperMetadata(prefs)
                prefs.lastWallpaperChange = 0L
                applied
            }
            Constants.WALLPAPER_SOURCE_COLOR -> {
                clearWallpaperMetadata(prefs)
                setSolidWallpaper(context, prefs.wallpaperColor)
            }
            Constants.WALLPAPER_SOURCE_CUSTOM -> {
                clearWallpaperMetadata(prefs)
                setCustomWallpaper(context, prefs.wallpaperCustomUri)
            }
            else -> {
                val url = prefs.dailyWallpaperUrl
                if (url.isBlank()) {
                    prefs.setWallpaperInfo(null)
                    false
                } else {
                    val applied = setWallpaper(context, url, context.wallpaperFrameColor(prefs.wallpaperFrame))
                    if (!applied || prefs.getWallpaperInfo()?.imageUrl != url) prefs.setWallpaperInfo(null)
                    applied
                }
            }
        }
        if (generation != wallpaperRotationGeneration.get()) {
            clearWallpaperMetadata(prefs)
            false
        } else {
            applied
        }
    }
}
