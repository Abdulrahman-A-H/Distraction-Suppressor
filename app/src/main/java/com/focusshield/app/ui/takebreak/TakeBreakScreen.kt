package com.focusshield.app.ui.takebreak

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.engine.InstalledAppInfo
import com.focusshield.app.ui.components.AppIconImage
import com.focusshield.app.ui.components.DateTimeEndPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TakeBreakScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by container.takeBreakStore.stateFlow.collectAsState(initial = TakeBreakState())

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.isActive) {
        while (state.isActive) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val isLocked = state.isCurrentlyLocked(nowMs)
    var endEpochMs by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60_000L) }
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            container.usageMonitor.getInstalledLaunchableApps()
        }
    }

    val savedWhitelist = state.customWhitelist

    val filteredApps = remember(installedApps, searchQuery, savedWhitelist) {
        val base = if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
        // Show already-whitelisted apps at the top for quick review
        base.sortedByDescending { it.packageName in savedWhitelist }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Take a Break Mode",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isLocked) "PHONE LOCKED" else "Always Allowed (Non-Negotiable)",
                    fontWeight = FontWeight.Bold,
                    color = if (isLocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
                if (isLocked) {
                    val remainingSec = ((state.untilEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
                    val hrs = remainingSec / 3600
                    val mins = (remainingSec % 3600) / 60
                    val secs = remainingSec % 60
                    val unlockStr = SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault())
                        .format(Date(state.untilEpochMs))
                    Text(
                        text = "Remaining: %02d:%02d:%02d".format(hrs, mins, secs),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Unlocks at $unlockStr. Cannot be cancelled early.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Phone/Dialer, Messages, Clock/Alarms, Contacts, and your saved Whitelist stay accessible.",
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

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Saved Whitelist (${savedWhitelist.size} apps allowed)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(modifier = Modifier.weight(1f)) {
                items(filteredApps, key = { it.packageName }) { app ->
                    val checked = app.packageName in savedWhitelist
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = if (checked) savedWhitelist - app.packageName else savedWhitelist + app.packageName
                                scope.launch { container.takeBreakStore.setCustomWhitelist(next) }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                val next = if (isChecked) savedWhitelist + app.packageName else savedWhitelist - app.packageName
                                scope.launch { container.takeBreakStore.setCustomWhitelist(next) }
                            }
                        )
                        AppIconImage(packageName = app.packageName, size = 32.dp)
                        Text(app.appName, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Button(
                onClick = { showConfirmDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Lock Phone (Take a Break)")
            }
        }
    }

    if (showConfirmDialog) {
        val unlockStr = SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault()).format(Date(endEpochMs))
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Confirm Take a Break") },
            text = {
                Text("All apps except essential ones and your ${savedWhitelist.size} whitelisted apps will be blocked until $unlockStr. You cannot cancel this early.")
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        container.takeBreakStore.activate(endEpochMs, savedWhitelist)
                        context.startActivity(
                            Intent(context, TakeBreakLockActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                        )
                    }
                    showConfirmDialog = false
                }) {
                    Text("Lock Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
