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
    fun shortStopKeeping30sAverageAboveThreshold_doesNotAutoPause() {
        val detector = AutoPauseDetector()
        val startMs = 1_000_000L

        // Active rucking at 1.4 m/s for 20 seconds
        for (sec in 0L..19L) {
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

        // Stop for 15 seconds (last 30s still has 15s of 1.4 m/s -> avg = 0.70 m/s >= 0.35 m/s)
        for (sec in 20L..34L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = now,
                currentSpeedMps = 0.0,
                trackingStartedAtMs = startMs,
            )
            assertEquals(AutoPauseAction.NO_CHANGE, eval.action)
            assertFalse(eval.isAutoPaused)
        }

        // Resume moving
        val resumeEval = detector.evaluate(
            nowMillis = startMs + 35_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 35_000L,
            currentSpeedMps = 1.3,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, resumeEval.action)
        assertFalse(resumeEval.isAutoPaused)
        assertEquals(0L, resumeEval.idleSeconds)
    }

    @Test
    fun lowSpeedAverageBelowThresholdOverLast30Seconds_triggersAutoPause() {
        val detector = AutoPauseDetector()
        val startMs = 2_000_000L

        // For t = 0..29s, 30s window is not yet full -> should not pause prematurely
        for (sec in 0L..29L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = now,
                currentSpeedMps = 0.2,
                trackingStartedAtMs = startMs,
            )
            assertEquals("Should not pause before 30s window is full at ${sec}s", AutoPauseAction.NO_CHANGE, eval.action)
            assertFalse(eval.isAutoPaused)
        }

        // At t = 30s, full 30s window average is 0.20 m/s < 0.35 m/s -> AUTO_PAUSE
        val pauseEval = detector.evaluate(
            nowMillis = startMs + 30_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 30_000L,
            currentSpeedMps = 0.2,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_PAUSE, pauseEval.action)
        assertTrue(pauseEval.isAutoPaused)
        assertEquals(AutoPauseReason.LOW_SPEED, pauseEval.reason)
        assertEquals(AutoPauseReason.LOW_SPEED, detector.currentReason)
    }

    @Test
    fun singleJitterSpikeDuring30sStop_stillPausesWhen30sAverageBelowThreshold() {
        val detector = AutoPauseDetector()
        val startMs = 2_500_000L

        for (sec in 0L..29L) {
            val now = startMs + sec * 1_000L
            // Single 0.6 m/s GPS bounce at sec 15 should NOT prevent auto-pause
            val speed = if (sec == 15L) 0.60 else 0.05
            val eval = detector.evaluate(now, true, now, speed, startMs)
            assertEquals(AutoPauseAction.NO_CHANGE, eval.action)
        }

        val pauseEval = detector.evaluate(
            nowMillis = startMs + 30_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 30_000L,
            currentSpeedMps = 0.05,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_PAUSE, pauseEval.action)
        assertTrue(pauseEval.isAutoPaused)
        assertEquals(AutoPauseReason.LOW_SPEED, pauseEval.reason)
    }

    @Test
    fun lostLocationDataForOver45Seconds_triggersAutoPauseWithNoLocationReason() {
        val detector = AutoPauseDetector()
        val startMs = 3_000_000L
        val lastFixMs = startMs + 10_000L

        val activeEval = detector.evaluate(
            nowMillis = lastFixMs,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = lastFixMs,
            currentSpeedMps = 1.5,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, activeEval.action)

        var pausedAtSec: Long? = null
        for (sec in 11L..70L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(
                nowMillis = now,
                hasValidGpsFix = true,
                lastValidGpsTimestampMs = lastFixMs,
                currentSpeedMps = 1.5,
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
    fun normalAutoResume_requiresLast5SecondAverageAtLeast055Mps() {
        val detector = AutoPauseDetector()
        val startMs = 4_000_000L

        // Trigger auto-pause via low speed
        for (sec in 0L..30L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        // 4 ticks of 0.60 m/s should NOT resume yet (5s window not complete)
        for (sec in 31L..34L) {
            val now = startMs + sec * 1_000L
            val eval = detector.evaluate(now, true, now, 0.60, startMs)
            assertEquals("Should wait for 5s average at sec $sec", AutoPauseAction.NO_CHANGE, eval.action)
            assertTrue(eval.isAutoPaused)
        }

        // 5th tick at 0.60 m/s -> 5-second average = 0.60 >= 0.55 -> AUTO_RESUME
        val resumeEval = detector.evaluate(
            nowMillis = startMs + 35_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 35_000L,
            currentSpeedMps = 0.60,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, resumeEval.action)
        assertFalse(resumeEval.isAutoPaused)
        assertEquals(AutoPauseReason.NONE, resumeEval.reason)
    }

    @Test
    fun instantStrongResume_requiresLastTwoTicksAtLeast085Mps() {
        val detector = AutoPauseDetector()
        val startMs = 5_000_000L

        for (sec in 0L..30L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        // Single strong tick (>= 0.85 m/s) should NOT resume immediately
        val strong1 = detector.evaluate(
            nowMillis = startMs + 31_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 31_000L,
            currentSpeedMps = 1.2,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, strong1.action)
        assertTrue(strong1.isAutoPaused)

        // Second consecutive strong tick (>= 0.85 m/s) triggers instant strong AUTO_RESUME
        val strong2 = detector.evaluate(
            nowMillis = startMs + 32_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 32_000L,
            currentSpeedMps = 0.90,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, strong2.action)
        assertFalse(strong2.isAutoPaused)
    }

    @Test
    fun locationReturnsWhileStationary_staysPausedUntilTwoStrongTicksOr5sAvg() {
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

        // Two consecutive strong moving ticks -> AUTO_RESUME
        val move1 = detector.evaluate(
            nowMillis = startMs + 48_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 48_000L,
            currentSpeedMps = 1.3,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, move1.action)

        val move2 = detector.evaluate(
            nowMillis = startMs + 49_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 49_000L,
            currentSpeedMps = 1.3,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.AUTO_RESUME, move2.action)
        assertFalse(move2.isAutoPaused)
    }

    @Test
    fun onManualResume_clearsAutoPauseStateAndStartsFresh30sWindow() {
        val detector = AutoPauseDetector()
        val startMs = 7_000_000L

        for (sec in 0L..30L) {
            val now = startMs + sec * 1_000L
            detector.evaluate(now, true, now, 0.0, startMs)
        }
        assertTrue(detector.isAutoPaused)

        detector.onManualResume()
        assertFalse(detector.isAutoPaused)
        assertEquals(AutoPauseReason.NONE, detector.currentReason)

        // First tick after manual resume starts a fresh 30s window, not immediate re-pause
        val nextEval = detector.evaluate(
            nowMillis = startMs + 31_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = startMs + 31_000L,
            currentSpeedMps = 0.0,
            trackingStartedAtMs = startMs,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, nextEval.action)
        assertFalse(nextEval.isAutoPaused)
        assertEquals(0L, nextEval.idleSeconds)
    }
}
