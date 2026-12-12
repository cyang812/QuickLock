# QuickLock

面向 Google Pixel（Android 14 / 15 / 16 / 17，非 Root，Pixel Launcher）的轻量级单手快捷熄屏工具。使用系统无障碍全局动作 `GLOBAL_ACTION_LOCK_SCREEN` 执行熄屏，完整保留指纹与面部生物识别解锁。

详细原始需求与技术规范见 [Spec.md](./Spec.md)。

## 实现状态总览 (Implementation Status)

| 模块 | 状态 | 说明 |
| --- | --- | --- |
| 核心熄屏机制 (`GLOBAL_ACTION_LOCK_SCREEN`) | 已完成并实机验证 | 通过 `QuickLockAccessibilityService` 执行全局锁屏，保留指纹与面部解锁，并在锁屏前触发触觉反馈 |
| 边缘侧滑并悬停熄屏 (`TYPE_ACCESSIBILITY_OVERLAY`) | 已完成并实机验证 | 免 `SYSTEM_ALERT_WINDOW` 权限；支持左/右/双侧切换、调试高亮（`#44FF0000`）、横屏隐藏、参数热更新 |
| 桌面透明双击熄屏小组件 (`AppWidgetProvider`) | 已完成并实机验证 | 默认 `1x1` 可自由拉伸；列表带虚线预览，桌面全透明无波纹；双击判定间隔可调 |
| 背面轻点两下快捷熄屏 (`App Shortcut` + `LockScreenActivity`) | 已实现（单测/Lint/构建通过） | 通过静态应用快捷方式「立即熄屏」接入 Pixel 原生 Quick Tap（打开应用 → QuickLock 齿轮图标 → 立即熄屏）；独立透明任务无闪屏、不留最近任务 |
| Material 3 配置界面 (`MainActivity`) | 已完成并实机验证 | Jetpack Compose + Pixel 动态取色；无障碍状态卡、应用信息（受限设置）直达、一键电池优化白名单、实时调节滑块、小组件与 Quick Tap 引导 |
| 单元测试 & Android Lint & APK 构建 | 已通过 | 26 / 26 单元测试通过，0 代码/清单 Lint 问题，Debug APK 与 R8 压缩 Release APK 均构建通过 |
| GitHub Actions CI 自动打包 | 已配置 | [android-build.yml](./.github/workflows/android-build.yml) 自动跑单测、Lint 并同时输出 Debug 与 Release APK（支持 Secrets 自动签名与 `v*` tag 自动发布 Release） |

> **实机验证环境**：Google Pixel 8（`shiba`，Android 17 / API 37，`CP3A.261005.005`），通过 `adb install -r` 安装验证，侧滑悬停熄屏与桌面透明小组件双击熄屏均正常生效。

## 关键平台适配与较 Spec.md 的修正

在针对 Pixel（Target SDK 35+）实现与实机测试过程中，对 [Spec.md](./Spec.md) 中的几处平台约束做了针对性修正：

1. **Pixel 全边缘返回手势冲突处理**
   - Pixel 手势导航的侧滑返回热区覆盖整条左右边缘，仅靠位置上移无法避开。
   - 在触发条 View 上显式调用 `View.setSystemGestureExclusionRects(...)` 排除返回手势，并将「触发条高度」滑块上限约束在 Android 系统硬性上限 **`200dp`**（默认 `160dp`）。
2. **自然单手斜向拇指弧线适配（实机调试修正）**
   - 实机触摸轨迹表明，单手从靠上边缘向内下方自然滑动时通常呈 24°～55° 弧线，若持续按固定 `50dp` 校验纵向偏移会导致悬停计时提前取消。
   - [EdgeSwipeHoldEngine.kt](./app/src/main/java/com/example/quicklock/service/EdgeSwipeHoldEngine.kt) 调整为：进入 `HOLDING` 阶段允许自然斜向内滑（$\Delta Y < \max(50\text{dp},\ 1.5 \times \Delta X)$，仍可拦截沿边缘的纯竖直滑动误触）；进入 `HOLDING` 后只要手指保持在阈值内侧（$\Delta X > 30\text{dp}$）即维持计时，仅在退回边缘、抬手或系统取消时中止。
3. **规避 Android 14+ 后台启动限制 (BAL)**
   - 在 Target SDK 35+ 上，从 `BroadcastReceiver` 调用 `startActivity` 会被系统静默拦截。
   - [TransparentLockWidget.kt](./app/src/main/java/com/example/quicklock/widget/TransparentLockWidget.kt) 根据无障碍服务运行状态动态切换绑定：未授权时直接绑定 `PendingIntent.getActivity(...)` 拉起 `MainActivity` 并提示授权；无障碍连接/断开时自动刷新所有桌面小组件切换回 `PendingIntent.getBroadcast(...)`。
4. **无障碍最小权限原则**
   - [accessibility_service_config.xml](./app/src/main/res/xml/accessibility_service_config.xml) 将 `canPerformGestures` 与 `canRetrieveWindowContent` 均设为 `false`，且不订阅 `accessibilityEventTypes`，不读取任何屏幕内容、零事件回调开销。
5. **桌面小组件交互与延迟细节**
   - 桌面双击判定默认间隔设为 `400ms`（可调范围 `200ms ~ 600ms`），适配桌面广播调度抖动；小组件根布局采用 `background="@null"` 避免点击闪波纹，并补全 `targetCellWidth/Height="1"` 与 `minResizeWidth/Height="40dp"`。
6. **自用权限与侧载体验**
   - 权限卡提供「应用信息（受限设置）」直达入口（方便非 ADB 手动安装 APK 时开启“允许受限设置”），以及一键电池优化白名单请求（`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，失败自动回退到系统列表）。

## 项目结构

```text
QuickLock/
├── .github/workflows/android-build.yml                         # GitHub Actions CI：测试、Lint、Debug & Release APK 打包
├── Spec.md                                                     # 原始产品需求与技术实现规范
├── README.md                                                   # 实现状态、平台适配记录与使用指南
├── build.gradle.kts / settings.gradle.kts                      # AGP 9.0.0（内置 Kotlin 2.2.10）+ Gradle 9.2.1
└── app/
    ├── build.gradle.kts                                        # Min SDK 34 / Target & Compile SDK 35 / Compose / DataStore
    ├── proguard-rules.pro                                      # R8 保留 Service 与 Widget 入口
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── java/com/example/quicklock/
        │   │   ├── LockScreenActivity.kt                       # 透明无界面瞬时熄屏入口（供 Quick Tap / 应用快捷方式调用）
        │   │   ├── LockTriggerDispatcher.kt                    # 快捷方式熄屏动作校验与未授权回退判定逻辑
        │   │   ├── MainActivity.kt                             # Material 3 动态取色单页设置与权限引导
        │   │   ├── data/
        │   │   │   ├── QuickLockSettings.kt                    # 参数边界约束（200dp 上限等）与几何计算
        │   │   │   └── SettingsRepository.kt                   # Preferences DataStore 持久化流
        │   │   ├── service/
        │   │   │   ├── EdgeSwipeHoldEngine.kt                  # 纯 Kotlin 边缘侧滑悬停状态机与防抖引擎
        │   │   │   └── QuickLockAccessibilityService.kt        # 无障碍服务 + TYPE_ACCESSIBILITY_OVERLAY 悬浮条
        │   │   └── widget/
        │   │       ├── DoubleTapDetector.kt                    # 双击时间窗口判定器
        │   │       └── TransparentLockWidget.kt                # 桌面透明双击熄屏小组件
        │   └── res/
        │       ├── layout/
        │       │   ├── widget_transparent_lock.xml             # 全透明小组件布局
        │       │   └── widget_transparent_lock_preview.xml     # 小组件列表虚线预览
        │       ├── xml/
        │       │   ├── accessibility_service_config.xml        # 最小权限无障碍声明
        │       │   ├── shortcuts.xml                           # 静态「立即熄屏」应用快捷方式声明（Pixel Quick Tap）
        │       │   └── transparent_widget_info.xml             # 1x1 可自由缩放小组件元数据
        │       ├── drawable/ & mipmap-anydpi/                  # 自适应与 Material You 单色图标
        │       └── values/
        └── test/java/com/example/quicklock/
            ├── LockTriggerDispatcherTest.kt                    # 5 个用例：动作校验、无障碍未开启/失败回退与连续触发
            ├── data/QuickLockSettingsTest.kt                   # 5 个用例：边界裁剪、步进对齐、几何与横屏隐藏
            ├── data/SettingsRepositoryTest.kt                  # 3 个用例：DataStore 读写、范围净化与损坏值兜底
            ├── service/EdgeSwipeHoldEngineTest.kt              # 9 个用例：左右边、防抖、Pixel 斜向弧线与竖直拦截
            └── widget/DoubleTapDetectorTest.kt                 # 4 个用例：窗口边界、重置、超时与时间戳容错
```

## 构建与验证

构建环境：JDK 17+（本机使用 Android Studio JBR 25）、Android SDK 35、Build Tools 36.0.0。

```powershell
# 运行全部单元测试、Android Lint 并构建 Debug / Release APK
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

当前验证结果：
- **单元测试**：`26 / 26` 通过（0 失败，0 错误）
- **Android Lint**：代码/清单/资源问题 `0` 个
- **构建产物**：
  - Debug APK：`app/build/outputs/apk/debug/app-debug.apk`（可直接 `adb install` 调试）
  - Release APK（R8 压缩，未签名）：`app/build/outputs/apk/release/app-release-unsigned.apk`（约 1.74 MB）

## 安装与使用（Pixel）

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "app\build\outputs\apk\debug\app-debug.apk"
```

1. 打开 **QuickLock**，点击权限卡片开启无障碍服务（使用 `adb install` 可免去「受限设置」弹窗；手动装 APK 需先点「应用信息」右上角启用“允许受限设置”）。
2. 点击「一键加入」电池优化白名单，避免后台服务被回收。
3. 开启「显示触发区域高亮」按单手握持习惯调整侧边触发条位置、高度、宽度与悬停时长，调好后关闭高亮。
4. 如需双击桌面熄屏：长按 Pixel 桌面空白处 → **小组件** → 找到 **QuickLock 透明熄屏** → 拖入空白区域并自由拉伸。
5. 如需背面轻点两下熄屏：打开 Pixel 系统 **设置 → 系统 → 手势 → 快速轻点以开始执行操作** → 开启「使用快速轻点」→ 选择 **打开应用** → 点右侧齿轮图标 → 找到 **QuickLock** 并点其右侧齿轮图标 → 选择 **立即熄屏**（长按桌面 QuickLock 图标也可将「立即熄屏」拖到桌面作为单击熄屏快捷方式）。

## GitHub Actions 自动打包

工作流文件位于 [.github/workflows/android-build.yml](./.github/workflows/android-build.yml)，在推送到 `main` / `master` / `feat/**`、提 PR 或手动触发（`workflow_dispatch`）时自动执行：

1. 运行 `:app:testDebugUnitTest` 与 `:app:lintDebug`；
2. 同时构建并上传 **Debug APK**（`quicklock-debug-apk`）与 **Release APK**（`quicklock-release-apk`），产物保留 7 天以节省私有仓库免费存储额度；
3. 推送 `v*` 标签（如 `git tag v1.0.0 && git push origin v1.0.0`）时，自动创建 GitHub Release 并附带两个 APK。

### 可选：配置 Release APK 自动签名

未配置 Secrets 时，CI 会正常输出 `app-release-unsigned.apk`（不会报错）。如需输出可直接覆盖安装的**已签名 Release APK（约 1.74 MB）**，只需生成一次本地 keystore 并添加到仓库 **Settings → Secrets and variables → Actions**：

```powershell
# 1. 生成一次本地签名密钥（妥善保管，不要提交到仓库）
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v `
  -keystore quicklock-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias quicklock

# 2. 导出 Base64（粘贴到 KEYSTORE_BASE64）
[Convert]::ToBase64String([IO.File]::ReadAllBytes("quicklock-release.jks")) | Set-Clipboard
```

在 GitHub 仓库中添加以下 4 个 Secrets：
- `KEYSTORE_BASE64`：keystore 文件的 Base64 字符串
- `KEYSTORE_PASSWORD`：keystore 密码
- `KEY_ALIAS`：密钥别名（如 `quicklock`）
- `KEY_PASSWORD`：密钥密码

## 后续可选增强

- 在 `MainActivity` 中增加桌面小组件实时数量检测与「一键添加到桌面」（`AppWidgetManager.requestPinAppWidget`）按钮。
- 为桌面双击广播附加 `Intent.FLAG_RECEIVER_FOREGROUND` 及 `onAppWidgetOptionsChanged` 回调，进一步降低广播延迟并确保拉伸后绑定稳固。
