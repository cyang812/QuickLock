package com.example.quicklock.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.quicklock.data.EdgeAnchor
import com.example.quicklock.data.QuickLockSettings
import com.example.quicklock.data.SettingsRepository
import com.example.quicklock.widget.TransparentLockWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class QuickLockAccessibilityService : AccessibilityService() {

    private data class OverlayEntry(
        val view: EdgeTriggerView,
        val params: WindowManager.LayoutParams,
        val engine: EdgeSwipeHoldEngine
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeOverlays = mutableMapOf<EdgeAnchor, OverlayEntry>()

    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepository: SettingsRepository

    private var serviceScope: CoroutineScope? = null
    private var currentSettings: QuickLockSettings = QuickLockSettings()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WindowManager::class.java)
        settingsRepository = SettingsRepository(this)

        serviceScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        TransparentLockWidget.refreshAllWidgets(this)

        scope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                TransparentLockWidget.updateDoubleTapTimeout(settings.doubleTapTimeoutMs)
                applyOverlaySettings(settings)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: QuickLock does not inspect screen events.
    }

    override fun onInterrupt() {
        activeOverlays.values.forEach { it.engine.reset() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::windowManager.isInitialized) {
            applyOverlaySettings(currentSettings)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    fun lockScreenWithSystemHaptic(): Boolean {
        triggerSystemVibration()
        return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    private fun lockScreenFromOverlay(triggerView: View) {
        val performed = triggerView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (!performed) {
            triggerSystemVibration()
        }
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    private fun triggerSystemVibration() {
        try {
            val vibratorManager = getSystemService(VibratorManager::class.java)
            val vibrator = vibratorManager?.defaultVibrator
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            }
        } catch (_: Exception) {
            // Haptic feedback is best-effort and must never block screen locking.
        }
    }

    private fun applyOverlaySettings(settings: QuickLockSettings) {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val desiredAnchors = settings.activeEdges(isLandscape)

        val toRemove = activeOverlays.keys - desiredAnchors.toSet()
        for (anchor in toRemove) {
            removeOverlay(anchor)
        }

        if (desiredAnchors.isEmpty()) return

        val screenHeightPx = windowManager.currentWindowMetrics.bounds.height()
        val density = resources.displayMetrics.density
        val geometry = settings.computeTriggerGeometry(screenHeightPx, density)
        val swipeConfig = EdgeSwipeConfig(
            swipeThresholdPx = settings.swipeThresholdDp * density,
            maxVerticalDriftPx = MAX_VERTICAL_DRIFT_DP * density,
            holdDurationMs = settings.holdDurationMs
        )
        val backgroundColor = if (settings.debugHighlightEnabled) {
            DEBUG_HIGHLIGHT_COLOR
        } else {
            Color.TRANSPARENT
        }

        for (anchor in desiredAnchors) {
            val existing = activeOverlays[anchor]
            if (existing != null) {
                existing.engine.updateConfig(swipeConfig)
                existing.view.setBackgroundColor(backgroundColor)
                existing.params.width = geometry.widthPx
                existing.params.height = geometry.heightPx
                existing.params.y = geometry.topOffsetPx
                try {
                    windowManager.updateViewLayout(existing.view, existing.params)
                    existing.view.updateGestureExclusion(geometry.widthPx, geometry.heightPx)
                } catch (_: IllegalArgumentException) {
                    removeOverlay(anchor)
                    addOverlay(anchor, geometry, swipeConfig, backgroundColor)
                }
            } else {
                addOverlay(anchor, geometry, swipeConfig, backgroundColor)
            }
        }
    }

    @SuppressLint("RtlHardcoded")
    private fun addOverlay(
        anchor: EdgeAnchor,
        geometry: com.example.quicklock.data.TriggerGeometry,
        swipeConfig: EdgeSwipeConfig,
        backgroundColor: Int
    ) {
        lateinit var triggerView: EdgeTriggerView
        val scheduler = HandlerHoldScheduler(mainHandler)
        val engine = EdgeSwipeHoldEngine(
            anchor = anchor,
            config = swipeConfig,
            scheduler = scheduler,
            onTriggerLock = { lockScreenFromOverlay(triggerView) }
        )
        triggerView = EdgeTriggerView(this, engine).apply {
            setBackgroundColor(backgroundColor)
            isHapticFeedbackEnabled = true
        }

        val params = WindowManager.LayoutParams(
            geometry.widthPx,
            geometry.heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // Physical left/right edge regardless of RTL locale.
            gravity = Gravity.TOP or when (anchor) {
                EdgeAnchor.LEFT -> Gravity.LEFT
                EdgeAnchor.RIGHT -> Gravity.RIGHT
            }
            x = 0
            y = geometry.topOffsetPx
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        windowManager.addView(triggerView, params)
        triggerView.updateGestureExclusion(geometry.widthPx, geometry.heightPx)
        activeOverlays[anchor] = OverlayEntry(triggerView, params, engine)
    }

    private fun removeOverlay(anchor: EdgeAnchor) {
        val entry = activeOverlays.remove(anchor) ?: return
        entry.engine.reset()
        try {
            windowManager.removeViewImmediate(entry.view)
        } catch (_: IllegalArgumentException) {
            // View was already detached.
        }
    }

    private fun removeAllOverlays() {
        val anchors = activeOverlays.keys.toList()
        for (anchor in anchors) {
            removeOverlay(anchor)
        }
    }

    private fun teardown() {
        serviceScope?.cancel()
        serviceScope = null
        removeAllOverlays()
        if (instance === this) {
            instance = null
        }
        TransparentLockWidget.refreshAllWidgets(this)
    }

    private class HandlerHoldScheduler(
        private val handler: Handler
    ) : HoldScheduler {
        private var currentRunnable: Runnable? = null

        override fun schedule(delayMs: Long, action: () -> Unit) {
            cancel()
            val runnable = Runnable {
                currentRunnable = null
                action()
            }
            currentRunnable = runnable
            handler.postDelayed(runnable, delayMs)
        }

        override fun cancel() {
            currentRunnable?.let { handler.removeCallbacks(it) }
            currentRunnable = null
        }
    }

    private class EdgeTriggerView(
        context: Context,
        private val engine: EdgeSwipeHoldEngine
    ) : View(context) {

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            updateGestureExclusion(right - left, bottom - top)
        }

        fun updateGestureExclusion(widthPx: Int, heightPx: Int) {
            if (widthPx > 0 && heightPx > 0) {
                systemGestureExclusionRects = listOf(Rect(0, 0, widthPx, heightPx))
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> engine.onDown(event.rawX, event.rawY)
                MotionEvent.ACTION_MOVE -> engine.onMove(event.rawX, event.rawY)
                MotionEvent.ACTION_UP -> {
                    engine.onUp()
                    performClick()
                }
                MotionEvent.ACTION_CANCEL -> engine.onCancel()
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    companion object {
        private const val MAX_VERTICAL_DRIFT_DP = 50f
        private const val DEBUG_HIGHLIGHT_COLOR = 0x44FF0000

        @Volatile
        var instance: QuickLockAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null

        fun isEnabledInSettings(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expectedFull = "${context.packageName}/${QuickLockAccessibilityService::class.java.name}"
            val expectedShort = "${context.packageName}/.service.QuickLockAccessibilityService"
            return enabledServices.split(':').any { entry ->
                entry.equals(expectedFull, ignoreCase = true) ||
                    entry.equals(expectedShort, ignoreCase = true)
            }
        }
    }
}
