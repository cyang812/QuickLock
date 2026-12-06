package com.example.quicklock.widget

class DoubleTapDetector {
    private var lastTapElapsedMs: Long = NO_TAP

    @Synchronized
    fun onTap(nowElapsedMs: Long, timeoutMs: Long): Boolean {
        val previous = lastTapElapsedMs
        if (previous != NO_TAP) {
            val delta = nowElapsedMs - previous
            if (delta in 0L..timeoutMs) {
                lastTapElapsedMs = NO_TAP
                return true
            }
        }
        lastTapElapsedMs = nowElapsedMs
        return false
    }

    @Synchronized
    fun reset() {
        lastTapElapsedMs = NO_TAP
    }

    companion object {
        private const val NO_TAP = -1L
    }
}
