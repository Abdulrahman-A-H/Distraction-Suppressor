package com.focusshield.app.engine

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.focusshield.app.core.data.BlockRepository
import com.focusshield.app.core.model.ScreenEventEntity
import com.focusshield.app.core.model.UsageSessionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class InstalledAppInfo(
    val packageName: String,
    val appName: String
)

data class AppUsageSummary(
    val packageName: String,
    val appName: String,
    val foregroundTimeMs: Long,
    val launchCount: Int = 0
)

data class UsageSession(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class DashboardAnalytics(
    val todayScreenTimeMs: Long = 0L,
    val screenTimeDeltaPercent: Int = 0,
    val todayAppLaunches: Int = 0,
    val launchesDelta: Int = 0,
    val todayBrowsingTimeMs: Long = 0L
)

sealed class GlobalTimelineItem {
    abstract val timestampMs: Long

    data class AppUsage(
        val packageName: String,
        val appName: String,
        override val timestampMs: Long,
        val durationMs: Long
    ) : GlobalTimelineItem()

    data class ScreenState(
        val isLocked: Boolean,
        override val timestampMs: Long,
        val sincePreviousMs: Long
    ) : GlobalTimelineItem()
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

    suspend fun getBreakdownForDate(dateIso: String, repository: BlockRepository): List<AppUsageSummary> {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (dateIso == todayIso) {
            return getTodayUsageBreakdownWithLaunches()
        }
        val stored = repository.getSessionsForDate(dateIso)
        return stored
            .groupBy { it.packageName }
            .map { (pkg, list) ->
                AppUsageSummary(
                    packageName = pkg,
                    appName = list.firstOrNull()?.appName ?: resolveAppName(pkg),
                    foregroundTimeMs = list.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) },
                    launchCount = list.size
                )
            }
            .filter { it.foregroundTimeMs >= 1_000L }
            .sortedByDescending { it.foregroundTimeMs }
    }

    suspend fun getGlobalTimelineForDate(dateIso: String, repository: BlockRepository): List<GlobalTimelineItem> {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (dateIso == todayIso) {
            return getTodayGlobalTimeline()
        }
        val sessions = repository.getSessionsForDate(dateIso).map {
            GlobalTimelineItem.AppUsage(
                packageName = it.packageName,
                appName = it.appName,
                timestampMs = it.startMs,
                durationMs = (it.endMs - it.startMs).coerceAtLeast(0L)
            )
        }
        val screens = repository.getScreenEventsForDate(dateIso).map {
            GlobalTimelineItem.ScreenState(
                isLocked = it.isLocked,
                timestampMs = it.timestampMs,
                sincePreviousMs = it.sincePreviousMs
            )
        }
        return (sessions + screens).sortedByDescending { it.timestampMs }
    }

    private fun getTodayUsageBreakdownWithLaunches(): List<AppUsageSummary> {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(startOfDay, now) ?: return emptyList()
        val event = UsageEvents.Event()

        val activeStartByPkg = mutableMapOf<String, Long>()
        val totalMsByPkg = mutableMapOf<String, Long>()
        val launchesByPkg = mutableMapOf<String, Int>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == context.packageName) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (!activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = event.timeStamp
                        launchesByPkg[pkg] = (launchesByPkg[pkg] ?: 0) + 1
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
                    foregroundTimeMs = ms,
                    launchCount = launchesByPkg[pkg] ?: 1
                )
            }
            .sortedByDescending { it.foregroundTimeMs }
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

    fun getDashboardAnalytics(browserPackages: Set<String>): DashboardAnalytics {
        val todayStart = startOfTodayMs()
        val now = System.currentTimeMillis()
        val yesterdayStart = todayStart - 24 * 60 * 60_000L

        val todayStats = computeWindowStats(todayStart, now, browserPackages)
        val yesterdayStats = computeWindowStats(yesterdayStart, todayStart, browserPackages)

        val deltaPct = if (yesterdayStats.totalMs > 0L) {
            (((todayStats.totalMs - yesterdayStats.totalMs).toDouble() / yesterdayStats.totalMs) * 100).toInt()
        } else 0

        return DashboardAnalytics(
            todayScreenTimeMs = todayStats.totalMs,
            screenTimeDeltaPercent = deltaPct,
            todayAppLaunches = todayStats.launches,
            launchesDelta = todayStats.launches - yesterdayStats.launches,
            todayBrowsingTimeMs = todayStats.browsingMs
        )
    }

    private data class WindowStats(val totalMs: Long, val launches: Int, val browsingMs: Long)

    private fun computeWindowStats(
        startMs: Long,
        endMs: Long,
        browserPackages: Set<String>
    ): WindowStats {
        val events = usageStatsManager.queryEvents(startMs, endMs) ?: return WindowStats(0L, 0, 0L)
        val event = UsageEvents.Event()
        val activeStartByPkg = mutableMapOf<String, Long>()
        var totalMs = 0L
        var browsingMs = 0L
        var launches = 0

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == context.packageName) continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (!activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = event.timeStamp
                        launches++
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val s = activeStartByPkg.remove(pkg)
                    if (s != null && event.timeStamp >= s) {
                        val dur = event.timeStamp - s
                        totalMs += dur
                        if (pkg in browserPackages) browsingMs += dur
                    }
                }
            }
        }
        return WindowStats(totalMs = totalMs, launches = launches, browsingMs = browsingMs)
    }

    fun getTodayGlobalTimeline(): List<GlobalTimelineItem> {
        val startOfDay = startOfTodayMs()
        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(startOfDay, now) ?: return emptyList()
        val event = UsageEvents.Event()

        val items = mutableListOf<GlobalTimelineItem>()
        val activeStartByPkg = mutableMapOf<String, Long>()
        var lastScreenEventMs = startOfDay

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: ""
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (pkg.isNotEmpty() && pkg != context.packageName && !activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = event.timeStamp
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = activeStartByPkg.remove(pkg)
                    if (start != null && event.timeStamp >= start) {
                        items.add(
                            GlobalTimelineItem.AppUsage(
                                packageName = pkg,
                                appName = resolveAppName(pkg),
                                timestampMs = start,
                                durationMs = event.timeStamp - start
                            )
                        )
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    val delta = (event.timeStamp - lastScreenEventMs).coerceAtLeast(0L)
                    lastScreenEventMs = event.timeStamp
                    items.add(
                        GlobalTimelineItem.ScreenState(
                            isLocked = true,
                            timestampMs = event.timeStamp,
                            sincePreviousMs = delta
                        )
                    )
                }
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    val delta = (event.timeStamp - lastScreenEventMs).coerceAtLeast(0L)
                    lastScreenEventMs = event.timeStamp
                    items.add(
                        GlobalTimelineItem.ScreenState(
                            isLocked = false,
                            timestampMs = event.timeStamp,
                            sincePreviousMs = delta
                        )
                    )
                }
            }
        }

        for ((pkg, start) in activeStartByPkg) {
            if (now > start) {
                items.add(
                    GlobalTimelineItem.AppUsage(
                        packageName = pkg,
                        appName = resolveAppName(pkg),
                        timestampMs = start,
                        durationMs = now - start
                    )
                )
            }
        }

        return items.sortedByDescending { it.timestampMs }
    }

    /** Archives recent Android UsageEvents into permanent Room tables so data is never lost after OS purge. */
    suspend fun syncRecentHistoryToDatabase(repository: BlockRepository) {
        val sevenDaysAgo = startOfTodayMs() - 6 * 24 * 60 * 60_000L
        val now = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(sevenDaysAgo, now) ?: return
        val event = UsageEvents.Event()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        val activeStartByPkg = mutableMapOf<String, Long>()
        val sessions = mutableListOf<UsageSessionEntity>()
        val screenEvents = mutableListOf<ScreenEventEntity>()
        var lastScreenMs = sevenDaysAgo

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: ""
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (pkg.isNotEmpty() && pkg != context.packageName && !activeStartByPkg.containsKey(pkg)) {
                        activeStartByPkg[pkg] = event.timeStamp
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = activeStartByPkg.remove(pkg)
                    if (start != null && event.timeStamp > start) {
                        sessions.add(
                            UsageSessionEntity(
                                packageName = pkg,
                                appName = resolveAppName(pkg),
                                dateIso = dateFmt.format(Date(start)),
                                startMs = start,
                                endMs = event.timeStamp
                            )
                        )
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    val delta = (event.timeStamp - lastScreenMs).coerceAtLeast(0L)
                    lastScreenMs = event.timeStamp
                    screenEvents.add(
                        ScreenEventEntity(
                            isLocked = true,
                            dateIso = dateFmt.format(Date(event.timeStamp)),
                            timestampMs = event.timeStamp,
                            sincePreviousMs = delta
                        )
                    )
                }
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    val delta = (event.timeStamp - lastScreenMs).coerceAtLeast(0L)
                    lastScreenMs = event.timeStamp
                    screenEvents.add(
                        ScreenEventEntity(
                            isLocked = false,
                            dateIso = dateFmt.format(Date(event.timeStamp)),
                            timestampMs = event.timeStamp,
                            sincePreviousMs = delta
                        )
                    )
                }
            }
        }
        repository.archiveHistory(sessions, screenEvents)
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
