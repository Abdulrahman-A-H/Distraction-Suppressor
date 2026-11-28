package com.focusshield.app.core.data

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.takeBreakDataStore: DataStore<Preferences> by preferencesDataStore(name = "take_break_prefs")

data class TakeBreakState(
    val isActive: Boolean = false,
    val untilEpochMs: Long = 0L,
    val customWhitelist: Set<String> = emptySet()
) {
    fun isCurrentlyLocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        return isActive && untilEpochMs > nowMs
    }
}

class TakeBreakStore(private val context: Context) {

    private object Keys {
        val IS_ACTIVE = booleanPreferencesKey("is_active")
        val UNTIL_EPOCH_MS = longPreferencesKey("until_epoch_ms")
        val CUSTOM_WHITELIST = stringSetPreferencesKey("custom_whitelist")
    }

    val stateFlow: Flow<TakeBreakState> = context.takeBreakDataStore.data.map { prefs ->
        val active = prefs[Keys.IS_ACTIVE] ?: false
        val until = prefs[Keys.UNTIL_EPOCH_MS] ?: 0L
        val whitelist = prefs[Keys.CUSTOM_WHITELIST] ?: emptySet()
        if (active && until <= System.currentTimeMillis()) {
            TakeBreakState(isActive = false, untilEpochMs = 0L, customWhitelist = whitelist)
        } else {
            TakeBreakState(isActive = active, untilEpochMs = until, customWhitelist = whitelist)
        }
    }

    suspend fun getSnapshot(): TakeBreakState = stateFlow.first()

    suspend fun setCustomWhitelist(packages: Set<String>) {
        val current = getSnapshot()
        if (current.isCurrentlyLocked()) return
        context.takeBreakDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_WHITELIST] = packages
        }
    }

    suspend fun activate(untilEpochMs: Long, customWhitelist: Set<String>) {
        context.takeBreakDataStore.edit { prefs ->
            prefs[Keys.IS_ACTIVE] = true
            prefs[Keys.UNTIL_EPOCH_MS] = untilEpochMs
            prefs[Keys.CUSTOM_WHITELIST] = customWhitelist
        }
    }
}

object EssentialPackages {

    private val staticEssential = setOf(
        "com.android.systemui",
        "com.android.phone",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.server.telecom",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.samsung.android.app.contacts"
    )

    fun resolveAllEssential(context: Context): Set<String> {
        val result = staticEssential.toMutableSet()
        result.add(context.packageName)

        // Default Dialer
        runCatching {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.let { result.add(it) }
        }

        // Default SMS
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(context)?.let { result.add(it) }
        }

        // Clock / Alarm handler
        runCatching {
            val alarmIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            context.packageManager.queryIntentActivities(alarmIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { result.add(it) }
        }

        // Contacts handler
        runCatching {
            val contactsIntent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
            context.packageManager.queryIntentActivities(contactsIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { result.add(it) }
        }

        return result
    }

    /** Returns launchable packages for the Take a Break mini-launcher (essential + custom whitelist). */
    fun getAllowedLaunchablePackages(context: Context, customWhitelist: Set<String>): List<String> {
        val essential = resolveAllEssential(context) - setOf("com.android.systemui", context.packageName)
        val combined = (essential + customWhitelist).distinct()
        return combined.filter { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg) != null
        }
    }

    fun isAllowed(context: Context, packageName: String, customWhitelist: Set<String>): Boolean {
        if (packageName in customWhitelist) return true
        return packageName in resolveAllEssential(context)
    }
}
