package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.HealthConnectOverlapResolver
import com.example.derfuchsgevaltmarsch.core.calculations.StepCadenceTracker
import com.example.derfuchsgevaltmarsch.core.calculations.TimeIntervalMillis
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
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

    @Test
    fun overlapResolver_splitsOnExplicitShortBreakAndTrimsTrailingPauseAndAllocatesMetrics() {
        val start = 3_000_000L
        // Active segment 1: 0..20s (100m, 40 kcal)
        // Explicit 8s pause (< 15s threshold) with SEGMENT_BREAK
        // Active segment 2: 28..48s (200m, 80 kcal)
        // Trailing 60s dead pause before user presses Stop at +108s
        val samples = listOf(
            sampleAt(start, stepsSoFar = 0L, cadenceSpm = 110.0, distM = 0.0, kcal = 0.0),
            sampleAt(start + 10_000L, stepsSoFar = 20L, cadenceSpm = 110.0, distM = 50.0, kcal = 20.0),
            sampleAt(start + 20_000L, stepsSoFar = 40L, cadenceSpm = 110.0, distM = 100.0, kcal = 40.0),
            sampleAt(start + 28_000L, stepsSoFar = 40L, cadenceSpm = 112.0, distM = 100.0, kcal = 40.0, segmentBreak = true),
            sampleAt(start + 38_000L, stepsSoFar = 65L, cadenceSpm = 112.0, distM = 200.0, kcal = 80.0),
            sampleAt(start + 48_000L, stepsSoFar = 90L, cadenceSpm = 112.0, distM = 300.0, kcal = 120.0),
        )

        val segments = HealthConnectOverlapResolver.buildActiveSegments(
            workoutStartMs = start,
            workoutEndMs = start + 108_000L,
            sortedSamples = samples,
        )
        assertEquals(2, segments.size)
        assertEquals(start, segments[0].startEpochMillis)
        assertEquals(start + 20_000L, segments[0].endEpochMillis)
        assertEquals(start + 28_000L, segments[1].startEpochMillis)
        assertEquals("Trailing dead pause must be trimmed", start + 48_000L, segments[1].endEpochMillis)

        // Allocate 300m across segments using sample distanceSoFarMeters -> 100m & 200m
        val distSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
            activeSegments = segments,
            totalValue = 300.0,
            sortedSamples = samples,
        ) { it.distanceSoFarMeters }
        assertEquals(2, distSlices.size)
        assertEquals(100.0, distSlices[0].value, 0.01)
        assertEquals(200.0, distSlices[1].value, 0.01)
        assertEquals(300.0, distSlices.sumOf { it.value }, 0.01)

        // Fallback duration allocation when no sample cumulative extractor is given -> 50/50 split (20s / 20s)
        val durationSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
            activeSegments = segments,
            totalValue = 50.0,
            sortedSamples = samples,
            cumulativeExtractor = null,
        )
        assertEquals(2, durationSlices.size)
        assertEquals(25.0, durationSlices[0].value, 0.01)
        assertEquals(25.0, durationSlices[1].value, 0.01)
    }

    private fun sampleAt(
        ts: Long,
        stepsSoFar: Long,
        cadenceSpm: Double,
        distM: Double = 0.0,
        kcal: Double = 0.0,
        segmentBreak: Boolean = false,
    ): RuckSample = RuckSample(
        timestampEpochMillis = ts,
        latitude = 39.7392,
        longitude = -104.9903,
        elevationMeters = 1600.0,
        heartRate = 0,
        speedMetersPerSec = 1.4,
        paceSecPerKm = 714.0,
        paceSecPerMile = 1150.0,
        gradePercent = 0.0,
        distanceSoFarMeters = distM,
        elevationGainSoFarMeters = 0.0,
        caloriesPandolfSoFar = kcal,
        caloriesHeartRateSoFar = 0.0,
        stepsSoFar = stepsSoFar,
        cadenceSpm = cadenceSpm,
        extraMetrics = if (segmentBreak) mapOf(MetricKeys.SEGMENT_BREAK to 1.0) else emptyMap(),
    )
}
