package com.focusshield.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.engine.UsageSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTimelineScreen(
    container: AppContainer,
    packageName: String,
    onBack: () -> Unit
) {
    val appName = remember(packageName) { container.usageMonitor.resolveAppName(packageName) }
    var sessions by remember { mutableStateOf<List<UsageSession>>(emptyList()) }

    LaunchedEffect(packageName) {
        sessions = withContext(Dispatchers.IO) {
            container.usageMonitor.getTodayAppSessions(packageName)
        }
    }

    val startOfDayMs = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val dayDurationMs = 24 * 60 * 60_000f
    val totalMs = sessions.sumOf { it.durationMs }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("$appName Timeline") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "24-Hour Activity (${sessions.size} sessions • ${formatSessionDuration(totalMs)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    val dimColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    val activeColor = MaterialTheme.colorScheme.primary
                    val markerColor = MaterialTheme.colorScheme.secondary

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        val barTop = size.height * 0.25f
                        val barHeight = size.height * 0.5f

                        // Dimmed 24h baseline
                        drawRoundRect(
                            color = dimColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barHeight),
                            cornerRadius = CornerRadius(10f, 10f)
                        )

                        // Hour tick marks
                        for (h in 0..24 step 6) {
                            val x = (h / 24f) * size.width
                            drawLine(
                                color = Color.Gray.copy(alpha = 0.4f),
                                start = Offset(x, barTop),
                                end = Offset(x, barTop + barHeight),
                                strokeWidth = 2f
                            )
                        }

                        // Highlighted active sessions with start & end dot markers
                        sessions.forEach { s ->
                            val startRatio = ((s.startMs - startOfDayMs) / dayDurationMs).coerceIn(0f, 1f)
                            val endRatio = ((s.endMs - startOfDayMs) / dayDurationMs).coerceIn(startRatio, 1f)
                            val startX = startRatio * size.width
                            val endX = (endRatio * size.width).coerceAtLeast(startX + 4f)

                            drawRoundRect(
                                color = activeColor,
                                topLeft = Offset(startX, barTop),
                                size = Size(endX - startX, barHeight),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                            drawCircle(color = markerColor, radius = 5f, center = Offset(startX, barTop))
                            drawCircle(color = markerColor, radius = 5f, center = Offset(endX, barTop + barHeight))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("00:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("06:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("12:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("18:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("24:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (sessions.isEmpty()) {
                Text(
                    text = "No recorded sessions for $appName today.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val timeFmt = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sessions.reversed()) { s ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${timeFmt.format(Date(s.startMs))}  →  ${timeFmt.format(Date(s.endMs))}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = formatSessionDuration(s.durationMs),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatSessionDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(1L)
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return when {
        hrs > 0 -> "${hrs}h ${mins}m"
        mins > 0 -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}
