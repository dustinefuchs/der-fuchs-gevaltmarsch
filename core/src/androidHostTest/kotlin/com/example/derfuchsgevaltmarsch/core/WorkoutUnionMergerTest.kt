package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.HealthConnectSyncBadgeState
import com.example.derfuchsgevaltmarsch.core.calculations.HistoryDisplayItem
import com.example.derfuchsgevaltmarsch.core.calculations.RawGpsFix
import com.example.derfuchsgevaltmarsch.core.calculations.StepCadenceTracker
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutMergeOverride
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutUnionMergerTest {

    private fun makeSamples(
        startMs: Long,
        count: Int,
        stepMs: Long = 1_000L,
        startLat: Double = 37.7749,
        startLon: Double = -122.4194,
        speedMps: Double = 1.5,
        heartRateBpm: Int = 0,
        stepsPerSample: Long = 0L,
        cadenceSpm: Double = 0.0,
        includeGps: Boolean = true,
    ): List<RuckSample> {
        var cumDist = 0.0
        var cumSteps = 0L
        return List(count) { i ->
            if (i > 0) {
                cumDist += speedMps * (stepMs / 1000.0)
                cumSteps += stepsPerSample
            }
            RuckSample(
                timestampEpochMillis = startMs + i * stepMs,
                latitude = if (includeGps) startLat + i * 0.000013 else 0.0,
                longitude = if (includeGps) startLon + i * 0.000002 else 0.0,
                elevationMeters = 100.0 + i * 0.05,
                speedMetersPerSec = speedMps,
                paceSecPerMile = if (speedMps > 0.0) 1609.344 / speedMps else 0.0,
                paceSecPerKm = if (speedMps > 0.0) 1000.0 / speedMps else 0.0,
                heartRate = heartRateBpm,
                gradePercent = 0.5,
                distanceSoFarMeters = cumDist,
                caloriesPandolfSoFar = i * 0.18,
                caloriesHeartRateSoFar = if (heartRateBpm > 0) i * 0.17 else 0.0,
                elevationGainSoFarMeters = i * 0.05,
                stepsSoFar = cumSteps,
                cadenceSpm = cadenceSpm,
            )
        }
    }

    private fun makeWorkout(
        id: String,
        startMs: Long,
        durationSec: Long,
        distanceMeters: Double = durationSec * 1.5,
        packWeightKg: Double = 15.88,
        bodyWeightKg: Double = 82.0,
        terrain: TerrainType = TerrainType.DIRT_ROAD,
        caloriesPandolf: Double = 280.0,
        avgHr: Int = 0,
        totalSteps: Long = 0L,
        avgFomMeters: Double? = null,
        samples: List<RuckSample> = emptyList(),
    ): Workout {
        val extras = buildMap {
            if (avgFomMeters != null) put(MetricKeys.GPS_AVG_FOM_METERS, avgFomMeters)
        }
        return Workout(
            id = id,
            startTimeEpochMillis = startMs,
            endTimeEpochMillis = startMs + durationSec * 1000L,
            durationSeconds = durationSec,
            distanceMeters = distanceMeters,
            packWeightKg = packWeightKg,
            bodyWeightKg = bodyWeightKg,
            terrain = terrain,
            caloriesPandolf = caloriesPandolf,
            caloriesHeartRate = if (avgHr > 0) caloriesPandolf * 0.95 else 0.0,
            avgHeartRate = avgHr,
            maxHeartRate = if (avgHr > 0) avgHr + 18 else 0,
            avgPaceSecPerMile = 1070.0,
            avgPaceSecPerKm = 665.0,
            totalElevationGainMeters = 18.0,
            totalSteps = totalSteps,
            avgCadenceSpm = if (totalSteps > 0L) 114.0 else 0.0,
            samples = samples,
            extraMetrics = extras,
        )
    }

    @Test
    fun selectsLowestAverageFomWhenAllGpsCandidatesRecordFom() {
        val t0 = 1_700_000_000_000L
        // Phone has fewer samples (200) but much tighter average GPS FOM (3.1 m vs 9.4 m)
        val phone = makeWorkout(
            id = "phone_1",
            startMs = t0,
            durationSec = 200,
            avgFomMeters = 3.1,
            samples = makeSamples(t0, count = 200),
        )
        val watch = makeWorkout(
            id = "watch_1",
            startMs = t0,
            durationSec = 260,
            avgFomMeters = 9.4,
            avgHr = 136,
            samples = makeSamples(t0, count = 260, heartRateBpm = 136),
        )

        val (selected, reason) = WorkoutUnionMerger.selectPrimaryGpsWorkout(listOf(watch, phone))
        assertEquals("phone_1", selected.id)
        assertTrue("Expected FOM reason, got: $reason", reason.contains("FOM", ignoreCase = true))
    }

    @Test
    fun fallsBackToMostValidGpsSamplesWhenFomMissing() {
        val t0 = 1_700_000_000_000L
        // Legacy watch workout has no FOM recorded; phone has FOM -> must fall back to most valid GPS samples
        val phone = makeWorkout(
            id = "phone_legacy",
            startMs = t0,
            durationSec = 220,
            avgFomMeters = 3.8,
            samples = makeSamples(t0, count = 180),
        )
        val watch = makeWorkout(
            id = "watch_legacy",
            startMs = t0,
            durationSec = 260,
            avgFomMeters = null,
            samples = makeSamples(t0, count = 260, heartRateBpm = 140),
        )

        val (selected, reason) = WorkoutUnionMerger.selectPrimaryGpsWorkout(listOf(phone, watch))
        assertEquals("watch_legacy", selected.id)
        assertTrue("Expected sample-count reason, got: $reason", reason.contains("GPS samples", ignoreCase = true))
    }

    @Test
    fun detectsPackWeightAndTerrainConflicts() {
        val t0 = 1_700_000_000_000L
        val a = makeWorkout(
            id = "a",
            startMs = t0,
            durationSec = 600,
            packWeightKg = 15.88,
            terrain = TerrainType.PAVED_ROAD,
            samples = makeSamples(t0, count = 100),
        )
        val b = makeWorkout(
            id = "b",
            startMs = t0 + 30_000L,
            durationSec = 600,
            packWeightKg = 20.41,
            terrain = TerrainType.LIGHT_BRUSH,
            samples = makeSamples(t0 + 30_000L, count = 100),
        )

        val clusters = WorkoutUnionMerger.clusterOverlappingWorkouts(listOf(a, b))
        assertEquals(1, clusters.size)
        val cluster = clusters.first()
        assertTrue(cluster.isOverlappingGroup)
        assertTrue(cluster.conflict.hasConflict)
        assertTrue(cluster.conflict.packWeightMismatch)
        assertTrue(cluster.conflict.terrainMismatch)
        assertTrue(cluster.requiresUserApprovalBeforeAutoSend)
    }

    @Test
    fun holdsUnusuallyShortRucksFromAutoSend() {
        val t0 = 1_700_000_000_000L
        val shortByTime = makeWorkout(
            id = "short_time",
            startMs = t0,
            durationSec = 95,
            distanceMeters = 180.0,
        )
        val shortByDist = makeWorkout(
            id = "short_dist",
            startMs = t0 + 600_000L,
            durationSec = 300,
            distanceMeters = 60.0,
        )
        val normal = makeWorkout(
            id = "normal",
            startMs = t0 + 1_800_000L,
            durationSec = 900,
            distanceMeters = 1350.0,
        )

        assertTrue(WorkoutUnionMerger.isUnusuallyShort(shortByTime))
        assertTrue(WorkoutUnionMerger.isUnusuallyShort(shortByDist))
        assertFalse(WorkoutUnionMerger.isUnusuallyShort(normal))
    }

    @Test
    fun unionMergeCombinesPhoneGpsAndWatchHrWithoutDoublingCaloriesOrDistance() {
        val t0 = 1_700_000_000_000L
        // Phone records 300s with great FOM (3.5 m), NO HR, NO steps
        val phoneSamples = makeSamples(
            startMs = t0,
            count = 300,
            speedMps = 1.5,
            heartRateBpm = 0,
            stepsPerSample = 0L,
            cadenceSpm = 0.0,
        )
        val phone = makeWorkout(
            id = "phone_sync",
            startMs = t0,
            durationSec = 300,
            distanceMeters = 450.0,
            caloriesPandolf = 55.0,
            avgHr = 0,
            totalSteps = 0L,
            avgFomMeters = 3.5,
            samples = phoneSamples,
        )
        // Watch starts 10s earlier and overlaps almost entirely, has HR=138 + steps + looser FOM (7.5 m)
        val watchSamples = makeSamples(
            startMs = t0 - 10_000L,
            count = 310,
            speedMps = 1.5,
            heartRateBpm = 138,
            stepsPerSample = 2L,
            cadenceSpm = 118.0,
        )
        val watch = makeWorkout(
            id = "watch_sync",
            startMs = t0 - 10_000L,
            durationSec = 310,
            distanceMeters = 465.0,
            caloriesPandolf = 58.0,
            avgHr = 138,
            totalSteps = 618L,
            avgFomMeters = 7.5,
            samples = watchSamples,
        )

        val result = WorkoutUnionMerger.mergeWorkouts(
            workouts = listOf(phone, watch),
            override = WorkoutMergeOverride(packWeightKg = 20.0, terrain = TerrainType.DIRT_ROAD),
            outputId = "phone_sync",
        )

        assertEquals("phone_sync", result.primaryWorkoutId)
        assertEquals(listOf("watch_sync"), result.absorbedWorkoutIds)
        assertEquals("watch_sync", result.hrDonorWorkoutId)
        assertEquals("watch_sync", result.stepDonorWorkoutId)

        val merged = result.mergedWorkout
        // Must NOT double calories or distance (single ~310s union, ~465m, ~60-75 kcal — nowhere near 113+ kcal / 915m)
        assertEquals(20.0, merged.packWeightKg, 1e-6)
        assertTrue("Expected union duration ~310s, got ${merged.durationSeconds}", merged.durationSeconds in 300L..320L)
        assertTrue("Expected non-doubled distance (< 550m), got ${merged.distanceMeters}", merged.distanceMeters in 420.0..550.0)
        assertTrue("Expected non-doubled Pandolf calories (< 95 kcal), got ${merged.caloriesPandolf}", merged.caloriesPandolf in 35.0..95.0)
        assertEquals(138, merged.avgHeartRate)
        assertTrue("Expected stitched HR on merged samples", merged.samples.count { it.heartRate > 0 } >= 290)
        assertTrue("Expected non-doubled steps", merged.totalSteps in 550L..680L)
        // Leading 10s head from watch should be stitched before phone start
        assertEquals(t0 - 10_000L, merged.startTimeEpochMillis)
    }

    @Test
    fun syncBadgeStateRoundTripsThroughExtraMetrics() {
        val base = makeWorkout(id = "w1", startMs = 1_700_000_000_000L, durationSec = 300)
        assertEquals(HealthConnectSyncBadgeState.NOT_SENT, WorkoutUnionMerger.resolveSyncBadgeState(base))

        val mergedSent = WorkoutUnionMerger.markWorkoutSyncState(
            workout = base,
            state = HealthConnectSyncBadgeState.SENT_MERGED,
            syncedAtMillis = 1_700_001_000_000L,
        )
        assertEquals(HealthConnectSyncBadgeState.SENT_MERGED, WorkoutUnionMerger.resolveSyncBadgeState(mergedSent))
        assertNotNull(mergedSent.extraMetric(MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS))

        val conflict = WorkoutUnionMerger.markWorkoutSyncState(
            workout = base,
            state = HealthConnectSyncBadgeState.HELD_CONFLICT,
        )
        assertEquals(HealthConnectSyncBadgeState.HELD_CONFLICT, WorkoutUnionMerger.resolveSyncBadgeState(conflict))
    }

    @Test
    fun gpsFilterTracksAverageFomAndSmoothsSingleTickSpeedSpike() {
        val filter = GpsLocationFilter()
        assertNull(filter.averageAcceptedAccuracyMeters)

        // Feed steady 1.5 m/s fixes with 4.0 m and 6.0 m accuracy
        var lat = 37.7749
        val lon = -122.4194
        val stepLat = 1.5 / 111_320.0
        for (i in 0 until 8) {
            lat += stepLat
            filter.processFix(
                RawGpsFix(
                    latitude = lat,
                    longitude = lon,
                    accuracyMeters = if (i % 2 == 0) 4.0f else 6.0f,
                    timestampMillis = 10_000L + i * 1_000L,
                    reportedSpeedMps = 1.5,
                    isDirectGnss = true,
                ),
            )
        }
        val avgFom = filter.averageAcceptedAccuracyMeters
        assertNotNull(avgFom)
        assertEquals(5.0, avgFom!!, 0.35)
        val steadySpeed = filter.currentSmoothedSpeedMps
        assertEquals(1.5, steadySpeed, 0.25)

        // Single-tick GPS speed spike to 3.0 m/s should be damped smoothly (not jump straight to 3.0)
        lat += 3.0 / 111_320.0
        filter.processFix(
            RawGpsFix(
                latitude = lat,
                longitude = lon,
                accuracyMeters = 5.0f,
                timestampMillis = 18_000L,
                reportedSpeedMps = 3.0,
                isDirectGnss = true,
            ),
        )
        assertTrue(
            "Expected EMA to damp single-tick 3.0 m/s spike (< 2.3 m/s), got ${filter.currentSmoothedSpeedMps}",
            filter.currentSmoothedSpeedMps in 1.55..2.30,
        )

        filter.resetSessionFom()
        assertNull(filter.averageAcceptedAccuracyMeters)
    }

    @Test
    fun stepCadenceTrackerSmoothsJitterAndResetsToZeroWhenStopped() {
        val tracker = StepCadenceTracker()
        var counter = 1000.0
        tracker.recordHardwareStepCounter(counter, timestampMillis = 0L)
        // Establish ~120 spm (2 steps/sec for 10 seconds)
        for (sec in 1..10) {
            counter += 2.0
            tracker.recordHardwareStepCounter(counter, timestampMillis = sec * 1_000L)
        }
        val baseline = tracker.currentCadenceSpm(nowMillis = 10_000L)
        assertTrue("Expected baseline cadence near 120 spm, got $baseline", baseline in 100.0..130.0)

        // Sudden 1-second hardware batch burst of 6 steps should be gently smoothed rather than jumping wildly
        counter += 6.0
        tracker.recordHardwareStepCounter(counter, timestampMillis = 11_000L)
        val afterBurst = tracker.currentCadenceSpm(nowMillis = 11_000L)
        assertTrue("Expected smoothed burst cadence < 145 spm, got $afterBurst", afterBurst < 145.0)

        // After stale timeout (> 6s with no steps), cadence cleanly returns 0.0
        assertEquals(0.0, tracker.currentCadenceSpm(nowMillis = 20_500L), 1e-6)
    }

    @Test
    fun buildHistoryDisplayItemsStacksMergedGroupsAndKeepsUnmergedFlat() {
        val t0 = 1_700_000_000_000L
        // Group 1: Export-merged overlapping Phone + Watch (SENT_MERGED)
        val mergedPhone = makeWorkout(
            id = "phone_m",
            startMs = t0,
            durationSec = 600,
            avgFomMeters = 3.2,
            samples = makeSamples(t0, count = 60),
        ).withExtraMetric(MetricKeys.HEALTH_CONNECT_SYNC_STATE, MetricKeys.HC_STATE_SENT_MERGED)
        val mergedWatch = makeWorkout(
            id = "watch_m",
            startMs = t0 - 5_000L,
            durationSec = 610,
            avgHr = 136,
            totalSteps = 1150L,
            avgFomMeters = 7.9,
            samples = makeSamples(t0 - 5_000L, count = 60, heartRateBpm = 136, stepsPerSample = 20L, cadenceSpm = 116.0),
        ).withExtraMetric(MetricKeys.HEALTH_CONNECT_SYNC_STATE, MetricKeys.HC_STATE_SENT_MERGED)

        // Group 2: Unmerged overlapping pair (NOT_SENT) -> MUST stay flat (2 separate Single items)
        val t1 = t0 - 86_400_000L
        val unmergedA = makeWorkout(id = "unmerged_a", startMs = t1, durationSec = 500)
        val unmergedB = makeWorkout(id = "unmerged_b", startMs = t1 + 10_000L, durationSec = 500)

        // Group 3: Manually merged NON-overlapping pair linked via MERGED_GROUP_KEY -> MUST stack as 3 cards
        val t2 = t0 - 172_800_000L
        val groupKey = 1_700_999_000_000.0
        val part1 = makeWorkout(id = "part_1", startMs = t2, durationSec = 400)
            .withExtraMetric(MetricKeys.MERGED_GROUP_KEY, groupKey)
        val part2 = makeWorkout(id = "part_2", startMs = t2 + 7_200_000L, durationSec = 400)
            .withExtraMetric(MetricKeys.MERGED_GROUP_KEY, groupKey)
        val combined = makeWorkout(id = "merged_manual_1", startMs = t2, durationSec = 800)
            .withExtraMetric(MetricKeys.MERGED_GROUP_KEY, groupKey)
            .withExtraMetric(MetricKeys.IS_MERGED_UNION, 1.0)

        val items = WorkoutUnionMerger.buildHistoryDisplayItems(
            listOf(mergedPhone, mergedWatch, unmergedA, unmergedB, part1, part2, combined),
        )

        // Expect: 1 stack (Group 1, 2 members) + 2 singles (Group 2) + 1 stack (Group 3, 3 members) = 4 items
        assertEquals(4, items.size)
        val hcStack = items[0] as HistoryDisplayItem.MergedStack
        assertEquals(2, hcStack.memberWorkouts.size)
        assertEquals("phone_m", hcStack.memberWorkouts[0].id)
        assertEquals(136, hcStack.summaryWorkout.avgHeartRate)
        assertEquals(1150L, hcStack.summaryWorkout.totalSteps)
        assertTrue(hcStack.memberRoleLabels["phone_m"]!!.contains("Primary GPS"))

        assertTrue(items[1] is HistoryDisplayItem.Single)
        assertTrue(items[2] is HistoryDisplayItem.Single)

        val manualStack = items[3] as HistoryDisplayItem.MergedStack
        assertTrue(manualStack.isManualMergeGroup)
        assertEquals(3, manualStack.memberWorkouts.size)
        assertEquals("merged_manual_1", manualStack.summaryWorkout.id)
        assertEquals("Combined Union", manualStack.memberRoleLabels["merged_manual_1"])

        // Deleting sibling reduces Group 1 to a single flat card automatically
        val afterDelete = WorkoutUnionMerger.buildHistoryDisplayItems(listOf(mergedPhone))
        assertEquals(1, afterDelete.size)
        assertTrue(afterDelete.first() is HistoryDisplayItem.Single)
    }
}
