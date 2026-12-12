package com.example.quicklock

enum class LockTriggerResult {
    LOCKED,
    OPEN_SETTINGS_FOR_ACCESSIBILITY,
    IGNORED_ACTION
}

object LockTriggerDispatcher {
    const val ACTION_LOCK_NOW = "com.example.quicklock.action.LOCK_NOW"

    fun dispatch(
        action: String?,
        isServiceRunning: Boolean,
        lockNow: () -> Boolean
    ): LockTriggerResult {
        if (action != ACTION_LOCK_NOW) {
            return LockTriggerResult.IGNORED_ACTION
        }
        if (!isServiceRunning) {
            return LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY
        }
        return if (lockNow()) {
            LockTriggerResult.LOCKED
        } else {
            LockTriggerResult.OPEN_SETTINGS_FOR_ACCESSIBILITY
        }
    }
}
