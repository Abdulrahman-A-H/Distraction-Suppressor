package com.focusshield.app.core.data

import com.focusshield.app.core.model.BlockProfileEntity
import com.focusshield.app.core.model.BlockedTargetEntity
import com.focusshield.app.core.model.ProfileWithTargets
import com.focusshield.app.core.model.RuleType
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.core.model.UsageLogEntity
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

    /** Export all profiles and targets to a portable JSON string (100% offline backup). */
    suspend fun exportProfilesJson(): String {
        val profiles = profileDao.observeAllProfiles().first()
        val root = JSONObject()
        val array = JSONArray()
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
            array.put(pObj)
        }
        root.put("version", 1)
        root.put("profiles", array)
        return root.toString(2)
    }

    /** Import profiles from a JSON backup string. */
    suspend fun importProfilesJson(json: String): Int {
        val root = JSONObject(json)
        val array = root.getJSONArray("profiles")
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
                endMinute = pObj.optInt("endMinute", 1020)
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
        return imported
    }
}
