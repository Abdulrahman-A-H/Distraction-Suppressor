# Recon map: Stay Focused (Android)

Scope: Core distraction-blocking structure (App Blocker, In-App Shorts/Reels Blocker, Website Blocker, Strict Mode, Focus Timer, Usage Analytics) + extensibility hooks for custom personal features.
For: Personal use (Android, built via GitHub Actions).
Date: 2026-11-28

## Sources

| # | source | URL | notes |
| --- | --- | --- | --- |
| 1 | Google Play listing | https://play.google.com/store/apps/details?id=com.stayfocused | Core feature pitch, permissions overview |
| 2 | Official site | https://stayfocused.me | App/Website blocker, Shorts/Reels blocker, Strict Mode, Profiles |
| 3 | Reddit / user reviews | r/digitalminimalism, r/enshittification | Real-world complaints: OEM Accessibility kills, split-screen loopholes, subscription/privacy backlash |

## Core loop

Configure a block rule (app limit, schedule, or Shorts/Reels filter) -> Android background/accessibility engine monitors foreground apps and UI trees -> triggers a blocking overlay or back-navigation action when violated, optionally locked by Strict Mode.

## Screens

| ID | screen | route / how you reach | purpose | key components | states seen |
| --- | --- | --- | --- | --- | --- |
| S01 | Onboarding & Permissions | First launch / banner | Grant Usage Stats, Overlay, Accessibility, Battery Exemption | Step checklist cards, permission status badges, "Grant" buttons | incomplete, all-granted, denied-warning |
| S02 | Home / Dashboard | Bottom nav: Home | Overview of today's screen time, active blocks, quick focus toggle | Usage summary card, active profiles list, quick Focus Timer FAB, Service Health banner | empty, active, service-killed-warning |
| S03 | Block Profiles List | Bottom nav: Blocks | Manage app/web/shorts block rules and profiles | Profile cards (App, Schedule, Shorts/Reels), toggle switches, add FAB | empty, populated, strict-locked |
| S04 | Create / Edit Block Rule | Tap add or profile on S03 | Pick apps, rule type (Always, Daily Limit, Schedule, Launch Count), and Shorts/Reels targets | Installed apps picker (searchable), rule type tabs, time/limit pickers, save bar | creating, editing, validation-error, strict-locked |
| S05 | Focus / Pomodoro Timer | Bottom nav: Focus | Run timed deep-work sessions tied to a block profile | Circular countdown timer, profile selector, start/pause/stop controls | idle, running, break, strict-locked |
| S06 | Usage Analytics | Bottom nav: Stats | View daily/weekly screen time and per-app usage breakdown | Bar/usage chart, sorted app usage list, date range switcher | loading, empty-permission, populated |
| S07 | Strict Mode Config | Top bar / Settings | Lock editing/uninstalling via timer, PIN, or challenge | Mode selector (Timer / PIN / Random Text), active lock countdown, Settings-guard toggle | unlocked, active-locked |
| S08 | Block Overlay (System) | Triggered over blocked app | Prevent access to blocked app/URL/Reels with friction | Motivational quote, remaining-time/rule info, "Close App" button | app-blocked, limit-reached, strict-active |
| S09 | Settings & Extensions | Bottom nav: Settings | Manage service health, OEM battery guide, backup, and future custom modules | Service health diagnostics, Device Admin toggle, export/import JSON, feature-module slots | default, strict-locked |

## Flows

```
F01 First-run permission setup
    S01 (Usage Stats) -> Android Settings -> S01 (Overlay) -> Android Settings -> S01 (Accessibility) -> S02
    happy path clicks: 7
    edge: user denies permission, OEM battery saver kills Accessibility later

F02 Create an App / Shorts block rule
    S02 -> S03 -> S04 (pick apps + rule type + Shorts/Reels toggle) -> S03
    happy path clicks: 5
    edge: no apps selected, Strict Mode active (editing blocked)

F03 Trigger block on distracting app or Reels
    User opens blocked app / scrolls to Reels -> Engine detects -> S08 Overlay (or Back action for Reels) -> User returns to launcher
    happy path clicks: 1
    edge: split-screen / multi-window bypass attempt, Accessibility killed by OS

F04 Activate Strict Mode
    S02/S03 -> S07 (choose lock duration + lock settings guard) -> S07 active
    happy path clicks: 4
    edge: user tries to open Android Settings -> App Info while Strict Mode is active
```

## Components

| component | variants | states | used on |
| --- | --- | --- | --- |
| AppListItem | selectable, usage-stat, rule-summary | default, selected, disabled | S03, S04, S06 |
| PermissionCard | required, recommended | missing, granted, warning | S01, S02, S09 |
| RuleChip | daily-limit, schedule, launch-count, shorts-only | active, paused, locked | S02, S03, S04 |
| StrictLockBanner | countdown, challenge | unlocked, locked | S03, S04, S07, S09 |
| BlockOverlayCard | full-screen, toast-redirect | shown, dismissed | S08 |

## Inferred data model

```
BlockProfile    id, name, isEnabled, ruleType (ALWAYS | DAILY_LIMIT | SCHEDULE | LAUNCH_COUNT),
                dailyLimitMinutes, maxLaunches, scheduleDaysMask, startMinute, endMinute,
                createdAt
                evidence: S03, S04, stayfocused.me
                confidence: high

BlockedTarget   id, profileId, packageName, targetType (APP | YOUTUBE_SHORTS | IG_REELS | FB_REELS | TIKTOK | URL),
                urlPattern
                evidence: S04, stayfocused.me
                confidence: high

StrictLockState id, isActive, lockType (TIMER | PIN | TEXT_CHALLENGE), lockedUntilEpochMs,
                pinHash, blockSystemSettings, preventUninstall
                evidence: S07, Play Store listing
                confidence: high

UsageLog        id, packageName, dateIso, foregroundMs, launchCount, blockedAttempts
                evidence: S06, UsageStatsManager
                confidence: medium
```

Relationships: `BlockProfile 1-n BlockedTarget`.

## Feature matrix

See `features.csv`. Must: 11, should: 4, could: 3, skip: 3.

## Out of scope (cannot or should not be cloned)

- Stay Focused branding, logos, proprietary copy, and monetization/subscription paywalls.
- Cloud account sync / telemetry (kept 100% local & offline for privacy).
- Desktop/Chrome extension variant (Android-only focus).

## Size

Screens 9, flows 4, entities 4. Hard parts: reliable `AccessibilityService` across OEM battery killers, multi-window/split-screen detection, in-app Reels/Shorts UI node detection without false positives, Strict Mode anti-tamper. Size: M (core structure & MVP in clean modular Kotlin).
