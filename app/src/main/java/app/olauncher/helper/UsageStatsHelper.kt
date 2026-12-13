package app.olauncher.helper

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val USAGE_STATS_WINDOW_DAYS = 7L

fun Context.hasUsageStatsAccess(): Boolean {
    val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    return appOps.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        packageName
    ) == AppOpsManager.MODE_ALLOWED
}

suspend fun Context.loadUsageStats(): Map<String, Long> = withContext(Dispatchers.IO) {
    val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        ?: return@withContext emptyMap()
    val end = System.currentTimeMillis()
    val start = end - USAGE_STATS_WINDOW_DAYS * 24 * 60 * 60 * 1000L
    val stats = try {
        usageStatsManager.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, start, end)
    } catch (e: Exception) {
        emptyList()
    }
    val totals = mutableMapOf<String, Long>()
    stats?.forEach { stat ->
        totals[stat.packageName] = (totals[stat.packageName] ?: 0L) + stat.totalTimeInForeground
    }
    totals
}
