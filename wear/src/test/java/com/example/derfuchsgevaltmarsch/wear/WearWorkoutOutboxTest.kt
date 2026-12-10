package com.example.derfuchsgevaltmarsch.wear

import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.wear.sync.WearWorkoutOutbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WearWorkoutOutboxTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleWorkout(id: String, startMs: Long, distanceMeters: Double = 3200.0): Workout =
        Workout(
            id = id,
            startTimeEpochMillis = startMs,
            endTimeEpochMillis = startMs + 1_800_000L,
            durationSeconds = 1800L,
            distanceMeters = distanceMeters,
            totalElevationGainMeters = 42.0,
            caloriesPandolf = 340.0,
            caloriesHeartRate = 360.0,
            packWeightKg = 14.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 562.5,
            avgPaceSecPerMile = 905.2,
            avgHeartRate = 135,
            maxHeartRate = 152,
            sweatLossMl = 450.0,
            recoveryTimeHours = 12.0,
            terrain = TerrainType.PAVED_ROAD,
            samples = emptyList(),
            splits = emptyList(),
        )

    @Test
    fun workoutsPersistOnDiskUntilExplicitConfirmationAckReceived() {
        val dir = tempFolder.newFolder("outbox")
        val outbox = WearWorkoutOutbox(dir)

        val w2 = sampleWorkout("ruck-2", startMs = 2000L)
        val w1 = sampleWorkout("ruck-1", startMs = 1000L)

        outbox.savePendingWorkout(w2)
        outbox.savePendingWorkout(w1)

        assertEquals(2, outbox.pendingCount())
        assertEquals(listOf("ruck-1", "ruck-2"), outbox.listPendingWorkouts().map { it.id })

        // Re-opening outbox after process restart still contains both unconfirmed workouts
        val reopened = WearWorkoutOutbox(dir)
        assertEquals(2, reopened.pendingCount())
        assertEquals(listOf("ruck-1", "ruck-2"), reopened.listPendingWorkouts().map { it.id })

        // Confirming sync for ruck-1 removes ONLY ruck-1; ruck-2 stays safely stored
        assertTrue(reopened.markConfirmedSynced("ruck-1"))
        assertEquals(1, reopened.pendingCount())
        assertEquals(listOf("ruck-2"), reopened.listPendingWorkouts().map { it.id })

        // Confirming an already-removed or unknown ID returns false cleanly
        assertFalse(reopened.markConfirmedSynced("ruck-1"))
        assertFalse(reopened.markConfirmedSynced("nonexistent-id"))

        // Confirming ruck-2 empties the outbox
        assertTrue(reopened.markConfirmedSynced("ruck-2"))
        assertEquals(0, reopened.pendingCount())
        assertTrue(reopened.listPendingWorkouts().isEmpty())
    }
}
