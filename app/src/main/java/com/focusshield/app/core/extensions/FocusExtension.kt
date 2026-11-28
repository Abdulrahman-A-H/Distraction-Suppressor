package com.focusshield.app.core.extensions

import android.content.Context
import androidx.compose.runtime.Composable

/**
 * Clean extension point for adding personal custom features without modifying
 * the core blocking engine. Implement this interface and register it in [ExtensionRegistry].
 */
interface FocusExtension {
    val id: String
    val displayName: String
    val description: String

    /** Called when an app enters the foreground. Return a block reason to force-block, or null to allow. */
    suspend fun onAppForeground(context: Context, packageName: String): String? = null

    /** Optional custom UI card rendered on the Dashboard or Settings screen. */
    @Composable
    fun DashboardCard() {}
}

object ExtensionRegistry {
    private val _extensions = mutableListOf<FocusExtension>()
    val extensions: List<FocusExtension> get() = _extensions.toList()

    fun register(extension: FocusExtension) {
        if (_extensions.none { it.id == extension.id }) {
            _extensions.add(extension)
        }
    }
}
