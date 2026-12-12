package com.example.quicklock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import android.widget.Toast
import com.example.quicklock.MainActivity
import com.example.quicklock.R
import com.example.quicklock.data.QuickLockSettings
import com.example.quicklock.service.QuickLockAccessibilityService

class TransparentLockWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_WIDGET_TAP) return

        val service = QuickLockAccessibilityService.instance
        if (service == null) {
            doubleTapDetector.reset()
            Toast.makeText(context, R.string.toast_enable_accessibility, Toast.LENGTH_SHORT).show()
            // Rebind widgets to PendingIntent.getActivity so subsequent taps open MainActivity
            // cleanly without violating Android 14+ background activity launch restrictions.
            refreshAllWidgets(context)
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (doubleTapDetector.onTap(now, cachedDoubleTapTimeoutMs)) {
            service.lockScreenWithSystemHaptic()
        }
    }

    companion object {
        const val ACTION_WIDGET_TAP = "com.example.quicklock.action.WIDGET_TAP"
        const val EXTRA_PROMPT_ACCESSIBILITY = "com.example.quicklock.extra.PROMPT_ACCESSIBILITY"

        private val doubleTapDetector = DoubleTapDetector()

        @Volatile
        private var cachedDoubleTapTimeoutMs: Long = QuickLockSettings().doubleTapTimeoutMs

        fun updateDoubleTapTimeout(timeoutMs: Long) {
            cachedDoubleTapTimeoutMs = timeoutMs.coerceIn(
                QuickLockSettings.MIN_DOUBLE_TAP_TIMEOUT_MS,
                QuickLockSettings.MAX_DOUBLE_TAP_TIMEOUT_MS
            )
        }

        fun refreshAllWidgets(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, TransparentLockWidget::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateAppWidget(appContext, manager, id)
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_transparent_lock)
            val pendingIntent = if (QuickLockAccessibilityService.isRunning()) {
                val tapIntent = Intent(context, TransparentLockWidget::class.java).apply {
                    action = ACTION_WIDGET_TAP
                }
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId,
                    tapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_PROMPT_ACCESSIBILITY, true)
                }
                PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
