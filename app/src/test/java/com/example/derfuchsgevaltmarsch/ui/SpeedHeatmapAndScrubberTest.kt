package com.example.derfuchsgevaltmarsch.ui

import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedHeatmapAndScrubberTest {

    private fun sample(
        tsMillis: Long,
        speedMps: Double = 1.5,
        heartRate: Int = 140,
        elevation: Double = 100.0,
    ): RuckSample = RuckSample(
        timestampEpochMillis = tsMillis,
        latitude = 37.7749,
        longitude = -122.4194,
        elevationMeters = elevation,
        heartRate = heartRate,
        speedMetersPerSec = speedMps,
        paceSecPerKm = if (speedMps > 0.1) 1000.0 / speedMps else 0.0,
        paceSecPerMile = if (speedMps > 0.1) 1609.344 / speedMps else 0.0,
        gradePercent = 0.0,
        distanceSoFarMeters = 0.0,
        elevationGainSoFarMeters = 0.0,
        caloriesPandolfSoFar = 0.0,
        caloriesHeartRateSoFar = 0.0,
    )

    @Test
    fun speedHeatmapPaletteMapsSlowMidFastToExpectedThermalStops() {
        val min = 1.0
        val max = 2.0

        assertEquals("#2979FF", SpeedHeatmapPalette.speedToHexColor(1.0, min, max))
        assertEquals("#00E5FF", SpeedHeatmapPalette.speedToHexColor(1.25, min, max))
        assertEquals("#00E676", SpeedHeatmapPalette.speedToHexColor(1.5, min, max))
        assertEquals("#FFD600", SpeedHeatmapPalette.speedToHexColor(1.75, min, max))
        assertEquals("#FF3D00", SpeedHeatmapPalette.speedToHexColor(2.0, min, max))

        // Out-of-bounds speeds clamp cleanly to the end stops
        assertEquals("#2979FF", SpeedHeatmapPalette.speedToHexColor(0.2, min, max))
        assertEquals("#FF3D00", SpeedHeatmapPalette.speedToHexColor(4.5, min, max))
    }

    @Test
    fun computeSpeedBoundsIgnoresZeroesAndExpandsFlatSpeedRange() {
        val varied = listOf(
            sample(0L, speedMps = 0.0),
            sample(1000L, speedMps = 1.2),
            sample(2000L, speedMps = 2.4),
        )
        val (minV, maxV) = SpeedHeatmapPalette.computeSpeedBounds(varied)
        assertEquals(1.2, minV, 1e-6)
        assertEquals(2.4, maxV, 1e-6)

        val constant = listOf(
            sample(0L, speedMps = 1.5),
            sample(1000L, speedMps = 1.5),
        )
        val (minC, maxC) = SpeedHeatmapPalette.computeSpeedBounds(constant)
        assertTrue(maxC - minC >= 0.49)
        assertEquals(0.5f, SpeedHeatmapPalette.normalizeSpeed(1.5, minC, maxC), 1e-4f)
    }

    @Test
    fun continuousHeartRateSeriesInterpolatesGapsAndEdges() {
        val samples = listOf(
            sample(0L, heartRate = 0),
            sample(1000L, heartRate = 120),
            sample(2000L, heartRate = 0),
            sample(3000L, heartRate = 0),
            sample(4000L, heartRate = 150),
            sample(5000L, heartRate = 0),
        )
        val series = buildContinuousHeartRateSeries(samples)

        assertEquals(6, series.size)
        assertEquals(120.0, series[0], 1e-6)
        assertEquals(120.0, series[1], 1e-6)
        assertEquals(130.0, series[2], 1e-6)
        assertEquals(140.0, series[3], 1e-6)
        assertEquals(150.0, series[4], 1e-6)
        assertEquals(150.0, series[5], 1e-6)
    }

    @Test
    fun findSampleIndexForTimeFractionMatchesElapsedTimestamps() {
        val samples = listOf(
            sample(10_000L),
            sample(20_000L),
            sample(50_000L),
            sample(90_000L),
            sample(110_000L),
        )
        // Total duration = 100_000ms (10_000 .. 110_000)
        assertEquals(0, findSampleIndexForTimeFraction(samples, 0f))
        assertEquals(4, findSampleIndexForTimeFraction(samples, 1f))
        // 0.40 -> target 50_000ms -> index 2
        assertEquals(2, findSampleIndexForTimeFraction(samples, 0.40f))
        // 0.78 -> target 88_000ms -> closest to 90_000ms -> index 3
        assertEquals(3, findSampleIndexForTimeFraction(samples, 0.78f))
        // Out-of-range fractions clamp safely
        assertEquals(0, findSampleIndexForTimeFraction(samples, -0.5f))
        assertEquals(4, findSampleIndexForTimeFraction(samples, 1.5f))
        assertEquals(0, findSampleIndexForTimeFraction(emptyList(), 0.5f))
    }

    @Test
    fun smoothSpeedsDampensSingleSampleSpike() {
        val raw = listOf(1.5, 1.5, 1.5, 1.5, 3.5, 1.5, 1.5, 1.5, 1.5).mapIndexed { i, v ->
            sample(tsMillis = i * 1000L, speedMps = v)
        }
        val smoothed = SpeedHeatmapPalette.smoothSpeeds(raw, windowRadius = 3)
        assertEquals(raw.size, smoothed.size)
        // Center spike should be significantly damped (< 2.2 m/s) while keeping neighbors lifted smoothly
        assertTrue("Expected spike damped below 2.2, got ${smoothed[4]}", smoothed[4] < 2.2)
        assertTrue("Expected neighbors blended smoothly", smoothed[3] > 1.5 && smoothed[5] > 1.5)
    }

    @Test
    fun continuousHeatmapTrackBuildsStrictlyIncreasingStopsAndCollapsesJitter() {
        val samples = ArrayList<RuckSample>()
        // 300 points moving north (~2m apart) plus stationary micro-jitter cluster in the middle
        var lat = 37.7700
        for (i in 0 until 300) {
            if (i !in 100..115) {
                lat += 0.000025 // ~2.8m north per step
            } else {
                // Tiny 0.2m GPS jitter while paused
                lat += if (i % 2 == 0) 0.000002 else -0.000002
            }
            val speed = 1.0 + (i.toDouble() / 299.0) * 1.2
            samples.add(
                sample(tsMillis = i * 1000L, speedMps = speed).copy(
                    latitude = lat,
                    longitude = -122.4200,
                ),
            )
        }

        val (minV, maxV) = SpeedHeatmapPalette.computeSpeedBounds(samples)
        val track = SpeedHeatmapPalette.buildContinuousHeatmapTrack(
            samples = samples,
            minSpeedMps = minV,
            maxSpeedMps = maxV,
            minVertexSpacingMeters = 1.5,
            maxGradientStops = 120,
        )

        // Micro-jitter cluster should be collapsed so track has fewer vertices than raw samples
        assertTrue(track.points.size < samples.size)
        assertEquals(samples.first().latitude, track.points.first().latitude, 1e-6)
        assertEquals(samples.last().latitude, track.points.last().latitude, 1e-6)

        // Gradient stops must span exact [0.0, 1.0], respect cap, and be strictly increasing for MapLibre
        assertEquals(120, track.gradientStops.size)
        assertEquals(0.0, track.gradientStops.first().progress, 1e-9)
        assertEquals(1.0, track.gradientStops.last().progress, 1e-9)
        for (i in 1 until track.gradientStops.size) {
            assertTrue(
                "Stop $i progress must strictly increase",
                track.gradientStops[i].progress > track.gradientStops[i - 1].progress,
            )
        }
        // Start is slow (blue-dominant), end is fast (red-dominant)
        val firstStop = track.gradientStops.first()
        val lastStop = track.gradientStops.last()
        assertTrue(firstStop.blue > firstStop.red)
        assertTrue(lastStop.red > lastStop.blue)
    }

    @Test
    fun continuousHeatmapTrackHandlesStationaryIdenticalCoordinatesSafely() {
        val stationary = List(5) { i -> sample(tsMillis = i * 1000L, speedMps = 1.2) }
        val track = SpeedHeatmapPalette.buildContinuousHeatmapTrack(stationary, 0.8, 2.0)
        assertEquals(2, track.points.size)
        assertEquals(2, track.gradientStops.size)
        assertEquals(0.0, track.gradientStops[0].progress, 1e-9)
        assertEquals(1.0, track.gradientStops[1].progress, 1e-9)
    }

    @Test
    fun continuousCadenceSeriesAnchorsLeadingWarmupAndInterpolatesGaps() {
        val samples = listOf(
            sample(tsMillis = 0L, speedMps = 1.3).copy(cadenceSpm = 0.0),
            sample(tsMillis = 1000L, speedMps = 1.4).copy(cadenceSpm = 110.0),
            sample(tsMillis = 2000L, speedMps = 1.4).copy(cadenceSpm = 0.0),
            sample(tsMillis = 3000L, speedMps = 1.5).copy(cadenceSpm = 120.0),
            sample(tsMillis = 4000L, speedMps = 1.5).copy(cadenceSpm = 0.0),
        )
        val series = buildContinuousCadenceSeries(samples)
        assertEquals(5, series.size)
        assertEquals(110.0, series[0], 0.01) // leading warmup anchored to first valid
        assertEquals(110.0, series[1], 0.01)
        assertEquals(115.0, series[2], 0.01) // mid dropout interpolated smoothly
        assertEquals(120.0, series[3], 0.01)
        assertEquals(120.0, series[4], 0.01) // trailing zero anchored cleanly
    }
}
