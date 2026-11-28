package com.focusshield.app.engine

import android.app.usage.UsageEvents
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

data class UsageSession(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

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
        return getTodayAppSessions(packageName).sumOf { it.durationMs }
    }

    fun getTodayUsageBreakdown(): List<AppUsageSummary> {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(startOfDay, now) ?: return emptyList()
        val event = UsageEvents.Event()

        val activeStartByPkg = mutableMapOf<String, Long>()
        val totalMsByPkg = mutableMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == context.packageName) continue

            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (!activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = event.timeStamp
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = activeStartByPkg.remove(pkg)
                    if (start != null && event.timeStamp >= start) {
                        totalMsByPkg[pkg] = (totalMsByPkg[pkg] ?: 0L) + (event.timeStamp - start)
                    }
                }
            }
        }

        // Include any currently open foreground session up to now
        for ((pkg, start) in activeStartByPkg) {
            if (now > start) {
                totalMsByPkg[pkg] = (totalMsByPkg[pkg] ?: 0L) + (now - start)
            }
        }

        return totalMsByPkg
            .filter { (_, ms) -> ms >= 1_000L }
            .map { (pkg, ms) ->
                AppUsageSummary(
                    packageName = pkg,
                    appName = resolveAppName(pkg),
                    foregroundTimeMs = ms
                )
            }
            .sortedByDescending { it.foregroundTimeMs }
    }

    fun getTodayAppSessions(packageName: String): List<UsageSession> {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(startOfDay, now) ?: return emptyList()
        val event = UsageEvents.Event()
        val sessions = mutableListOf<UsageSession>()
        var openStartMs: Long? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName != packageName) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (openStartMs == null) {
                        openStartMs = event.timeStamp
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = openStartMs
                    if (start != null && event.timeStamp >= start) {
                        sessions.add(UsageSession(startMs = start, endMs = event.timeStamp))
                        openStartMs = null
                    }
                }
            }
        }
        val trailingStart = openStartMs
        if (trailingStart != null && now > trailingStart) {
            sessions.add(UsageSession(startMs = trailingStart, endMs = now))
        }
        return sessions.filter { it.durationMs >= 1_000L }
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
