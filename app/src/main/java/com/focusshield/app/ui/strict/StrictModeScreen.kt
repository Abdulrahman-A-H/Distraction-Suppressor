package com.focusshield.app.ui.strict

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.model.LockType
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.ui.components.DateTimeEndPicker
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StrictModeScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val strictState by container.repository.observeStrictLock().collectAsState(initial = StrictLockEntity())

    val now = System.currentTimeMillis()
    val isTimerLocked = strictState.isActive &&
        strictState.lockType == LockType.TIMER &&
        (strictState.lockedUntilEpochMs == 0L || now < strictState.lockedUntilEpochMs)
    val isPinLocked = strictState.isActive && strictState.lockType == LockType.PIN
    val isLocked = isTimerLocked || isPinLocked

    var selectedMode by remember { mutableStateOf(LockType.TIMER) }
    var endEpochMs by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60_000L) }
    var pinInput by remember { mutableStateOf("") }
    var unlockPinInput by remember { mutableStateOf("") }
    var unlockError by remember { mutableStateOf(false) }
    var blockSettings by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Strictness Level",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val label = when {
                    isTimerLocked -> "Level 3: Strict Timer Lock"
                    isPinLocked -> "Level 2: PIN Protected Mode"
                    else -> "Level 1: Normal Mode"
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isLocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                )
                if (isTimerLocked && strictState.lockedUntilEpochMs > 0L) {
                    val formatted = SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault())
                        .format(Date(strictState.lockedUntilEpochMs))
                    Text(
                        text = "Locked until $formatted. Cannot be unlocked early.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (isPinLocked) {
                    Text(
                        text = "Enter your PIN below to return to Normal Mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Make any changes freely, or upgrade to PIN / Strict Lock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (isPinLocked) {
            OutlinedTextField(
                value = unlockPinInput,
                onValueChange = { unlockPinInput = it; unlockError = false },
                label = { Text("Enter PIN to Unlock") },
                isError = unlockError,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    if (sha256(unlockPinInput) == strictState.pinHash) {
                        scope.launch {
                            container.repository.updateStrictLock(StrictLockEntity(id = 1, isActive = false))
                            unlockPinInput = ""
                        }
                    } else {
                        unlockError = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Unlock to Normal Mode")
            }
        } else if (!isLocked) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedMode == LockType.PIN,
                    onClick = { selectedMode = LockType.PIN },
                    label = { Text("Level 2: PIN Lock") }
                )
                FilterChip(
                    selected = selectedMode == LockType.TIMER,
                    onClick = { selectedMode = LockType.TIMER },
                    label = { Text("Level 3: Strict Timer") }
                )
            }

            if (selectedMode == LockType.PIN) {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { Text("Set 4+ digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                DateTimeEndPicker(
                    selectedEndEpochMs = endEpochMs,
                    onEndEpochMsChanged = { endEpochMs = it }
                )
            }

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
                        if (selectedMode == LockType.PIN) {
                            if (pinInput.length >= 4) {
                                container.repository.updateStrictLock(
                                    StrictLockEntity(
                                        id = 1,
                                        isActive = true,
                                        lockType = LockType.PIN,
                                        pinHash = sha256(pinInput),
                                        lockedUntilEpochMs = 0L,
                                        blockSystemSettings = blockSettings
                                    )
                                )
                                pinInput = ""
                            }
                        } else {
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
                    }
                },
                enabled = selectedMode != LockType.PIN || pinInput.length >= 4,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (selectedMode == LockType.PIN) "Activate PIN Mode" else "Activate Strict Timer")
            }
        }
    }
}

private fun sha256(text: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
    return bytes.joinToString("") { "%02x".format(it) }
}
