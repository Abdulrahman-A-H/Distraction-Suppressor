package com.focusshield.app.ui.modes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.core.model.StrictLockEntity

@Composable
fun ModesScreen(
    container: AppContainer,
    onOpenBlocks: () -> Unit,
    onOpenFocus: () -> Unit,
    onOpenTakeBreak: () -> Unit,
    onOpenStrictMode: () -> Unit
) {
    val profiles by container.repository.observeProfiles().collectAsState(initial = emptyList())
    val takeBreak by container.takeBreakStore.stateFlow.collectAsState(initial = TakeBreakState())
    val strict by container.repository.observeStrictLock().collectAsState(initial = StrictLockEntity())
    val timer by container.focusTimer.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Focus Modes",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        ModeHubCard(
            icon = Icons.Default.Block,
            title = "Block Profiles",
            subtitle = "${profiles.count { it.profile.isEnabled }} active of ${profiles.size} profiles",
            onClick = onOpenBlocks
        )
        ModeHubCard(
            icon = Icons.Default.Timer,
            title = "Pomodoro / Focus Timer",
            subtitle = if (timer.isRunning) "Session running now" else "Timed deep-work session linked to a profile",
            onClick = onOpenFocus
        )
        ModeHubCard(
            icon = Icons.Default.Coffee,
            title = "Take a Break Mode",
            subtitle = if (takeBreak.isCurrentlyLocked()) "Phone is currently sealed" else "Lock entire phone except essential & whitelisted apps",
            onClick = onOpenTakeBreak
        )
        ModeHubCard(
            icon = Icons.Default.Lock,
            title = "Strictness Level",
            subtitle = if (strict.isActive) "Protection active (${strict.lockType.name})" else "Normal Mode — tap to enable PIN or Strict Timer",
            onClick = onOpenStrictMode
        )
    }
}

@Composable
private fun ModeHubCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
