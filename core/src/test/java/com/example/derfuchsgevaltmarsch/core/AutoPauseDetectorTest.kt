package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseAction
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseDetector
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPauseDetectorTest {

    @Test
    fun shortStopUnder45Seconds_doesNotAutoPauseAndResetsOnMove() {
        val detector = AutoPauseDetector()
        val startMs = 1_000_000L

        // Active rucking for 10 seconds
        for (sec in 0L..10L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = now,
                currentSpeedMps = 1.4,
                trackingStartedAtMs = startMs,
            )
            assertEquals(AutoPauseAction.NO_CHANGE, eval.action)
            assertFalse(eval.isAutoPaused)
        }

        // Stop for exactly 45 seconds (not OVER 45 seconds)
        for (sec in 11L..56L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = now,
                currentSpeedMps = 0.1,
                trackingStartedAtMs = startMs,
            )
            assertEquals(AutoPauseAction.NO_CHANGE, eval.action)
            assertFalse(eval.isAutoPaused)
        }

        // Resume moving: idle timer should reset to 0
        val resumeEval = detector.evaluate(
            nowMillis = startMs + 57_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 57_000L,
            currentSpeedMps = 1.3,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, resumeEval.action)
        assertFalse(resumeEval.isAutoPaused)
        assertEquals(0L, resumeEval.idleSeconds)
    }

    @Test
    fun lowSpeedForOver45Seconds_triggersAutoPauseWithLowSpeedReason() {
        val detector = AutoPauseDetector()
        val startMs = 2_000_000L

        // Idle starts at t = 0s, at t = 45s idleMs == 45_000 (not > 45_000)
        for (sec in 0L..45L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = now,
                currentSpeedMps = 0.2,
                trackingStartedAtMs = startMs,
            )
            assertEquals("Should not pause at ${sec}s", AutoPauseAction.NO_CHANGE, eval.action)
            assertFalse(eval.isAutoPaused)
        }

        // At t = 46s, idleMs == 46_000 > 45_000 -> AUTO_PAUSE
        val pauseEval = detector.evaluate(
            nowMillis = startMs + 46_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 46_000L,
            currentSpeedMps = 0.2,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_PAUSE, pauseEval.action)
        assertTrue(pauseEval.isAutoPaused)
        assertEquals(AutoPauseReason.LOW_SPEED, pauseEval.reason)
        assertEquals(AutoPauseReason.LOW_SPEED, detector.currentReason)
    }

    @Test
    fun lostLocationDataForOver45Seconds_triggersAutoPauseWithNoLocationReason() {
        val detector = AutoPauseDetector()
        val startMs = 3_000_000L
        val lastFixMs = startMs + 10_000L

        // Moving normally up to t = 10s
        val activeEval = detector.evaluate(
            nowMillis = lastFixMs,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = lastFixMs,
            currentSpeedMps = 1.5,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, activeEval.action)

        // GPS stops updating after t = 10s.
        // Freshness expires after 6s (at t = 17s, gpsAgeMs = 7000 > 6000), which starts the 45s idle timer.
        var pausedAtSec: Long? = null
        for (sec in 11L..70L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = lastFixMs,
                currentSpeedMps = 1.5, // stale speed shouldn't prevent NO_LOCATION_DATA pause
                trackingStartedAtMs = startMs,
            )
            if (eval.action == AutoPauseAction.AUTO_PAUSE) {
                pausedAtSec = sec
                assertTrue(eval.isAutoPaused)
                assertEquals(AutoPauseReason.NO_LOCATION_DATA, eval.reason)
                break
            }
        }

        assertEquals(63L, pausedAtSec) // t=17s starts stale window; +46s = t=63s
    }

    @Test
    fun autoResume_ignoresSingleTickJitter_andResumesOnTwoConsecutiveMovingTicks() {
        val detector = AutoPauseDetector()
        val startMs = 4_000_000L

        // Trigger auto-pause via low speed
        for (sec in 0L..46L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        // Single moderate jitter tick (0.65 m/s) should NOT resume immediately
        val jitterEval = detector.evaluate(
            nowMillis = startMs + 47_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 47_000L,
            currentSpeedMps = 0.65,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, jitterEval.action)
        assertTrue(jitterEval.isAutoPaused)

        // Drop back to 0.0 resets consecutive moving ticks
        val stillEval = detector.evaluate(
            nowMillis = startMs + 48_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 48_000L,
            currentSpeedMps = 0.0,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, stillEval.action)
        assertTrue(stillEval.isAutoPaused)

        // Two consecutive ticks >= 0.55 m/s should trigger AUTO_RESUME on the second tick
        val move1 = detector.evaluate(
            nowMillis = startMs + 49_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 49_000L,
            currentSpeedMps = 0.60,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, move1.action)
        assertTrue(move1.isAutoPaused)

        val move2 = detector.evaluate(
            nowMillis = startMs + 50_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 50_000L,
            currentSpeedMps = 0.65,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, move2.action)
        assertFalse(move2.isAutoPaused)
        assertEquals(AutoPauseReason.NONE, move2.reason)
    }

    @Test
    fun autoResume_triggersImmediatelyOnStrongRuckingSpeed() {
        val detector = AutoPauseDetector()
        val startMs = 5_000_000L

        for (sec in 0L..46L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        val strongMove = detector.evaluate(
            nowMillis = startMs + 47_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 47_000L,
            currentSpeedMps = 1.2, // >= 0.85 m/s strong resume threshold
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, strongMove.action)
        assertFalse(strongMove.isAutoPaused)
    }

    @Test
    fun locationReturnsWhileStationary_staysPausedAndUpdatesReasonUntilRuckerMoves() {
        val detector = AutoPauseDetector()
        val startMs = 6_000_000L

        // Auto-pause due to no location data
        for (sec in 0L..46L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, false, 0L, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)
        assertEquals(AutoPauseReason.NO_LOCATION_DATA, detector.currentReason)

        // Fresh GPS returns, but rucker is still standing still -> stays auto-paused with LOW_SPEED
        val returnedStill = detector.evaluate(
            nowMillis = startMs + 47_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 47_000L,
            currentSpeedMps = 0.0,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, returnedStill.action)
        assertTrue(returnedStill.isAutoPaused)
        assertEquals(AutoPauseReason.LOW_SPEED, returnedStill.reason)

        // Rucker begins moving -> AUTO_RESUME
        val resumed = detector.evaluate(
            nowMillis = startMs + 48_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 48_000L,
            currentSpeedMps = 1.3,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, resumed.action)
        assertFalse(resumed.isAutoPaused)
    }

    @Test
    fun onManualResume_clearsAutoPauseStateAndIdleTimers() {
        val detector = AutoPauseDetector()
        val startMs = 7_000_000L

        for (sec in 0L..46L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        detector.onManualResume()
        assertFalse(detector.isAutoPaused)
        assertEquals(AutoPauseReason.NONE, detector.currentReason)

        // First tick after manual resume should start a fresh 45s countdown, not immediately re-pause
        val nextEval = detector.evaluate(
            nowMillis = startMs + 47_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 47_000L,
            currentSpeedMps = 0.0,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, nextEval.action)
        assertFalse(nextEval.isAutoPaused)
        assertEquals(0L, nextEval.idleSeconds)
    }
}
