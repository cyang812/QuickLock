# Quick Tap Lock Trigger Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Enable Google Pixel's Quick Tap (double-tap back) gesture to lock the screen directly via a static App Shortcut and an invisible, instant-finish trigger Activity without opening QuickLock's settings UI.

**Architecture:** Extract a shared `lockScreenWithSystemHaptic()` entry point on `QuickLockAccessibilityService` and a pure Kotlin `LockTriggerDispatcher` for lock-vs-fallback decision logic. Expose a static `"立即熄屏"` App Shortcut (`res/xml/shortcuts.xml`) attached to `MainActivity` that launches a non-exported, isolated-task, transparent `LockScreenActivity`, and add a Quick Tap setup guide card to `MainActivity`.

**Tech Stack:** Kotlin 2.2, Android SDK 35 (minSdk 34), Jetpack Compose (Material 3), Gradle 9.2.1, JUnit 4, Android Lint, R8.

**Spec:** [2026-12-12-quick-tap-lock-design.md](../specs/2026-12-12-quick-tap-lock-design.md)

## Global Constraints

- Target platform: Google Pixel, Android 14–17 (`minSdk = 34`, `targetSdk = 35`, `compileSdk = 35`), non-root, Pixel Launcher.
- Must lock strictly via `AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN` (never `DevicePolicyManager.lockNow()`) to preserve fingerprint and face unlock.
- Keep a single launcher icon (`MainActivity` stays Settings; do not add a second `MAIN`/`LAUNCHER` Activity).
- `LockScreenActivity` must remain `android:exported="false"` (launched by `LauncherAppsService.startShortcut()` under QuickLock's own UID).
- Never flash Settings UI, pull an existing `MainActivity` task to the foreground, or leave a Recents entry when Quick Tap locks the screen.
- All commits stay on feature branch `feat/quick-tap-lock` (never commit directly to `main`).
- Do not add external dependencies.

## Review Focus

1. **Accessibility service stopped when Quick Tap fires** — Must not invoke lock and must fall back to opening `MainActivity` with `EXTRA_PROMPT_ACCESSIBILITY = true` (covered in Task 1 unit test & Task 2 `LockScreenActivity`).
2. **Accessibility service disconnects mid-call (`performGlobalAction` returns `false`)** — Must treat a failed lock attempt as unavailable and fall back to opening `MainActivity` with the accessibility prompt rather than silently failing (covered in Task 1 unit test).
3. **Null or unexpected Intent action delivered to `LockScreenActivity`** — Must ignore the trigger (no lock, no Settings launch) and still finish/remove the invisible Activity task so no transparent window blocks touches (covered in Task 1 unit test & Task 2 `finally { finishAndRemoveTask() }`).
4. **Rapid repeated Quick Tap triggers or `onNewIntent` redelivery** — Dispatcher must remain stateless across repeated triggers and `LockScreenActivity` must handle both `onCreate` and `onNewIntent` while always calling `finishAndRemoveTask()` (covered in Task 1 unit test & Task 2 `LockScreenActivity`).
5. **Existing `MainActivity` task in Recents + R8 Release resource shrinking** — `LockScreenActivity` must run in an isolated ephemeral task (`taskAffinity=""`, `launchMode="singleInstance"`, `excludeFromRecents="true"`, `noHistory="true"`), and R8/Lint release builds must keep `LockScreenActivity` and `res/xml/shortcuts.xml` intact (covered in Task 2 manifest/ProGuard + Release build check).

---

## File Structure

- **Create** `app/src/main/java/com/example/quicklock/LockTriggerDispatcher.kt` — Pure Kotlin action validation and lock-vs-fallback decision logic (`ACTION_LOCK_NOW`, `LockTriggerResult`, `LockTriggerDispatcher.dispatch`).
- **Create** `app/src/test/java/com/example/quicklock/LockTriggerDispatcherTest.kt` — Focused JVM unit tests pinning all dispatcher outcomes and Review Focus failure modes.
- **Modify** `app/src/main/java/com/example/quicklock/service/QuickLockAccessibilityService.kt` — Expose shared `lockScreenWithSystemHaptic(): Boolean`.
- **Modify** `app/src/main/java/com/example/quicklock/widget/TransparentLockWidget.kt` — Call `service.lockScreenWithSystemHaptic()`.
- **Create** `app/src/main/java/com/example/quicklock/LockScreenActivity.kt` — Lightweight `android.app.Activity` with no UI that suppresses transitions, delegates to `LockTriggerDispatcher`, and always calls `finishAndRemoveTask()`.
- **Create** `app/src/main/res/xml/shortcuts.xml` — Static `"立即熄屏"` App Shortcut (`shortcutId="quick_lock_now"`, icon `@mipmap/ic_launcher`, action `com.example.quicklock.action.LOCK_NOW`).
- **Modify** `app/src/main/AndroidManifest.xml` — Attach `android.app.shortcuts` metadata to `MainActivity`; register `LockScreenActivity` with non-exported isolated task attributes and transparent theme.
- **Modify** `app/src/main/res/values/themes.xml` — Add `Theme.QuickLock.Transparent`.
- **Modify** `app/src/main/res/values/strings.xml` — Add shortcut label strings and update accessibility service description.
- **Modify** `app/proguard-rules.pro` — Keep `LockScreenActivity` alongside existing manifest components.
- **Modify** `app/src/main/java/com/example/quicklock/MainActivity.kt` — Update ready status subtitle and add `QuickTapGuideCard` with safe `Settings.ACTION_SETTINGS` launcher.
- **Modify** `README.md` — Document Quick Tap App Shortcut feature, updated project structure, usage steps, and test count.

---

### Task 1: Shared Service Lock Helper & `LockTriggerDispatcher`

**Files:**
- Create: `app/src/main/java/com/example/quicklock/LockTriggerDispatcher.kt`
- Test: `app/src/test/java/com/example/quicklock/LockTriggerDispatcherTest.kt`
- Modify: `app/src/main/java/com/example/quicklock/service/QuickLockAccessibilityService.kt:85-89`
- Modify: `app/src/main/java/com/example/quicklock/widget/TransparentLockWidget.kt:40-44`

**Interfaces:**
- Consumes: `QuickLockAccessibilityService.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)` and `triggerSystemVibration()`.
- Produces:
  - `com.example.quicklock.LockTriggerResult`: `enum class { LOCKED, OPEN_SETTINGS_FOR_ACCESSIBILITY, IGNORED_ACTION }`
  - `com.example.quicklock.LockTriggerDispatcher`:
    - `const val ACTION_LOCK_NOW = "com.example.quicklock.action.LOCK_NOW"`
    - `fun dispatch(action: String?, isServiceRunning: Boolean, lockNow: () -> Boolean): LockTriggerResult`
  - `QuickLockAccessibilityService.lockScreenWithSystemHaptic(): Boolean`

- [ ] **Step 1: Write the failing unit tests in `app/src/test/java/com/example/quicklock/LockTriggerDispatcherTest.kt`**

```kotlin
package com.example.quicklock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTriggerDispatcherTest {

    @Test
    fun locksScreenWhenActionMatchesAndServiceRunningAndLockSucceeds() {
        var lockInvoked = false
        val result = LockTriggerDispatcher.dispatch(
            action = LockTriggerDispatcher.ACTION_LOCK_NOW,
            isServiceRunning = true,
            lockNow = {
                lockInvoked = true
                true
            }
        )

        assertTrue(lockInvoked)
        assertEquals(LockTriggerResult.LOCKED, result)
    }

    @Test
    fun opensSettingsWithoutInvokingLockWhenServiceNotRunning() {
        var lockInvoked = false
        val result = LockTriggerDispatcher.dispatch(
            action = LockTriggerDispatcher.ACTION_LOCK_NOW,
            isServiceRunning = false,
            lockNow = {
                lockInvoked = true
                true
            }
        )

        assertFalse(lockInvoked)
        assertEquals(LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY, result)
    }

    @Test
    fun fallsBackToSettingsWhenServiceLockReturnsFalse() {
        val result = LockTriggerDispatcher.dispatch(
            action = LockTriggerDispatcher.ACTION_LOCK_NOW,
            isServiceRunning = true,
            lockNow = { false }
        )

        assertEquals(LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY, result)
    }

    @Test
    fun ignoresNullOrUnexpectedActionsWithoutLocking() {
        var lockCount = 0
        val nullResult = LockTriggerDispatcher.dispatch(
            action = null,
            isServiceRunning = true,
            lockNow = {
                lockCount++
                true
            }
        )
        val otherResult = LockTriggerDispatcher.dispatch(
            action = "android.intent.action.MAIN",
            isServiceRunning = true,
            lockNow = {
                lockCount++
                true
            }
        )

        assertEquals(0, lockCount)
        assertEquals(LockTriggerResult.IGNORED_ACTION, nullResult)
        assertEquals(LockTriggerResult.IGNORED_ACTION, otherResult)
    }

    @Test
    fun remainsStatelessAcrossRapidRepeatedTriggers() {
        var calls = 0
        repeat(3) {
            val result = LockTriggerDispatcher.dispatch(
                action = LockTriggerDispatcher.ACTION_LOCK_NOW,
                isServiceRunning = true,
                lockNow = {
                    calls++
                    true
                }
            )
            assertEquals(LockTriggerResult.LOCKED, result)
        }
        assertEquals(3, calls)
    }
}
```

- [ ] **Step 2: Run the new unit test to verify it fails**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.example.quicklock.LockTriggerDispatcherTest"`
Expected: FAIL with unresolved reference `LockTriggerDispatcher` / `LockTriggerResult`.

- [ ] **Step 3: Implement `LockTriggerDispatcher` and unify `QuickLockAccessibilityService.lockScreenWithSystemHaptic()`**

  - Create `app/src/main/java/com/example/quicklock/LockTriggerDispatcher.kt` defining `enum class LockTriggerResult` (`LOCKED`, `OPEN_SETTINGS_FOR_ACCESSIBILITY`, `IGNORED_ACTION`) and `object LockTriggerDispatcher` with `const val ACTION_LOCK_NOW = "com.example.quicklock.action.LOCK_NOW"` and `fun dispatch(action: String?, isServiceRunning: Boolean, lockNow: () -> Boolean): LockTriggerResult`.
  - In `app/src/main/java/com/example/quicklock/service/QuickLockAccessibilityService.kt`, rename `lockScreenFromWidget()` to `lockScreenWithSystemHaptic(): Boolean` (keeping `triggerSystemVibration()` + `return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)`).
  - In `app/src/main/java/com/example/quicklock/widget/TransparentLockWidget.kt`, update the call site to `service.lockScreenWithSystemHaptic()`.

- [ ] **Step 4: Run all unit tests to verify pass**

Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: PASS (26 tests: 21 existing + 5 new in `LockTriggerDispatcherTest`).

- [ ] **Step 5: Commit Task 1**

```powershell
git add app/src/main/java/com/example/quicklock/LockTriggerDispatcher.kt app/src/test/java/com/example/quicklock/LockTriggerDispatcherTest.kt app/src/main/java/com/example/quicklock/service/QuickLockAccessibilityService.kt app/src/main/java/com/example/quicklock/widget/TransparentLockWidget.kt
git commit -m "feat: add LockTriggerDispatcher and shared service lock helper"
```
(Include the `Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>` trailer.)

---

### Task 2: Invisible `LockScreenActivity` & Static App Shortcut (`shortcuts.xml`)

**Files:**
- Create: `app/src/main/java/com/example/quicklock/LockScreenActivity.kt`
- Create: `app/src/main/res/xml/shortcuts.xml`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/res/values/themes.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/proguard-rules.pro`

**Interfaces:**
- Consumes:
  - `LockTriggerDispatcher.ACTION_LOCK_NOW`, `LockTriggerDispatcher.dispatch(...)`, `LockTriggerResult`
  - `QuickLockAccessibilityService.instance` and `lockScreenWithSystemHaptic(): Boolean`
  - `TransparentLockWidget.EXTRA_PROMPT_ACCESSIBILITY`
  - `MainActivity`
- Produces:
  - Manifest-registered static shortcut `quick_lock_now` (`立即熄屏`) targeting `com.example.quicklock.LockScreenActivity` with action `com.example.quicklock.action.LOCK_NOW`.
  - Transparent no-preview theme `Theme.QuickLock.Transparent`.

- [ ] **Step 1: Add `Theme.QuickLock.Transparent` and shortcut strings**

  - In `app/src/main/res/values/themes.xml`, add `Theme.QuickLock.Transparent` with `parent="android:Theme.Translucent.NoTitleBar"` setting:
    - `android:windowBackground` = `@android:color/transparent`
    - `android:windowIsTranslucent` = `true`
    - `android:windowNoTitle` = `true`
    - `android:windowAnimationStyle` = `@null`
    - `android:windowDisablePreview` = `true`
    - `android:backgroundDimEnabled` = `false`
  - In `app/src/main/res/values/strings.xml`, add:
    - `shortcut_lock_short_label`: `立即熄屏`
    - `shortcut_lock_long_label`: `立即熄屏`
    - Update `accessibility_service_description` to: `仅用于通过边缘侧滑悬停、双击桌面透明小组件或快捷方式（如背面轻点两下）执行全局熄屏（保留指纹与面部解锁），不读取屏幕内容。`

- [ ] **Step 2: Create `app/src/main/res/xml/shortcuts.xml`**

  Declare a single `<shortcut>` with:
  - `android:shortcutId="quick_lock_now"`
  - `android:enabled="true"`
  - `android:icon="@mipmap/ic_launcher"`
  - `android:shortcutShortLabel="@string/shortcut_lock_short_label"`
  - `android:shortcutLongLabel="@string/shortcut_lock_long_label"`
  - Inner `<intent android:action="com.example.quicklock.action.LOCK_NOW" android:targetPackage="com.example.quicklock" android:targetClass="com.example.quicklock.LockScreenActivity" />`

- [ ] **Step 3: Implement `app/src/main/java/com/example/quicklock/LockScreenActivity.kt`**

  Extend `android.app.Activity` directly (minimal cold-start overhead, no UI):
  - In `onCreate(savedInstanceState: Bundle?)`: suppress open transition via `overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)`, then call `handleTrigger(intent)`.
  - In `onNewIntent(intent: Intent)`: call `super.onNewIntent(intent)` and `handleTrigger(intent)`.
  - In private `handleTrigger(triggerIntent: Intent?)`: wrap body in `try { ... } finally { overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0); finishAndRemoveTask() }`:
    - Read `val service = QuickLockAccessibilityService.instance`.
    - Call `LockTriggerDispatcher.dispatch(action = triggerIntent?.action, isServiceRunning = service != null, lockNow = { service?.lockScreenWithSystemHaptic() == true })`.
    - When `LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY`: start `MainActivity` with `Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP` and `putExtra(TransparentLockWidget.EXTRA_PROMPT_ACCESSIBILITY, true)`.
    - When `LOCKED` or `IGNORED_ACTION`: no further action before `finally` removes the task.

- [ ] **Step 4: Register shortcut metadata, `LockScreenActivity`, and ProGuard keep rule**

  - In `app/src/main/AndroidManifest.xml`:
    - Inside `<activity android:name=".MainActivity">`, add `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts" />`.
    - Add `<activity android:name=".LockScreenActivity" android:excludeFromRecents="true" android:exported="false" android:launchMode="singleInstance" android:noHistory="true" android:taskAffinity="" android:theme="@style/Theme.QuickLock.Transparent" />`.
  - In `app/proguard-rules.pro`, add `-keep class com.example.quicklock.LockScreenActivity { *; }`.

- [ ] **Step 5: Verify compilation, Lint, and Debug + Release (R8) APK builds**

Run: `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`
Expected: `BUILD SUCCESSFUL`, 26 unit tests pass, 0 Lint issues, both Debug and R8-shrunk Release APKs assemble cleanly.

- [ ] **Step 6: Commit Task 2**

```powershell
git add app/src/main/java/com/example/quicklock/LockScreenActivity.kt app/src/main/res/xml/shortcuts.xml app/src/main/AndroidManifest.xml app/src/main/res/values/themes.xml app/src/main/res/values/strings.xml app/proguard-rules.pro
git commit -m "feat: add invisible LockScreenActivity and Quick Tap app shortcut"
```
(Include the `Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>` trailer.)

---

### Task 3: Quick Tap Setup Guide Card in `MainActivity` & Documentation

**Files:**
- Modify: `app/src/main/java/com/example/quicklock/MainActivity.kt`
- Modify: `README.md`

**Interfaces:**
- Consumes: Existing `MainActivity` Compose screen (`QuickLockSettingsScreen`, `PermissionStatusCard`, `DesktopWidgetCard`) and Android `Settings.ACTION_SETTINGS`.
- Produces: `QuickTapGuideCard(onOpenSystemSettings: () -> Unit)` composable and `openSystemSettings(context: Context)` helper in `MainActivity.kt`, plus updated user/dev documentation in `README.md`.

- [ ] **Step 1: Add `QuickTapGuideCard` and update status subtitle in `app/src/main/java/com/example/quicklock/MainActivity.kt`**

  - Update `PermissionStatusCard` running subtitle from `"侧滑悬停与桌面双击熄屏已就绪。"` to `"侧滑悬停、桌面双击与快捷方式熄屏已就绪。"`.
  - Add `QuickTapGuideCard(onOpenSystemSettings = { openSystemSettings(context) })` in `QuickLockSettingsScreen` right after `DesktopWidgetCard`.
  - `QuickTapGuideCard` matches `DesktopWidgetCard`'s Material 3 `Card` (`surfaceContainerLow`, `16.dp` padding, `12.dp` spacing):
    - Title: `"背面轻点两下熄屏（Quick Tap）"`
    - Subtitle: `"通过 Pixel 原生「快速轻点」调用 QuickLock 的「立即熄屏」快捷方式，锁屏不弹设置页；长按桌面 QuickLock 图标也可拖出单击熄屏快捷方式。"`
    - `HorizontalDivider()`
    - Numbered steps (`配置步骤`):
      1. `"1. 打开系统「设置 → 系统 → 手势 → 快速轻点以开始执行操作」，开启「使用快速轻点」。"`
      2. `"2. 选择「打开应用」，点击右侧齿轮图标进入应用列表。"`
      3. `"3. 找到「QuickLock」，点击其右侧齿轮图标并选择「立即熄屏」。"`
    - `OutlinedButton` labeled `"打开系统设置"` invoking `onOpenSystemSettings`.
  - Add `private fun openSystemSettings(context: Context)` launching `Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)` wrapped in `try { ... } catch (_: Exception) {}` so it can never crash.

- [ ] **Step 2: Update `README.md`**

  - Add Quick Tap App Shortcut (`LockScreenActivity` + `shortcuts.xml`) row to the implementation status table and update the unit test count (`26 / 26`).
  - Add `LockScreenActivity.kt`, `LockTriggerDispatcher.kt`, `res/xml/shortcuts.xml`, and `LockTriggerDispatcherTest.kt` to the project structure tree.
  - Add step 5 under **安装与使用（Pixel）** explaining how to bind Pixel Quick Tap (`设置 → 系统 → 手势 → 快速轻点以开始执行操作 → 打开应用 → 点击 QuickLock 旁边的齿轮图标 → 选择「立即熄屏」`).

- [ ] **Step 3: Run full verification suite**

Run: `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`
Expected: `BUILD SUCCESSFUL`, 26 / 26 unit tests pass, 0 Lint errors/warnings, Debug APK and R8 Release APK both built cleanly.

- [ ] **Step 4: Commit Task 3**

```powershell
git add app/src/main/java/com/example/quicklock/MainActivity.kt README.md
git commit -m "feat: add Quick Tap setup guide card and update README"
```
(Include the `Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>` trailer.)
