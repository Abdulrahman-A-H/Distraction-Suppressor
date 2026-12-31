package com.focusshield.app.engine

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var overlayManager: BlockOverlayManager
    private var lastPackage: String = ""
    private var lastShortsBackTimestampMs: Long = 0L
    private var lastContentEventMs: Long = 0L
    private var unlockReceiverRegistered: Boolean = false

    @Volatile private var cachedProfiles: List<ProfileWithTargets> = emptyList()
    @Volatile private var cachedQuickState: QuickActionsState = QuickActionsState()
    @Volatile private var cachedStrictState: StrictLockEntity = StrictLockEntity()
    @Volatile private var cachedTakeBreakState: TakeBreakState = TakeBreakState()
    @Volatile private var cachedEssentialPackages: Set<String> = emptySet()
    @Volatile private var cachedAllowedLaunchableSet: Set<String> = emptySet()
    @Volatile private var cachedAllowedApps: List<AllowedAppEntry> = emptyList()

    private val browserPackages = RuleEvaluator.BROWSER_PACKAGES
    private val inCallPackages = setOf(
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.phone",
        "com.android.server.telecom"
    )
    private val uninstallPackages = setOf(
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.oplus.appdetail"
    )

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != Intent.ACTION_USER_PRESENT && action != Intent.ACTION_SCREEN_ON) return
            val state = cachedTakeBreakState
            if (!state.isCurrentlyLocked()) return
            // Fail-closed immediately on screen on/unlock so Launcher & uninstall are unreachable
            mainHandler.post {
                if (cachedTakeBreakState.isCurrentlyLocked()) {
                    overlayManager.showTakeBreakShield(
                        untilEpochMs = state.untilEpochMs,
                        allowedApps = cachedAllowedApps
                    )
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlayManager = BlockOverlayManager(this)
        val container = (application as FocusShieldApp).container
        val defaultImePkg = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')
        }.getOrNull()
        cachedEssentialPackages = buildSet {
            addAll(EssentialPackages.resolveAllEssential(this@BlockerAccessibilityService))
            if (!defaultImePkg.isNullOrBlank()) add(defaultImePkg)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(this, unlockReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            unlockReceiverRegistered = true
        }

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
            var lastWhitelist: Set<String>? = null
            container.takeBreakStore.stateFlow.collectLatest { state ->
                cachedTakeBreakState = state
                if (lastWhitelist != state.customWhitelist) {
                    lastWhitelist = state.customWhitelist
                    val pkgs = EssentialPackages.getAllowedLaunchablePackages(
                        this@BlockerAccessibilityService,
                        state.customWhitelist
                    )
                    val pm = packageManager
                    cachedAllowedLaunchableSet = pkgs.toSet()
                    cachedAllowedApps = pkgs
                        .map { p ->
                            AllowedAppEntry(
                                packageName = p,
                                appName = container.usageMonitor.resolveAppName(p),
                                icon = runCatching { pm.getApplicationIcon(p) }.getOrNull()
                            )
                        }
                        .sortedBy { it.appName.lowercase() }
                }
            }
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

            // 1. Strict Mode / Take a Break Settings & Uninstall Tamper Guard
            val isUninstallDialog = pkg in uninstallPackages
            if ((strictActive && strictState.blockSystemSettings || takeBreakActive) &&
                (pkg == "com.android.settings" || isUninstallDialog)
            ) {
                val root = rootInActiveWindow
                val shouldBlockTamper = (isUninstallDialog && takeBreakActive) ||
                    (root != null && containsFocusShieldTamperText(root))
                if (shouldBlockTamper) {
                    withContext(Dispatchers.Main) {
                        if (takeBreakActive) {
                            overlayManager.showTakeBreakShield(
                                untilEpochMs = takeBreakState.untilEpochMs,
                                allowedApps = cachedAllowedApps
                            )
                        } else {
                            overlayManager.show(
                                title = "Strict Mode Active",
                                reason = "Settings changes and uninstall are locked until the timer ends."
                            )
                        }
                        performGlobalAction(GLOBAL_ACTION_BACK)
                    }
                    return@launch
                }
            }

            // 2. Take a Break Global Phone Lock (instant cached Overlay, anti-flicker state transitions)
            if (takeBreakActive) {
                if (evt.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != "com.android.systemui") {
                    val isExplicitlyAllowed = pkg in cachedAllowedLaunchableSet ||
                        pkg in takeBreakState.customWhitelist ||
                        pkg in inCallPackages
                    val isEssential = pkg in cachedEssentialPackages
                    if (isExplicitlyAllowed) {
                        if (overlayManager.isShowingTakeBreak) {
                            withContext(Dispatchers.Main) {
                                overlayManager.dismissTakeBreakIfShowing()
                            }
                        }
                    } else if (!isEssential) {
                        if (!overlayManager.isShowingTakeBreak) {
                            withContext(Dispatchers.Main) {
                                overlayManager.showTakeBreakShield(
                                    untilEpochMs = takeBreakState.untilEpochMs,
                                    allowedApps = cachedAllowedApps
                                )
                            }
                        }
                        appContainer.repository.recordBlockedAttempt(pkg)
                        return@launch
                    }
                }
            } else if (overlayManager.isShowingTakeBreak) {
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
        if (unlockReceiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            unlockReceiverRegistered = false
        }
        overlayManager.dismiss()
        serviceScope.cancel()
    }
}
