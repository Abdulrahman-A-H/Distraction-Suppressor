package com.focusshield.app.engine

import com.focusshield.app.core.data.AdultContentFilter
import com.focusshield.app.core.data.QuickActionsState
import com.focusshield.app.core.model.ProfileWithTargets
import com.focusshield.app.core.model.RuleType
import com.focusshield.app.core.model.TargetType
import java.util.Calendar

data class BlockDecision(
    val shouldBlock: Boolean,
    val profileName: String = "",
    val reason: String = ""
)

object RuleEvaluator {

    val BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "com.brave.browser",
        "com.microsoft.emmx",
        "com.opera.browser"
    )

    fun evaluateQuickAppBlock(packageName: String, quick: QuickActionsState): BlockDecision {
        return if (packageName in quick.quickBlockedApps) {
            BlockDecision(shouldBlock = true, profileName = "Quick Block", reason = "Blocked via Quick Actions")
        } else {
            BlockDecision(shouldBlock = false)
        }
    }

    fun evaluateQuickUrlBlock(urlOrQuery: String, quick: QuickActionsState): BlockDecision {
        val normalized = urlOrQuery.lowercase()
        val matchedSite = quick.quickBlockedSites.firstOrNull {
            it.isNotBlank() && normalized.contains(it.trim().lowercase())
        }
        if (matchedSite != null) {
            return BlockDecision(shouldBlock = true, reason = "Blocked site ($matchedSite) via Quick Actions")
        }
        if (quick.keywordsEnabled) {
            val matchedKeyword = quick.blockedKeywords.firstOrNull {
                it.isNotBlank() && normalized.contains(it.trim().lowercase())
            }
            if (matchedKeyword != null) {
                return BlockDecision(shouldBlock = true, reason = "Blocked keyword \"$matchedKeyword\"")
            }
        }
        if (quick.adultContentEnabled && AdultContentFilter.matchesAdultContent(normalized)) {
            return BlockDecision(shouldBlock = true, reason = "Adult Content Blocker active")
        }
        return BlockDecision(shouldBlock = false)
    }

    fun isQuickShortFormEnabled(targetType: TargetType, quick: QuickActionsState): Boolean {
        return quick.reelsShortsEnabled && targetType in quick.enabledShortFormTargets
    }

    /** Fast in-memory check for ALWAYS and SCHEDULE rules without hitting UsageStatsManager or Room. */
    fun evaluateInstantAppBlock(
        packageName: String,
        profiles: List<ProfileWithTargets>,
        nowCalendar: Calendar = Calendar.getInstance()
    ): BlockDecision {
        for (item in profiles) {
            val profile = item.profile
            if (!profile.isEnabled) continue
            val matchesApp = item.targets.any {
                it.targetType == TargetType.APP && it.packageName == packageName
            }
            if (!matchesApp) continue
            when (profile.ruleType) {
                RuleType.ALWAYS -> return BlockDecision(
                    shouldBlock = true,
                    profileName = profile.name,
                    reason = "Always blocked by \"${profile.name}\""
                )
                RuleType.SCHEDULE -> if (isWithinSchedule(
                        daysMask = profile.scheduleDaysMask,
                        startMinute = profile.startMinute,
                        endMinute = profile.endMinute,
                        now = nowCalendar
                    )
                ) {
                    return BlockDecision(
                        shouldBlock = true,
                        profileName = profile.name,
                        reason = "Scheduled focus block active in \"${profile.name}\""
                    )
                }
                else -> Unit
            }
        }
        return BlockDecision(shouldBlock = false)
    }

    fun hasUsageDependentRule(packageName: String, profiles: List<ProfileWithTargets>): Boolean {
        return profiles.any { item ->
            item.profile.isEnabled &&
                (item.profile.ruleType == RuleType.DAILY_LIMIT || item.profile.ruleType == RuleType.LAUNCH_COUNT) &&
                item.targets.any { it.targetType == TargetType.APP && it.packageName == packageName }
        }
    }

    fun evaluateAppBlock(
        packageName: String,
        profiles: List<ProfileWithTargets>,
        todayUsageMs: Long,
        todayLaunchCount: Int,
        nowCalendar: Calendar = Calendar.getInstance()
    ): BlockDecision {
        for (item in profiles) {
            val profile = item.profile
            if (!profile.isEnabled) continue

            val matchesApp = item.targets.any {
                it.targetType == TargetType.APP && it.packageName == packageName
            }
            if (!matchesApp) continue

            val violated = when (profile.ruleType) {
                RuleType.ALWAYS -> true to "Always blocked by \"${profile.name}\""
                RuleType.DAILY_LIMIT -> {
                    val limitMs = profile.dailyLimitMinutes * 60_000L
                    (todayUsageMs >= limitMs) to
                        "Daily limit (${profile.dailyLimitMinutes}m) reached in \"${profile.name}\""
                }
                RuleType.SCHEDULE -> {
                    isWithinSchedule(
                        daysMask = profile.scheduleDaysMask,
                        startMinute = profile.startMinute,
                        endMinute = profile.endMinute,
                        now = nowCalendar
                    ) to "Scheduled focus block active in \"${profile.name}\""
                }
                RuleType.LAUNCH_COUNT -> {
                    (todayLaunchCount > profile.maxLaunches) to
                        "Max launches (${profile.maxLaunches}) reached in \"${profile.name}\""
                }
            }

            if (violated.first) {
                return BlockDecision(
                    shouldBlock = true,
                    profileName = profile.name,
                    reason = violated.second
                )
            }
        }
        return BlockDecision(shouldBlock = false)
    }

    fun isShortFormTargetEnabled(
        targetType: TargetType,
        profiles: List<ProfileWithTargets>,
        quick: QuickActionsState = QuickActionsState(),
        nowCalendar: Calendar = Calendar.getInstance()
    ): Boolean {
        if (isQuickShortFormEnabled(targetType, quick)) return true
        return profiles.any { item ->
            val p = item.profile
            if (!p.isEnabled) return@any false
            val hasTarget = item.targets.any { it.targetType == targetType }
            if (!hasTarget) return@any false
            when (p.ruleType) {
                RuleType.ALWAYS -> true
                RuleType.SCHEDULE -> isWithinSchedule(p.scheduleDaysMask, p.startMinute, p.endMinute, nowCalendar)
                else -> true
            }
        }
    }

    fun findMatchingShortFormBrowserUrl(
        urlText: String,
        profiles: List<ProfileWithTargets>,
        quick: QuickActionsState = QuickActionsState(),
        nowCalendar: Calendar = Calendar.getInstance()
    ): BlockDecision {
        val normalized = urlText.lowercase()
        val isYtShorts = normalized.contains("youtube.com/shorts") || normalized.contains("youtu.be/shorts")
        val isFbReels = normalized.contains("facebook.com/reel") || normalized.contains("facebook.com/reels")
        val isIgReels = normalized.contains("instagram.com/reel") || normalized.contains("instagram.com/reels")
        val isTikTok = normalized.contains("tiktok.com/")

        val matchedType = when {
            isYtShorts && isShortFormTargetEnabled(TargetType.YOUTUBE_SHORTS, profiles, quick, nowCalendar) -> "YouTube Shorts"
            isFbReels && isShortFormTargetEnabled(TargetType.FB_REELS, profiles, quick, nowCalendar) -> "Facebook Reels"
            isIgReels && isShortFormTargetEnabled(TargetType.IG_REELS, profiles, quick, nowCalendar) -> "Instagram Reels"
            isTikTok && isShortFormTargetEnabled(TargetType.TIKTOK, profiles, quick, nowCalendar) -> "TikTok"
            else -> null
        }

        return if (matchedType != null) {
            BlockDecision(shouldBlock = true, reason = "$matchedType blocked in browser")
        } else {
            BlockDecision(shouldBlock = false)
        }
    }

    fun findMatchingBlockedUrl(
        urlText: String,
        profiles: List<ProfileWithTargets>,
        nowCalendar: Calendar = Calendar.getInstance()
    ): BlockDecision {
        val normalized = urlText.lowercase()
        for (item in profiles) {
            val p = item.profile
            if (!p.isEnabled) continue
            if (p.ruleType == RuleType.SCHEDULE &&
                !isWithinSchedule(p.scheduleDaysMask, p.startMinute, p.endMinute, nowCalendar)
            ) continue

            val matchedTarget = item.targets.firstOrNull {
                it.targetType == TargetType.URL &&
                    it.urlPattern.isNotBlank() &&
                    normalized.contains(it.urlPattern.trim().lowercase())
            }
            if (matchedTarget != null) {
                return BlockDecision(
                    shouldBlock = true,
                    profileName = p.name,
                    reason = "Blocked site (${matchedTarget.urlPattern}) by \"${p.name}\""
                )
            }
        }
        return BlockDecision(shouldBlock = false)
    }

    fun isWithinSchedule(
        daysMask: Int,
        startMinute: Int,
        endMinute: Int,
        now: Calendar
    ): Boolean {
        val dayBit = 1 shl (now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY)
        if ((daysMask and dayBit) == 0) return false

        val currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return if (startMinute <= endMinute) {
            currentMinute in startMinute..endMinute
        } else {
            // Overnight schedule (e.g. 22:00 -> 06:00)
            currentMinute >= startMinute || currentMinute <= endMinute
        }
    }
}
