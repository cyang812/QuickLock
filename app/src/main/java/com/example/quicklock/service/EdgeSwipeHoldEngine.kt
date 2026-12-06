package com.example.quicklock.service

import com.example.quicklock.data.EdgeAnchor
import kotlin.math.abs

interface HoldScheduler {
    fun schedule(delayMs: Long, action: () -> Unit)
    fun cancel()
}

data class EdgeSwipeConfig(
    val swipeThresholdPx: Float,
    val maxVerticalDriftPx: Float,
    val holdDurationMs: Long
)

class EdgeSwipeHoldEngine(
    private val anchor: EdgeAnchor,
    private var config: EdgeSwipeConfig,
    private val scheduler: HoldScheduler,
    private val onTriggerLock: () -> Unit
) {
    private enum class State {
        IDLE,
        DOWN,
        SWIPING,
        HOLDING,
        TRIGGERED
    }

    private var state: State = State.IDLE
    private var startRawX: Float = 0f
    private var startRawY: Float = 0f
    private var isTimerRunning: Boolean = false

    fun updateConfig(newConfig: EdgeSwipeConfig) {
        config = newConfig
    }

    fun onDown(rawX: Float, rawY: Float) {
        cancelTimer()
        startRawX = rawX
        startRawY = rawY
        state = State.DOWN
    }

    fun onMove(rawX: Float, rawY: Float) {
        if (state == State.IDLE || state == State.TRIGGERED) return

        val inwardDeltaX = when (anchor) {
            EdgeAnchor.LEFT -> rawX - startRawX
            EdgeAnchor.RIGHT -> startRawX - rawX
        }
        val verticalDriftY = abs(rawY - startRawY)

        if (isTimerRunning) {
            // Once holding, only retreating back toward the edge cancels the timer;
            // natural diagonal thumb movement further inward keeps the hold alive.
            if (inwardDeltaX <= config.swipeThresholdPx) {
                cancelTimer()
                state = State.SWIPING
            }
            return
        }

        val maxAllowedEntryDrift = maxOf(
            config.maxVerticalDriftPx,
            inwardDeltaX * MAX_ENTRY_VERTICAL_RATIO
        )
        val canEnterHold =
            inwardDeltaX > config.swipeThresholdPx && verticalDriftY < maxAllowedEntryDrift

        if (canEnterHold) {
            state = State.HOLDING
            isTimerRunning = true
            scheduler.schedule(config.holdDurationMs) {
                if (state == State.HOLDING) {
                    isTimerRunning = false
                    state = State.TRIGGERED
                    onTriggerLock()
                }
            }
        } else {
            state = State.SWIPING
        }
    }

    fun onUp() {
        reset()
    }

    fun onCancel() {
        reset()
    }

    fun reset() {
        cancelTimer()
        state = State.IDLE
    }

    private fun cancelTimer() {
        if (isTimerRunning) {
            scheduler.cancel()
            isTimerRunning = false
        }
    }

    companion object {
        // Allows up to ~56° diagonal inward thumb arcs while rejecting vertical edge scrolls.
        private const val MAX_ENTRY_VERTICAL_RATIO = 1.5f
    }
}
