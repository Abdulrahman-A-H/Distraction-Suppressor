package com.focusshield.app.ui.stats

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StatsTab(val label: String) {
    SCREEN_TIME("Screen Time"),
    USAGE_TIMELINE("Usage Timeline"),
    BROWSING_TIME("Browsing Time")
}

@Composable
fun StatsScreen(
    container: AppContainer,
    onAppClick: (String) -> Unit
) {
    val context = LocalContext.current
    val hasUsage = remember { PermissionHelper.hasUsageStatsPermission(context) }
    var selectedTab by remember { mutableStateOf(StatsTab.SCREEN_TIME) }
    var breakdown by remember { mutableStateOf<List<AppUsageSummary>>(emptyList()) }
    var timeline by remember { mutableStateOf<List<GlobalTimelineItem>>(emptyList()) }

    LaunchedEffect(hasUsage) {
        if (hasUsage) {
            withContext(Dispatchers.IO) {
                container.usageMonitor.syncRecentHistoryToDatabase(container.repository)
                breakdown = container.usageMonitor.getTodayUsageBreakdown()
                timeline = container.usageMonitor.getTodayGlobalTimeline()
            }
        }
    }

    val totalMs = breakdown.sumOf { it.foregroundTimeMs }.coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Analytics",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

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
                StatsTab.SCREEN_TIME, StatsTab.BROWSING_TIME -> {
                    val filtered = if (selectedTab == StatsTab.BROWSING_TIME) {
                        breakdown.filter { it.packageName in RuleEvaluator.BROWSER_PACKAGES }
                    } else breakdown
                    val tabTotal = filtered.sumOf { it.foregroundTimeMs }.coerceAtLeast(1L)

                    Text(
                        text = "Total: ${formatDuration(filtered.sumOf { it.foregroundTimeMs })}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    if (filtered.isEmpty()) {
                        Text(
                            text = "No usage data recorded for today yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(filtered, key = { it.packageName }) { item ->
                                val ratio = (item.foregroundTimeMs.toFloat() / tabTotal.toFloat()).coerceIn(0f, 1f)
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onAppClick(item.packageName) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        AppIconImage(packageName = item.packageName, size = 36.dp)
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(item.appName, fontWeight = FontWeight.SemiBold)
                                                Text(formatDuration(item.foregroundTimeMs))
                                            }
                                            LinearProgressIndicator(
                                                progress = { ratio },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                StatsTab.USAGE_TIMELINE -> {
                    val dateStr = remember {
                        SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date())
                    }
                    val timeFmt = remember {
                        SimpleDateFormat("hh:mm a", Locale.getDefault())
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = dateStr,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )

                            if (timeline.isEmpty()) {
                                Text(
                                    text = "No timeline events recorded today yet.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyColumn {
                                    itemsIndexed(timeline) { index, item ->
                                        val isLast = index == timeline.lastIndex
                                        TimelineNodeRow(
                                            item = item,
                                            timeFormatted = timeFmt.format(Date(item.timestampMs)),
                                            showConnector = !isLast,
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
        // Left icon + dashed connector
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

        // Middle title & timestamp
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

        // Right duration badge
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

private fun formatDuration(ms: Long): String {
    val totalMinutes = (ms / 60_000L).toInt()
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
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
