package com.focusshield.app.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.focusshield.app.core.model.TargetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.quickActionsDataStore: DataStore<Preferences> by preferencesDataStore(name = "quick_actions_prefs")

data class QuickActionsState(
    val quickBlockedApps: Set<String> = emptySet(),
    val quickBlockedSites: Set<String> = emptySet(),
    val keywordsEnabled: Boolean = false,
    val blockedKeywords: Set<String> = emptySet(),
    val adultContentEnabled: Boolean = false,
    val reelsShortsEnabled: Boolean = false,
    val enabledShortFormTargets: Set<TargetType> = setOf(
        TargetType.YOUTUBE_SHORTS,
        TargetType.IG_REELS,
        TargetType.FB_REELS,
        TargetType.TIKTOK,
        TargetType.WHATSAPP_STATUS
    )
)

class QuickActionsStore(private val context: Context) {

    private object Keys {
        val QUICK_APPS = stringSetPreferencesKey("quick_apps")
        val QUICK_SITES = stringSetPreferencesKey("quick_sites")
        val KEYWORDS_ENABLED = booleanPreferencesKey("keywords_enabled")
        val BLOCKED_KEYWORDS = stringSetPreferencesKey("blocked_keywords")
        val ADULT_CONTENT_ENABLED = booleanPreferencesKey("adult_content_enabled")
        val REELS_SHORTS_ENABLED = booleanPreferencesKey("reels_shorts_enabled")
        val SHORT_FORM_TARGETS = stringSetPreferencesKey("short_form_targets")
    }

    private val defaultTargets = setOf(
        TargetType.YOUTUBE_SHORTS.name,
        TargetType.IG_REELS.name,
        TargetType.FB_REELS.name,
        TargetType.TIKTOK.name,
        TargetType.WHATSAPP_STATUS.name
    )

    val stateFlow: Flow<QuickActionsState> = context.quickActionsDataStore.data.map { prefs ->
        val targetNames = prefs[Keys.SHORT_FORM_TARGETS] ?: defaultTargets
        val targets = targetNames.mapNotNull { name ->
            runCatching { TargetType.valueOf(name) }.getOrNull()
        }.toSet()

        QuickActionsState(
            quickBlockedApps = prefs[Keys.QUICK_APPS] ?: emptySet(),
            quickBlockedSites = prefs[Keys.QUICK_SITES] ?: emptySet(),
            keywordsEnabled = prefs[Keys.KEYWORDS_ENABLED] ?: false,
            blockedKeywords = prefs[Keys.BLOCKED_KEYWORDS] ?: emptySet(),
            adultContentEnabled = prefs[Keys.ADULT_CONTENT_ENABLED] ?: false,
            reelsShortsEnabled = prefs[Keys.REELS_SHORTS_ENABLED] ?: false,
            enabledShortFormTargets = targets
        )
    }

    suspend fun getSnapshot(): QuickActionsState = stateFlow.first()

    suspend fun setQuickBlockedApps(apps: Set<String>) {
        context.quickActionsDataStore.edit { it[Keys.QUICK_APPS] = apps }
    }

    suspend fun setQuickBlockedSites(sites: Set<String>) {
        context.quickActionsDataStore.edit { it[Keys.QUICK_SITES] = sites }
    }

    suspend fun setKeywordsEnabled(enabled: Boolean) {
        context.quickActionsDataStore.edit { it[Keys.KEYWORDS_ENABLED] = enabled }
    }

    suspend fun setBlockedKeywords(keywords: Set<String>) {
        context.quickActionsDataStore.edit { it[Keys.BLOCKED_KEYWORDS] = keywords }
    }

    suspend fun setAdultContentEnabled(enabled: Boolean) {
        context.quickActionsDataStore.edit { it[Keys.ADULT_CONTENT_ENABLED] = enabled }
    }

    suspend fun setReelsShortsEnabled(enabled: Boolean) {
        context.quickActionsDataStore.edit { it[Keys.REELS_SHORTS_ENABLED] = enabled }
    }

    suspend fun setEnabledShortFormTargets(targets: Set<TargetType>) {
        context.quickActionsDataStore.edit { prefs ->
            prefs[Keys.SHORT_FORM_TARGETS] = targets.map { it.name }.toSet()
        }
    }
}

object AdultContentFilter {
    private val adultKeywordsAndDomains = listOf(
        "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
        "spankbang", "brazzers", "onlyfans", "chaturbate", "stripchat",
        "cam4", "bongacams", "livejasmin", "rule34", "nhentai", "hentai",
        "hanime", "eporner", "hqporner", "beeg", "txxx", "tnaflix",
        "porn", "xxx", "nsfw"
    )

    fun matchesAdultContent(urlOrQuery: String): Boolean {
        val normalized = urlOrQuery.lowercase()
        return adultKeywordsAndDomains.any { normalized.contains(it) }
    }
}
