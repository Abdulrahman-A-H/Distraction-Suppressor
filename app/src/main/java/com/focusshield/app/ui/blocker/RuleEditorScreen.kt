package com.focusshield.app.ui.blocker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.model.BlockProfileEntity
import com.focusshield.app.core.model.BlockedTargetEntity
import com.focusshield.app.core.model.RuleType
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.engine.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditorScreen(
    container: AppContainer,
    profileId: Long?,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("Social Detox") }
    var ruleType by remember { mutableStateOf(RuleType.ALWAYS) }
    var dailyLimitMinutes by remember { mutableIntStateOf(30) }
    var maxLaunches by remember { mutableIntStateOf(5) }
    var urlPatternsText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    val selectedPackages = remember { mutableStateListOf<String>() }
    val selectedShortForm = remember { mutableStateListOf<TargetType>() }
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }

    LaunchedEffect(profileId) {
        installedApps = withContext(Dispatchers.IO) {
            container.usageMonitor.getInstalledLaunchableApps()
        }
        if (profileId != null && profileId > 0L) {
            val existing = container.repository.getProfileById(profileId)
            if (existing != null) {
                name = existing.profile.name
                ruleType = existing.profile.ruleType
                dailyLimitMinutes = existing.profile.dailyLimitMinutes
                maxLaunches = existing.profile.maxLaunches
                selectedPackages.clear()
                selectedShortForm.clear()
                val urls = mutableListOf<String>()
                existing.targets.forEach { t ->
                    when (t.targetType) {
                        TargetType.APP -> selectedPackages.add(t.packageName)
                        TargetType.URL -> urls.add(t.urlPattern)
                        else -> selectedShortForm.add(t.targetType)
                    }
                }
                urlPatternsText = urls.joinToString(", ")
            }
        }
    }

    val filteredApps = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (profileId == null || profileId == 0L) "New Block Profile" else "Edit Block Profile",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Profile Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RuleType.entries.forEach { type ->
                FilterChip(
                    selected = ruleType == type,
                    onClick = { ruleType = type },
                    label = { Text(type.name) }
                )
            }
        }

        if (ruleType == RuleType.DAILY_LIMIT) {
            OutlinedTextField(
                value = dailyLimitMinutes.toString(),
                onValueChange = { dailyLimitMinutes = it.toIntOrNull()?.coerceAtLeast(1) ?: 30 },
                label = { Text("Daily Limit (minutes)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else if (ruleType == RuleType.LAUNCH_COUNT) {
            OutlinedTextField(
                value = maxLaunches.toString(),
                onValueChange = { maxLaunches = it.toIntOrNull()?.coerceAtLeast(1) ?: 5 },
                label = { Text("Max Launches Per Day") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text("Short-Form Video Blockers", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                TargetType.YOUTUBE_SHORTS to "YouTube Shorts",
                TargetType.IG_REELS to "IG Reels",
                TargetType.FB_REELS to "FB Reels",
                TargetType.TIKTOK to "TikTok",
                TargetType.WHATSAPP_STATUS to "WA Updates/Status"
            ).forEach { (type, label) ->
                val selected = type in selectedShortForm
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (selected) selectedShortForm.remove(type) else selectedShortForm.add(type)
                    },
                    label = { Text(label) }
                )
            }
        }

        OutlinedTextField(
            value = urlPatternsText,
            onValueChange = { urlPatternsText = it },
            label = { Text("Blocked URLs (comma-separated, e.g. reddit.com, x.com)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search Installed Apps (${selectedPackages.size} selected)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(filteredApps, key = { it.packageName }) { app ->
                val checked = app.packageName in selectedPackages
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (checked) selectedPackages.remove(app.packageName)
                            else selectedPackages.add(app.packageName)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { isChecked ->
                            if (isChecked) selectedPackages.add(app.packageName)
                            else selectedPackages.remove(app.packageName)
                        }
                    )
                    Column {
                        Text(app.appName, fontWeight = FontWeight.Medium)
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                scope.launch {
                    val targets = buildList {
                        selectedPackages.forEach { pkg ->
                            add(BlockedTargetEntity(profileId = 0L, packageName = pkg, targetType = TargetType.APP))
                        }
                        selectedShortForm.forEach { sf ->
                            add(BlockedTargetEntity(profileId = 0L, packageName = sf.name, targetType = sf))
                        }
                        urlPatternsText.split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { url ->
                                add(
                                    BlockedTargetEntity(
                                        profileId = 0L,
                                        packageName = "browser",
                                        targetType = TargetType.URL,
                                        urlPattern = url
                                    )
                                )
                            }
                    }
                    val entity = BlockProfileEntity(
                        id = profileId ?: 0L,
                        name = name.ifBlank { "Focus Rule" },
                        ruleType = ruleType,
                        dailyLimitMinutes = dailyLimitMinutes,
                        maxLaunches = maxLaunches
                    )
                    container.repository.saveProfile(entity, targets)
                    onSaved()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save Profile")
        }
    }
}
