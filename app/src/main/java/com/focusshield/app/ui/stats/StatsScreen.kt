package com.focusshield.app.ui.stats

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.permissions.PermissionHelper
import com.focusshield.app.engine.AppUsageSummary
import com.focusshield.app.engine.GlobalTimelineItem
import com.focusshield.app.engine.RuleEvaluator
import com.focusshield.app.ui.components.AppIconImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private enum class StatsTab(val label: String) {
    SCREEN_TIME("Screen Time"),
    APP_LAUNCHES("App Launches"),
    BROWSING_TIME("Browsing Time"),
    SCREEN_UNLOCKS("Screen Unlocks"),
    USAGE_TIMELINE("Usage Timeline")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    container: AppContainer,
    onAppClick: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasUsage = remember { PermissionHelper.hasUsageStatsPermission(context) }

    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(StatsTab.SCREEN_TIME) }
    var breakdown by remember { mutableStateOf<List<AppUsageSummary>>(emptyList()) }
    var timeline by remember { mutableStateOf<List<GlobalTimelineItem>>(emptyList()) }

    val today = remember { LocalDate.now() }
    val dateIso = selectedDate.format(DateTimeFormatter.ISO_LOCAL_DATE)

    LaunchedEffect(hasUsage, dateIso) {
        if (hasUsage) {
            withContext(Dispatchers.IO) {
                container.usageMonitor.syncRecentHistoryToDatabase(container.repository)
                breakdown = container.usageMonitor.getBreakdownForDate(dateIso, container.repository)
                timeline = container.usageMonitor.getGlobalTimelineForDate(dateIso, container.repository)
            }
        }
    }

    val dateDisplay = remember(selectedDate, today) {
        when (selectedDate) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> selectedDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Date Navigator: < Today / Custom Date > + Calendar
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selectedDate = selectedDate.minusDays(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Day")
                }
                Text(
                    text = dateDisplay,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showDatePicker = true }
                        .padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                IconButton(
                    onClick = { if (selectedDate.isBefore(today)) selectedDate = selectedDate.plusDays(1) },
                    enabled = selectedDate.isBefore(today)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Day")
                }
                IconButton(onClick = { showDatePicker = true }) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = "Custom Date")
                }
            }
        }

        // 5 Filter Tabs
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(StatsTab.entries) { tab ->
                FilterChip(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    label = { Text(tab.label) }
                )
            }
        }

        if (!hasUsage) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Usage Access permission is required to display analytics and timeline.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            when (selectedTab) {
                StatsTab.SCREEN_TIME, StatsTab.APP_LAUNCHES, StatsTab.BROWSING_TIME -> {
                    val itemsList = when (selectedTab) {
                        StatsTab.BROWSING_TIME -> breakdown.filter { it.packageName in RuleEvaluator.BROWSER_PACKAGES }
                        StatsTab.APP_LAUNCHES -> breakdown.sortedByDescending { it.launchCount }
                        else -> breakdown
                    }
                    val maxMs = itemsList.maxOfOrNull { it.foregroundTimeMs }?.coerceAtLeast(1L) ?: 1L
                    val maxLaunches = itemsList.maxOfOrNull { it.launchCount }?.coerceAtLeast(1) ?: 1

                    if (itemsList.isEmpty()) {
                        Text(
                            text = "No usage data recorded for $dateDisplay.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Usage Overview",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 12.dp)
                                )
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(itemsList, key = { it.packageName }) { item ->
                                        val ratio = if (selectedTab == StatsTab.APP_LAUNCHES) {
                                            item.launchCount.toFloat() / maxLaunches.toFloat()
                                        } else {
                                            item.foregroundTimeMs.toFloat() / maxMs.toFloat()
                                        }.coerceIn(0f, 1f)

                                        val rightText = if (selectedTab == StatsTab.APP_LAUNCHES) {
                                            "${item.launchCount} launches"
                                        } else {
                                            formatDurationWithSeconds(item.foregroundTimeMs)
                                        }

                                        UsageOverviewRow(
                                            item = item,
                                            rightLabel = rightText,
                                            ratio = ratio,
                                            onOpenTimeline = { onAppClick(item.packageName) },
                                            onQuickBlock = {
                                                scope.launch {
                                                    val current = container.quickActionsStore.getSnapshot()
                                                    container.quickActionsStore.setQuickBlockedApps(
                                                        current.quickBlockedApps + item.packageName
                                                    )
                                                    Toast.makeText(
                                                        context,
                                                        "${item.appName} added to Quick Block",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                StatsTab.SCREEN_UNLOCKS -> {
                    val unlockEvents = timeline.filterIsInstance<GlobalTimelineItem.ScreenState>()
                    val unlocksCount = unlockEvents.count { !it.isLocked }
                    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Screen Unlocks ($unlocksCount)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (unlockEvents.isEmpty()) {
                                Text(
                                    text = "No screen lock/unlock events recorded for $dateDisplay.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    itemsIndexed(unlockEvents) { idx, ev ->
                                        TimelineNodeRow(
                                            item = ev,
                                            timeFormatted = timeFmt.format(Date(ev.timestampMs)),
                                            showConnector = idx != unlockEvents.lastIndex,
                                            onAppClick = {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                StatsTab.USAGE_TIMELINE -> {
                    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = selectedDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy")),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )

                            if (timeline.isEmpty()) {
                                Text(
                                    text = "No timeline events recorded for $dateDisplay.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyColumn {
                                    itemsIndexed(timeline) { index, item ->
                                        TimelineNodeRow(
                                            item = item,
                                            timeFormatted = timeFmt.format(Date(item.timestampMs)),
                                            showConnector = index != timeline.lastIndex,
                                            onAppClick = onAppClick
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val todayUtcMs = remember(today) {
            today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val initialMs = remember(selectedDate) {
            selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMs,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis <= todayUtcMs
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val picked = datePickerState.selectedDateMillis
                    if (picked != null) {
                        selectedDate = Instant.ofEpochMilli(picked).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) {
                    Text("View")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun UsageOverviewRow(
    item: AppUsageSummary,
    rightLabel: String,
    ratio: Float,
    onOpenTimeline: () -> Unit,
    onQuickBlock: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenTimeline),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppIconImage(packageName = item.packageName, size = 38.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(item.appName, fontWeight = FontWeight.SemiBold)
                Text(
                    rightLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Options")
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("View 24h Timeline") },
                    onClick = {
                        menuExpanded = false
                        onOpenTimeline()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Quick Block App") },
                    onClick = {
                        menuExpanded = false
                        onQuickBlock()
                    }
                )
            }
        }
    }
}

@Composable
private fun TimelineNodeRow(
    item: GlobalTimelineItem,
    timeFormatted: String,
    showConnector: Boolean,
    onAppClick: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (item is GlobalTimelineItem.AppUsage) {
                    Modifier.clickable { onAppClick(item.packageName) }
                } else Modifier
            ),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                when (item) {
                    is GlobalTimelineItem.AppUsage -> AppIconImage(packageName = item.packageName, size = 28.dp)
                    is GlobalTimelineItem.ScreenState -> Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (item.isLocked) Color(0xFF93C5FD) else Color(0xFF34D399)
                            )
                    )
                }
            }
            if (showConnector) {
                Canvas(
                    modifier = Modifier
                        .width(2.dp)
                        .height(26.dp)
                ) {
                    drawLine(
                        color = Color.Gray.copy(alpha = 0.5f),
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 4.dp)
        ) {
            Text(
                text = when (item) {
                    is GlobalTimelineItem.AppUsage -> item.appName
                    is GlobalTimelineItem.ScreenState -> if (item.isLocked) "Screen Locked" else "Screen Unlocked"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = timeFormatted,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            text = when (item) {
                is GlobalTimelineItem.AppUsage -> formatTimelineDuration(item.durationMs)
                is GlobalTimelineItem.ScreenState -> "After: ${formatTimelineDuration(item.sincePreviousMs)}"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

private fun formatDurationWithSeconds(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return when {
        hrs > 0 -> "%02d hrs %02d mins".format(hrs, mins)
        mins > 0 -> "%02d mins %02d sec".format(mins, secs)
        else -> "%02d sec".format(secs)
    }
}

private fun formatTimelineDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return when {
        mins >= 60 -> "${mins / 60}h ${mins % 60}m"
        mins > 0 -> "%02d min".format(mins)
        else -> "%02d sec".format(secs)
    }
}
