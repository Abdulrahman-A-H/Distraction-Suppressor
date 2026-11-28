package com.focusshield.app.ui.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(container: AppContainer) {
    val timerState by container.focusTimer.state.collectAsState()
    val profiles by container.repository.observeProfiles().collectAsState(initial = emptyList())

    var selectedMinutes by remember { mutableIntStateOf(25) }
    var selectedProfileId by remember { mutableStateOf<Long?>(null) }

    val mins = timerState.remainingSeconds / 60
    val secs = timerState.remainingSeconds % 60
    val timeFormatted = "%02d:%02d".format(mins, secs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Focus Timer",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth()
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (timerState.isRunning) timeFormatted else "%02d:00".format(selectedMinutes),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (timerState.isRunning) "Deep Focus Active" else "Ready to focus",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!timerState.isRunning) {
            Text("Duration", style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(15, 25, 45, 60).forEach { m ->
                    FilterChip(
                        selected = selectedMinutes == m,
                        onClick = { selectedMinutes = m },
                        label = { Text("${m}m") }
                    )
                }
            }

            if (profiles.isNotEmpty()) {
                Text(
                    "Auto-Enable Block Profile",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = selectedProfileId == null,
                        onClick = { selectedProfileId = null },
                        label = { Text("None") }
                    )
                    profiles.forEach { item ->
                        FilterChip(
                            selected = selectedProfileId == item.profile.id,
                            onClick = { selectedProfileId = item.profile.id },
                            label = { Text(item.profile.name) }
                        )
                    }
                }
            }

            Button(
                onClick = { container.focusTimer.start(selectedMinutes, selectedProfileId) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Start Focus Session")
            }
        } else {
            OutlinedButton(
                onClick = { container.focusTimer.stop() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Stop Session")
            }
        }
    }
}
