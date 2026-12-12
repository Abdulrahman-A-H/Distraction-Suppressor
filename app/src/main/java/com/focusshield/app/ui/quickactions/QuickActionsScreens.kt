package com.focusshield.app.ui.quickactions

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.data.QuickActionsState
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.engine.InstalledAppInfo
import com.focusshield.app.ui.components.AppIconImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAppsScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state by container.quickActionsStore.stateFlow.collectAsState(initial = QuickActionsState())
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { container.usageMonitor.getInstalledLaunchableApps() }
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { it.appName.contains(query, true) || it.packageName.contains(query, true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quick Block Apps (${state.quickBlockedApps.size})") },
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in state.quickBlockedApps
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = state.quickBlockedApps.toMutableSet()
                                if (checked) next.remove(app.packageName) else next.add(app.packageName)
                                scope.launch { container.quickActionsStore.setQuickBlockedApps(next) }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                val next = state.quickBlockedApps.toMutableSet()
                                if (isChecked) next.add(app.packageName) else next.remove(app.packageName)
                                scope.launch { container.quickActionsStore.setQuickBlockedApps(next) }
                            }
                        )
                        AppIconImage(packageName = app.packageName, size = 32.dp)
                        Text(app.appName, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSitesScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state by container.quickActionsStore.stateFlow.collectAsState(initial = QuickActionsState())
    var input by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quick Block Sites (${state.quickBlockedSites.size})") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("e.g. reddit.com, x.com") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val clean = input.trim().lowercase()
                    if (clean.isNotEmpty()) {
                        scope.launch {
                            container.quickActionsStore.setQuickBlockedSites(state.quickBlockedSites + clean)
                            input = ""
                        }
                    }
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Add Site")
                }
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.quickBlockedSites.sorted()) { site ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(site, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            IconButton(onClick = {
                                scope.launch {
                                    container.quickActionsStore.setQuickBlockedSites(state.quickBlockedSites - site)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickKeywordsScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state by container.quickActionsStore.stateFlow.collectAsState(initial = QuickActionsState())
    var input by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Blocked Keywords (${state.blockedKeywords.size})") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Blocks any browser URL or search containing these keywords.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Add keyword") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val clean = input.trim().lowercase()
                    if (clean.isNotEmpty()) {
                        scope.launch {
                            container.quickActionsStore.setBlockedKeywords(state.blockedKeywords + clean)
                            container.quickActionsStore.setKeywordsEnabled(true)
                            input = ""
                        }
                    }
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Add Keyword")
                }
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.blockedKeywords.sorted()) { kw ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(kw, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            IconButton(onClick = {
                                scope.launch {
                                    container.quickActionsStore.setBlockedKeywords(state.blockedKeywords - kw)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickReelsConfigScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val state by container.quickActionsStore.stateFlow.collectAsState(initial = QuickActionsState())

    val options = listOf(
        TargetType.YOUTUBE_SHORTS to "YouTube Shorts (App & Browser)",
        TargetType.IG_REELS to "Instagram Reels (App & Browser)",
        TargetType.FB_REELS to "Facebook Reels (App & Browser)",
        TargetType.TIKTOK to "TikTok (App & Browser)",
        TargetType.WHATSAPP_STATUS to "WhatsApp Updates / Status"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configure Reels / Shorts") },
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            options.forEach { (type, label) ->
                val enabled = type in state.enabledShortFormTargets
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Switch(
                            checked = enabled,
                            onCheckedChange = { isChecked ->
                                val next = state.enabledShortFormTargets.toMutableSet()
                                if (isChecked) next.add(type) else next.remove(type)
                                scope.launch { container.quickActionsStore.setEnabledShortFormTargets(next) }
                            }
                        )
                    }
                }
            }
        }
    }
}
