package com.example.derfuchsgevaltmarsch

import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.ui.ProgressionMetricKey
import com.example.derfuchsgevaltmarsch.ui.ProgressionSeriesBuilder
import com.example.derfuchsgevaltmarsch.ui.ProgressionTimeframe
import com.example.derfuchsgevaltmarsch.ui.formatMatrixButtonValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionSeriesBuilderTest {

    private val dayMs = 86_400_000L
    private val nowMs = 1_800_000_000_000L

    private fun workout(
        id: String,
        daysAgo: Long,
        distanceMeters: Double = 5000.0,
        elevationGainMeters: Double = 120.0,
        caloriesPandolf: Double = 600.0,
        packWeightKg: Double = 15.0,
        bodyWeightKg: Double = 80.0,
        durationSeconds: Long = 3600L,
        avgHeartRate: Int = 140,
    ): Workout {
        val startMs = nowMs - (daysAgo * dayMs)
        return Workout(
            id = id,
            startTimeEpochMillis = startMs,
            endTimeEpochMillis = startMs + durationSeconds * 1000L,
            durationSeconds = durationSeconds,
            distanceMeters = distanceMeters,
            totalElevationGainMeters = elevationGainMeters,
            caloriesPandolf = caloriesPandolf,
            caloriesHeartRate = if (avgHeartRate > 0) caloriesPandolf * 0.95 else 0.0,
            packWeightKg = packWeightKg,
            bodyWeightKg = bodyWeightKg,
            avgPaceSecPerKm = 560.0,
            avgPaceSecPerMile = 900.0,
            avgHeartRate = avgHeartRate,
            maxHeartRate = if (avgHeartRate > 0) avgHeartRate + 18 else 0,
            sweatLossMl = 800.0,
            estimatedVo2Max = if (avgHeartRate > 0) 44.0 else 0.0,
            terrain = TerrainType.DIRT_ROAD,
        )
    }

    @Test
    fun filterWorkouts_respectsWeeklyMonthlyYearlyAndAllWindows_inChronologicalOrder() {
        // Deliberately unsorted input
        val workouts = listOf(
            workout(id = "d90", daysAgo = 90),
            workout(id = "d2", daysAgo = 2),
            workout(id = "d500", daysAgo = 500),
            workout(id = "d15", daysAgo = 15),
        )

        val weekly = ProgressionSeriesBuilder.filterWorkouts(workouts, ProgressionTimeframe.WEEKLY, nowMs)
        assertEquals(listOf("d2"), weekly.map { it.id })

        val monthly = ProgressionSeriesBuilder.filterWorkouts(workouts, ProgressionTimeframe.MONTHLY, nowMs)
        assertEquals(listOf("d15", "d2"), monthly.map { it.id })

        val yearly = ProgressionSeriesBuilder.filterWorkouts(workouts, ProgressionTimeframe.YEARLY, nowMs)
        assertEquals(listOf("d90", "d15", "d2"), yearly.map { it.id })

        val all = ProgressionSeriesBuilder.filterWorkouts(workouts, ProgressionTimeframe.ALL, nowMs)
        assertEquals(listOf("d500", "d90", "d15", "d2"), all.map { it.id })
    }

    @Test
    fun buildChartData_normalizesEachMetricRelativeToPeriodPeak() {
        val workouts = listOf(
            workout(
                id = "w1",
                daysAgo = 20,
                distanceMeters = 5000.0,
                elevationGainMeters = 100.0,
                caloriesPandolf = 500.0,
                packWeightKg = 10.0,
                avgHeartRate = 120,
            ),
            workout(
                id = "w2",
                daysAgo = 10,
                distanceMeters = 10000.0,
                elevationGainMeters = 200.0,
                caloriesPandolf = 1000.0,
                packWeightKg = 20.0,
                avgHeartRate = 160,
            ),
            workout(
                id = "w3",
                daysAgo = 0,
                distanceMeters = 7500.0,
                elevationGainMeters = 50.0,
                caloriesPandolf = 750.0,
                packWeightKg = 15.0,
                avgHeartRate = 140,
            ),
        )

        val data = ProgressionSeriesBuilder.buildChartData(workouts, ProgressionTimeframe.MONTHLY, nowMs)

        assertEquals(3, data.filteredWorkouts.size)
        assertEquals(22500.0, data.totalDistanceMeters, 0.01)
        assertEquals(350.0, data.totalElevationGainMeters, 0.01)
        assertEquals(2250.0, data.totalCaloriesPandolf, 0.01)

        val distSeries = data.series.first { it.key == ProgressionMetricKey.DISTANCE }
        assertEquals(10000.0, distSeries.peakRawValue, 0.01)
        assertEquals(0.0f, distSeries.points[0].xFraction, 0.001f)
        assertEquals(0.5f, distSeries.points[1].xFraction, 0.001f)
        assertEquals(1.0f, distSeries.points[2].xFraction, 0.001f)
        assertEquals(0.5f, distSeries.points[0].normalizedY, 0.001f)
        assertEquals(1.0f, distSeries.points[1].normalizedY, 0.001f)
        assertEquals(0.75f, distSeries.points[2].normalizedY, 0.001f)

        val elevSeries = data.series.first { it.key == ProgressionMetricKey.ELEVATION }
        assertEquals(200.0, elevSeries.peakRawValue, 0.01)
        assertEquals(0.5f, elevSeries.points[0].normalizedY, 0.001f)
        assertEquals(1.0f, elevSeries.points[1].normalizedY, 0.001f)
        assertEquals(0.25f, elevSeries.points[2].normalizedY, 0.001f)

        val hrSeries = data.series.first { it.key == ProgressionMetricKey.AVG_HR }
        assertEquals(160.0, hrSeries.peakRawValue, 0.01)
        assertEquals(0.75f, hrSeries.points[0].normalizedY, 0.001f)
        assertEquals(1.0f, hrSeries.points[1].normalizedY, 0.001f)
        assertEquals(0.875f, hrSeries.points[2].normalizedY, 0.001f)
    }

    @Test
    fun buildChartData_mixedHrAndPhoneOnlyWorkouts_skipsZeroHrPoints() {
        val workouts = listOf(
            workout(id = "hr1", daysAgo = 10, avgHeartRate = 130),
            workout(id = "noHr", daysAgo = 5, avgHeartRate = 0),
            workout(id = "hr2", daysAgo = 0, avgHeartRate = 160),
        )

        val data = ProgressionSeriesBuilder.buildChartData(workouts, ProgressionTimeframe.MONTHLY, nowMs)
        val hrSeries = data.series.find { it.key == ProgressionMetricKey.AVG_HR }

        assertNotNull(hrSeries)
        assertEquals(2, hrSeries!!.points.size)
        assertTrue(hrSeries.points.all { it.rawValue > 0.0 })
        assertEquals(0.0f, hrSeries.points[0].xFraction, 0.001f)
        assertEquals(1.0f, hrSeries.points[1].xFraction, 0.001f)
    }

    @Test
    fun buildChartData_allPhoneOnlyNoHrWorkouts_omitsAvgHrSeriesCompletely() {
        val workouts = listOf(
            workout(id = "noHr1", daysAgo = 4, avgHeartRate = 0),
            workout(id = "noHr2", daysAgo = 1, avgHeartRate = 0),
        )

        val data = ProgressionSeriesBuilder.buildChartData(workouts, ProgressionTimeframe.WEEKLY, nowMs)

        assertNull(data.series.find { it.key == ProgressionMetricKey.AVG_HR })
        assertEquals(
            setOf(
                ProgressionMetricKey.DISTANCE,
                ProgressionMetricKey.ELEVATION,
                ProgressionMetricKey.ENERGY,
                ProgressionMetricKey.AVG_MET,
                ProgressionMetricKey.PACK_LOAD,
            ),
            data.series.map { it.key }.toSet(),
        )
    }

    @Test
    fun buildChartData_emptyWindow_returnsZeroTotalsAndNoSeries() {
        val workouts = listOf(workout(id = "old", daysAgo = 40))

        val data = ProgressionSeriesBuilder.buildChartData(workouts, ProgressionTimeframe.WEEKLY, nowMs)

        assertTrue(data.filteredWorkouts.isEmpty())
        assertTrue(data.series.isEmpty())
        assertEquals(0.0, data.totalDistanceMeters, 0.01)
        assertNull(data.startTimestampMillis)
        assertNull(data.endTimestampMillis)
    }

    @Test
    fun buildChartData_singleWorkout_centersPointAtHalfXAndPeakY() {
        val workouts = listOf(workout(id = "only", daysAgo = 1, avgHeartRate = 148))

        val data = ProgressionSeriesBuilder.buildChartData(workouts, ProgressionTimeframe.WEEKLY, nowMs)
        // Distance, Elevation, Energy, Avg MET, Pack Load, Avg HR, and HR-gated VO2 Max
        assertEquals(7, data.series.size)
        data.series.forEach { series ->
            assertEquals(1, series.points.size)
            assertEquals(0.5f, series.points.first().xFraction, 0.001f)
            assertEquals(1.0f, series.points.first().normalizedY, 0.001f)
        }
    }

    @Test
    fun buildChartData_withBodyCompositionSamples_tracksWeightBodyFatAndMuscleMassAndDeltas() {
        val workouts = listOf(
            workout(id = "w1", daysAgo = 20, avgHeartRate = 140),
            workout(id = "w2", daysAgo = 0, avgHeartRate = 150),
        )
        val bodySamples = listOf(
            BodyCompositionSample(
                id = "bc1",
                timestampEpochMillis = nowMs - (20 * dayMs),
                weightKg = 84.0,
                bodyFatPercent = 20.0,
                muscleMassPercent = 40.0,
            ),
            BodyCompositionSample(
                id = "bc2",
                timestampEpochMillis = nowMs - (10 * dayMs),
                weightKg = 82.0,
                bodyFatPercent = 18.5,
                muscleMassPercent = 42.0,
            ),
            BodyCompositionSample(
                id = "bc3",
                timestampEpochMillis = nowMs,
                weightKg = 80.0,
                bodyFatPercent = 17.0,
                muscleMassPercent = 44.0,
            ),
        )

        val data = ProgressionSeriesBuilder.buildChartData(
            workouts = workouts,
            timeframe = ProgressionTimeframe.MONTHLY,
            nowEpochMillis = nowMs,
            bodyCompositionSamples = bodySamples,
        )

        assertTrue(data.hasAnyBodyStats)
        assertEquals(80.0, data.latestWeightKg!!, 0.01)
        assertEquals(-4.0, data.weightDeltaKg!!, 0.01)
        assertEquals(17.0, data.latestBodyFatPercent!!, 0.01)
        assertEquals(-3.0, data.bodyFatDeltaPercent!!, 0.01)
        assertEquals(44.0, data.latestMuscleMassPercent!!, 0.01)
        assertEquals(4.0, data.muscleMassDeltaPercent!!, 0.01)

        val weightSeries = data.series.first { it.key == ProgressionMetricKey.BODY_WEIGHT }
        assertEquals(84.0, weightSeries.peakRawValue, 0.01)
        assertEquals(1.0f, weightSeries.points.first().normalizedY, 0.001f)
        assertEquals(80f / 84f, weightSeries.points.last().normalizedY, 0.001f)

        val fatSeries = data.series.first { it.key == ProgressionMetricKey.BODY_FAT }
        assertEquals(20.0, fatSeries.peakRawValue, 0.01)
        assertEquals(0.85f, fatSeries.points.last().normalizedY, 0.001f)

        val muscleSeries = data.series.first { it.key == ProgressionMetricKey.MUSCLE_MASS }
        assertEquals(44.0, muscleSeries.peakRawValue, 0.01)
        assertEquals(1.0f, muscleSeries.points.last().normalizedY, 0.001f)
    }

    @Test
    fun buildChartData_bodyStatsWithoutWorkouts_stillRendersBodyCurves() {
        val bodySamples = listOf(
            BodyCompositionSample(
                id = "bc1",
                timestampEpochMillis = nowMs - (4 * dayMs),
                weightKg = 82.0,
                bodyFatPercent = 18.0,
                muscleMassPercent = 43.0,
            ),
            BodyCompositionSample(
                id = "bc2",
                timestampEpochMillis = nowMs - (1 * dayMs),
                weightKg = 81.5,
                bodyFatPercent = 17.6,
                muscleMassPercent = 43.5,
            ),
        )

        val data = ProgressionSeriesBuilder.buildChartData(
            workouts = emptyList(),
            timeframe = ProgressionTimeframe.WEEKLY,
            nowEpochMillis = nowMs,
            bodyCompositionSamples = bodySamples,
        )

        assertTrue(data.hasAnyTimelineData)
        assertEquals(
            setOf(
                ProgressionMetricKey.BODY_WEIGHT,
                ProgressionMetricKey.BODY_FAT,
                ProgressionMetricKey.MUSCLE_MASS,
            ),
            data.series.map { it.key }.toSet(),
        )
    }

    @Test
    fun findNearestRuckIndex_andMatrixFormatting_switchBetweenPeriodSumAndSelectedRuck() {
        val workouts = listOf(
            workout(
                id = "ruck-hr",
                daysAgo = 10,
                distanceMeters = 5000.0,
                elevationGainMeters = 120.0,
                caloriesPandolf = 600.0,
                packWeightKg = 14.0,
                avgHeartRate = 146,
            ),
            workout(
                id = "ruck-nohr",
                daysAgo = 0,
                distanceMeters = 8000.0,
                elevationGainMeters = 200.0,
                caloriesPandolf = 950.0,
                packWeightKg = 18.0,
                avgHeartRate = 0,
            ),
        )
        val bodySamples = listOf(
            BodyCompositionSample(
                id = "bc-1",
                timestampEpochMillis = nowMs - (10 * dayMs) + 3_600_000L,
                weightKg = 84.0,
                bodyFatPercent = 19.2,
                muscleMassPercent = 41.5,
            ),
            BodyCompositionSample(
                id = "bc-2",
                timestampEpochMillis = nowMs - 3_600_000L,
                weightKg = 82.0,
                bodyFatPercent = null, // Mixed missing BF%
                muscleMassPercent = null, // Mixed missing Muscle%
            ),
        )

        val data = ProgressionSeriesBuilder.buildChartData(
            workouts = workouts,
            timeframe = ProgressionTimeframe.MONTHLY,
            nowEpochMillis = nowMs,
            bodyCompositionSamples = bodySamples,
        )

        assertEquals(2, data.ruckAnchors.size)
        assertEquals(0, ProgressionSeriesBuilder.findNearestRuckIndex(data.ruckAnchors, 0.1f))
        assertEquals(1, ProgressionSeriesBuilder.findNearestRuckIndex(data.ruckAnchors, 0.9f))

        val units = UnitPreferences.Metric

        // Period sum mode (selectedAnchor == null)
        assertEquals("13.00 km", formatMatrixButtonValue(ProgressionMetricKey.DISTANCE, data, null, units))
        assertEquals("320 m", formatMatrixButtonValue(ProgressionMetricKey.ELEVATION, data, null, units))
        assertEquals("1550 kcal", formatMatrixButtonValue(ProgressionMetricKey.ENERGY, data, null, units))
        assertEquals("146 bpm", formatMatrixButtonValue(ProgressionMetricKey.AVG_HR, data, null, units))
        assertEquals("82.0 kg", formatMatrixButtonValue(ProgressionMetricKey.BODY_WEIGHT, data, null, units))

        // Selected single ruck #0 (with HR + full body stats)
        val anchor0 = data.ruckAnchors[0]
        assertEquals("5.00 km", formatMatrixButtonValue(ProgressionMetricKey.DISTANCE, data, anchor0, units))
        assertEquals("120 m", formatMatrixButtonValue(ProgressionMetricKey.ELEVATION, data, anchor0, units))
        assertEquals("600 kcal", formatMatrixButtonValue(ProgressionMetricKey.ENERGY, data, anchor0, units))
        assertEquals("146 bpm", formatMatrixButtonValue(ProgressionMetricKey.AVG_HR, data, anchor0, units))
        assertEquals("84.0 kg", formatMatrixButtonValue(ProgressionMetricKey.BODY_WEIGHT, data, anchor0, units))
        assertEquals("19.2%", formatMatrixButtonValue(ProgressionMetricKey.BODY_FAT, data, anchor0, units))
        assertEquals("41.5%", formatMatrixButtonValue(ProgressionMetricKey.MUSCLE_MASS, data, anchor0, units))

        // Selected single ruck #1 (phone-only no HR + weight-only weigh-in)
        val anchor1 = data.ruckAnchors[1]
        assertEquals("8.00 km", formatMatrixButtonValue(ProgressionMetricKey.DISTANCE, data, anchor1, units))
        assertEquals("No HR", formatMatrixButtonValue(ProgressionMetricKey.AVG_HR, data, anchor1, units))
        assertEquals("No HR", formatMatrixButtonValue(ProgressionMetricKey.VO2_MAX, data, anchor1, units))
        assertEquals("82.0 kg", formatMatrixButtonValue(ProgressionMetricKey.BODY_WEIGHT, data, anchor1, units))
        assertEquals("--", formatMatrixButtonValue(ProgressionMetricKey.BODY_FAT, data, anchor1, units))
        assertEquals("--", formatMatrixButtonValue(ProgressionMetricKey.MUSCLE_MASS, data, anchor1, units))
    }

    @Test
    fun matrix3x4_populatesStepsCadenceAndStrictlyHrGatedVo2Max() {
        val wHr = workout(
            id = "ruck-hr-steps",
            daysAgo = 5,
            distanceMeters = 6000.0,
            elevationGainMeters = 140.0,
            caloriesPandolf = 700.0,
            packWeightKg = 16.0,
            avgHeartRate = 148,
        ).copy(
            totalSteps = 7500L,
            avgCadenceSpm = 118.0,
            avgStrideLengthMeters = 0.80,
            estimatedVo2Max = 44.5,
        )
        val wNoHr = workout(
            id = "ruck-nohr-steps",
            daysAgo = 1,
            distanceMeters = 5000.0,
            elevationGainMeters = 90.0,
            caloriesPandolf = 560.0,
            packWeightKg = 14.0,
            avgHeartRate = 0,
        ).copy(
            totalSteps = 6200L,
            avgCadenceSpm = 114.0,
            avgStrideLengthMeters = 0.806,
            estimatedVo2Max = 49.0, // Should STILL be strictly gated out because avgHeartRate == 0!
        )

        val data = ProgressionSeriesBuilder.buildChartData(
            workouts = listOf(wHr, wNoHr),
            timeframe = ProgressionTimeframe.MONTHLY,
            nowEpochMillis = nowMs,
        )

        assertEquals(13_700L, data.totalSteps)
        assertEquals(116.0, data.averageCadenceSpm ?: 0.0, 0.01)
        assertTrue("HR workout must produce VO2 Max", (data.averageVo2Max ?: 0.0) in 20.0..85.0)
        assertEquals(1, data.series.first { it.key == ProgressionMetricKey.VO2_MAX }.points.size)
        assertEquals(2, data.series.first { it.key == ProgressionMetricKey.STEPS }.points.size)
        assertEquals(2, data.series.first { it.key == ProgressionMetricKey.CADENCE }.points.size)

        val units = UnitPreferences.Metric
        assertEquals("13.7k", formatMatrixButtonValue(ProgressionMetricKey.STEPS, data, null, units))
        assertEquals("116 spm", formatMatrixButtonValue(ProgressionMetricKey.CADENCE, data, null, units))
        assertEquals("No HR", formatMatrixButtonValue(ProgressionMetricKey.VO2_MAX, data, data.ruckAnchors[1], units))
        assertEquals("7,500", formatMatrixButtonValue(ProgressionMetricKey.STEPS, data, data.ruckAnchors[0], units))
        assertEquals("118 spm", formatMatrixButtonValue(ProgressionMetricKey.CADENCE, data, data.ruckAnchors[0], units))
    }
}
