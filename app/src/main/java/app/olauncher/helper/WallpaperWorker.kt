package app.olauncher.helper

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import kotlinx.coroutines.coroutineScope

class WallpaperWorker(appContext: Context, workerParams: WorkerParameters) : CoroutineWorker(appContext, workerParams) {

    private val prefs = Prefs(applicationContext)

    override suspend fun doWork(): Result = coroutineScope {
        val success = if (prefs.dailyWallpaper) applyWallpaper() else true
        if (success)
            Result.success()
        else
            Result.retry()
    }

    private suspend fun applyWallpaper(): Boolean {
        if (prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES && isOlauncherDefault(applicationContext).not())
            return true

        if (prefs.wallpaperSource == Constants.WALLPAPER_SOURCE_DEFAULT) {
            val wallpaperUrl = getTodaysWallpaper(checkWallpaperType(), prefs.firstOpenTime)
            if (prefs.dailyWallpaperUrl == wallpaperUrl)
                return true
            prefs.dailyWallpaperUrl = wallpaperUrl
            return setWallpaper(applicationContext, wallpaperUrl)
        }

        val imageUrls = PublicDomainWallpaper.getImageUrls(
            source = prefs.wallpaperSource,
            categoryId = prefs.wallpaperCategory,
            keyword = prefs.wallpaperKeyword,
        )
        for (imageUrl in imageUrls) {
            if (setWallpaper(applicationContext, imageUrl)) {
                prefs.dailyWallpaperUrl = imageUrl
                return true
            }
        }
        return false
    }

    private fun checkWallpaperType(): String {
        return when (prefs.appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> Constants.WALL_TYPE_DARK
            AppCompatDelegate.MODE_NIGHT_NO -> Constants.WALL_TYPE_LIGHT
            else -> if (applicationContext.isDarkThemeOn())
                Constants.WALL_TYPE_DARK
            else
                Constants.WALL_TYPE_LIGHT
        }
    }
}
