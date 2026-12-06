package com.example.quicklock.data

import kotlin.math.roundToInt

enum class EdgeSide {
    LEFT,
    RIGHT,
    BOTH
}

enum class EdgeAnchor {
    LEFT,
    RIGHT
}

data class TriggerGeometry(
    val widthPx: Int,
    val heightPx: Int,
    val topOffsetPx: Int
)

data class QuickLockSettings(
    val edgeGestureEnabled: Boolean = true,
    val edgeSide: EdgeSide = EdgeSide.RIGHT,
    val verticalPositionFraction: Float = 0.25f,
    val triggerHeightDp: Int = 160,
    val triggerWidthDp: Int = 15,
    val holdDurationMs: Long = 400L,
    val swipeThresholdDp: Int = 30,
    val debugHighlightEnabled: Boolean = false,
    val hideInLandscape: Boolean = true,
    val doubleTapTimeoutMs: Long = 400L
) {
    fun sanitized(): QuickLockSettings {
        val clampedHold = holdDurationMs.coerceIn(MIN_HOLD_DURATION_MS, MAX_HOLD_DURATION_MS)
        val snappedHold = ((clampedHold + HOLD_STEP_MS / 2) / HOLD_STEP_MS) * HOLD_STEP_MS

        return copy(
            verticalPositionFraction = verticalPositionFraction.coerceIn(
                MIN_VERTICAL_FRACTION,
                MAX_VERTICAL_FRACTION
            ),
            triggerHeightDp = triggerHeightDp.coerceIn(MIN_TRIGGER_HEIGHT_DP, MAX_TRIGGER_HEIGHT_DP),
            triggerWidthDp = triggerWidthDp.coerceIn(MIN_TRIGGER_WIDTH_DP, MAX_TRIGGER_WIDTH_DP),
            holdDurationMs = snappedHold.coerceIn(MIN_HOLD_DURATION_MS, MAX_HOLD_DURATION_MS),
            swipeThresholdDp = swipeThresholdDp.coerceIn(MIN_SWIPE_THRESHOLD_DP, MAX_SWIPE_THRESHOLD_DP),
            doubleTapTimeoutMs = doubleTapTimeoutMs.coerceIn(
                MIN_DOUBLE_TAP_TIMEOUT_MS,
                MAX_DOUBLE_TAP_TIMEOUT_MS
            )
        )
    }

    fun computeTriggerGeometry(screenHeightPx: Int, density: Float): TriggerGeometry {
        val safe = sanitized()
        val safeScreenHeight = screenHeightPx.coerceAtLeast(1)
        val widthPx = (safe.triggerWidthDp * density).roundToInt().coerceAtLeast(1)
        val heightPx = (safe.triggerHeightDp * density).roundToInt().coerceIn(1, safeScreenHeight)
        val maxTopOffset = (safeScreenHeight - heightPx).coerceAtLeast(0)
        val topOffsetPx = (safeScreenHeight * safe.verticalPositionFraction)
            .roundToInt()
            .coerceIn(0, maxTopOffset)

        return TriggerGeometry(
            widthPx = widthPx,
            heightPx = heightPx,
            topOffsetPx = topOffsetPx
        )
    }

    fun activeEdges(isLandscape: Boolean): List<EdgeAnchor> {
        if (!edgeGestureEnabled) return emptyList()
        if (isLandscape && hideInLandscape) return emptyList()
        return when (edgeSide) {
            EdgeSide.LEFT -> listOf(EdgeAnchor.LEFT)
            EdgeSide.RIGHT -> listOf(EdgeAnchor.RIGHT)
            EdgeSide.BOTH -> listOf(EdgeAnchor.LEFT, EdgeAnchor.RIGHT)
        }
    }

    companion object {
        const val MIN_VERTICAL_FRACTION = 0.05f
        const val MAX_VERTICAL_FRACTION = 0.85f

        // Android 10+ limits system gesture exclusion to 200dp per edge.
        const val MIN_TRIGGER_HEIGHT_DP = 60
        const val MAX_TRIGGER_HEIGHT_DP = 200

        const val MIN_TRIGGER_WIDTH_DP = 8
        const val MAX_TRIGGER_WIDTH_DP = 28

        const val MIN_HOLD_DURATION_MS = 200L
        const val MAX_HOLD_DURATION_MS = 800L
        const val HOLD_STEP_MS = 50L

        const val MIN_SWIPE_THRESHOLD_DP = 15
        const val MAX_SWIPE_THRESHOLD_DP = 80

        const val MIN_DOUBLE_TAP_TIMEOUT_MS = 200L
        const val MAX_DOUBLE_TAP_TIMEOUT_MS = 600L
    }
}
