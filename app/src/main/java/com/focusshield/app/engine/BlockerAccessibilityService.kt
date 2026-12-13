package com.focusshield.app.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.focusshield.app.FocusShieldApp
import com.focusshield.app.core.data.EssentialPackages
import com.focusshield.app.core.data.QuickActionsState
import com.focusshield.app.core.data.TakeBreakState
import com.focusshield.app.core.extensions.ExtensionRegistry
import com.focusshield.app.core.model.ProfileWithTargets
import com.focusshield.app.core.model.StrictLockEntity
import com.focusshield.app.core.model.TargetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BlockerAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var overlayManager: BlockOverlayManager
    private var lastPackage: String = ""
    private var lastShortsBackTimestampMs: Long = 0L
    private var lastContentEventMs: Long = 0L

    @Volatile private var cachedProfiles: List<ProfileWithTargets> = emptyList()
    @Volatile private var cachedQuickState: QuickActionsState = QuickActionsState()
    @Volatile private var cachedStrictState: StrictLockEntity = StrictLockEntity()
    @Volatile private var cachedTakeBreakState: TakeBreakState = TakeBreakState()

    private val browserPackages = RuleEvaluator.BROWSER_PACKAGES

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlayManager = BlockOverlayManager(this)
        val container = (application as FocusShieldApp).container
        serviceScope.launch {
            container.repository.observeProfiles().collectLatest { list ->
                cachedProfiles = list.filter { it.profile.isEnabled }
            }
        }
        serviceScope.launch {
            container.quickActionsStore.stateFlow.collectLatest { cachedQuickState = it }
        }
        serviceScope.launch {
            container.repository.observeStrictLock().collectLatest { cachedStrictState = it }
        }
        serviceScope.launch {
            container.takeBreakStore.stateFlow.collectLatest { cachedTakeBreakState = it }
        }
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
            val strictState = cachedStrictState
            val strictActive = strictState.isActive &&
                (strictState.lockedUntilEpochMs == 0L || System.currentTimeMillis() < strictState.lockedUntilEpochMs)

            val takeBreakState = cachedTakeBreakState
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

            // 2. Take a Break Global Phone Lock (pure Overlay shield, zero DB latency)
            if (takeBreakActive) {
                val activePkg = rootInActiveWindow?.packageName?.toString() ?: pkg
                if (activePkg != packageName &&
                    !EssentialPackages.isAllowed(this@BlockerAccessibilityService, activePkg, takeBreakState.customWhitelist)
                ) {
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
                    appContainer.repository.recordBlockedAttempt(activePkg)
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

            val profiles = cachedProfiles
            val quickState = cachedQuickState

            // 3. Instant App-level foreground checks on window switch (< 50ms, no heavy UsageEvents scan unless needed)
            if (isWindowSwitch) {
                val isNewLaunch = pkg != lastPackage
                lastPackage = pkg

                // 3a. Quick Actions App Block (instant in-memory)
                val quickAppDecision = RuleEvaluator.evaluateQuickAppBlock(pkg, quickState)
                if (quickAppDecision.shouldBlock) {
                    val appName = appContainer.usageMonitor.resolveAppName(pkg)
                    withContext(Dispatchers.Main) {
                        overlayManager.show("Blocked: $appName", quickAppDecision.reason)
                    }
                    appContainer.repository.recordBlockedAttempt(pkg)
                    return@launch
                }

                // 3b. ALWAYS & SCHEDULE Profile rules (instant in-memory)
                val instantDecision = RuleEvaluator.evaluateInstantAppBlock(pkg, profiles)
                if (instantDecision.shouldBlock) {
                    val appName = appContainer.usageMonitor.resolveAppName(pkg)
                    withContext(Dispatchers.Main) {
                        overlayManager.show("Blocked: $appName", instantDecision.reason)
                    }
                    appContainer.repository.recordBlockedAttempt(pkg)
                    return@launch
                }

                // 3c. Custom personal extensions hook
                for (ext in ExtensionRegistry.extensions) {
                    val customReason = ext.onAppForeground(this@BlockerAccessibilityService, pkg)
                    if (customReason != null) {
                        withContext(Dispatchers.Main) {
                            overlayManager.show("Blocked by ${ext.displayName}", customReason)
                        }
                        appContainer.repository.recordBlockedAttempt(pkg)
                        return@launch
                    }
                }

                // 3d. Usage-dependent rules (DAILY_LIMIT / LAUNCH_COUNT) — only query UsageEvents if a rule actually needs it
                if (RuleEvaluator.hasUsageDependentRule(pkg, profiles)) {
                    val launchCount = if (isNewLaunch) {
                        appContainer.repository.recordAppLaunch(pkg)
                    } else {
                        appContainer.repository.getTodayLaunchCount(pkg)
                    }
                    val usageMs = appContainer.usageMonitor.getTodayAppUsageMs(pkg)
                    val appDecision = RuleEvaluator.evaluateAppBlock(
                        packageName = pkg,
                        profiles = profiles,
                        todayUsageMs = usageMs,
                        todayLaunchCount = launchCount
                    )
                    if (appDecision.shouldBlock) {
                        val appName = appContainer.usageMonitor.resolveAppName(pkg)
                        withContext(Dispatchers.Main) {
                            overlayManager.show("Blocked: $appName", appDecision.reason)
                        }
                        appContainer.repository.recordBlockedAttempt(pkg)
                        return@launch
                    }
                } else if (isNewLaunch) {
                    appContainer.repository.recordAppLaunch(pkg)
                }

                if (pkg != "com.android.systemui") {
                    withContext(Dispatchers.Main) {
                        overlayManager.dismissStandardIfShowing()
                    }
                }
            }

            // 4. In-app Shorts / Reels / WA Status Blocker
            val rootNode = rootInActiveWindow ?: return@launch
            if (checkAndBlockShortForm(pkg, rootNode, profiles, quickState)) {
                withContext(Dispatchers.Main) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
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
            return true
        }
        return false
    }

    private fun isWhatsAppUpdatesOrStatusOpen(root: AccessibilityNodeInfo): Boolean {
        if (hasAnyViewId(
                root,
                listOf(
                    "statuses_fragment",
                    "updates_fragment",
                    "status_playback_activity",
                    "my_status_container",
                    "updates_tab",
                    "status_rv",
                    "channels_list"
                )
            )
        ) {
            return true
        }
        val tabKeywords = listOf("Updates", "Status", "المستجدات", "الحالة")
        for (kw in tabKeywords) {
            val nodes = root.findAccessibilityNodeInfosByText(kw) ?: continue
            if (nodes.any { node ->
                    node.isSelected ||
                        node.parent?.isSelected == true ||
                        node.parent?.parent?.isSelected == true
                }
            ) {
                return true
            }
        }
        // Fallback: WhatsApp Updates tab uniquely shows both "Channels" & "Status"/"My status" together
        val hasChannels = !(root.findAccessibilityNodeInfosByText("Channels").isNullOrEmpty() &&
            root.findAccessibilityNodeInfosByText("القنوات").isNullOrEmpty())
        val hasMyStatus = !(root.findAccessibilityNodeInfosByText("My status").isNullOrEmpty() &&
            root.findAccessibilityNodeInfosByText("حالتي").isNullOrEmpty() &&
            root.findAccessibilityNodeInfosByText("Status").isNullOrEmpty() &&
            root.findAccessibilityNodeInfosByText("الحالة").isNullOrEmpty())
        return hasChannels && hasMyStatus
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
