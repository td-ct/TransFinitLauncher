package app.olauncher.helper

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class DepartureAlarmWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            DepartureAlarmClient.refreshStatuses(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
