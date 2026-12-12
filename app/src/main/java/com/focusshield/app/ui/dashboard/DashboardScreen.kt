package com.focusshield.app.ui.dashboard

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focusshield.app.AppContainer
import com.focusshield.app.core.data.QuickActionsState
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.core.extensions.ExtensionRegistry
import com.focusshield.app.core.model.LockType
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.core.permissions.PermissionHelper
import com.focusshield.app.engine.DashboardAnalytics
import com.focusshield.app.engine.RuleEvaluator
import com.focusshield.app.ui.components.AppIconImage
import com.focusshield.app.ui.takebreak.TakeBreakLockActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenStrictMode: () -> Unit,
    onOpenTakeBreak: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenCreateProfile: () -> Unit,
    onEditProfile: (Long) -> Unit,
    onOpenQuickApps: () -> Unit,
    onOpenQuickSites: () -> Unit,
    onOpenQuickKeywords: () -> Unit,
    onOpenQuickReels: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var permStatus by remember { mutableStateOf(PermissionHelper.getStatus(context)) }
    var analytics by remember { mutableStateOf(DashboardAnalytics()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permStatus = PermissionHelper.getStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(permStatus.usageStatsGranted) {
        if (permStatus.usageStatsGranted) {
            analytics = withContext(Dispatchers.IO) {
                container.usageMonitor.syncRecentHistoryToDatabase(container.repository)
                container.usageMonitor.getDashboardAnalytics(RuleEvaluator.BROWSER_PACKAGES)
            }
        }
    }

    val profiles by container.repository.observeProfiles().collectAsState(initial = emptyList())
    val strictState by container.repository.observeStrictLock().collectAsState(initial = StrictLockEntity())
    val takeBreakState by container.takeBreakStore.stateFlow.collectAsState(initial = TakeBreakState())
    val quickState by container.quickActionsStore.stateFlow.collectAsState(initial = QuickActionsState())

    val now = System.currentTimeMillis()
    val strictLevel = when {
        strictState.isActive && strictState.lockType == LockType.TIMER &&
            (strictState.lockedUntilEpochMs == 0L || now < strictState.lockedUntilEpochMs) -> 3
        strictState.isActive && strictState.lockType == LockType.PIN -> 2
        else -> 0
    }
    val strictLocked = strictLevel > 0
    val takeBreakActive = takeBreakState.isCurrentlyLocked(now)

    val greeting = remember {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> "Good Morning"
            hr < 17 -> "Good Afternoon"
            else -> "Good Evening"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "Menu")
            }
            IconButton(onClick = onOpenPermissions) {
                Icon(
                    Icons.Default.Notifications,
                    contentDescription = "Permissions Health",
                    tint = if (permStatus.allCoreGranted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                )
            }
        }

        Column {
            Text("Welcome", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(greeting, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }

        // Permission Banner
        if (!permStatus.allCoreGranted) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF4A3B39)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Grant the following permissions for FocusShield to work properly!",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            if (!permStatus.accessibilityEnabled) "Accessibility Permission" else "Core Permissions",
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(onClick = onOpenPermissions) { Text("Enable") }
                    }
                }
            }
        }

        // Analytics Carousel
        Text("Analytics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val deltaText = if (analytics.screenTimeDeltaPercent >= 0)
                    "+${analytics.screenTimeDeltaPercent}%" else "${analytics.screenTimeDeltaPercent}%"
                AnalyticsMiniCard(
                    icon = Icons.Default.Schedule,
                    label = "Screen Time",
                    value = formatHrsMins(analytics.todayScreenTimeMs),
                    delta = deltaText,
                    deltaPositive = analytics.screenTimeDeltaPercent <= 0,
                    onClick = onOpenAnalytics
                )
            }
            item {
                val launchDelta = if (analytics.launchesDelta >= 0)
                    "+${analytics.launchesDelta} launches" else "${analytics.launchesDelta} launches"
                AnalyticsMiniCard(
                    icon = Icons.Default.RocketLaunch,
                    label = "App Launches",
                    value = analytics.todayAppLaunches.toString(),
                    delta = launchDelta,
                    deltaPositive = analytics.launchesDelta <= 0,
                    onClick = onOpenAnalytics
                )
            }
            item {
                AnalyticsMiniCard(
                    icon = Icons.Default.Language,
                    label = "Browsing Time",
                    value = formatHrsMins(analytics.todayBrowsingTimeMs),
                    delta = "Browsers today",
                    deltaPositive = true,
                    onClick = onOpenAnalytics
                )
            }
        }

        // Purple Take a Break Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF6B3FA0)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenTakeBreak)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Coffee, contentDescription = null, tint = Color.White)
                    Text(
                        text = if (takeBreakActive) "Take a Break (LOCKED)" else "Take a Break",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                if (!takeBreakActive) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            30 to "30 min",
                            60 to "1 hour",
                            240 to "4 hours",
                            1440 to "1 Day"
                        ).forEach { (mins, label) ->
                            Surface(
                                color = Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        val until = System.currentTimeMillis() + mins * 60_000L
                                        container.takeBreakStore.activate(until, takeBreakState.customWhitelist)
                                        context.startActivity(
                                            Intent(context, TakeBreakLockActivity::class.java).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                            }
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = label,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        "Phone is sealed. Tap to view timer & allowed apps.",
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Gold Strictness Level Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF8C6B32)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenStrictMode)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color.White)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Strictness Level", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        repeat(3) { idx ->
                            val active = idx < strictLevel
                            Icon(
                                imageVector = if (active) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                Text(
                    text = when (strictLevel) {
                        3 -> "Strict Lock Mode"
                        2 -> "PIN Protected Mode"
                        else -> "Normal Mode"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = when (strictLevel) {
                        3 -> "Locked by timer. Rules cannot be altered."
                        2 -> "Protected by PIN. Enter PIN to edit rules."
                        else -> "Make any changes freely."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        // Quick Actions Grouped Card
        Text("Quick Actions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF395065)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                QuickActionNavRow(
                    icon = Icons.Default.Apps,
                    title = quickState.quickBlockedApps.size.toString(),
                    subtitle = "Apps Blocked",
                    onClick = { if (!strictLocked) onOpenQuickApps() }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                QuickActionNavRow(
                    icon = Icons.Default.Language,
                    title = quickState.quickBlockedSites.size.toString(),
                    subtitle = "Sites Blocked",
                    onClick = { if (!strictLocked) onOpenQuickSites() }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                QuickActionToggleRow(
                    icon = Icons.Default.TextFields,
                    statusLabel = if (quickState.keywordsEnabled) "On" else "Off",
                    subtitle = "Keywords Blocked (${quickState.blockedKeywords.size})",
                    checked = quickState.keywordsEnabled,
                    enabled = !strictLocked,
                    onCheckedChange = { scope.launch { container.quickActionsStore.setKeywordsEnabled(it) } },
                    onConfigure = { if (!strictLocked) onOpenQuickKeywords() }
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                QuickActionToggleRow(
                    icon = Icons.Default.Block,
                    statusLabel = if (quickState.adultContentEnabled) "On" else "Off",
                    subtitle = "Block Adult Content",
                    checked = quickState.adultContentEnabled,
                    enabled = !strictLocked,
                    onCheckedChange = { scope.launch { container.quickActionsStore.setAdultContentEnabled(it) } },
                    onConfigure = null
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                QuickActionToggleRow(
                    icon = Icons.Default.VideoLibrary,
                    statusLabel = if (quickState.reelsShortsEnabled) "On" else "Off",
                    subtitle = "Block Reels/Shorts",
                    checked = quickState.reelsShortsEnabled,
                    enabled = !strictLocked,
                    onCheckedChange = { scope.launch { container.quickActionsStore.setReelsShortsEnabled(it) } },
                    onConfigure = { if (!strictLocked) onOpenQuickReels() }
                )
            }
        }

        // Profiles Section
        Text("Profiles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF172554)),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !strictLocked, onClick = onOpenCreateProfile)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = Color.White)
                Text(
                    "ADD A NEW PROFILE",
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Color.White)
            }
        }

        profiles.forEach { item ->
            val appPackages = item.targets
                .filter { it.targetType == TargetType.APP }
                .map { it.packageName }
                .take(6)

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !strictLocked) { onEditProfile(item.profile.id) }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = item.profile.isEnabled,
                            enabled = !strictLocked || !item.profile.isEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { container.repository.setProfileEnabled(item.profile.id, enabled) }
                            }
                        )
                    }
                    if (appPackages.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            appPackages.forEach { pkg -> AppIconImage(packageName = pkg, size = 28.dp) }
                        }
                    } else {
                        Text(
                            "${item.profile.ruleType.name} • ${item.targets.size} targets",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Personal Extensions Slot
        ExtensionRegistry.extensions.forEach { it.DashboardCard() }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun AnalyticsMiniCard(
    icon: ImageVector,
    label: String,
    value: String,
    delta: String,
    deltaPositive: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .width(152.dp)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                delta,
                style = MaterialTheme.typography.labelSmall,
                color = if (deltaPositive) Color(0xFF4ADE80) else Color(0xFFF87171)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("View", style = MaterialTheme.typography.labelSmall)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun QuickActionNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color.White)
    }
}

@Composable
private fun QuickActionToggleRow(
    icon: ImageVector,
    statusLabel: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onConfigure: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(statusLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
            if (onConfigure != null) {
                Text(
                    "Configure →",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable(enabled = enabled, onClick = onConfigure)
                )
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

private fun formatHrsMins(ms: Long): String {
    val totalMins = (ms / 60_000L).toInt()
    val hrs = totalMins / 60
    val mins = totalMins % 60
    return "%02d hrs %02d mins".format(hrs, mins)
}
