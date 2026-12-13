package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.HistoryDisplayItem
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.GpxExporter
import com.example.derfuchsgevaltmarsch.core.export.KmlExporter
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TestRuckDataGeneratorTest {

    @Test
    fun generatesMixedWithHrAndWithoutHrWorkoutsCoveringAllTerrains() {
        val now = 1_760_000_000_000L
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = now)

        assertEquals(TestRuckDataGenerator.SAMPLE_COUNT, workouts.size)
        assertEquals(TestRuckDataGenerator.SAMPLE_COUNT, workouts.map { it.id }.toSet().size)
        assertEquals(
            "Expected sample dataset to cover every TerrainType",
            TerrainType.entries.toSet(),
            workouts.map { it.terrain }.toSet(),
        )

        val withHr = workouts.filter { it.avgHeartRate > 0 }
        val withoutHr = workouts.filter { it.avgHeartRate == 0 }
        assertEquals(TestRuckDataGenerator.SAMPLE_WITH_HR_COUNT, withHr.size)
        assertEquals(TestRuckDataGenerator.SAMPLE_WITHOUT_HR_COUNT, withoutHr.size)

        workouts.forEach { workout ->
            assertTrue("Expected test prefix on ${workout.id}", TestRuckDataGenerator.isTestWorkoutId(workout.id))
            assertTrue("Expected positive duration for ${workout.id}", workout.durationSeconds > 1200L)
            assertTrue("Expected distance > 3000m for ${workout.id}", workout.distanceMeters > 3000.0)
            assertTrue("Expected positive elevation gain for ${workout.id}", workout.totalElevationGainMeters > 10.0)
            assertTrue("Expected positive Pandolf calories for ${workout.id}", workout.caloriesPandolf > 100.0)
            assertTrue("Expected positive sweat loss for ${workout.id}", workout.sweatLossMl > 100.0)
            assertTrue("Expected recovery hours in 4..72 for ${workout.id}", workout.recoveryTimeHours in 4.0..72.0)
            assertTrue("Expected >= 50 GPS samples for ${workout.id}", workout.samples.size >= 50)
            assertTrue("Expected non-empty mile splits for ${workout.id}", workout.splits.isNotEmpty())

            // Verify monotonic timestamps and cumulative distance
            for (i in 1 until workout.samples.size) {
                val prev = workout.samples[i - 1]
                val curr = workout.samples[i]
                assertTrue(curr.timestampEpochMillis > prev.timestampEpochMillis)
                assertTrue(curr.distanceSoFarMeters > prev.distanceSoFarMeters)
                assertTrue(curr.caloriesPandolfSoFar >= prev.caloriesPandolfSoFar)
            }

            // Verify km splits also compute cleanly
            val kmSplits = SplitCalculator.computeSplits(
                samples = workout.samples,
                splitUnitMeters = SplitCalculator.METERS_PER_KM,
                unitLabel = "km",
            )
            assertTrue("Expected non-empty km splits for ${workout.id}", kmSplits.isNotEmpty())
        }

        // Verify With-HR workouts have full HR, Keytel HR calories, and VO2 Max
        withHr.forEach { workout ->
            assertTrue("Expected positive HR calories for ${workout.id}", workout.caloriesHeartRate > 100.0)
            assertTrue("Expected realistic avg HR for ${workout.id}", workout.avgHeartRate in 100..180)
            assertTrue("Expected max HR >= avg HR for ${workout.id}", workout.maxHeartRate >= workout.avgHeartRate)
            assertTrue("Expected VO2 Max for ${workout.id}", workout.estimatedVo2Max in 25.0..85.0)
            assertTrue("Expected all samples to have HR > 0 for ${workout.id}", workout.samples.all { it.heartRate > 0 })
        }

        // Verify Without-HR (phone-only) workouts strictly omit all HR-derived fields
        withoutHr.forEach { workout ->
            assertEquals("Expected zero HR calories for ${workout.id}", 0.0, workout.caloriesHeartRate, 0.0001)
            assertEquals("Expected zero avg HR for ${workout.id}", 0, workout.avgHeartRate)
            assertEquals("Expected zero max HR for ${workout.id}", 0, workout.maxHeartRate)
            assertEquals("Expected zero VO2 Max for ${workout.id}", 0.0, workout.estimatedVo2Max, 0.0001)
            assertTrue("Expected all samples to have HR == 0 for ${workout.id}", workout.samples.all { it.heartRate == 0 })
            assertTrue(
                "Expected all samples to have HR calories == 0 for ${workout.id}",
                workout.samples.all { it.caloriesHeartRateSoFar == 0.0 },
            )
        }

        assertFalse(TestRuckDataGenerator.isTestWorkoutId("real-workout-123"))
    }

    @Test
    fun sampleWorkoutsExportCleanlyToCsvGpxAndKml() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(1_760_000_000_000L)
        val withHrSample = workouts.first { it.avgHeartRate > 0 }
        val noHrSample = workouts.first { it.avgHeartRate == 0 }

        listOf(withHrSample, noHrSample).forEach { sample ->
            val gpx = GpxExporter.exportToGpx(sample)
            assertTrue(gpx.contains("<gpx"))
            assertTrue(gpx.contains("<trkpt"))

            val kml = KmlExporter.exportToKml(sample)
            assertTrue(kml.contains("<kml"))
            assertTrue(kml.contains("<coordinates>"))

            val csv = CsvExporterImporter.exportToCsv(sample, thinningIntervalSec = 15)
            val reimported = CsvExporterImporter.importFromCsv(csv)
            assertTrue(reimported.samples.isNotEmpty())
            assertEquals(sample.packWeightKg, reimported.packWeightKg, 0.2)
            assertEquals(sample.terrain, reimported.terrain)
        }
    }

    @Test
    fun generatesOneAndHalfYearSpanWithOverlappingTestPairsAndTrendingBodyComposition() {
        val now = 1_800_000_000_000L
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = now)
        assertEquals(TestRuckDataGenerator.SAMPLE_COUNT, workouts.size)

        val sortedWorkouts = workouts.sortedBy { it.startTimeEpochMillis }
        val spanDays = (sortedWorkouts.last().startTimeEpochMillis - sortedWorkouts.first().startTimeEpochMillis) / 86_400_000L
        assertTrue(
            "Expected ~1.5 year span (>= 540 days), got $spanDays days",
            spanDays >= TestRuckDataGenerator.SAMPLE_SPAN_DAYS - 8L,
        )

        val bodySamples = TestRuckDataGenerator.generateSampleBodyCompositionSamples(nowEpochMillis = now)
            .sortedBy { it.timestampEpochMillis }
        assertEquals(TestRuckDataGenerator.SAMPLE_BODY_COMP_COUNT, bodySamples.size)

        // Weight MUST ALWAYS be present and show a clear downward trend
        assertTrue("Weight must always be present", bodySamples.all { (it.weightKg ?: 0.0) > 0.0 })
        val firstWeight = bodySamples.first().weightKg!!
        val lastWeight = bodySamples.last().weightKg!!
        assertTrue(
            "Expected downward weight trend (first=$firstWeight, last=$lastWeight)",
            lastWeight < firstWeight - 10.0,
        )

        // Body Fat % must be mixed (both present and null) and show a clear downward trend
        val fatValues = bodySamples.mapNotNull { it.bodyFatPercent }
        assertTrue("Expected mixed Body Fat % (some present)", fatValues.size in 15..30)
        assertTrue("Expected mixed Body Fat % (some null)", bodySamples.any { it.bodyFatPercent == null })
        assertTrue(
            "Expected downward Body Fat % trend (first=${fatValues.first()}, last=${fatValues.last()})",
            fatValues.last() < fatValues.first() - 6.0,
        )

        // Muscle Mass % must be mixed (both present and null) and show a clear upward trend
        val muscleValues = bodySamples.mapNotNull { it.effectiveMuscleMassPercent() }
        assertTrue("Expected mixed Muscle Mass % (some present)", muscleValues.size in 15..30)
        assertTrue("Expected mixed Muscle Mass % (some null)", bodySamples.any { it.effectiveMuscleMassPercent() == null })
        assertTrue(
            "Expected upward Muscle Mass % trend (first=${muscleValues.first()}, last=${muscleValues.last()})",
            muscleValues.last() > muscleValues.first() + 5.0,
        )
    }

    @Test
    fun sampleWorkoutsHaveVariedSpeedsForTrackHeatmap() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = 1_800_000_000_000L)

        workouts.forEach { workout ->
            val speeds = workout.samples.map { it.speedMetersPerSec }.sorted()
            val p05 = speeds[(speeds.lastIndex * 0.05).toInt()]
            val p95 = speeds[(speeds.lastIndex * 0.95).toInt()]
            val spread = p95 - p05

            assertTrue(
                "Expected varied speed spread (>= 0.65 m/s) for heatmap on ${workout.id}, got p05=$p05, p95=$p95 (spread=$spread)",
                spread >= 0.65,
            )
            assertTrue(
                "Expected distinct slow, mid, and fast segments on ${workout.id}",
                speeds.count { it < p05 + spread * 0.30 } >= 5 &&
                    speeds.count { it > p05 + spread * 0.70 } >= 5,
            )
        }
    }

    @Test
    fun generatesThreeOverlappingFrontTestPairsForMergedStackCleanAndConflictScenarios() {
        val now = 1_800_000_000_000L
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = now)
        val clusters = WorkoutUnionMerger.clusterOverlappingWorkouts(workouts)
        val overlappingClusters = clusters.filter { it.isOverlappingGroup }

        assertEquals(TestRuckDataGenerator.OVERLAP_TEST_PAIR_COUNT, overlappingClusters.size)
        // Pair #1 (most recent) is pre-merged SENT_MERGED, Pair #2 is clean unmerged, Pair #3 has pack+terrain conflict
        val sortedByNewest = overlappingClusters.sortedByDescending { it.startTimeEpochMillis }
        assertFalse("Pair #1 should have no conflict", sortedByNewest[0].conflict.hasConflict)
        assertFalse("Pair #2 should have no conflict", sortedByNewest[1].conflict.hasConflict)
        assertTrue("Pair #3 should have pack weight mismatch", sortedByNewest[2].conflict.packWeightMismatch)
        assertTrue("Pair #3 should have terrain mismatch", sortedByNewest[2].conflict.terrainMismatch)

        val displayItems = WorkoutUnionMerger.buildHistoryDisplayItems(workouts)
        val stacks = displayItems.filterIsInstance<HistoryDisplayItem.MergedStack>()
        assertEquals("Only Pair #1 (SENT_MERGED) should start stacked", 1, stacks.size)
        assertEquals("Stacked merged pair should be at the very front of History", displayItems.first(), stacks.first())
        assertEquals(2, stacks.first().memberWorkouts.size)
        assertTrue(
            "Tighter-FOM phone recording should be primary GPS",
            stacks.first().memberWorkouts.first().id.contains("overlap-merged-phone"),
        )
    }
}
