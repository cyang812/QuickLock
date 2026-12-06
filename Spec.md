# 产品需求与技术实现规范：QuickLock (Pixel 快捷手势熄屏工具)

## 1. 项目概述

- **项目名称**：QuickLock
- **目标平台**：Android 14 / 15 / 16 (Google Pixel 原生系统 / Pixel Launcher 环境，Target SDK 35+)
- **开发语言**：Kotlin + Jetpack Compose (用于极简配置界面)
- **核心痛点**：Google Pixel 原生系统（Pixel Launcher）缺乏单手快速熄屏的便捷交互，且用户希望保留原生桌面体验、不 Root 设备，同时确保熄屏后不破坏生物识别（指纹/面部解锁）。
- **核心目标**：构建一个零广告、极低内存占用、无多余后台保活机制的轻量级系统工具，复刻三星 One Hand Operation+ 的“侧滑悬停熄屏”以及“双击桌面空白处熄屏”两大核心功能。

## 2. 功能性需求 (Functional Requirements)

### 2.1 核心手势 1：屏幕边缘“侧滑并悬停”熄屏 (Edge Swipe & Hold)

- **触发区域**：
  - 在屏幕左侧或右侧边缘生成一个透明的系统级悬浮触发条（Trigger Zone）。
  - **默认位置与尺寸**：默认位于屏幕右侧边缘靠上位置（例如距离顶部 25% 处，高度 `200dp`，宽度 `15dp`），以彻底避开 Pixel 系统原生的底部/中部侧滑返回手势区域。
  - **可视化调试模式**：提供一个开关，开启后触发条显示为半透明红色（如 `#44FF0000`），方便用户直观调整位置和大小；关闭后完全透明（`#00000000`）。
- **手势识别状态机**：
  - **`IDLE -> DOWN`**：手指在触发条区域内按下（`ACTION_DOWN`），记录起始坐标 `(startX, startY)`。
  - **`SWIPING`**：手指从边缘向屏幕内侧横向滑动（`ACTION_MOVE`）。当内滑距离 $\Delta X > \text{阈值}$（默认 `30dp`）且纵向偏移 $\Delta Y < 50\text{dp}$ 时，进入悬停计时状态（`HOLDING`）。
  - **`HOLDING`**：启动定时器（默认 `400ms`）。在此期间若手指未抬起且未退回边缘（$\Delta X$ 保持大于阈值），定时器到期后立即触发熄屏。
  - **`CANCEL`**：在定时器到期前若手指抬起（`ACTION_UP`）、移出有效判定范围或被系统取消（`ACTION_CANCEL`），立即销毁定时器，不执行任何操作。
- **交互反馈**：触发熄屏的瞬间，调用系统触觉反馈（`HapticFeedbackConstants.LONG_PRESS` 或 `CONFIRM`），利用 Pixel 线性马达提供清脆震动提示。

### 2.2 核心手势 2：双击桌面空白处熄屏 (Double-Tap Home Screen)

- **实现形态**：提供标准的 Android 桌面小组件（`AppWidgetProvider`），默认尺寸 `1x1`，支持用户在 Pixel Launcher 桌面上自由拉伸调整大小（`resizeMode="horizontal|vertical"`）。
- **视觉表现**：小组件在桌面上完全透明（配置界面中提供预览图以便用户在小组件列表中识别）。
- **交互逻辑**：
  1. 用户将该透明小组件放置在桌面空白区域并拉大覆盖常用单手点击区。
  2. 监听小组件的点击事件（`PendingIntent` 广播）。
  3. 记录每次点击的系统时间戳 `SystemClock.elapsedRealtime()`。若连续两次点击的时间间隔 $\Delta T \le 300\text{ms}$，判定为双击，立即调用全局熄屏指令并重置时间戳；若超时，则将本次点击作为新的第一次点击。

### 2.3 配置与引导界面 (MainActivity)

采用单页极简设计（推荐 Jetpack Compose）：

- **权限状态卡片**：
  - 显示无障碍服务（`AccessibilityService`）当前是否已开启。
  - 未开启时，点击卡片直接跳转至系统设置中的无障碍授权页面（`Settings.ACTION_ACCESSIBILITY_SETTINGS`）。
  - 提供一键跳转“电池优化白名单”（`Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`）的引导按钮，防止 Pixel 自适应电池限制后台服务。
- **侧边手势参数调节区**：
  - 总开关（启用/禁用侧边手势）。
  - 触发位置切换：左侧边缘 / 右侧边缘 / 双侧同时开启。
  - 滑块调节（Slider）：触发条垂直位置（Y 轴偏移）、触发条高度、悬停触发时间（`200ms` ~ `800ms`，步长 `50ms`）。
  - 开关：显示触发区域高亮（调试预览）。
- **桌面小组件使用说明**：
  - 简明图文提示：长按 Pixel 桌面空白处 -> 小组件 -> 找到 QuickLock 透明小组件 -> 拖入桌面并调整大小。

## 3. 技术架构与推荐实践 (Technical Architecture & Best Practices)

> **给 AI 编程工具的架构约束指令**：请严格遵循以下 Android 原生最佳实践，避免引入过重的第三方依赖或过时的 API（如禁止使用 `DevicePolicyManager.lockNow()`，因为它会导致解锁时强制要求输入 PIN 码而禁用指纹解锁）。

### 3.1 核心熄屏机制（关键）

- **必须使用无障碍全局动作**：

  ```kotlin
  // API 28+ 原生支持，熄屏后完美保留指纹与面部解锁能力
  accessibilityService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
  ```

- **服务单例与通信**：
  在 `QuickLockAccessibilityService` 中维护一个弱引用或静态实例引用（`companion object { var instance: QuickLockAccessibilityService? = null }`），在 `onServiceConnected()` 时赋值，在 `onUnbind()` / `onDestroy()` 时置空，供 `AppWidgetProvider` 的广播接收器直接安全调用。

### 3.2 悬浮触发条窗口类型（无需额外悬浮窗权限）

- **窗口类型**：创建边缘触发条时，必须使用 `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY`。
- **优势**：依托无障碍服务本身权限即可在所有应用（包括状态栏、全屏视频）之上绘制并接收触摸事件，无需申请 `SYSTEM_ALERT_WINDOW` 权限，且优先级极高不易被系统回收。
- **`WindowManager` 参数规范**：

  ```kotlin
  val params = WindowManager.LayoutParams(
      widthPx,
      heightPx,
      WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT
  )
  ```

- **动态更新**：当用户在 `MainActivity` 中拖动滑块调整触发条位置或大小时，通过 `SharedPreferences` / `DataStore` 保存参数，并通知服务调用 `windowManager.updateViewLayout(edgeView, params)` 实时刷新，无需重启服务。

### 3.3 防抖与手势防误触实践

- **防抖逻辑**：在 `ACTION_MOVE` 中，一旦手指滑动超过阈值（`deltaX > swipeThresholdPx`）启动 `Handler.postDelayed(lockRunnable, holdDuration)` 后，必须设置一个布尔标志位 `isTimerRunning = true`，防止后续微小的手指抖动导致 `removeCallbacks` 和 `postDelayed` 被反复重置，从而永远无法触发熄屏。只有当手指退回边缘内部（`deltaX <= swipeThresholdPx`）时才取消定时器并将 `isTimerRunning` 设为 `false`。
- **屏幕旋转适配**：在 `AccessibilityService` 中重写 `onConfigurationChanged(newConfig: Configuration)`，当屏幕横竖屏切换时，重新计算屏幕高度百分比并更新悬浮条的 `LayoutParams`（或配置选项：横屏时自动隐藏触发条，防止玩游戏误触）。

### 3.4 桌面透明小组件实现规范

- **`BroadcastReceiver` 处理**：在 `TransparentLockWidget : AppWidgetProvider()` 中，为小组件根布局（一个透明的 `FrameLayout`）绑定 `PendingIntent.getBroadcast(...)`（注意 Android 12+ 必须添加 `PendingIntent.FLAG_IMMUTABLE`）。
- **双击判定状态存储**：由于 `AppWidgetProvider` 每次接收广播都会重新实例化，上次点击的时间戳 `lastClickTime` 必须保存在 `companion object` 静态变量或内存单例中，切勿保存在实例成员变量中。
- **未授权容错**：当用户双击小组件但尚未开启无障碍服务时，应弹出一个简短的 `Toast` 提示（“请先在 QuickLock 中开启无障碍服务”），并自动拉起 `MainActivity`。

## 4. 项目目录结构建议

```text
app/src/main/
├── java/com/example/quicklock/
│   ├── MainActivity.kt                      # Compose 设置主界面与权限引导
│   ├── data/
│   │   └── SettingsRepository.kt            # DataStore 持久化存储手势参数
│   ├── service/
│   │   └── QuickLockAccessibilityService.kt # 核心无障碍服务 + 边缘悬浮条手势引擎
│   └── widget/
│       └── TransparentLockWidget.kt         # 桌面透明双击熄屏小组件
├── res/
│   ├── layout/
│   │   └── widget_transparent_lock.xml      # 全透明小组件布局
│   ├── xml/
│   │   ├── accessibility_service_config.xml # 无障碍服务声明（canPerformGestures="true"）
│   │   └── transparent_widget_info.xml      # 小组件元数据（支持任意缩放）
└── AndroidManifest.xml                      # 注册 Service 与 Receiver
```

## 5. 给 AI 编程工具的逐步实施指令 (Prompt 建议)

你可以直接将本文档喂给 AI 工具，并附带以下指令分步生成代码：

1. **第一步（基础配置与清单）**：请根据文档第 3、4 节，生成 `AndroidManifest.xml`、`build.gradle.kts`（包含 DataStore 和 Compose 依赖）以及 `res/xml/` 下的所有 XML 配置文件。
2. **第二步（核心服务与手势）**：编写 `SettingsRepository.kt` 和 `QuickLockAccessibilityService.kt`，重点确保 `TYPE_ACCESSIBILITY_OVERLAY` 悬浮条的手势防抖逻辑、触觉反馈以及参数热更新机制。
3. **第三步（透明桌面小组件）**：编写 `TransparentLockWidget.kt` 及对应布局，实现 `300ms` 内的双击判定与未授权跳转容错。
4. **第四步（设置界面）**：使用 Material 3 (Jetpack Compose) 编写 `MainActivity.kt`，提供直观的权限状态检测卡片和实时可视化调节滑块。
