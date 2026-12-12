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
