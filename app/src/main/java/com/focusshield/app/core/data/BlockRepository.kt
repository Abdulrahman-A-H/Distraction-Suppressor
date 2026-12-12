package com.focusshield.app.core.data

import com.focusshield.app.core.model.BlockProfileEntity
import com.focusshield.app.core.model.BlockedTargetEntity
import com.focusshield.app.core.model.LockType
import com.focusshield.app.core.model.ProfileWithTargets
import com.focusshield.app.core.model.RuleType
import com.focusshield.app.core.model.ScreenEventEntity
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.core.model.UsageLogEntity
import com.focusshield.app.core.model.UsageSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class BlockRepository(private val db: FocusDatabase) {

    private val profileDao = db.blockProfileDao()
    private val strictLockDao = db.strictLockDao()
    private val usageLogDao = db.usageLogDao()
    private val usageHistoryDao = db.usageHistoryDao()

    fun observeProfiles(): Flow<List<ProfileWithTargets>> = profileDao.observeAllProfiles()

    suspend fun getEnabledProfiles(): List<ProfileWithTargets> = profileDao.getEnabledProfiles()

    suspend fun getProfileById(id: Long): ProfileWithTargets? = profileDao.getProfileById(id)

    suspend fun saveProfile(profile: BlockProfileEntity, targets: List<BlockedTargetEntity>): Long {
        return profileDao.saveProfileWithTargets(profile, targets)
    }

    suspend fun setProfileEnabled(profileId: Long, enabled: Boolean) {
        profileDao.setProfileEnabled(profileId, enabled)
    }

    suspend fun deleteProfile(profile: BlockProfileEntity) {
        profileDao.deleteProfile(profile)
    }

    fun observeStrictLock(): Flow<StrictLockEntity> =
        strictLockDao.observeLockState().map { it ?: StrictLockEntity() }

    suspend fun getStrictLock(): StrictLockEntity =
        strictLockDao.getLockState() ?: StrictLockEntity()

    suspend fun updateStrictLock(state: StrictLockEntity) {
        strictLockDao.upsertLockState(state)
    }

    fun observeBlockedToday(): Flow<Int> =
        usageLogDao.observeTotalBlockedToday(LocalDate.now().toString())

    suspend fun recordBlockedAttempt(packageName: String) {
        val today = LocalDate.now().toString()
        val existing = usageLogDao.getLog(packageName, today)
        val updated = existing?.copy(blockedAttempts = existing.blockedAttempts + 1)
            ?: UsageLogEntity(packageName = packageName, dateIso = today, blockedAttempts = 1)
        usageLogDao.upsertLog(updated)
    }

    suspend fun recordAppLaunch(packageName: String): Int {
        val today = LocalDate.now().toString()
        val existing = usageLogDao.getLog(packageName, today)
        val newCount = (existing?.launchCount ?: 0) + 1
        val updated = existing?.copy(launchCount = newCount)
            ?: UsageLogEntity(packageName = packageName, dateIso = today, launchCount = 1)
        usageLogDao.upsertLog(updated)
        return newCount
    }

    suspend fun getTodayLaunchCount(packageName: String): Int {
        val today = LocalDate.now().toString()
        return usageLogDao.getLog(packageName, today)?.launchCount ?: 0
    }

    suspend fun archiveHistory(
        sessions: List<UsageSessionEntity>,
        screenEvents: List<ScreenEventEntity>
    ) {
        if (sessions.isNotEmpty()) usageHistoryDao.insertSessions(sessions)
        if (screenEvents.isNotEmpty()) usageHistoryDao.insertScreenEvents(screenEvents)
    }

    suspend fun getSessionsForDate(dateIso: String): List<UsageSessionEntity> =
        usageHistoryDao.getSessionsForDate(dateIso)

    suspend fun getScreenEventsForDate(dateIso: String): List<ScreenEventEntity> =
        usageHistoryDao.getScreenEventsForDate(dateIso)

    /** Export EVERY atom of data since day 1 (profiles, settings, strict lock, take a break, quick actions, daily logs, all sessions, all screen events). */
    suspend fun exportFullArchiveJson(
        takeBreakStore: TakeBreakStore,
        quickActionsStore: QuickActionsStore
    ): String {
        val profiles = profileDao.observeAllProfiles().first()
        val strict = getStrictLock()
        val takeBreak = takeBreakStore.getSnapshot()
        val quick = quickActionsStore.getSnapshot()
        val usageLogs = usageLogDao.getAllUsageLogs()
        val sessions = usageHistoryDao.getAllSessions()
        val screenEvents = usageHistoryDao.getAllScreenEvents()

        val root = JSONObject()
        root.put("version", 2)
        root.put("exportedAtEpochMs", System.currentTimeMillis())

        // 1. Profiles & Targets
        val profilesArr = JSONArray()
        for (item in profiles) {
            val pObj = JSONObject().apply {
                put("name", item.profile.name)
                put("isEnabled", item.profile.isEnabled)
                put("ruleType", item.profile.ruleType.name)
                put("dailyLimitMinutes", item.profile.dailyLimitMinutes)
                put("maxLaunches", item.profile.maxLaunches)
                put("scheduleDaysMask", item.profile.scheduleDaysMask)
                put("startMinute", item.profile.startMinute)
                put("endMinute", item.profile.endMinute)
                put("createdAtEpochMs", item.profile.createdAtEpochMs)
                val tArr = JSONArray()
                item.targets.forEach { t ->
                    tArr.put(JSONObject().apply {
                        put("packageName", t.packageName)
                        put("targetType", t.targetType.name)
                        put("urlPattern", t.urlPattern)
                    })
                }
                put("targets", tArr)
            }
            profilesArr.put(pObj)
        }
        root.put("profiles", profilesArr)

        // 2. Strict Mode
        root.put("strictLock", JSONObject().apply {
            put("isActive", strict.isActive)
            put("lockType", strict.lockType.name)
            put("lockedUntilEpochMs", strict.lockedUntilEpochMs)
            put("pinHash", strict.pinHash)
            put("blockSystemSettings", strict.blockSystemSettings)
            put("preventUninstall", strict.preventUninstall)
        })

        // 3. Take a Break
        root.put("takeBreak", JSONObject().apply {
            put("isActive", takeBreak.isActive)
            put("untilEpochMs", takeBreak.untilEpochMs)
            put("customWhitelist", JSONArray(takeBreak.customWhitelist.toList()))
        })

        // 4. Quick Actions
        root.put("quickActions", JSONObject().apply {
            put("quickBlockedApps", JSONArray(quick.quickBlockedApps.toList()))
            put("quickBlockedSites", JSONArray(quick.quickBlockedSites.toList()))
            put("keywordsEnabled", quick.keywordsEnabled)
            put("blockedKeywords", JSONArray(quick.blockedKeywords.toList()))
            put("adultContentEnabled", quick.adultContentEnabled)
            put("reelsShortsEnabled", quick.reelsShortsEnabled)
            put("enabledShortFormTargets", JSONArray(quick.enabledShortFormTargets.map { it.name }))
        })

        // 5. All Daily Usage Logs (forever)
        val logsArr = JSONArray()
        usageLogs.forEach { log ->
            logsArr.put(JSONObject().apply {
                put("packageName", log.packageName)
                put("dateIso", log.dateIso)
                put("foregroundMs", log.foregroundMs)
                put("launchCount", log.launchCount)
                put("blockedAttempts", log.blockedAttempts)
            })
        }
        root.put("usageLogs", logsArr)

        // 6. All Granular App Sessions (forever)
        val sessionsArr = JSONArray()
        sessions.forEach { s ->
            sessionsArr.put(JSONObject().apply {
                put("packageName", s.packageName)
                put("appName", s.appName)
                put("dateIso", s.dateIso)
                put("startMs", s.startMs)
                put("endMs", s.endMs)
            })
        }
        root.put("usageSessions", sessionsArr)

        // 7. All Screen Lock/Unlock Events (forever)
        val screenArr = JSONArray()
        screenEvents.forEach { ev ->
            screenArr.put(JSONObject().apply {
                put("isLocked", ev.isLocked)
                put("dateIso", ev.dateIso)
                put("timestampMs", ev.timestampMs)
                put("sincePreviousMs", ev.sincePreviousMs)
            })
        }
        root.put("screenEvents", screenArr)

        return root.toString(2)
    }

    /** Backward-compatible full archive import (supports v1 & v2 JSON). */
    suspend fun importFullArchiveJson(
        json: String,
        takeBreakStore: TakeBreakStore,
        quickActionsStore: QuickActionsStore
    ): Int {
        val root = JSONObject(json)
        val array = root.optJSONArray("profiles") ?: JSONArray()
        var imported = 0
        for (i in 0 until array.length()) {
            val pObj = array.getJSONObject(i)
            val profile = BlockProfileEntity(
                name = pObj.getString("name"),
                isEnabled = pObj.optBoolean("isEnabled", true),
                ruleType = RuleType.valueOf(pObj.getString("ruleType")),
                dailyLimitMinutes = pObj.optInt("dailyLimitMinutes", 30),
                maxLaunches = pObj.optInt("maxLaunches", 5),
                scheduleDaysMask = pObj.optInt("scheduleDaysMask", 127),
                startMinute = pObj.optInt("startMinute", 540),
                endMinute = pObj.optInt("endMinute", 1020),
                createdAtEpochMs = pObj.optLong("createdAtEpochMs", System.currentTimeMillis())
            )
            val tArr = pObj.optJSONArray("targets") ?: JSONArray()
            val targets = buildList {
                for (j in 0 until tArr.length()) {
                    val tObj = tArr.getJSONObject(j)
                    add(
                        BlockedTargetEntity(
                            profileId = 0L,
                            packageName = tObj.getString("packageName"),
                            targetType = TargetType.valueOf(tObj.getString("targetType")),
                            urlPattern = tObj.optString("urlPattern", "")
                        )
                    )
                }
            }
            saveProfile(profile, targets)
            imported++
        }

        // Restore Quick Actions if present
        root.optJSONObject("quickActions")?.let { qa ->
            quickActionsStore.setQuickBlockedApps(qa.optJSONArray("quickBlockedApps").toStringSet())
            quickActionsStore.setQuickBlockedSites(qa.optJSONArray("quickBlockedSites").toStringSet())
            quickActionsStore.setKeywordsEnabled(qa.optBoolean("keywordsEnabled", false))
            quickActionsStore.setBlockedKeywords(qa.optJSONArray("blockedKeywords").toStringSet())
            quickActionsStore.setAdultContentEnabled(qa.optBoolean("adultContentEnabled", false))
            quickActionsStore.setReelsShortsEnabled(qa.optBoolean("reelsShortsEnabled", false))
            val targetSet = qa.optJSONArray("enabledShortFormTargets").toStringSet()
                .mapNotNull { runCatching { TargetType.valueOf(it) }.getOrNull() }
                .toSet()
            if (targetSet.isNotEmpty()) quickActionsStore.setEnabledShortFormTargets(targetSet)
        }

        // Restore Take a Break whitelist if present
        root.optJSONObject("takeBreak")?.let { tb ->
            takeBreakStore.setCustomWhitelist(tb.optJSONArray("customWhitelist").toStringSet())
        }

        // Restore Usage Logs
        root.optJSONArray("usageLogs")?.let { logsArr ->
            for (i in 0 until logsArr.length()) {
                val obj = logsArr.getJSONObject(i)
                usageLogDao.upsertLog(
                    UsageLogEntity(
                        packageName = obj.getString("packageName"),
                        dateIso = obj.getString("dateIso"),
                        foregroundMs = obj.optLong("foregroundMs", 0L),
                        launchCount = obj.optInt("launchCount", 0),
                        blockedAttempts = obj.optInt("blockedAttempts", 0)
                    )
                )
            }
        }

        // Restore Granular Sessions
        root.optJSONArray("usageSessions")?.let { sArr ->
            val list = buildList {
                for (i in 0 until sArr.length()) {
                    val obj = sArr.getJSONObject(i)
                    add(
                        UsageSessionEntity(
                            packageName = obj.getString("packageName"),
                            appName = obj.optString("appName", obj.getString("packageName")),
                            dateIso = obj.getString("dateIso"),
                            startMs = obj.getLong("startMs"),
                            endMs = obj.getLong("endMs")
                        )
                    )
                }
            }
            if (list.isNotEmpty()) usageHistoryDao.insertSessions(list)
        }

        // Restore Screen Events
        root.optJSONArray("screenEvents")?.let { scArr ->
            val list = buildList {
                for (i in 0 until scArr.length()) {
                    val obj = scArr.getJSONObject(i)
                    add(
                        ScreenEventEntity(
                            isLocked = obj.getBoolean("isLocked"),
                            dateIso = obj.getString("dateIso"),
                            timestampMs = obj.getLong("timestampMs"),
                            sincePreviousMs = obj.optLong("sincePreviousMs", 0L)
                        )
                    )
                }
            }
            if (list.isNotEmpty()) usageHistoryDao.insertScreenEvents(list)
        }

        return imported
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return buildSet {
            for (i in 0 until length()) add(getString(i))
        }
    }
}
