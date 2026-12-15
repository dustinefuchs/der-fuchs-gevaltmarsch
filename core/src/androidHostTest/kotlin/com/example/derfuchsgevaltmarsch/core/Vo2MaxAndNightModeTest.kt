package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Vo2MaxAndNightModeTest {

    @Test
    fun higherWorkAtSameHeartRateProducesHigherVo2Max() {
        val lighterEffort = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 6.0,
            avgHeartRate = 145,
            ageYears = 30,
            restingHeartRate = 60,
            durationSeconds = 2400L,
            distanceMeters = 4000.0,
        )
        val heavierEffort = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 8.5,
            avgHeartRate = 145,
            ageYears = 30,
            restingHeartRate = 60,
            durationSeconds = 2400L,
            distanceMeters = 4000.0,
        )

        assertTrue("Expected heavier MET work at same HR to yield higher VO2 max", heavierEffort > lighterEffort)
        assertTrue("Expected physiological range", lighterEffort in 25.0..65.0)
        assertTrue("Expected physiological range", heavierEffort in 35.0..75.0)
    }

    @Test
    fun lowerHeartRateAtSameWorkloadProducesHigherVo2Max() {
        val fitterAthlete = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 7.5,
            avgHeartRate = 132,
            ageYears = 32,
            restingHeartRate = 58,
            durationSeconds = 3000L,
            distanceMeters = 5000.0,
        )
        val lessFitAthlete = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 7.5,
            avgHeartRate = 165,
            ageYears = 32,
            restingHeartRate = 58,
            durationSeconds = 3000L,
            distanceMeters = 5000.0,
        )

        assertTrue("Expected lower HR for same workload to yield higher VO2 max", fitterAthlete > lessFitAthlete)
    }

    @Test
    fun guardrailsReturnZeroWhenInsufficientData() {
        assertEquals(0.0, Vo2MaxCalculator.estimateVo2Max(avgMet = 7.0, avgHeartRate = 0), 1e-6)
        assertEquals(0.0, Vo2MaxCalculator.estimateVo2Max(avgMet = 7.0, avgHeartRate = 140, durationSeconds = 30L), 1e-6)
        assertEquals(0.0, Vo2MaxCalculator.estimateVo2Max(avgMet = 7.0, avgHeartRate = 140, distanceMeters = 20.0), 1e-6)
        assertEquals(0.0, Vo2MaxCalculator.estimateVo2Max(avgMet = 1.2, avgHeartRate = 140), 1e-6)
    }

    @Test
    fun fitnessCategoryCoversAllTiers() {
        assertEquals("--", Vo2MaxCalculator.fitnessCategory(0.0))
        assertEquals("Developing", Vo2MaxCalculator.fitnessCategory(32.0))
        assertEquals("Fair", Vo2MaxCalculator.fitnessCategory(38.0))
        assertEquals("Good", Vo2MaxCalculator.fitnessCategory(45.0))
        assertEquals("Excellent", Vo2MaxCalculator.fitnessCategory(51.0))
        assertEquals("Superior", Vo2MaxCalculator.fitnessCategory(58.0))
    }

    @Test
    fun testDatasetPopulatesVo2MaxAndCsvRoundTripsIt() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = 1_750_000_000_000L)
        assertEquals(TestRuckDataGenerator.SAMPLE_COUNT, workouts.size)
        workouts.forEach { workout ->
            if (workout.avgHeartRate > 0) {
                assertTrue(
                    "Expected realistic VO2 max for HR workout ${workout.id}, got ${workout.estimatedVo2Max}",
                    workout.estimatedVo2Max in 25.0..85.0,
                )
            } else {
                assertEquals(
                    "Expected zero VO2 max for phone-only no-HR workout ${workout.id}",
                    0.0,
                    workout.estimatedVo2Max,
                    0.0001,
                )
            }
        }

        val sampleWorkout = workouts.first { it.avgHeartRate > 0 }
        val csv = CsvExporterImporter.exportToCsv(sampleWorkout, thinningIntervalSec = 1)
        val reimported = CsvExporterImporter.importFromCsv(csv)
        assertEquals(sampleWorkout.estimatedVo2Max, reimported.estimatedVo2Max, 0.01)
    }

    @Test
    fun nightModePreferenceCyclesAndNormalizesLegacyJson() {
        assertEquals(NightModePreference.LIGHT, NightModePreference.SYSTEM.next())
        assertEquals(NightModePreference.DARK, NightModePreference.LIGHT.next())
        assertEquals(NightModePreference.RED_NIGHT_VISION, NightModePreference.DARK.next())
        assertEquals(NightModePreference.SYSTEM, NightModePreference.RED_NIGHT_VISION.next())

        assertEquals(NightModePreference.RED_NIGHT_VISION, NightModePreference.fromNameOrDefault("red_night_vision"))
        assertEquals(NightModePreference.SYSTEM, NightModePreference.fromNameOrDefault("unknown"))
        assertEquals(NightModePreference.SYSTEM, NightModePreference.fromNameOrDefault(null))

        // Simulate legacy JSON persisted before nightMode field existed
        val legacyJson = """{"profiles":[],"activeProfileId":"metric","defaultProfileId":"metric","updatedAtEpochMillis":123}"""
        val parsed = Gson().fromJson(legacyJson, ProfileStoreState::class.java).normalized()
        assertEquals(NightModePreference.SYSTEM, parsed.nightMode)
    }
}
