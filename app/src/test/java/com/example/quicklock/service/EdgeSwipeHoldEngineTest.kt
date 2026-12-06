package com.example.quicklock.service

import com.example.quicklock.data.EdgeAnchor
import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeSwipeHoldEngineTest {

    private class ManualHoldScheduler : HoldScheduler {
        var nowMs: Long = 0L
            private set
        var scheduleCalls: Int = 0
            private set
        var cancelCalls: Int = 0
            private set

        private var pendingAtMs: Long? = null
        private var pendingAction: (() -> Unit)? = null

        override fun schedule(delayMs: Long, action: () -> Unit) {
            scheduleCalls++
            pendingAtMs = nowMs + delayMs
            pendingAction = action
        }

        override fun cancel() {
            if (pendingAction != null) {
                cancelCalls++
            }
            pendingAtMs = null
            pendingAction = null
        }

        fun advanceBy(deltaMs: Long) {
            nowMs += deltaMs
            val dueAt = pendingAtMs
            val action = pendingAction
            if (dueAt != null && action != null && nowMs >= dueAt) {
                pendingAtMs = null
                pendingAction = null
                action()
            }
        }
    }

    @Test
    fun triggersLockAfterRightEdgeInwardSwipeAndHoldDuration() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 970f, rawY = 710f)
        scheduler.advanceBy(399L)
        assertEquals(0, lockCount)

        scheduler.advanceBy(1L)
        assertEquals(1, lockCount)
    }

    @Test
    fun triggersLockAfterLeftEdgeInwardSwipeAndHoldDuration() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.LEFT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 10f, rawY = 700f)
        engine.onMove(rawX = 110f, rawY = 705f)
        scheduler.advanceBy(400L)

        assertEquals(1, lockCount)
    }

    @Test
    fun doesNotResetHoldTimerDuringFingerJitterInsideValidZone() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 702f)

        scheduler.advanceBy(150L)
        engine.onMove(rawX = 955f, rawY = 712f)
        scheduler.advanceBy(150L)
        engine.onMove(rawX = 965f, rawY = 695f)
        scheduler.advanceBy(100L)

        assertEquals(1, scheduler.scheduleCalls)
        assertEquals(0, scheduler.cancelCalls)
        assertEquals(1, lockCount)
    }

    @Test
    fun cancelsHoldTimerWhenFingerRetreatsToEdgeAndAllowsReEnteringHold() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 700f)
        scheduler.advanceBy(200L)

        // Finger moves back within threshold (delta = 90f, not > 90f)
        engine.onMove(rawX = 980f, rawY = 700f)
        scheduler.advanceBy(300L)
        assertEquals(0, lockCount)

        // Finger swipes inward again without lifting
        engine.onMove(rawX = 950f, rawY = 700f)
        scheduler.advanceBy(400L)
        assertEquals(1, lockCount)
    }

    @Test
    fun keepsHoldRunningDuringNaturalDiagonalInwardThumbArc() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 78.75f,
                maxVerticalDriftPx = 131.25f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        // Real Pixel 8 one-handed thumb arc from upper-right edge toward lower-center
        engine.onDown(rawX = 1065f, rawY = 925f)
        engine.onMove(rawX = 978f, rawY = 930f) // dx = 87, dy = 5 -> enters HOLDING
        scheduler.advanceBy(100L)
        engine.onMove(rawX = 700f, rawY = 1109f) // dx = 365, dy = 184 (> 50dp)
        scheduler.advanceBy(150L)
        engine.onMove(rawX = 406f, rawY = 1665f) // dx = 659, dy = 740
        scheduler.advanceBy(150L)

        assertEquals(1, scheduler.scheduleCalls)
        assertEquals(0, scheduler.cancelCalls)
        assertEquals(1, lockCount)
    }

    @Test
    fun rejectsSteepVerticalEdgeScrollEvenWhenFingerDriftsPastHorizontalThreshold() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 78.75f,
                maxVerticalDriftPx = 131.25f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        // Vertical scroll along edge: large dy while dx barely moves, then slight inward drift
        engine.onDown(rawX = 1060f, rawY = 900f)
        engine.onMove(rawX = 1045f, rawY = 1150f) // dx = 15, dy = 250
        engine.onMove(rawX = 960f, rawY = 1250f)  // dx = 100, dy = 350 (dy/dx = 3.5)
        scheduler.advanceBy(500L)

        assertEquals(0, scheduler.scheduleCalls)
        assertEquals(0, lockCount)
    }

    @Test
    fun cancelsHoldTimerOnUpAndCancelBeforeHoldExpires() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 700f)
        scheduler.advanceBy(300L)
        engine.onUp()
        scheduler.advanceBy(200L)
        assertEquals(0, lockCount)

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 700f)
        scheduler.advanceBy(300L)
        engine.onCancel()
        scheduler.advanceBy(200L)
        assertEquals(0, lockCount)
    }

    @Test
    fun doesNotTriggerTwiceWithinSameGestureAndResetsForNextGesture() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 700f)
        scheduler.advanceBy(400L)
        engine.onMove(rawX = 950f, rawY = 700f)
        scheduler.advanceBy(500L)
        engine.onUp()
        assertEquals(1, lockCount)

        // New gesture starts fresh
        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 960f, rawY = 700f)
        scheduler.advanceBy(400L)
        assertEquals(2, lockCount)
    }

    @Test
    fun outwardOrBelowThresholdMovementNeverStartsTimer() {
        val scheduler = ManualHoldScheduler()
        var lockCount = 0
        val engine = EdgeSwipeHoldEngine(
            anchor = EdgeAnchor.RIGHT,
            config = EdgeSwipeConfig(
                swipeThresholdPx = 90f,
                maxVerticalDriftPx = 150f,
                holdDurationMs = 400L
            ),
            scheduler = scheduler,
            onTriggerLock = { lockCount++ }
        )

        engine.onDown(rawX = 1070f, rawY = 700f)
        engine.onMove(rawX = 1080f, rawY = 700f)
        engine.onMove(rawX = 980f, rawY = 700f) // delta == 90f (exact boundary, must be >)
        scheduler.advanceBy(500L)

        assertEquals(0, scheduler.scheduleCalls)
        assertEquals(0, lockCount)
    }
}
