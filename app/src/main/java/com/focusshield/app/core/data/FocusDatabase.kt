package com.focusshield.app.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import com.focusshield.app.core.model.BlockProfileEntity
import com.focusshield.app.core.model.BlockedTargetEntity
import com.focusshield.app.core.model.LockType
import com.focusshield.app.core.model.ProfileWithTargets
import com.focusshield.app.core.model.RuleType
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.core.model.UsageLogEntity
import kotlinx.coroutines.flow.Flow

class FocusTypeConverters {
    @TypeConverter fun fromRuleType(value: RuleType): String = value.name
    @TypeConverter fun toRuleType(value: String): RuleType = RuleType.valueOf(value)

    @TypeConverter fun fromTargetType(value: TargetType): String = value.name
    @TypeConverter fun toTargetType(value: String): TargetType = TargetType.valueOf(value)

    @TypeConverter fun fromLockType(value: LockType): String = value.name
    @TypeConverter fun toLockType(value: String): LockType = LockType.valueOf(value)
}

@Dao
interface BlockProfileDao {
    @Transaction
    @Query("SELECT * FROM block_profiles ORDER BY createdAtEpochMs DESC")
    fun observeAllProfiles(): Flow<List<ProfileWithTargets>>

    @Transaction
    @Query("SELECT * FROM block_profiles WHERE isEnabled = 1")
    suspend fun getEnabledProfiles(): List<ProfileWithTargets>

    @Transaction
    @Query("SELECT * FROM block_profiles WHERE id = :profileId")
    suspend fun getProfileById(profileId: Long): ProfileWithTargets?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: BlockProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: BlockProfileEntity)

    @Delete
    suspend fun deleteProfile(profile: BlockProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTargets(targets: List<BlockedTargetEntity>)

    @Query("DELETE FROM blocked_targets WHERE profileId = :profileId")
    suspend fun deleteTargetsForProfile(profileId: Long)

    @Query("UPDATE block_profiles SET isEnabled = :enabled WHERE id = :profileId")
    suspend fun setProfileEnabled(profileId: Long, enabled: Boolean)

    @Transaction
    suspend fun saveProfileWithTargets(
        profile: BlockProfileEntity,
        targets: List<BlockedTargetEntity>
    ): Long {
        val profileId = if (profile.id == 0L) {
            insertProfile(profile)
        } else {
            updateProfile(profile)
            deleteTargetsForProfile(profile.id)
            profile.id
        }
        if (targets.isNotEmpty()) {
            insertTargets(targets.map { it.copy(id = 0, profileId = profileId) })
        }
        return profileId
    }
}

@Dao
interface StrictLockDao {
    @Query("SELECT * FROM strict_lock_state WHERE id = 1")
    fun observeLockState(): Flow<StrictLockEntity?>

    @Query("SELECT * FROM strict_lock_state WHERE id = 1")
    suspend fun getLockState(): StrictLockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLockState(state: StrictLockEntity)
}

@Dao
interface UsageLogDao {
    @Query("SELECT * FROM usage_logs WHERE dateIso = :dateIso ORDER BY foregroundMs DESC")
    fun observeLogsForDate(dateIso: String): Flow<List<UsageLogEntity>>

    @Query("SELECT * FROM usage_logs WHERE packageName = :packageName AND dateIso = :dateIso LIMIT 1")
    suspend fun getLog(packageName: String, dateIso: String): UsageLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(log: UsageLogEntity)

    @Query("SELECT COALESCE(SUM(blockedAttempts), 0) FROM usage_logs WHERE dateIso = :dateIso")
    fun observeTotalBlockedToday(dateIso: String): Flow<Int>
}

@Database(
    entities = [
        BlockProfileEntity::class,
        BlockedTargetEntity::class,
        StrictLockEntity::class,
        UsageLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(FocusTypeConverters::class)
abstract class FocusDatabase : RoomDatabase() {
    abstract fun blockProfileDao(): BlockProfileDao
    abstract fun strictLockDao(): StrictLockDao
    abstract fun usageLogDao(): UsageLogDao

    companion object {
        @Volatile
        private var INSTANCE: FocusDatabase? = null

        fun getInstance(context: Context): FocusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusDatabase::class.java,
                    "focus_shield.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
