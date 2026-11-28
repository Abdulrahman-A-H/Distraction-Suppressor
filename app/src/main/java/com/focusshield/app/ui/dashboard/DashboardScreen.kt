package com.focusshield.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focusshield.app.AppContainer
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.core.extensions.ExtensionRegistry
import com.focusshield.app.core.permissions.PermissionHelper

@Composable
fun DashboardScreen(
    container: AppContainer,
    onOpenPermissions: () -> Unit,
    onOpenStrictMode: () -> Unit,
    onOpenTakeBreak: () -> Unit,
    onOpenFocus: () -> Unit,
    onOpenBlocks: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permStatus by remember { mutableStateOf(PermissionHelper.getStatus(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permStatus = PermissionHelper.getStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val profiles by container.repository.observeProfiles().collectAsState(initial = emptyList())
    val blockedToday by container.repository.observeBlockedToday().collectAsState(initial = 0)
    val strictState by container.repository.observeStrictLock().collectAsState(
        initial = com.focusshield.app.core.model.StrictLockEntity()
    )
    val takeBreakState by container.takeBreakStore.stateFlow.collectAsState(initial = TakeBreakState())
    val timerState by container.focusTimer.state.collectAsState()

    val activeProfilesCount = profiles.count { it.profile.isEnabled }
    val strictActive = strictState.isActive &&
        (strictState.lockedUntilEpochMs == 0L || System.currentTimeMillis() < strictState.lockedUntilEpochMs)
    val takeBreakActive = takeBreakState.isCurrentlyLocked()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "FocusShield",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        // Service Health Watchdog Banner
        if (!permStatus.allCoreGranted || !permStatus.batteryOptimizationIgnored) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Service Health Warning", fontWeight = FontWeight.Bold)
                        Text(
                            if (!permStatus.allCoreGranted)
                                "Core blocking permissions are missing or killed by the OS."
                            else
                                "Disable battery optimization so the blocker stays alive.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(onClick = onOpenPermissions) { Text("Fix") }
                }
            }
        }

        // Summary Metrics
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard(
                title = "Blocked Today",
                value = blockedToday.toString(),
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                title = "Active Rules",
                value = activeProfilesCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }

        // Strict Mode Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (strictActive) Icons.Default.Lock else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (strictActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (strictActive) "Strict Mode Locked" else "Strict Mode Unlocked",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (strictActive) "Rules and Settings are protected." else "Lock your rules to prevent impulse changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onOpenStrictMode) {
                    Text(if (strictActive) "View" else "Lock")
                }
            }
        }

        // Quick Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = onOpenFocus, modifier = Modifier.weight(1f)) {
                Text(if (timerState.isRunning) "Focus Running" else "Start Focus")
            }
            OutlinedButton(onClick = onOpenBlocks, modifier = Modifier.weight(1f)) {
                Text("Manage Blocks")
            }
        }

        // Take a Break Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (takeBreakActive) "Take a Break: LOCKED" else "Take a Break Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (takeBreakActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (takeBreakActive) "Only essential & whitelisted apps allowed." else "Lock entire phone except Calls, SMS, Clock, Contacts & your whitelist.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onOpenTakeBreak) {
                    Text(if (takeBreakActive) "Status" else "Start")
                }
            }
        }

        // Custom Personal Extensions Slot
        ExtensionRegistry.extensions.forEach { ext ->
            ext.DashboardCard()
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
