package com.focusshield.app.ui.blocker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.model.StrictLockEntity
import kotlinx.coroutines.launch

@Composable
fun BlocksScreen(
    container: AppContainer,
    onCreateProfile: () -> Unit,
    onEditProfile: (Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    val profiles by container.repository.observeProfiles().collectAsState(initial = emptyList())
    val strictState by container.repository.observeStrictLock().collectAsState(initial = StrictLockEntity())
    val strictActive = strictState.isActive &&
        (strictState.lockedUntilEpochMs == 0L || System.currentTimeMillis() < strictState.lockedUntilEpochMs)

    Scaffold(
        floatingActionButton = {
            if (!strictActive) {
                FloatingActionButton(onClick = onCreateProfile) {
                    Icon(Icons.Default.Add, contentDescription = "Add Block Profile")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Block Profiles",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (strictActive) {
                    Icon(Icons.Default.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.secondary)
                }
            }

            if (profiles.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("No block profiles yet", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Tap + to block distracting apps, YouTube Shorts, Instagram/Facebook Reels, or websites.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(profiles, key = { it.profile.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !strictActive) { onEditProfile(item.profile.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.profile.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${item.profile.ruleType.name} • ${item.targets.size} targets",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!strictActive) {
                                    IconButton(onClick = {
                                        scope.launch { container.repository.deleteProfile(item.profile) }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                                    }
                                }
                                Switch(
                                    checked = item.profile.isEnabled,
                                    enabled = !strictActive || !item.profile.isEnabled,
                                    onCheckedChange = { enabled ->
                                        scope.launch {
                                            container.repository.setProfileEnabled(item.profile.id, enabled)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
