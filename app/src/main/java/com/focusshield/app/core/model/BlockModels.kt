package com.focusshield.app.core.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class RuleType {
    ALWAYS,
    DAILY_LIMIT,
    SCHEDULE,
    LAUNCH_COUNT
}

enum class TargetType {
    APP,
    YOUTUBE_SHORTS,
    IG_REELS,
    FB_REELS,
    TIKTOK,
    WHATSAPP_STATUS,
    URL
}

enum class LockType {
    TIMER,
    PIN,
    TEXT_CHALLENGE
}

@Entity(tableName = "block_profiles")
data class BlockProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isEnabled: Boolean = true,
    val ruleType: RuleType = RuleType.ALWAYS,
    val dailyLimitMinutes: Int = 30,
    val maxLaunches: Int = 5,
    /** Bitmask for days of week: bit 0 = Sunday .. bit 6 = Saturday. 127 = every day. */
    val scheduleDaysMask: Int = 127,
    /** Minutes from midnight (0..1439). */
    val startMinute: Int = 9 * 60,
    val endMinute: Int = 17 * 60,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "blocked_targets",
    foreignKeys = [
        ForeignKey(
            entity = BlockProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class BlockedTargetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val packageName: String,
    val targetType: TargetType = TargetType.APP,
    val urlPattern: String = ""
)

data class ProfileWithTargets(
    @Embedded val profile: BlockProfileEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "profileId"
    )
    val targets: List<BlockedTargetEntity>
)

@Entity(tableName = "strict_lock_state")
data class StrictLockEntity(
    @PrimaryKey val id: Int = 1,
    val isActive: Boolean = false,
    val lockType: LockType = LockType.TIMER,
    val lockedUntilEpochMs: Long = 0L,
    val pinHash: String = "",
    val blockSystemSettings: Boolean = true,
    val preventUninstall: Boolean = false
)

@Entity(
    tableName = "usage_logs",
    indices = [Index(value = ["packageName", "dateIso"], unique = true)]
)
data class UsageLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val dateIso: String,
    val foregroundMs: Long = 0L,
    val launchCount: Int = 0,
    val blockedAttempts: Int = 0
)

@Entity(
    tableName = "usage_sessions",
    indices = [Index(value = ["packageName", "startMs"], unique = true)]
)
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val dateIso: String,
    val startMs: Long,
    val endMs: Long
)

@Entity(
    tableName = "screen_events",
    indices = [Index(value = ["isLocked", "timestampMs"], unique = true)]
)
data class ScreenEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isLocked: Boolean,
    val dateIso: String,
    val timestampMs: Long,
    val sincePreviousMs: Long
)
