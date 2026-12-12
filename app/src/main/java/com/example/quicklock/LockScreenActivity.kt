package com.example.quicklock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.example.quicklock.service.QuickLockAccessibilityService
import com.example.quicklock.widget.TransparentLockWidget

class LockScreenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        handleTrigger(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleTrigger(intent)
    }

    private fun handleTrigger(triggerIntent: Intent?) {
        try {
            val service = QuickLockAccessibilityService.instance
            val result = LockTriggerDispatcher.dispatch(
                action = triggerIntent?.action,
                isServiceRunning = service != null,
                lockNow = { service?.lockScreenWithSystemHaptic() == true }
            )

            if (result == LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY) {
                val settingsIntent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(TransparentLockWidget.EXTRA_PROMPT_ACCESSIBILITY, true)
                }
                startActivity(settingsIntent)
            }
        } finally {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            finishAndRemoveTask()
        }
    }
}
