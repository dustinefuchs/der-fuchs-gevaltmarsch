package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CsvExporterImporterTest {

    @Test
    fun testCsvExportAndImportRoundtrip() {
        val startTime = System.currentTimeMillis()
        val samples = listOf(
            RuckSample(
                timestampEpochMillis = startTime,
                latitude = 37.7749,
                longitude = -122.4194,
                elevationMeters = 50.0,
                heartRate = 120,
                speedMetersPerSec = 1.34,
                paceSecPerKm = 746.0,
                paceSecPerMile = 1200.0,
                gradePercent = 1.0,
                distanceSoFarMeters = 0.0,
                elevationGainSoFarMeters = 0.0,
                caloriesPandolfSoFar = 0.0,
                caloriesHeartRateSoFar = 0.0
            ),
            RuckSample(
                timestampEpochMillis = startTime + 10000,
                latitude = 37.7750,
                longitude = -122.4195,
                elevationMeters = 52.0,
                heartRate = 125,
                speedMetersPerSec = 1.34,
                paceSecPerKm = 746.0,
                paceSecPerMile = 1200.0,
                gradePercent = 1.5,
                distanceSoFarMeters = 13.4,
                elevationGainSoFarMeters = 2.0,
                caloriesPandolfSoFar = 1.2,
                caloriesHeartRateSoFar = 1.1
            )
        )

        val originalWorkout = Workout(
            id = "test-uuid-123",
            startTimeEpochMillis = startTime,
            endTimeEpochMillis = startTime + 10000,
            durationSeconds = 10,
            distanceMeters = 13.4,
            totalElevationGainMeters = 2.0,
            caloriesPandolf = 1.2,
            caloriesHeartRate = 1.1,
            packWeightKg = 15.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 746.0,
            avgPaceSecPerMile = 1200.0,
            avgHeartRate = 122,
            maxHeartRate = 125,
            samples = samples
        )

        val csvString = CsvExporterImporter.exportToCsv(originalWorkout, thinningIntervalSec = 1)
        assertNotNull(csvString)

        val importedWorkout = CsvExporterImporter.importFromCsv(csvString)
        assertEquals(originalWorkout.id, importedWorkout.id)
        assertEquals(originalWorkout.packWeightKg, importedWorkout.packWeightKg, 0.01)
        assertEquals(originalWorkout.bodyWeightKg, importedWorkout.bodyWeightKg, 0.01)
        assertEquals(2, importedWorkout.samples.size)
        assertEquals(13.4, importedWorkout.distanceMeters, 0.1)
    }

    @Test
    fun testExportAllWorkoutsToCsv_ordersNewestFirstAndPreservesZeroHrAndEscaping() {
        val older = Workout(
            id = "older,id\"1",
            startTimeEpochMillis = 1_700_000_000_000L,
            endTimeEpochMillis = 1_700_003_600_000L,
            durationSeconds = 3600,
            distanceMeters = 5000.0,
            totalElevationGainMeters = 120.0,
            caloriesPandolf = 520.5,
            caloriesHeartRate = 0.0,
            packWeightKg = 15.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 720.0,
            avgPaceSecPerMile = 1158.7,
            avgHeartRate = 0,
            maxHeartRate = 0,
            estimatedVo2Max = 0.0,
            sweatLossMl = 650.0,
            recoveryTimeHours = 12.5,
        )
        val newer = Workout(
            id = "newer-id-2",
            startTimeEpochMillis = 1_700_100_000_000L,
            endTimeEpochMillis = 1_700_101_800_000L,
            durationSeconds = 1800,
            distanceMeters = 3218.688,
            totalElevationGainMeters = 50.0,
            caloriesPandolf = 310.0,
            caloriesHeartRate = 295.0,
            packWeightKg = 20.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 559.2,
            avgPaceSecPerMile = 900.0,
            avgHeartRate = 138,
            maxHeartRate = 156,
            estimatedVo2Max = 48.25,
            sweatLossMl = 410.0,
            recoveryTimeHours = 8.0,
        )

        val csv = CsvExporterImporter.exportAllWorkoutsToCsv(listOf(older, newer))
        val lines = csv.trim().lines()
        assertEquals(3, lines.size)

        val headerCols = lines[0].split(",")
        assertEquals(27, headerCols.size)
        assertEquals("workout_id", headerCols.first())
        assertEquals("avg_stride_m", headerCols.last())

        // Row 1 should be the newer workout
        val newerCols = lines[1].split(",")
        assertEquals(27, newerCols.size)
        assertEquals("newer-id-2", newerCols[0])
        assertEquals("1800", newerCols[3])
        assertEquals("2.000", newerCols[5]) // 3218.688 m == 2.000 mi
        assertEquals("138", newerCols[15])
        assertEquals("156", newerCols[16])

        // Row 2 should be the older workout with CSV-escaped ID and truthful 0 HR
        assert(lines[2].startsWith("\"older,id\"\"1\","))
        assert(lines[2].contains(",0,0,520.5,0.0,"))
    }

    @Test
    fun testDefaultFileNamesAreSanitized() {
        val allName = CsvExporterImporter.defaultAllWorkoutsCsvFileName(1_700_000_000_000L)
        assert(allName.startsWith("der_fuchs_all_rucks_"))
        assert(allName.endsWith(".csv"))

        val workout = Workout(
            id = "abc-123/456 789",
            startTimeEpochMillis = 1_700_000_000_000L,
            endTimeEpochMillis = 1_700_000_600_000L,
            durationSeconds = 600,
            distanceMeters = 1000.0,
            totalElevationGainMeters = 10.0,
            caloriesPandolf = 100.0,
            caloriesHeartRate = 0.0,
            packWeightKg = 15.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 600.0,
            avgPaceSecPerMile = 965.6,
            avgHeartRate = 0,
            maxHeartRate = 0,
        )
        val gpxName = CsvExporterImporter.defaultSingleWorkoutFileName(workout, ".gpx")
        assert(gpxName.startsWith("ruck_"))
        assert(gpxName.endsWith("_abc12345.gpx"))
    }
}
