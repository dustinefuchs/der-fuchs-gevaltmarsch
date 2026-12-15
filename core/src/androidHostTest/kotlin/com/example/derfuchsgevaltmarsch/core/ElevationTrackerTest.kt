package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.ElevationSource
import com.example.derfuchsgevaltmarsch.core.calculations.ElevationTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class ElevationTrackerTest {

    @Test
    fun flatWalkWithPocketBarometerRipples_addsZeroGain() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Simulate 120 seconds of flat walking with +/-1.2 m pocket pressure ripples at ~0.5 Hz
        for (sec in 0..120) {
            val rippleMeters = 1.2 * sin(sec * Math.PI)
            tracker.recordElevation(
                rawElevationMeters = 100.0 + rippleMeters,
                source = ElevationSource.BAROMETER,
                timestampMillis = baseTime + sec * 1_000L,
            )
        }

        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
    }

    @Test
    fun flatWalkWithRawGpsVerticalJitter_addsZeroGain() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Simulate 120 seconds of flat walking with +/-5 m GPS altitude jitter
        for (sec in 0..120) {
            val jitter = if (sec % 2 == 0) 5.0 else -5.0
            tracker.recordLocationAltitude(
                altitudeMeters = 200.0 + jitter,
                isDirectGnss = true,
                timestampMillis = baseTime + sec * 1_000L,
                verticalAccuracyMeters = 8.0f,
                speedMps = 1.4,
            )
        }

        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
    }

    @Test
    fun steadyHillClimbOnBarometer_tracksRealGainAccurately() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Climb 30 m over 60 seconds (0.5 m/s vertical), then hold flat at top for 15 seconds
        for (sec in 0..75) {
            val ele = 100.0 + (sec.coerceAtMost(60) * 0.5)
            tracker.recordElevation(
                rawElevationMeters = ele,
                source = ElevationSource.BAROMETER,
                timestampMillis = baseTime + sec * 1_000L,
            )
        }

        assertTrue(
            "Expected barometer climb ~28-31m, got ${tracker.totalElevationGainMeters}",
            tracker.totalElevationGainMeters in 28.0..31.0,
        )
    }

    @Test
    fun steadyHillClimbOnGpsOnly_tracksRealGainAccurately() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Climb 30 m over 60 seconds while moving at 1.4 m/s, then continue flat for 20 seconds
        for (sec in 0..80) {
            val ele = 150.0 + (sec.coerceAtMost(60) * 0.5)
            tracker.recordLocationAltitude(
                altitudeMeters = ele,
                isDirectGnss = true,
                timestampMillis = baseTime + sec * 1_000L,
                verticalAccuracyMeters = 6.0f,
                speedMps = 1.4,
            )
        }

        assertTrue(
            "Expected GPS climb ~24-31m, got ${tracker.totalElevationGainMeters}",
            tracker.totalElevationGainMeters in 24.0..31.0,
        )
    }

    @Test
    fun sourceSwitchGpsToBarometer_rebaselinesWithoutFakeGain() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Initial GPS altitude at 100 m
        tracker.recordLocationAltitude(
            altitudeMeters = 100.0,
            isDirectGnss = true,
            timestampMillis = baseTime,
            verticalAccuracyMeters = 8.0f,
            speedMps = 1.4,
        )
        assertEquals(ElevationSource.DIRECT_GNSS, tracker.activeSource)

        // Barometer kicks in 2 seconds later at 155 m ISA altitude (+55 m offset)
        tracker.recordElevation(
            rawElevationMeters = 155.0,
            source = ElevationSource.BAROMETER,
            timestampMillis = baseTime + 2_000L,
        )
        assertEquals(ElevationSource.BAROMETER, tracker.activeSource)
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)

        // Subsequent GPS altitude updates must be ignored once barometer is active
        tracker.recordLocationAltitude(
            altitudeMeters = 250.0,
            isDirectGnss = true,
            timestampMillis = baseTime + 3_000L,
            verticalAccuracyMeters = 5.0f,
            speedMps = 1.4,
        )
        assertEquals(ElevationSource.BAROMETER, tracker.activeSource)
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
    }

    @Test
    fun alternatingDirectGnssAndFusedEllipsoidOffset_doesNotPingPongGain() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Direct GNSS reports 120 m (WGS84), Fused reports 85 m (MSL) alternating every second
        for (sec in 0..60) {
            val isDirect = sec % 2 == 0
            tracker.recordLocationAltitude(
                altitudeMeters = if (isDirect) 120.0 else 85.0,
                isDirectGnss = isDirect,
                timestampMillis = baseTime + sec * 1_000L,
                verticalAccuracyMeters = 6.0f,
                speedMps = 1.4,
            )
        }

        assertEquals(ElevationSource.DIRECT_GNSS, tracker.activeSource)
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
    }

    @Test
    fun stationaryGpsDriftAndPoorVerticalAccuracy_doNotAddGain() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        // Seed initial GPS altitude while stationary
        tracker.recordLocationAltitude(
            altitudeMeters = 100.0,
            isDirectGnss = true,
            timestampMillis = baseTime,
            verticalAccuracyMeters = 5.0f,
            speedMps = 0.0,
        )

        // Slow upward GPS drift (+15 m) while standing completely still (speed = 0.0)
        for (sec in 1..40) {
            tracker.recordLocationAltitude(
                altitudeMeters = 100.0 + sec * 0.4,
                isDirectGnss = true,
                timestampMillis = baseTime + sec * 1_000L,
                verticalAccuracyMeters = 8.0f,
                speedMps = 0.0,
            )
        }
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)

        // Poor vertical accuracy (> 25 m) rejected even while moving
        for (sec in 41..80) {
            tracker.recordLocationAltitude(
                altitudeMeters = 180.0,
                isDirectGnss = true,
                timestampMillis = baseTime + sec * 1_000L,
                verticalAccuracyMeters = 40.0f,
                speedMps = 1.5,
            )
        }
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
    }

    @Test
    fun pauseResumeRebaseline_ignoresElevationChangeWhilePaused() {
        val tracker = ElevationTracker()
        val baseTime = 1_000_000L

        tracker.recordElevation(100.0, ElevationSource.BAROMETER, baseTime)
        tracker.markRebaselineOnNextReading()

        // Resumed 20 m higher after taking an elevator/car while paused
        tracker.recordElevation(120.0, ElevationSource.BAROMETER, baseTime + 60_000L)
        assertEquals(0.0, tracker.totalElevationGainMeters, 0.01)
        assertEquals(120.0, tracker.currentElevationMeters, 0.01)
    }
}
