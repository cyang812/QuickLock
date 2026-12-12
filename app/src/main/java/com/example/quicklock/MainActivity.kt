package com.example.quicklock

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.quicklock.data.EdgeSide
import com.example.quicklock.data.QuickLockSettings
import com.example.quicklock.data.SettingsRepository
import com.example.quicklock.service.QuickLockAccessibilityService
import com.example.quicklock.widget.TransparentLockWidget
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settingsRepository = SettingsRepository(this)
        handlePromptExtra(intent)

        setContent {
            QuickLockTheme {
                QuickLockSettingsScreen(repository = settingsRepository)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePromptExtra(intent)
    }

    override fun onResume() {
        super.onResume()
        TransparentLockWidget.refreshAllWidgets(this)
    }

    private fun handlePromptExtra(intent: Intent?) {
        if (intent?.getBooleanExtra(TransparentLockWidget.EXTRA_PROMPT_ACCESSIBILITY, false) == true) {
            intent.removeExtra(TransparentLockWidget.EXTRA_PROMPT_ACCESSIBILITY)
            if (!QuickLockAccessibilityService.isRunning()) {
                Toast.makeText(this, R.string.toast_enable_accessibility, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
private fun QuickLockTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = if (darkTheme) {
        dynamicDarkColorScheme(context)
    } else {
        dynamicLightColorScheme(context)
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

private data class PermissionStatus(
    val serviceRunning: Boolean,
    val serviceEnabledInSettings: Boolean,
    val ignoringBatteryOptimizations: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickLockSettingsScreen(repository: SettingsRepository) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settings by repository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = QuickLockSettings()
    )
    var permissionStatus by remember { mutableStateOf(readPermissionStatus(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = readPermissionStatus(context)
                TransparentLockWidget.refreshAllWidgets(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun update(transform: (QuickLockSettings) -> QuickLockSettings) {
        scope.launch {
            repository.updateSettings(transform)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "QuickLock",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Pixel 单手快捷熄屏 · 保留指纹与面部解锁",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PermissionStatusCard(
                status = permissionStatus,
                onOpenAccessibilitySettings = { openAccessibilitySettings(context) },
                onOpenAppInfo = { openAppDetailsSettings(context) },
                onRequestBatteryWhitelist = { requestBatteryOptimizationWhitelist(context) }
            )

            EdgeGestureSettingsCard(
                settings = settings,
                onUpdate = ::update
            )

            DesktopWidgetCard(
                settings = settings,
                onUpdate = ::update
            )

            QuickTapGuideCard(
                onOpenSystemSettings = { openSystemSettings(context) }
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PermissionStatusCard(
    status: PermissionStatus,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRequestBatteryWhitelist: () -> Unit
) {
    val containerColor = if (status.serviceRunning) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (status.serviceRunning) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "权限与后台状态",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Card(
                onClick = onOpenAccessibilitySettings,
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = containerColor,
                    contentColor = contentColor
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val title = when {
                        status.serviceRunning -> "无障碍服务：已开启并运行中"
                        status.serviceEnabledInSettings -> "无障碍服务：已授权但未连接"
                        else -> "无障碍服务：未开启（点击去授权）"
                    }
                    val subtitle = when {
                        status.serviceRunning -> "侧滑悬停、桌面双击与快捷方式熄屏已就绪。"
                        status.serviceEnabledInSettings -> "请点此进入系统无障碍设置，关闭后重新打开 QuickLock。"
                        else -> "仅用于调用系统锁屏动作，不读取屏幕内容。若非 ADB 安装时开关变灰，请先在「应用信息」右上角启用“允许受限设置”。"
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (!status.serviceRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("开启无障碍")
                    }
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("应用信息（受限设置）")
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = if (status.ignoringBatteryOptimizations) {
                            "电池优化白名单：已加入"
                        } else {
                            "电池优化白名单：未加入"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "避免 Pixel 自适应电池在后台回收无障碍服务",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onRequestBatteryWhitelist) {
                    Text(if (status.ignoringBatteryOptimizations) "查看" else "一键加入")
                }
            }
        }
    }
}

@Composable
private fun EdgeGestureSettingsCard(
    settings: QuickLockSettings,
    onUpdate: ((QuickLockSettings) -> QuickLockSettings) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "边缘侧滑悬停熄屏",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            SwitchRow(
                title = "启用侧边手势",
                subtitle = "从屏幕边缘向内滑动并短暂悬停即可熄屏",
                checked = settings.edgeGestureEnabled,
                onCheckedChange = { enabled ->
                    onUpdate { it.copy(edgeGestureEnabled = enabled) }
                }
            )

            if (settings.edgeGestureEnabled) {
                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "触发位置",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    val sides = listOf(
                        EdgeSide.LEFT to "左侧边缘",
                        EdgeSide.RIGHT to "右侧边缘",
                        EdgeSide.BOTH to "双侧开启"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        sides.forEachIndexed { index, (side, label) ->
                            SegmentedButton(
                                selected = settings.edgeSide == side,
                                onClick = { onUpdate { it.copy(edgeSide = side) } },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = sides.size
                                )
                            ) {
                                Text(label)
                            }
                        }
                    }
                }

                val verticalPercent = (settings.verticalPositionFraction * 100f).roundToInt()
                SliderSetting(
                    title = "触发条垂直位置（距顶部）",
                    valueLabel = "$verticalPercent%",
                    value = verticalPercent.toFloat(),
                    valueRange = 5f..85f,
                    onValueChange = { newVal ->
                        val rounded = newVal.roundToInt()
                        if (rounded != verticalPercent) {
                            onUpdate { it.copy(verticalPositionFraction = rounded / 100f) }
                        }
                    }
                )

                SliderSetting(
                    title = "触发条高度",
                    subtitle = "Android 限制单侧系统返回手势排除上限为 200dp",
                    valueLabel = "${settings.triggerHeightDp}dp",
                    value = settings.triggerHeightDp.toFloat(),
                    valueRange = QuickLockSettings.MIN_TRIGGER_HEIGHT_DP.toFloat()..
                        QuickLockSettings.MAX_TRIGGER_HEIGHT_DP.toFloat(),
                    onValueChange = { newVal ->
                        val rounded = newVal.roundToInt()
                        if (rounded != settings.triggerHeightDp) {
                            onUpdate { it.copy(triggerHeightDp = rounded) }
                        }
                    }
                )

                SliderSetting(
                    title = "触发条宽度",
                    subtitle = "保持较窄可减少对应用边缘按钮和键盘边缘键的遮挡",
                    valueLabel = "${settings.triggerWidthDp}dp",
                    value = settings.triggerWidthDp.toFloat(),
                    valueRange = QuickLockSettings.MIN_TRIGGER_WIDTH_DP.toFloat()..
                        QuickLockSettings.MAX_TRIGGER_WIDTH_DP.toFloat(),
                    onValueChange = { newVal ->
                        val rounded = newVal.roundToInt()
                        if (rounded != settings.triggerWidthDp) {
                            onUpdate { it.copy(triggerWidthDp = rounded) }
                        }
                    }
                )

                SliderSetting(
                    title = "悬停触发时间",
                    valueLabel = "${settings.holdDurationMs}ms",
                    value = settings.holdDurationMs.toFloat(),
                    valueRange = QuickLockSettings.MIN_HOLD_DURATION_MS.toFloat()..
                        QuickLockSettings.MAX_HOLD_DURATION_MS.toFloat(),
                    steps = ((QuickLockSettings.MAX_HOLD_DURATION_MS -
                        QuickLockSettings.MIN_HOLD_DURATION_MS) /
                        QuickLockSettings.HOLD_STEP_MS).toInt() - 1,
                    onValueChange = { newVal ->
                        val snapped = ((newVal.roundToInt() + 25) / 50) * 50L
                        if (snapped != settings.holdDurationMs) {
                            onUpdate { it.copy(holdDurationMs = snapped) }
                        }
                    }
                )

                HorizontalDivider()

                SwitchRow(
                    title = "显示触发区域高亮（调试预览）",
                    subtitle = "开启后边缘触发条显示为半透明红色，便于实时校准位置与大小",
                    checked = settings.debugHighlightEnabled,
                    onCheckedChange = { checked ->
                        onUpdate { it.copy(debugHighlightEnabled = checked) }
                    }
                )

                SwitchRow(
                    title = "横屏时自动隐藏",
                    subtitle = "横屏看视频或玩游戏时自动隐藏触发条，防止误触",
                    checked = settings.hideInLandscape,
                    onCheckedChange = { checked ->
                        onUpdate { it.copy(hideInLandscape = checked) }
                    }
                )
            }
        }
    }
}

@Composable
private fun DesktopWidgetCard(
    settings: QuickLockSettings,
    onUpdate: ((QuickLockSettings) -> QuickLockSettings) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "桌面透明双击熄屏小组件",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            SliderSetting(
                title = "双击判定间隔",
                subtitle = "Pixel 桌面广播有轻微延迟，推荐 350ms ~ 450ms",
                valueLabel = "${settings.doubleTapTimeoutMs}ms",
                value = settings.doubleTapTimeoutMs.toFloat(),
                valueRange = QuickLockSettings.MIN_DOUBLE_TAP_TIMEOUT_MS.toFloat()..
                    QuickLockSettings.MAX_DOUBLE_TAP_TIMEOUT_MS.toFloat(),
                steps = ((QuickLockSettings.MAX_DOUBLE_TAP_TIMEOUT_MS -
                    QuickLockSettings.MIN_DOUBLE_TAP_TIMEOUT_MS) / 50L).toInt() - 1,
                onValueChange = { newVal ->
                    val snapped = ((newVal.roundToInt() + 25) / 50) * 50L
                    if (snapped != settings.doubleTapTimeoutMs) {
                        onUpdate { it.copy(doubleTapTimeoutMs = snapped) }
                    }
                }
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "添加步骤",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "1. 长按 Pixel 桌面空白处，选择「小组件」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "2. 找到「QuickLock 透明熄屏」，拖放到桌面空白区域。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "3. 自由拉伸小组件尺寸覆盖常用单手点击区，双击即可快速熄屏。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuickTapGuideCard(
    onOpenSystemSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "背面轻点两下熄屏（Quick Tap）",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = "通过 Pixel 原生「快速轻点」调用 QuickLock 的「立即熄屏」快捷方式，锁屏不弹设置页；长按桌面 QuickLock 图标也可拖出单击熄屏快捷方式。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "配置步骤",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "1. 打开系统「设置 → 系统 → 手势 → 快速轻点以开始执行操作」，开启「使用快速轻点」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "2. 选择「打开应用」，点击右侧齿轮图标进入应用列表。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "3. 找到「QuickLock」，点击其右侧齿轮图标并选择「立即熄屏」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedButton(
                onClick = onOpenSystemSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("打开系统设置")
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    subtitle: String? = null,
    steps: Int = 0
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps
        )
    }
}

private fun readPermissionStatus(context: Context): PermissionStatus {
    val powerManager = context.getSystemService(PowerManager::class.java)
    return PermissionStatus(
        serviceRunning = QuickLockAccessibilityService.isRunning(),
        serviceEnabledInSettings = QuickLockAccessibilityService.isEnabledInSettings(context),
        ignoringBatteryOptimizations =
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    )
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun openAppDetailsSettings(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun openSystemSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        // Ignore if system settings cannot be resolved in restricted profiles.
    }
}

@SuppressLint("BatteryLife")
private fun requestBatteryOptimizationWhitelist(context: Context) {
    val powerManager = context.getSystemService(PowerManager::class.java)
    val alreadyIgnoring = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    val primaryIntent = if (alreadyIgnoring) {
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    } else {
        Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            "package:${context.packageName}".toUri()
        )
    }
    try {
        context.startActivity(primaryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
