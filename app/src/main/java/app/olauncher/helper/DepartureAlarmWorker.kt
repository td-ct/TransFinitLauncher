package app.olauncher.helper

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.olauncher.data.Prefs
import app.olauncher.data.parseHhMm
import java.util.Calendar
import java.util.concurrent.TimeUnit

class DepartureAlarmWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            DepartureAlarmClient.refreshStatuses(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        } finally {
            scheduleNextAlarmRefresh(applicationContext)
        }
    }
}

/**
 * Schedules the next status refresh adaptively: every 20 seconds in the last 5 minutes
 * before a watched departure, every 2 minutes within 20 minutes, otherwise every 5 minutes.
 */
fun scheduleNextAlarmRefresh(context: Context) {
    val watched = Prefs(context).getWatchedDepartures()
    val now = Calendar.getInstance()
    val nowDay = now.get(Calendar.DAY_OF_WEEK)
    val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    var next = Int.MAX_VALUE
    for (w in watched) {
        val m = parseHhMm(w.plannedTime) ?: continue
        for (day in w.days) {
            var delta = (day - nowDay + 7) % 7 * 1440 + m - nowMin
            if (delta < 0) delta += 7 * 1440
            if (delta < next) next = delta
        }
    }
    val delaySeconds = when {
        next <= 5 -> 20L
        next <= 20 -> 120L
        else -> 300L
    }
    val request = OneTimeWorkRequestBuilder<DepartureAlarmWorker>()
        .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(
        "departureAlarmAdaptive",
        ExistingWorkPolicy.REPLACE,
        request,
    )
}
