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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    @Query("SELECT * FROM usage_logs ORDER BY dateIso ASC, foregroundMs DESC")
    suspend fun getAllUsageLogs(): List<UsageLogEntity>
}

@Dao
interface UsageHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSessions(sessions: List<UsageSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertScreenEvents(events: List<ScreenEventEntity>)

    @Query("SELECT * FROM usage_sessions ORDER BY startMs ASC")
    suspend fun getAllSessions(): List<UsageSessionEntity>

    @Query("SELECT * FROM screen_events ORDER BY timestampMs ASC")
    suspend fun getAllScreenEvents(): List<ScreenEventEntity>

    @Query("SELECT * FROM usage_sessions WHERE dateIso = :dateIso ORDER BY startMs ASC")
    suspend fun getSessionsForDate(dateIso: String): List<UsageSessionEntity>

    @Query("SELECT * FROM screen_events WHERE dateIso = :dateIso ORDER BY timestampMs ASC")
    suspend fun getScreenEventsForDate(dateIso: String): List<ScreenEventEntity>
}

@Database(
    entities = [
        BlockProfileEntity::class,
        BlockedTargetEntity::class,
        StrictLockEntity::class,
        UsageLogEntity::class,
        UsageSessionEntity::class,
        ScreenEventEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(FocusTypeConverters::class)
abstract class FocusDatabase : RoomDatabase() {
    abstract fun blockProfileDao(): BlockProfileDao
    abstract fun strictLockDao(): StrictLockDao
    abstract fun usageLogDao(): UsageLogDao
    abstract fun usageHistoryDao(): UsageHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: FocusDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `usage_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appName` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `startMs` INTEGER NOT NULL,
                        `endMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_usage_sessions_packageName_startMs` ON `usage_sessions` (`packageName`, `startMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `screen_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `isLocked` INTEGER NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `sincePreviousMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_screen_events_isLocked_timestampMs` ON `screen_events` (`isLocked`, `timestampMs`)"
                )
            }
        }

        fun getInstance(context: Context): FocusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusDatabase::class.java,
                    "focus_shield.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
