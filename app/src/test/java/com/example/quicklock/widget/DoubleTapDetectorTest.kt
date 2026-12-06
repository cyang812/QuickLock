package com.example.quicklock.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapDetectorTest {

    @Test
    fun triggersOnSecondTapWithinInclusiveTimeoutBoundary() {
        val detector = DoubleTapDetector()

        assertFalse(detector.onTap(nowElapsedMs = 1000L, timeoutMs = 400L))
        assertTrue(detector.onTap(nowElapsedMs = 1400L, timeoutMs = 400L))
    }

    @Test
    fun resetsAfterDoubleTapSoThirdQuickTapStartsFreshPair() {
        val detector = DoubleTapDetector()

        assertFalse(detector.onTap(nowElapsedMs = 1000L, timeoutMs = 400L))
        assertTrue(detector.onTap(nowElapsedMs = 1200L, timeoutMs = 400L))
        assertFalse(detector.onTap(nowElapsedMs = 1350L, timeoutMs = 400L))
        assertTrue(detector.onTap(nowElapsedMs = 1500L, timeoutMs = 400L))
    }

    @Test
    fun treatsExpiredSecondTapAsNewFirstTap() {
        val detector = DoubleTapDetector()

        assertFalse(detector.onTap(nowElapsedMs = 1000L, timeoutMs = 400L))
        assertFalse(detector.onTap(nowElapsedMs = 1401L, timeoutMs = 400L))
        assertTrue(detector.onTap(nowElapsedMs = 1650L, timeoutMs = 400L))
    }

    @Test
    fun handlesZeroTimestampAndBackwardsClockSafely() {
        val detector = DoubleTapDetector()

        assertFalse(detector.onTap(nowElapsedMs = 0L, timeoutMs = 300L))
        assertTrue(detector.onTap(nowElapsedMs = 200L, timeoutMs = 300L))

        assertFalse(detector.onTap(nowElapsedMs = 5000L, timeoutMs = 300L))
        assertFalse(detector.onTap(nowElapsedMs = 1000L, timeoutMs = 300L))
        assertTrue(detector.onTap(nowElapsedMs = 1200L, timeoutMs = 300L))
    }
}
