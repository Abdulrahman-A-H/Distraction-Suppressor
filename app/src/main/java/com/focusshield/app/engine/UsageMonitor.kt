package com.focusshield.app.engine

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.Calendar

data class InstalledAppInfo(
    val packageName: String,
    val appName: String
)

data class AppUsageSummary(
    val packageName: String,
    val appName: String,
    val foregroundTimeMs: Long
)

class UsageMonitor(private val context: Context) {

    private val usageStatsManager =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    private val packageManager: PackageManager = context.packageManager

    fun getInstalledLaunchableApps(): List<InstalledAppInfo> {
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = packageManager.queryIntentActivities(mainIntent, 0)
        return resolveInfos
            .asSequence()
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { pkg ->
                InstalledAppInfo(
                    packageName = pkg,
                    appName = resolveAppName(pkg)
                )
            }
            .sortedBy { it.appName.lowercase() }
            .toList()
    }

    fun getTodayAppUsageMs(packageName: String): Long {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val stats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            startOfDay,
            now
        ) ?: return 0L
        return stats
            .filter { it.packageName == packageName }
            .sumOf { it.totalTimeInForeground }
    }

    fun getTodayUsageBreakdown(): List<AppUsageSummary> {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val stats = usageStatsManager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            startOfDay,
            now
        ) ?: return emptyList()

        return stats
            .groupBy { it.packageName }
            .mapValues { (_, list) -> list.sumOf { it.totalTimeInForeground } }
            .filter { (pkg, ms) -> ms > 1_000L && pkg != context.packageName }
            .map { (pkg, ms) ->
                AppUsageSummary(
                    packageName = pkg,
                    appName = resolveAppName(pkg),
                    foregroundTimeMs = ms
                )
            }
            .sortedByDescending { it.foregroundTimeMs }
    }

    fun resolveAppName(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    private fun startOfTodayMs(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
