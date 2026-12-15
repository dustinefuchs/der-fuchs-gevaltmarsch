package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrainAndMetCalculatorTest {

    @Test
    fun terrainTypesMatchRequiredListAndDefault() {
        val displayNames = TerrainType.entries.map { it.displayName }
        assertEquals(
            listOf(
                "Paved Road",
                "Dirt Road",
                "Light Brush",
                "Heavy Brush",
                "Sand",
                "Mud",
                "Snow",
            ),
            displayNames,
        )
        assertEquals(TerrainType.PAVED_ROAD, TerrainType.DEFAULT)
        assertEquals(1.0, TerrainType.PAVED_ROAD.pandolfFactor, 0.0001)
    }

    @Test
    fun fromNameOrDefaultHandlesNamesDisplayNamesAndFallbacks() {
        assertEquals(TerrainType.HEAVY_BRUSH, TerrainType.fromNameOrDefault("HEAVY_BRUSH"))
        assertEquals(TerrainType.LIGHT_BRUSH, TerrainType.fromNameOrDefault("Light Brush"))
        assertEquals(TerrainType.SNOW, TerrainType.fromNameOrDefault("snow"))
        assertEquals(TerrainType.PAVED_ROAD, TerrainType.fromNameOrDefault(null))
        assertEquals(TerrainType.PAVED_ROAD, TerrainType.fromNameOrDefault(""))
        assertEquals(TerrainType.PAVED_ROAD, TerrainType.fromNameOrDefault("unknown"))
    }

    @Test
    fun metAndCaloriesIncreaseWithHarderTerrain() {
        val bodyKg = 80.0
        val packKg = 15.0
        val speedMps = 1.6 // ~16:46/mi
        val gradePct = 3.0

        val orderedByDifficulty = listOf(
            TerrainType.PAVED_ROAD,
            TerrainType.DIRT_ROAD,
            TerrainType.LIGHT_BRUSH,
            TerrainType.HEAVY_BRUSH,
            TerrainType.MUD,
            TerrainType.SAND,
            TerrainType.SNOW,
        )

        val mets = orderedByDifficulty.map { terrain ->
            PandolfCalculator.calculateMet(
                bodyWeightKg = bodyKg,
                packWeightKg = packKg,
                speedMetersPerSec = speedMps,
                gradePercent = gradePct,
                terrain = terrain,
            )
        }

        for (i in 1 until mets.size) {
            assertTrue(
                "Expected ${orderedByDifficulty[i]} MET (${mets[i]}) > ${orderedByDifficulty[i - 1]} MET (${mets[i - 1]})",
                mets[i] > mets[i - 1],
            )
        }

        // Paved road brisk ruck with 15 kg pack on 3% grade should be roughly 6-9 METs
        assertTrue("Expected paved road ruck MET in realistic range, got ${mets.first()}", mets.first() in 5.0..9.5)
        // Snow with same load/speed/grade should be substantially higher
        assertTrue("Expected snow ruck MET > paved road by > 4 METs", mets.last() - mets.first() > 4.0)
    }

    @Test
    fun instantaneousMetMatchesAverageMetOverConstantHour() {
        val bodyKg = 82.0
        val packKg = 20.0
        val speedMps = 1.5
        val gradePct = 2.0

        TerrainType.entries.forEach { terrain ->
            val instantMet = PandolfCalculator.calculateMet(
                bodyWeightKg = bodyKg,
                packWeightKg = packKg,
                speedMetersPerSec = speedMps,
                gradePercent = gradePct,
                terrain = terrain,
            )
            val hourCalories = PandolfCalculator.calculateSegmentCalories(
                bodyWeightKg = bodyKg,
                packWeightKg = packKg,
                speedMetersPerSec = speedMps,
                gradePercent = gradePct,
                durationSeconds = 3600.0,
                terrain = terrain,
            )
            val avgMet = PandolfCalculator.calculateAverageMet(
                totalCaloriesKcal = hourCalories,
                bodyWeightKg = bodyKg,
                durationSeconds = 3600L,
            )
            assertEquals("MET mismatch for $terrain", instantMet, avgMet, 1e-6)
        }
    }

    @Test
    fun csvRoundTripPreservesTerrain() {
        val workout = TestRuckDataGenerator.generateSampleWorkouts(1_760_000_000_000L)
            .first()
            .copy(terrain = TerrainType.SAND)

        val csv = CsvExporterImporter.exportToCsv(workout, thinningIntervalSec = 15)
        assertTrue(csv.contains("terrain=SAND"))

        val imported = CsvExporterImporter.importFromCsv(csv)
        assertEquals(TerrainType.SAND, imported.terrain)
    }
}
