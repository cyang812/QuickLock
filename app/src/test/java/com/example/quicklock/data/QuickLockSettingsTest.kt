package com.example.quicklock.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLockSettingsTest {

    @Test
    fun clampsTriggerHeightToAndroid200dpGestureExclusionLimit() {
        val tooTall = QuickLockSettings(triggerHeightDp = 280).sanitized()
        val tooShort = QuickLockSettings(triggerHeightDp = 20).sanitized()

        assertEquals(200, tooTall.triggerHeightDp)
        assertEquals(60, tooShort.triggerHeightDp)
    }

    @Test
    fun clampsAndSnapsHoldDurationTo50msStepsWithin200To800ms() {
        assertEquals(200L, QuickLockSettings(holdDurationMs = 100L).sanitized().holdDurationMs)
        assertEquals(800L, QuickLockSettings(holdDurationMs = 1000L).sanitized().holdDurationMs)
        assertEquals(450L, QuickLockSettings(holdDurationMs = 426L).sanitized().holdDurationMs)
        assertEquals(400L, QuickLockSettings(holdDurationMs = 424L).sanitized().holdDurationMs)
    }

    @Test
    fun clampsVerticalPositionWidthSwipeThresholdAndDoubleTapTimeout() {
        val low = QuickLockSettings(
            verticalPositionFraction = -0.2f,
            triggerWidthDp = 2,
            swipeThresholdDp = 5,
            doubleTapTimeoutMs = 50L
        ).sanitized()

        assertEquals(0.05f, low.verticalPositionFraction, 0.0001f)
        assertEquals(8, low.triggerWidthDp)
        assertEquals(15, low.swipeThresholdDp)
        assertEquals(200L, low.doubleTapTimeoutMs)

        val high = QuickLockSettings(
            verticalPositionFraction = 1.2f,
            triggerWidthDp = 60,
            swipeThresholdDp = 120,
            doubleTapTimeoutMs = 900L
        ).sanitized()

        assertEquals(0.85f, high.verticalPositionFraction, 0.0001f)
        assertEquals(28, high.triggerWidthDp)
        assertEquals(80, high.swipeThresholdDp)
        assertEquals(600L, high.doubleTapTimeoutMs)
    }

    @Test
    fun computesTriggerGeometryInPixelsAndClampsBottomInsideScreen() {
        val settings = QuickLockSettings(
            verticalPositionFraction = 0.25f,
            triggerHeightDp = 160,
            triggerWidthDp = 15
        )
        val geometry = settings.computeTriggerGeometry(
            screenHeightPx = 2400,
            density = 3.0f
        )

        assertEquals(45, geometry.widthPx)
        assertEquals(480, geometry.heightPx)
        assertEquals(600, geometry.topOffsetPx)

        val nearBottom = settings.copy(verticalPositionFraction = 0.85f).computeTriggerGeometry(
            screenHeightPx = 2400,
            density = 3.0f
        )
        assertEquals(1920, nearBottom.topOffsetPx)
    }

    @Test
    fun activeEdgesRespectEnabledFlagSideSelectionAndLandscapeHide() {
        val bothEnabled = QuickLockSettings(
            edgeGestureEnabled = true,
            edgeSide = EdgeSide.BOTH,
            hideInLandscape = true
        )
        assertEquals(listOf(EdgeAnchor.LEFT, EdgeAnchor.RIGHT), bothEnabled.activeEdges(isLandscape = false))
        assertTrue(bothEnabled.activeEdges(isLandscape = true).isEmpty())

        val allowLandscape = bothEnabled.copy(edgeSide = EdgeSide.LEFT, hideInLandscape = false)
        assertEquals(listOf(EdgeAnchor.LEFT), allowLandscape.activeEdges(isLandscape = true))

        val disabled = bothEnabled.copy(edgeGestureEnabled = false)
        assertTrue(disabled.activeEdges(isLandscape = false).isEmpty())
    }
}
