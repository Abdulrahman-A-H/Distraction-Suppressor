package com.focusshield.app.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.focusshield.app.FocusShieldApp
import com.focusshield.app.core.data.EssentialPackages
import com.focusshield.app.core.data.QuickActionsState
import com.focusshield.app.core.extensions.ExtensionRegistry
import com.focusshield.app.core.model.TargetType
import com.focusshield.app.ui.takebreak.TakeBreakLockActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BlockerAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var overlayManager: BlockOverlayManager
    private var lastPackage: String = ""
    private var lastShortsBackTimestampMs: Long = 0L
    private var lastContentEventMs: Long = 0L

    private val browserPackages = RuleEvaluator.BROWSER_PACKAGES

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlayManager = BlockOverlayManager(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evt = event ?: return
        val pkg = evt.packageName?.toString() ?: return
        if (pkg == packageName) return

        val appContainer = (application as FocusShieldApp).container
        val isWindowSwitch = evt.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            evt.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED

        // Throttle rapid TYPE_WINDOW_CONTENT_CHANGED events to keep 60/90Hz scrolling smooth
        if (!isWindowSwitch) {
            val now = System.currentTimeMillis()
            if (now - lastContentEventMs < 280L) return
            lastContentEventMs = now
        }

        serviceScope.launch {
            val strictState = appContainer.repository.getStrictLock()
            val strictActive = strictState.isActive &&
                (strictState.lockedUntilEpochMs == 0L || System.currentTimeMillis() < strictState.lockedUntilEpochMs)

            val takeBreakState = appContainer.takeBreakStore.getSnapshot()
            val takeBreakActive = takeBreakState.isCurrentlyLocked()

            // 1. Strict Mode / Take a Break Settings Tamper Guard
            if ((strictActive && strictState.blockSystemSettings || takeBreakActive) && pkg == "com.android.settings") {
                val root = rootInActiveWindow
                if (root != null && containsFocusShieldTamperText(root)) {
                    withContext(Dispatchers.Main) {
                        overlayManager.show(
                            title = if (takeBreakActive) "Take a Break Active" else "Strict Mode Active",
                            reason = "Settings changes are locked until the timer ends."
                        )
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                    return@launch
                }
            }

            // 2. Take a Break Global Phone Lock (pure Overlay shield, no fighting startActivity)
            if (takeBreakActive) {
                val activePkg = rootInActiveWindow?.packageName?.toString() ?: pkg
                if (activePkg != packageName &&
                    !EssentialPackages.isAllowed(this@BlockerAccessibilityService, activePkg, takeBreakState.customWhitelist)
                ) {
                    appContainer.repository.recordBlockedAttempt(activePkg)
                    val allowedApps = EssentialPackages
                        .getAllowedLaunchablePackages(this@BlockerAccessibilityService, takeBreakState.customWhitelist)
                        .map { p -> p to appContainer.usageMonitor.resolveAppName(p) }
                        .sortedBy { it.second.lowercase() }

                    withContext(Dispatchers.Main) {
                        overlayManager.showTakeBreakShield(
                            untilEpochMs = takeBreakState.untilEpochMs,
                            allowedApps = allowedApps
                        )
                    }
                    return@launch
                } else if (EssentialPackages.isAllowed(this@BlockerAccessibilityService, activePkg, takeBreakState.customWhitelist) &&
                    activePkg != "com.android.systemui"
                ) {
                    withContext(Dispatchers.Main) {
                        overlayManager.dismissTakeBreakIfShowing()
                    }
                }
            } else {
                withContext(Dispatchers.Main) {
                    overlayManager.dismissTakeBreakIfShowing()
                }
            }

            val profiles = appContainer.repository.getEnabledProfiles()
            val quickState = appContainer.quickActionsStore.getSnapshot()

            // 3. App-level & Extension-level foreground checks on window switch
            if (isWindowSwitch) {
                val isNewLaunch = pkg != lastPackage
                lastPackage = pkg

                val launchCount = if (isNewLaunch) {
                    appContainer.repository.recordAppLaunch(pkg)
                } else {
                    appContainer.repository.getTodayLaunchCount(pkg)
                }

                // Quick Actions App Block
                val quickAppDecision = RuleEvaluator.evaluateQuickAppBlock(pkg, quickState)
                if (quickAppDecision.shouldBlock) {
                    appContainer.repository.recordBlockedAttempt(pkg)
                    val appName = appContainer.usageMonitor.resolveAppName(pkg)
                    withContext(Dispatchers.Main) {
                        overlayManager.show("Blocked: $appName", quickAppDecision.reason)
                    }
                    return@launch
                }

                // Custom personal extensions hook
                for (ext in ExtensionRegistry.extensions) {
                    val customReason = ext.onAppForeground(this@BlockerAccessibilityService, pkg)
                    if (customReason != null) {
                        appContainer.repository.recordBlockedAttempt(pkg)
                        withContext(Dispatchers.Main) {
                            overlayManager.show("Blocked by ${ext.displayName}", customReason)
                        }
                        return@launch
                    }
                }

                val usageMs = appContainer.usageMonitor.getTodayAppUsageMs(pkg)
                val appDecision = RuleEvaluator.evaluateAppBlock(
                    packageName = pkg,
                    profiles = profiles,
                    todayUsageMs = usageMs,
                    todayLaunchCount = launchCount
                )
                if (appDecision.shouldBlock) {
                    appContainer.repository.recordBlockedAttempt(pkg)
                    val appName = appContainer.usageMonitor.resolveAppName(pkg)
                    withContext(Dispatchers.Main) {
                        overlayManager.show("Blocked: $appName", appDecision.reason)
                    }
                    return@launch
                } else if (pkg != "com.android.systemui") {
                    withContext(Dispatchers.Main) {
                        overlayManager.dismissStandardIfShowing()
                    }
                }
            }

            // 4. In-app Shorts / Reels / WA Status Blocker
            val rootNode = rootInActiveWindow ?: return@launch
            if (checkAndBlockShortForm(pkg, rootNode, profiles, quickState)) {
                appContainer.repository.recordBlockedAttempt(pkg)
                return@launch
            }

            // 5. Browser URL, Keywords, Adult Content & Browser Shorts/Reels Blocker
            if (pkg in browserPackages) {
                val urlText = extractBrowserUrl(rootNode)
                if (!urlText.isNullOrBlank()) {
                    val shortFormDecision = RuleEvaluator.findMatchingShortFormBrowserUrl(urlText, profiles, quickState)
                    if (shortFormDecision.shouldBlock) {
                        val now = System.currentTimeMillis()
                        if (now - lastShortsBackTimestampMs > 1_000L) {
                            lastShortsBackTimestampMs = now
                            appContainer.repository.recordBlockedAttempt(pkg)
                            withContext(Dispatchers.Main) {
                                runCatching {
                                    startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("about:blank")).apply {
                                            setPackage(pkg)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }.onFailure {
                                    performGlobalAction(GLOBAL_ACTION_BACK)
                                }
                            }
                        }
                        return@launch
                    }

                    val quickUrlDecision = RuleEvaluator.evaluateQuickUrlBlock(urlText, quickState)
                    if (quickUrlDecision.shouldBlock) {
                        appContainer.repository.recordBlockedAttempt(pkg)
                        withContext(Dispatchers.Main) {
                            overlayManager.show("Blocked", quickUrlDecision.reason)
                        }
                        return@launch
                    }

                    val urlDecision = RuleEvaluator.findMatchingBlockedUrl(urlText, profiles)
                    if (urlDecision.shouldBlock) {
                        appContainer.repository.recordBlockedAttempt(pkg)
                        withContext(Dispatchers.Main) {
                            overlayManager.show("Website Blocked", urlDecision.reason)
                        }
                    }
                }
            }
        }
    }

    private fun checkAndBlockShortForm(
        pkg: String,
        root: AccessibilityNodeInfo,
        profiles: List<com.focusshield.app.core.model.ProfileWithTargets>,
        quick: QuickActionsState
    ): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastShortsBackTimestampMs < 900L) return false

        val hit = when (pkg) {
            "com.google.android.youtube" ->
                RuleEvaluator.isShortFormTargetEnabled(TargetType.YOUTUBE_SHORTS, profiles, quick) &&
                    hasAnyViewId(root, listOf("reel_recycler", "reel_watch_fragment_root", "shorts_player"))

            "com.instagram.android" ->
                RuleEvaluator.isShortFormTargetEnabled(TargetType.IG_REELS, profiles, quick) &&
                    hasAnyViewId(root, listOf("clips_viewer_view_pager", "reel_viewer_root"))

            "com.facebook.katana" ->
                RuleEvaluator.isShortFormTargetEnabled(TargetType.FB_REELS, profiles, quick) &&
                    hasAnyViewId(root, listOf("reels_viewer", "fb_reels_container"))

            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill" ->
                RuleEvaluator.isShortFormTargetEnabled(TargetType.TIKTOK, profiles, quick)

            "com.whatsapp", "com.whatsapp.w4b" ->
                RuleEvaluator.isShortFormTargetEnabled(TargetType.WHATSAPP_STATUS, profiles, quick) &&
                    isWhatsAppUpdatesOrStatusOpen(root)

            else -> false
        }

        if (hit) {
            lastShortsBackTimestampMs = now
            performGlobalAction(GLOBAL_ACTION_BACK)
            return true
        }
        return false
    }

    private fun isWhatsAppUpdatesOrStatusOpen(root: AccessibilityNodeInfo): Boolean {
        if (hasAnyViewId(root, listOf("statuses_fragment", "updates_fragment", "status_playback_activity", "my_status_container"))) {
            return true
        }
        val tabKeywords = listOf("Updates", "Status", "المستجدات", "الحالة")
        for (kw in tabKeywords) {
            val nodes = root.findAccessibilityNodeInfosByText(kw) ?: continue
            if (nodes.any { it.isSelected }) {
                return true
            }
        }
        return false
    }

    private fun hasAnyViewId(root: AccessibilityNodeInfo, viewIdFragments: List<String>): Boolean {
        for (fragment in viewIdFragments) {
            val fullMatches = root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/$fragment")
            if (!fullMatches.isNullOrEmpty()) return true
        }
        return false
    }

    private fun extractBrowserUrl(root: AccessibilityNodeInfo): String? {
        val candidates = listOf(
            "url_bar",
            "location_bar_edit_text",
            "mozac_browser_toolbar_url_view",
            "search_box_text"
        )
        for (id in candidates) {
            val nodes = root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/$id")
            val text = nodes?.firstOrNull()?.text?.toString()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun containsFocusShieldTamperText(root: AccessibilityNodeInfo): Boolean {
        val matches = root.findAccessibilityNodeInfosByText("FocusShield")
        return !matches.isNullOrEmpty()
    }

    override fun onInterrupt() {
        overlayManager.dismiss()
    }

    override fun onDestroy() {
        super.onDestroy()
        overlayManager.dismiss()
        serviceScope.cancel()
    }
}
