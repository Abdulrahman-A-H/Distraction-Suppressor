package com.focusshield.app.ui.takebreak

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.FocusShieldApp
import com.focusshield.app.core.data.EssentialPackages
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.ui.theme.FocusShieldTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TakeBreakLockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as FocusShieldApp).container
        setContent {
            FocusShieldTheme {
                TakeBreakLockContent(
                    container = container,
                    onUnlocked = { finish() }
                )
            }
        }
    }
}

@Composable
private fun TakeBreakLockContent(
    container: com.focusshield.app.AppContainer,
    onUnlocked: () -> Unit
) {
    // Disable hardware/gesture back button while sealed
    BackHandler(enabled = true) {}

    val context = LocalContext.current
    val state by container.takeBreakStore.stateFlow.collectAsState(initial = TakeBreakState())
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state.isActive, state.untilEpochMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            if (!state.isCurrentlyLocked(nowMs)) {
                onUnlocked()
                break
            }
            delay(1_000L)
        }
    }

    val allowedApps = remember(state.customWhitelist) {
        EssentialPackages.getAllowedLaunchablePackages(context, state.customWhitelist)
            .map { pkg -> pkg to container.usageMonitor.resolveAppName(pkg) }
            .sortedBy { it.second.lowercase() }
    }

    val remainingSec = ((state.untilEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
    val hrs = remainingSec / 3600
    val mins = (remainingSec % 3600) / 60
    val secs = remainingSec % 60
    val unlockStr = remember(state.untilEpochMs) {
        SimpleDateFormat("EEE, MMM dd • HH:mm", Locale.getDefault()).format(Date(state.untilEpochMs))
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = "Take a Break Mode",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "%02d:%02d:%02d".format(hrs, mins, secs),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Unlocks at $unlockStr",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Allowed Apps",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allowedApps, key = { it.first }) { (pkg, appName) ->
                            Button(
                                onClick = {
                                    val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                                    if (launchIntent != null) {
                                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(launchIntent)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(appName)
                            }
                        }
                    }
                }
            }
        }
    }
}
