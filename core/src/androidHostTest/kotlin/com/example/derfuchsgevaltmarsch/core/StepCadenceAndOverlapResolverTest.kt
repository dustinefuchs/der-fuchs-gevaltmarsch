package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.HealthConnectOverlapResolver
import com.example.derfuchsgevaltmarsch.core.calculations.StepCadenceTracker
import com.example.derfuchsgevaltmarsch.core.calculations.TimeIntervalMillis
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepCadenceAndOverlapResolverTest {

    @Test
    fun stepCadenceTracker_excludesStepsWalkedWhilePaused() {
        val tracker = StepCadenceTracker()
        val t0 = 1_000_000L

        // Initial baseline at 1000 cumulative steps since reboot -> 0 session steps
        tracker.recordHardwareStepCounter(1000.0, t0)
        assertEquals(0L, tracker.totalSteps)

        // Walk 60 steps in 30 seconds -> 120 spm
        tracker.recordHardwareStepCounter(1030.0, t0 + 15_000L)
        tracker.recordHardwareStepCounter(1060.0, t0 + 30_000L)
        assertEquals(60L, tracker.totalSteps)
        val cadenceBeforePause = tracker.currentCadenceSpm(t0 + 30_000L)
        assertTrue("Expected ~120 spm, got $cadenceBeforePause", cadenceBeforePause in 110.0..130.0)

        // Pause and walk 200 steps while paused (must NOT be counted!)
        tracker.markRebaselineOnNextReading()
        // Resume at cumulative 1260 -> re-baselines cleanly
        tracker.recordHardwareStepCounter(1260.0, t0 + 120_000L)
        assertEquals(60L, tracker.totalSteps)

        // Walk 20 more active steps
        tracker.recordHardwareStepCounter(1280.0, t0 + 130_000L)
        assertEquals(80L, tracker.totalSteps)

        // Average cadence & stride length
        assertEquals(80.0, tracker.averageCadenceSpm(60L), 0.01)
        assertEquals(0.75, tracker.averageStrideLengthMeters(60.0), 0.001)
    }

    @Test
    fun stepCadenceTracker_stepDetectorFallback_computesStepsAndDecaysCadence() {
        val tracker = StepCadenceTracker()
        val t0 = 5_000_000L
        for (i in 0 until 20) {
            tracker.recordStepDetectorEvent(t0 + i * 500L) // 2 steps/sec = 120 spm
        }
        assertEquals(20L, tracker.totalSteps)
        val activeCadence = tracker.currentCadenceSpm(t0 + 10_000L)
        assertTrue("Expected ~120 spm, got $activeCadence", activeCadence in 105.0..135.0)

        // Standing still for 20s -> rolling cadence decays to 0
        assertEquals(0.0, tracker.currentCadenceSpm(t0 + 35_000L), 0.01)
    }

    @Test
    fun overlapResolver_returnsZeroBucketsWhenFullyCoveredByAnotherApp() {
        val start = 1_000_000L
        val end = start + 600_000L // 10 min
        val occupied = listOf(TimeIntervalMillis(start - 5_000L, end + 5_000L))

        val buckets = HealthConnectOverlapResolver.buildNonOverlappingStepBuckets(
            workoutStartMs = start,
            workoutEndMs = end,
            totalSteps = 1200L,
            samples = emptyList(),
            occupiedIntervals = occupied,
        )

        assertTrue("Fully covered window must produce 0 step buckets", buckets.isEmpty())
    }

    @Test
    fun overlapResolver_subtractsPartialOverlapAndPreservesUncoveredSlices() {
        val start = 1_000_000L
        val end = start + 600_000L // 10 min total, 100 steps/min = 1000 steps
        val samples = (0..10).map { min ->
            sampleAt(
                ts = start + min * 60_000L,
                stepsSoFar = min * 100L,
                cadenceSpm = 100.0,
            )
        }
        // Another app already wrote steps for minutes 3..7
        val occupied = listOf(
            TimeIntervalMillis(start + 180_000L, start + 420_000L),
        )

        val buckets = HealthConnectOverlapResolver.buildNonOverlappingStepBuckets(
            workoutStartMs = start,
            workoutEndMs = end,
            totalSteps = 1000L,
            samples = samples,
            occupiedIntervals = occupied,
        )

        assertEquals(2, buckets.size)
        // First uncovered slice: 0..3 min -> 300 steps
        assertEquals(start, buckets[0].startEpochMillis)
        assertEquals(start + 180_000L, buckets[0].endEpochMillis)
        assertEquals(300L, buckets[0].stepCount)

        // Second uncovered slice: 7..10 min -> 300 steps
        assertEquals(start + 420_000L, buckets[1].startEpochMillis)
        assertEquals(end, buckets[1].endEpochMillis)
        assertEquals(300L, buckets[1].stepCount)

        // Cadence points must exclude timestamps inside [start+180s, start+420s)
        val cadencePts = HealthConnectOverlapResolver.buildNonOverlappingCadencePoints(
            workoutStartMs = start,
            workoutEndMs = end,
            samples = samples,
            occupiedIntervals = occupied,
        )
        assertTrue(cadencePts.none { it.timestampEpochMillis in (start + 180_000L) until (start + 420_000L) })
        assertTrue(cadencePts.isNotEmpty())
    }

    @Test
    fun overlapResolver_splitsAcrossPauseGaps() {
        val start = 2_000_000L
        val samples = listOf(
            sampleAt(start, stepsSoFar = 0L, cadenceSpm = 110.0),
            sampleAt(start + 10_000L, stepsSoFar = 18L, cadenceSpm = 110.0),
            sampleAt(start + 20_000L, stepsSoFar = 36L, cadenceSpm = 110.0),
            // 60-second pause gap (> 15s threshold)
            sampleAt(start + 80_000L, stepsSoFar = 36L, cadenceSpm = 112.0),
            sampleAt(start + 90_000L, stepsSoFar = 55L, cadenceSpm = 112.0),
            sampleAt(start + 100_000L, stepsSoFar = 74L, cadenceSpm = 112.0),
        )
        val segments = HealthConnectOverlapResolver.buildActiveSegments(
            workoutStartMs = start,
            workoutEndMs = start + 100_000L,
            sortedSamples = samples,
        )
        assertEquals(2, segments.size)
        assertEquals(start, segments[0].startEpochMillis)
        assertEquals(start + 20_000L, segments[0].endEpochMillis)
        assertEquals(start + 80_000L, segments[1].startEpochMillis)
        assertEquals(start + 100_000L, segments[1].endEpochMillis)
    }

    private fun sampleAt(ts: Long, stepsSoFar: Long, cadenceSpm: Double): RuckSample = RuckSample(
        timestampEpochMillis = ts,
        latitude = 39.7392,
        longitude = -104.9903,
        elevationMeters = 1600.0,
        heartRate = 0,
        speedMetersPerSec = 1.4,
        paceSecPerKm = 714.0,
        paceSecPerMile = 1150.0,
        gradePercent = 0.0,
        distanceSoFarMeters = 0.0,
        elevationGainSoFarMeters = 0.0,
        caloriesPandolfSoFar = 0.0,
        caloriesHeartRateSoFar = 0.0,
        stepsSoFar = stepsSoFar,
        cadenceSpm = cadenceSpm,
    )
}
