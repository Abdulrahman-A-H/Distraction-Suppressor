package com.focusshield.app.ui.strict

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.model.LockType
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.ui.components.DateTimeEndPicker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StrictModeScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val strictState by container.repository.observeStrictLock().collectAsState(initial = StrictLockEntity())

    val now = System.currentTimeMillis()
    val isLocked = strictState.isActive &&
        (strictState.lockedUntilEpochMs == 0L || now < strictState.lockedUntilEpochMs)

    var endEpochMs by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60_000L) }
    var blockSettings by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Strict Mode",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isLocked) "LOCKED" else "UNLOCKED",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isLocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                )
                if (isLocked && strictState.lockedUntilEpochMs > 0L) {
                    val formatted = SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault())
                        .format(Date(strictState.lockedUntilEpochMs))
                    Text(
                        text = "Locked until $formatted. Profiles cannot be edited or deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Lock your rules until a chosen duration or exact date & clock time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!isLocked) {
            DateTimeEndPicker(
                selectedEndEpochMs = endEpochMs,
                onEndEpochMsChanged = { endEpochMs = it }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Settings Tamper Guard", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Blocks Android Settings when viewing FocusShield Accessibility/App Info.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = blockSettings, onCheckedChange = { blockSettings = it })
            }

            Button(
                onClick = {
                    scope.launch {
                        container.repository.updateStrictLock(
                            StrictLockEntity(
                                id = 1,
                                isActive = true,
                                lockType = LockType.TIMER,
                                lockedUntilEpochMs = endEpochMs,
                                blockSystemSettings = blockSettings
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Activate Strict Mode")
            }
        }
    }
}
