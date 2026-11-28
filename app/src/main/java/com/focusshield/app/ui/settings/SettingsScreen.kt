package com.focusshield.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.focusshield.app.AppContainer
import com.focusshield.app.core.extensions.ExtensionRegistry
import com.focusshield.app.core.permissions.PermissionHelper
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenPermissions: () -> Unit,
    onOpenStrictMode: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var importJson by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings & Extensions",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("System & Protection", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = onOpenPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("Permissions & Battery Health")
                }
                OutlinedButton(onClick = onOpenStrictMode, modifier = Modifier.fillMaxWidth()) {
                    Text("Strict Mode Settings")
                }
                OutlinedButton(
                    onClick = { context.startActivity(PermissionHelper.deviceAdminIntent(context)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Enable Device Admin (Prevent Uninstall)")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline JSON Backup", fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = {
                        scope.launch {
                            val json = container.repository.exportProfilesJson()
                            clipboard.setText(AnnotatedString(json))
                            Toast.makeText(context, "Profiles JSON copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Export Profiles to Clipboard")
                }
                OutlinedTextField(
                    value = importJson,
                    onValueChange = { importJson = it },
                    label = { Text("Paste JSON to Restore") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val count = container.repository.importProfilesJson(importJson)
                                Toast.makeText(context, "Imported $count profiles", Toast.LENGTH_SHORT).show()
                                importJson = ""
                            } catch (e: Exception) {
                                Toast.makeText(context, "Invalid JSON: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = importJson.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import Profiles")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Personal Extension Modules (${ExtensionRegistry.extensions.size})", fontWeight = FontWeight.SemiBold)
                if (ExtensionRegistry.extensions.isEmpty()) {
                    Text(
                        "No custom extensions registered yet. Implement FocusExtension and register it in ExtensionRegistry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    ExtensionRegistry.extensions.forEach { ext ->
                        Text("• ${ext.displayName}: ${ext.description}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
