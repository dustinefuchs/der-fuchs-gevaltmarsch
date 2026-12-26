package com.example.derfuchsgewaltmarsch.core.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GradeEstimatorAndPowerSmootherTest {

    @Test
    fun slowSteepClimbNeverSnapsBackToZeroOnceEstablished() {
        // Exact field scenario that caused "revving" with the old 15s / 10m cliff:
        // climbing a steady 20% incline slowly at 0.55 m/s (~1.23 mph) where 15s is only 8.25 m.
        val estimator = GradeEstimator()
        val startMs = 1_000_000L
        var dist = 0.0
        var ele = 100.0
        val speed = 0.55
        val grades = mutableListOf<Double>()

        for (sec in 0..75) {
            if (sec > 0) {
                dist += speed
                ele += speed * 0.20 // 20% grade
            }
            val g = estimator.update(
                timestampMs = startMs + sec * 1_000L,
                totalDistanceMeters = dist,
                elevationMeters = ele,
                currentSpeedMps = speed,
            )
            grades.add(g)
        }

        // After ~30s (~16.5 m climbed) grade must smoothly approach 20% and stay rock-solid
        val steadyTail = grades.drop(45)
        for (g in steadyTail) {
            assertTrue("Expected steady ~20% grade during slow climb, got $g", g in 18.5..20.5)
        }

        // Verify no abrupt single-second jumps ("revving") anywhere during the climb
        for (i in 1 until grades.size) {
            val step = abs(grades[i] - grades[i - 1])
            assertTrue("Grade jumped too abruptly at sec $i: $step%", step < 4.0)
        }
    }

    @Test
    fun briefSlowSpeedDipDoesNotCliffDropGradeToZero() {
        val estimator = GradeEstimator()
        val startMs = 1_000_000L
        var dist = 0.0
        var ele = 200.0

        // Climb steadily at 15% grade for 35 seconds
        for (sec in 0..35) {
            if (sec > 0) {
                dist += 1.0
                ele += 0.15
            }
            estimator.update(
                timestampMs = startMs + sec * 1_000L,
                totalDistanceMeters = dist,
                elevationMeters = ele,
                currentSpeedMps = 1.0,
            )
        }
        val beforeDip = estimator.currentGradePercent
        assertTrue("Expected grade near 15% before dip, got $beforeDip", beforeDip in 13.5..15.5)

        // Speed momentarily dips to 0.25 m/s (below the old 0.35 m/s hard cliff) for 2 seconds
        val dip1 = estimator.update(
            timestampMs = startMs + 36_000L,
            totalDistanceMeters = dist + 0.25,
            elevationMeters = ele + 0.04,
            currentSpeedMps = 0.25,
        )
        val dip2 = estimator.update(
            timestampMs = startMs + 37_000L,
            totalDistanceMeters = dist + 0.50,
            elevationMeters = ele + 0.08,
            currentSpeedMps = 0.25,
        )

        // Must stay smoothly elevated (never snapping to 0%)
        assertTrue("Grade dropped too sharply on brief slow dip: $dip1", dip1 > 10.0)
        assertTrue("Grade dropped too sharply on 2nd slow tick: $dip2", dip2 > 9.0)
    }

    @Test
    fun stoppingGentlyDecaysGradeTowardZeroAndResetClearsState() {
        val estimator = GradeEstimator()
        val startMs = 1_000_000L
        var dist = 0.0
        var ele = 50.0

        for (sec in 0..35) {
            if (sec > 0) {
                dist += 1.0
                ele += 0.18
            }
            estimator.update(startMs + sec * 1_000L, dist, ele, 1.0)
        }
        val peak = estimator.currentGradePercent
        assertTrue(peak > 15.0)

        // Stop completely for 20 seconds -> decays gently toward 0%
        var afterStop = peak
        for (sec in 36..55) {
            afterStop = estimator.update(startMs + sec * 1_000L, dist, ele, 0.0)
        }
        assertTrue("Expected smooth decay toward 0% when stopped, got $afterStop", afterStop < 2.0)

        estimator.reset()
        assertEquals(0.0, estimator.currentGradePercent, 0.001)
    }

    @Test
    fun quantizedElevationStepsAreSmoothedCleanly() {
        val estimator = GradeEstimator()
        val startMs = 1_000_000L
        var dist = 0.0
        var trueEle = 100.0
        val grades = mutableListOf<Double>()

        // Simulate low-frequency / quantized 1 m elevation steps while moving at 0.8 m/s up 12% grade
        for (sec in 0..60) {
            if (sec > 0) {
                dist += 0.8
                trueEle += 0.8 * 0.12
            }
            val quantizedEle = kotlin.math.floor(trueEle)
            grades.add(estimator.update(startMs + sec * 1_000L, dist, quantizedEle, 0.8))
        }

        // Tail should hover calmly near 12% without wide oscillation
        val tail = grades.drop(35)
        val swing = (tail.maxOrNull() ?: 0.0) - (tail.minOrNull() ?: 0.0)
        assertTrue("Quantized elevation caused excessive grade swing: $swing%", swing < 4.5)
        assertTrue("Mean tail grade should be near 12%, got ${tail.average()}", tail.average() in 9.5..14.5)
    }

    @Test
    fun livePowerSmootherDampensSpikesAndTracksSustainedClimbs() {
        val smoother = LivePowerSmoother(tauSeconds = 4.0)
        val startMs = 1_000_000L

        // First reading snaps immediately (no slow ramp from 0 W on start)
        val first = smoother.update(startMs, 420.0)
        assertEquals(420.0, first, 0.01)

        // Brief 1-second 900 W spike is strongly dampened (no violent needle rev)
        val spiked = smoother.update(startMs + 1_000L, 900.0)
        assertTrue("1s spike should be damped well below 600 W, got $spiked", spiked in 490.0..560.0)

        // Returns smoothly toward steady 420 W
        val recovered = smoother.update(startMs + 2_000L, 420.0)
        assertTrue("Expected smooth return toward 420 W, got $recovered", recovered < spiked && recovered > 450.0)

        // Sustained climb at 850 W converges cleanly within ~12 seconds
        var sustained = recovered
        for (sec in 3..15) {
            sustained = smoother.update(startMs + sec * 1_000L, 850.0)
        }
        assertTrue("Expected sustained power to converge near 850 W, got $sustained", sustained > 815.0)

        smoother.reset()
        assertEquals(0.0, smoother.currentSmoothedWatts, 0.001)
    }
}
