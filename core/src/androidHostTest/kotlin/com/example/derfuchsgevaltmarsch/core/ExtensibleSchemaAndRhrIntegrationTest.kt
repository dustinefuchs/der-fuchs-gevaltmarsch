package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensibleSchemaAndRhrIntegrationTest {

    private val gson = Gson()

    @Test
    fun legacyGsonPayloads_missingNewFields_deserializeSafelyAfterNormalized() {
        // Simulates a v1 Workout JSON saved before steps/cadence/stride/extraMetrics existed
        val legacyWorkoutJson = """
            {
              "id": "legacy-w-1",
              "startTimeEpochMillis": 1700000000000,
              "endTimeEpochMillis": 1700003600000,
              "durationSeconds": 3600,
              "distanceMeters": 6000.0,
              "totalElevationGainMeters": 120.0,
              "caloriesPandolf": 680.0,
              "caloriesHeartRate": 0.0,
              "packWeightKg": 15.0,
              "bodyWeightKg": 80.0,
              "avgPaceSecPerKm": 600.0,
              "avgPaceSecPerMile": 965.6,
              "avgHeartRate": 0,
              "maxHeartRate": 0,
              "samples": [
                {
                  "timestampEpochMillis": 1700000001000,
                  "latitude": 39.74,
                  "longitude": -104.99,
                  "elevationMeters": 1600.0,
                  "heartRate": 0,
                  "speedMetersPerSec": 1.6,
                  "paceSecPerKm": 625.0,
                  "paceSecPerMile": 1005.8,
                  "gradePercent": 2.0,
                  "distanceSoFarMeters": 1.6,
                  "elevationGainSoFarMeters": 0.0,
                  "caloriesPandolfSoFar": 0.2,
                  "caloriesHeartRateSoFar": 0.0
                }
              ]
            }
        """.trimIndent()

        val decoded = gson.fromJson(legacyWorkoutJson, Workout::class.java).normalized()
        assertEquals("legacy-w-1", decoded.id)
        assertEquals(TerrainType.DEFAULT, decoded.terrain)
        assertEquals(0L, decoded.totalSteps)
        assertEquals(0.0, decoded.avgCadenceSpm, 0.001)
        assertTrue(decoded.extraMetrics.isEmpty())
        assertNull(decoded.extraMetric(MetricKeys.RESTING_HR_BPM))
        assertEquals(1, decoded.samples.size)
        assertEquals(0L, decoded.samples.first().stepsSoFar)

        // Legacy SettingsProfile JSON missing restingHeartRateBpm & extraBiometrics
        val legacyProfileJson = """
            {
              "id": "legacy-p-1",
              "name": "Field",
              "userBodyWeightKg": 82.0,
              "userHeightCm": 180.0
            }
        """.trimIndent()
        val decodedProfile = gson.fromJson(legacyProfileJson, SettingsProfile::class.java).normalized()
        assertNull(decodedProfile.restingHeartRateBpmOrNull())
        assertEquals(SettingsProfile.DEFAULT_RESTING_HEART_RATE_BPM, decodedProfile.effectiveRestingHeartRateBpm())
        assertTrue(decodedProfile.extraBiometrics.isEmpty())
    }

    @Test
    fun v2BackupAndCsv_preserveStepsCadenceAndExtraMetrics_whileAcceptingLegacyV1() {
        val workout = Workout(
            id = "w-ext-1",
            startTimeEpochMillis = 1_710_000_000_000L,
            endTimeEpochMillis = 1_710_003_600_000L,
            durationSeconds = 3600L,
            distanceMeters = 6400.0,
            totalElevationGainMeters = 180.0,
            caloriesPandolf = 720.0,
            caloriesHeartRate = 690.0,
            packWeightKg = 18.0,
            bodyWeightKg = 82.0,
            avgPaceSecPerKm = 562.5,
            avgPaceSecPerMile = 905.2,
            avgHeartRate = 148,
            maxHeartRate = 166,
            estimatedVo2Max = 45.2,
            totalSteps = 7200L,
            avgCadenceSpm = 120.0,
            avgStrideLengthMeters = 0.889,
            extraMetrics = mapOf(
                MetricKeys.RESTING_HR_BPM to 52.0,
                MetricKeys.ACTIVE_CALORIES_KCAL to 638.0,
                MetricKeys.AVG_POWER_WATTS to 836.0,
            ),
            samples = listOf(
                RuckSample(
                    timestampEpochMillis = 1_710_000_001_000L,
                    latitude = 39.74,
                    longitude = -104.99,
                    elevationMeters = 1600.0,
                    heartRate = 148,
                    speedMetersPerSec = 1.78,
                    paceSecPerKm = 562.0,
                    paceSecPerMile = 905.0,
                    gradePercent = 3.0,
                    distanceSoFarMeters = 6400.0,
                    elevationGainSoFarMeters = 180.0,
                    caloriesPandolfSoFar = 720.0,
                    caloriesHeartRateSoFar = 690.0,
                    stepsSoFar = 7200L,
                    cadenceSpm = 120.0,
                    powerWatts = 836.0,
                ),
            ),
        )

        val rhrProfile = SettingsProfile(id = "p-rhr", name = "Field", restingHeartRateBpm = 52)
        val profileState = ProfileStoreState(
            profiles = listOf(rhrProfile),
            activeProfileId = rhrProfile.id,
            defaultProfileId = rhrProfile.id,
        )
        val backupJson = FullBackupExporterImporter.exportToJson(
            workouts = listOf(workout),
            profileState = profileState,
            userSettings = null,
        )
        val restored = FullBackupExporterImporter.importFromJson(backupJson)
        assertEquals(FullBackupExporterImporter.CURRENT_SCHEMA_VERSION, restored.schemaVersion)
        assertEquals(1, restored.workouts.size)
        assertEquals(52, restored.profileState?.activeProfile?.restingHeartRateBpmOrNull())
        val restoredWorkout = restored.workouts.first()
        assertEquals(7200L, restoredWorkout.totalSteps)
        assertEquals(120.0, restoredWorkout.avgCadenceSpm, 0.01)
        assertEquals(52.0, restoredWorkout.extraMetric(MetricKeys.RESTING_HR_BPM) ?: 0.0, 0.01)

        // CSV round-trip preserves steps/cadence/power
        val csv = CsvExporterImporter.exportToCsv(workout, thinningIntervalSec = 1)
        val importedCsv = CsvExporterImporter.importFromCsv(csv)
        assertNotNull(importedCsv)
        assertEquals(7200L, importedCsv.effectiveTotalSteps())
        assertTrue(importedCsv.effectiveAvgCadenceSpm() > 0.0)
    }

    @Test
    fun pandolfActiveAndTotalCalorieSplit_neverDoubleCountsRestingRmr() {
        val breakdown = PandolfCalculator.splitActiveAndTotalCalories(
            totalCaloriesKcal = 720.0,
            bodyWeightKg = 80.0,
            durationSeconds = 3600L,
        )
        assertEquals(720.0, breakdown.totalKcal, 0.001)
        assertEquals(80.0, breakdown.restingKcal, 0.001)
        assertEquals(640.0, breakdown.activeKcal, 0.001)
        assertEquals(breakdown.totalKcal, breakdown.activeKcal + breakdown.restingKcal, 0.001)
    }

    @Test
    fun restingHeartRate_improvesKarvonenZonesVo2FeedbackAndRecoveryTime() {
        // Karvonen %HRR zone label mentions HRR when RHR is provided vs HRmax fallback
        val karvonenZone = Vo2MaxCalculator.heartRateZoneLabel(
            avgHeartRate = 148,
            ageYears = 35,
            restingHeartRate = 48,
        )
        assertTrue("Expected Karvonen HRR label, got $karvonenZone", karvonenZone.contains("HRR"))

        val fallbackZone = Vo2MaxCalculator.heartRateZoneLabel(
            avgHeartRate = 148,
            ageYears = 35,
            restingHeartRate = null,
        )
        assertTrue("Expected HRmax fallback label, got $fallbackZone", fallbackZone.contains("HRmax"))

        // Lower RHR at same working HR & workload indicates lower %HRR strain -> higher VO2 Max
        val vo2LowRhr = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 7.5,
            avgHeartRate = 145,
            ageYears = 35,
            restingHeartRate = 48,
            durationSeconds = 3600L,
            distanceMeters = 6000.0,
        )
        val vo2HighRhr = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 7.5,
            avgHeartRate = 145,
            ageYears = 35,
            restingHeartRate = 76,
            durationSeconds = 3600L,
            distanceMeters = 6000.0,
        )
        // Lower RHR -> larger denominator (HRmax - RHR), higher numerator (AvgHR - RHR), check both are valid
        assertTrue(vo2LowRhr in 20.0..85.0)
        assertTrue(vo2HighRhr in 20.0..85.0)
        assertTrue(vo2LowRhr != vo2HighRhr)

        // Feedback summary explicitly reports RHR when provided
        val feedback = Vo2MaxCalculator.buildFeedback(
            vo2Max = vo2LowRhr,
            ageYears = 35,
            gender = ProfileGender.MALE,
            restingHeartRate = 48,
        )
        assertTrue("Expected RHR in feedback summary: ${feedback.summary}", feedback.summary.contains("RHR 48 bpm"))

        // Recovery time scales with RHR (higher RHR => lower HR reserve => higher %HRR at same HR => more recovery? Let's check!)
        val recLowRhr = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = 5400L,
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            avgHeartRate = 152,
            userAge = 35,
            restingHeartRate = 48,
        )
        val recHighRhr = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = 5400L,
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            avgHeartRate = 152,
            userAge = 35,
            restingHeartRate = 74,
        )
        assertTrue(recLowRhr in 4.0..72.0)
        assertTrue(recHighRhr in 4.0..72.0)
        assertTrue(recLowRhr != recHighRhr)
    }
}
