package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.core.sync.WorkoutSyncProtocol
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutSyncProtocolTest {

    @Test
    fun gzipEncodeDecodeRoundTripPreservesLargeOneHourRuckAndCompressesHeavily() {
        val startMs = 1_700_000_000_000L
        val samples = List(3600) { idx ->
            RuckSample(
                timestampEpochMillis = startMs + idx * 1000L,
                latitude = 37.7749 + idx * 0.000012,
                longitude = -122.4194 + idx * 0.000009,
                elevationMeters = 45.0 + (idx % 120) * 0.15,
                heartRate = 132 + (idx % 18),
                speedMetersPerSec = 1.68,
                paceSecPerKm = 595.2,
                paceSecPerMile = 957.9,
                gradePercent = 1.5,
                distanceSoFarMeters = idx * 1.68,
                elevationGainSoFarMeters = idx * 0.04,
                caloriesPandolfSoFar = idx * 0.19,
                caloriesHeartRateSoFar = idx * 0.21,
            )
        }
        val workout = Workout(
            id = "ruck-sync-test-1h",
            startTimeEpochMillis = startMs,
            endTimeEpochMillis = startMs + 3_600_000L,
            durationSeconds = 3600L,
            distanceMeters = 6048.0,
            totalElevationGainMeters = 144.0,
            caloriesPandolf = 684.0,
            caloriesHeartRate = 756.0,
            packWeightKg = 20.0,
            bodyWeightKg = 84.0,
            avgPaceSecPerKm = 595.2,
            avgPaceSecPerMile = 957.9,
            avgHeartRate = 140,
            maxHeartRate = 158,
            sweatLossMl = 920.0,
            recoveryTimeHours = 18.0,
            estimatedVo2Max = 47.2,
            terrain = TerrainType.DIRT_ROAD,
            samples = samples,
            splits = emptyList(),
        )

        val rawJsonBytes = WorkoutSyncProtocol.encodeWorkoutJson(workout).toByteArray(Charsets.UTF_8)
        val gzipBytes = WorkoutSyncProtocol.encodeWorkoutGzip(workout)

        // Verify massive compression ratio on 1-hour 1 Hz telemetry
        assertTrue(
            "Expected GZIP (${gzipBytes.size}B) to be < 20% of raw JSON (${rawJsonBytes.size}B)",
            gzipBytes.size < rawJsonBytes.size / 5,
        )

        val decoded = WorkoutSyncProtocol.decodeWorkoutGzip(gzipBytes)
        assertEquals(workout.id, decoded.id)
        assertEquals(workout.durationSeconds, decoded.durationSeconds)
        assertEquals(workout.distanceMeters, decoded.distanceMeters, 0.001)
        assertEquals(workout.terrain, decoded.terrain)
        assertEquals(3600, decoded.samples.size)
        assertEquals(samples.first(), decoded.samples.first())
        assertEquals(samples.last(), decoded.samples.last())
    }

    @Test
    fun syncAndAckPathHelpersMatchPerWorkoutAndLegacyPaths() {
        val id = "abc-123"
        val dataPath = WorkoutSyncProtocol.workoutDataPath(id)
        val ackPath = WorkoutSyncProtocol.workoutAckPath(id)

        assertEquals("/ruck_workout_sync/abc-123", dataPath)
        assertEquals("/ruck_workout_ack/abc-123", ackPath)
        assertTrue(WorkoutSyncProtocol.isWorkoutSyncPath(dataPath))
        assertTrue(WorkoutSyncProtocol.isWorkoutSyncPath("/ruck_workout_sync"))
        assertFalse(WorkoutSyncProtocol.isWorkoutSyncPath("/ruck_workout_ack/abc-123"))

        assertTrue(WorkoutSyncProtocol.isWorkoutAckPath(ackPath))
        assertFalse(WorkoutSyncProtocol.isWorkoutAckPath("/ruck_workout_ack"))
        assertEquals(id, WorkoutSyncProtocol.extractWorkoutIdFromPath(ackPath, WorkoutSyncProtocol.WORKOUT_ACK_PATH_PREFIX))
        assertNull(WorkoutSyncProtocol.extractWorkoutIdFromPath("/other/abc-123", WorkoutSyncProtocol.WORKOUT_ACK_PATH_PREFIX))
    }

    @Test
    fun legacyProfileStateJsonDefaultsPaceDriftVibrationToEnabled() {
        val legacyJson = """
            {
              "profiles": [],
              "activeProfileId": "ruck_hybrid",
              "defaultProfileId": "ruck_hybrid",
              "updatedAtEpochMillis": 1000
            }
        """.trimIndent()

        val parsed = Gson().fromJson(legacyJson, ProfileStoreState::class.java).normalized()
        assertFalse(parsed.disablePaceDriftVibration)
        assertTrue(parsed.isPaceDriftVibrationEnabled)
        assertFalse(parsed.disableAutoPause)
        assertTrue(parsed.isAutoPauseEnabled)

        val disabled = parsed.copy(disablePaceDriftVibration = true, disableAutoPause = true)
        assertFalse(disabled.isPaceDriftVibrationEnabled)
        assertFalse(disabled.isAutoPauseEnabled)

        val roundTripped = Gson().fromJson(Gson().toJson(disabled), ProfileStoreState::class.java).normalized()
        assertTrue(roundTripped.disableAutoPause)
        assertFalse(roundTripped.isAutoPauseEnabled)
    }
}
