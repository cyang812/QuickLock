# Quick Tap (Double-Tap Back) Lock Trigger — Design

**Date:** 2026-12-12  
**Size:** Small change  
**Branch:** `feat/quick-tap-lock`

## Intent & Why

Allow Google Pixel users to assign Pixel's built-in **Quick Tap** (double-tap back of the phone) gesture to lock the screen directly through QuickLock — matching the behavior of the existing desktop widget — instead of opening QuickLock's settings UI.

## Goals, Non-Goals, and Anti-Goals

- **Goals:**
  - Let Quick Tap (`Settings → System → Gestures → Quick Tap → Open app`) trigger screen lock immediately via `QuickLockAccessibilityService` (`GLOBAL_ACTION_LOCK_SCREEN`) with system haptic feedback, preserving fingerprint and face unlock.
  - Keep QuickLock's single launcher icon opening `MainActivity` (Settings) as today.
  - Handle the disabled-accessibility case cleanly by opening `MainActivity` with the existing accessibility prompt toast, matching `TransparentLockWidget`.
  - Add a concise Quick Tap setup guide card in `MainActivity` so the user can configure the gesture easily.
- **Non-Goals:**
  - Building a custom accelerometer/gyroscope back-tap detector inside QuickLock.
  - Adding other new gesture triggers or modifying the existing edge swipe-hold and transparent desktop widget behaviors.
- **Anti-Goals:**
  - Flashing the QuickLock settings screen or leaving a blank/ghost QuickLock card in Recents when Quick Tap locks the phone.
  - Bringing an existing `MainActivity` task to the foreground before locking.
  - Breaking biometric unlock (must never use `DevicePolicyManager.lockNow()`).
  - Adding a second icon to the Pixel app drawer.

## Constraints

- Target platform: Google Pixel, Android 14–17 (minSdk 34, targetSdk/compileSdk 35), non-root, Pixel Launcher.
- Pixel Quick Tap exposes no public API for third-party apps to register native system actions; integration goes through Quick Tap's **Open app** action, which supports both launcher Activities and static App Shortcuts (`res/xml/shortcuts.xml`).
- Static shortcut target Activities can stay `android:exported="false"` because Android's `LauncherAppsService.startShortcut()` launches them under the owning app's UID (prevents arbitrary third-party apps from triggering screen lock directly).

## Approaches Considered

1. **Static App Shortcut (`res/xml/shortcuts.xml`) + invisible `LockScreenActivity` (Picked)**
   - Keep `MainActivity` as the single launcher icon; attach a static `"立即熄屏"` shortcut pointing to an invisible, instant-finish `LockScreenActivity`.
   - *Tradeoffs:* Keeps the app drawer to a single icon, preserves normal Settings access on icon tap, and also allows pinning a 1-tap lock shortcut to the home screen via long-press. Costs one extra tap on the gear icon next to QuickLock in Pixel's Quick Tap picker.
2. **Dedicated Second Launcher Icon (`MAIN`/`LAUNCHER`)**
   - Expose `"立即熄屏"` directly as a second launcher Activity so it appears directly in Quick Tap's app list without tapping a gear icon.
   - *Tradeoffs:* Works even if Quick Tap ever hides app shortcuts, but clutters the app drawer with a second QuickLock icon.
3. **Make Main QuickLock Icon Lock Directly (Settings via Long-Press Shortcut)**
   - Selecting QuickLock directly in Quick Tap locks immediately, while Settings moves to a long-press app shortcut.
   - *Tradeoffs:* Single icon and direct Quick Tap selection, but tapping QuickLock in the app drawer locks the screen instead of opening Settings.

**Why Approach 1 was chosen:** The user wants Quick Tap to behave like the desktop widget without losing normal Settings access or cluttering the launcher with extra icons.

## Decisions Made

- **Entry point:** Static App Shortcut (`shortcutId = "quick_lock_now"`, label `立即熄屏`, icon `@mipmap/ic_launcher`) declared in `app/src/main/res/xml/shortcuts.xml` and linked from `MainActivity` via `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts" />`.
- **Invisible trigger Activity (`LockScreenActivity`):**
  - Declared in `AndroidManifest.xml` with `android:exported="false"`, `android:taskAffinity=""`, `android:excludeFromRecents="true"`, `android:noHistory="true"`, and a transparent no-preview theme (`Theme.QuickLock.Transparent` inheriting `android:Theme.Translucent.NoTitleBar` with `windowDisablePreview=true`, `windowAnimationStyle=@null`, `backgroundDimEnabled=false`).
  - On launch: suppresses enter/exit transitions (`overrideActivityTransition`, API 34+); if `QuickLockAccessibilityService.instance` is running, triggers lock with system haptic feedback; otherwise starts `MainActivity` with `EXTRA_PROMPT_ACCESSIBILITY = true`; then finishes and removes its ephemeral task via `finishAndRemoveTask()`.
- **Shared lock path:** Reuse/extract a clear service lock method on `QuickLockAccessibilityService` (used by both `TransparentLockWidget` and `LockScreenActivity`) so widget and Quick Tap produce identical haptic + `GLOBAL_ACTION_LOCK_SCREEN` behavior.
- **In-app guidance:** Add a Quick Tap guide card in `MainActivity` matching `DesktopWidgetCard`, showing the exact Pixel path (`设置 → 系统 → 手势 → 快速轻点以开始执行操作 → 打开应用 → QuickLock 旁边的齿轮图标 → 立即熄屏`) and a button to open system Settings (`Settings.ACTION_SETTINGS`).

## Left to the Builder

- Exact class/helper factoring (e.g., extracting a pure Kotlin `LockTriggerDispatcher` / decision helper so lock-vs-fallback behavior is unit-tested cleanly alongside existing JVM tests).
- Exact copy polish in `strings.xml` and `README.md`, ProGuard keep rule in `app/proguard-rules.pro`, and verification via `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, and `:app:assembleRelease`.
