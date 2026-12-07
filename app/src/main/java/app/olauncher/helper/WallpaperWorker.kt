package app.olauncher.helper

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.olauncher.data.Prefs

class WallpaperWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!Prefs(applicationContext).dailyWallpaper) return Result.success()
        return if (rotateWallpaper(applicationContext)) Result.success() else Result.retry()
    }
}
