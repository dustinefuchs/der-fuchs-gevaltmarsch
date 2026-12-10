package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionMerger
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.TimestampedValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BodyCompositionMergerTest {

    private val baseMs = 1_800_000_000_000L

    @Test
    fun mergeMeasurements_sameWeighInWindow_mergesIntoSingleSnapshotWithMusclePercent() {
        val t0 = baseMs
        val merged = BodyCompositionMerger.mergeMeasurements(
            heightsCm = listOf(TimestampedValue(t0, 180.0)),
            weightsKg = listOf(TimestampedValue(t0 + 10_000L, 80.0)),
            bodyFatPercents = listOf(TimestampedValue(t0 + 20_000L, 18.5)),
            leanBodyMassesKg = listOf(TimestampedValue(t0 + 30_000L, 36.0)),
        )

        assertEquals(1, merged.size)
        val sample = merged.first()
        assertEquals(180.0, sample.heightCm!!, 0.01)
        assertEquals(80.0, sample.weightKg!!, 0.01)
        assertEquals(18.5, sample.bodyFatPercent!!, 0.01)
        assertEquals(36.0, sample.leanBodyMassKg!!, 0.01)
        assertEquals(45.0, sample.effectiveMuscleMassPercent()!!, 0.01)
    }

    @Test
    fun mergeMeasurements_separateLeanMassReading_usesNearestWeightForMusclePercent() {
        val dayMs = 86_400_000L
        val merged = BodyCompositionMerger.mergeMeasurements(
            heightsCm = emptyList(),
            weightsKg = listOf(TimestampedValue(baseMs, 85.0)),
            bodyFatPercents = emptyList(),
            leanBodyMassesKg = listOf(TimestampedValue(baseMs + dayMs, 34.0)),
        )

        assertEquals(2, merged.size)
        assertNull(merged[0].effectiveMuscleMassPercent())
        assertEquals(40.0, merged[1].effectiveMuscleMassPercent()!!, 0.01)
    }

    @Test
    fun mergeMeasurements_noWeightRecords_usesFallbackWeightForMusclePercent() {
        val merged = BodyCompositionMerger.mergeMeasurements(
            heightsCm = emptyList(),
            weightsKg = emptyList(),
            bodyFatPercents = listOf(TimestampedValue(baseMs, 17.0)),
            leanBodyMassesKg = listOf(TimestampedValue(baseMs, 35.0)),
            fallbackWeightKg = 70.0,
        )

        assertEquals(1, merged.size)
        assertEquals(50.0, merged.first().effectiveMuscleMassPercent()!!, 0.01)
    }

    @Test
    fun fullBackupRoundTrip_preservesBodyCompositionSamples() {
        val samples = listOf(
            BodyCompositionSample(
                id = "hc_bc_1",
                timestampEpochMillis = baseMs,
                heightCm = 178.5,
                weightKg = 81.2,
                bodyFatPercent = 17.8,
                leanBodyMassKg = 35.4,
                muscleMassPercent = 43.6,
            ),
        )
        val json = FullBackupExporterImporter.exportToJson(
            workouts = emptyList(),
            profileState = ProfileStoreState.defaultState(),
            bodyCompositionSamples = samples,
        )
        val restored = FullBackupExporterImporter.importFromJson(json)

        assertEquals(1, restored.bodyCompositionSamples.size)
        val restoredSample = restored.bodyCompositionSamples.first()
        assertEquals("hc_bc_1", restoredSample.id)
        assertEquals(178.5, restoredSample.heightCm!!, 0.01)
        assertEquals(81.2, restoredSample.weightKg!!, 0.01)
        assertEquals(17.8, restoredSample.bodyFatPercent!!, 0.01)
        assertNotNull(restoredSample.effectiveMuscleMassPercent())
        assertEquals(43.6, restoredSample.effectiveMuscleMassPercent()!!, 0.01)
    }
}
