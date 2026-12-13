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

    @Test
    fun smoothCadenceSeriesDampensSingleSampleSpikeWhilePreservingFlatTrend() {
        val spiky = listOf(112.0, 112.0, 112.0, 148.0, 112.0, 112.0, 112.0)
        val smoothed = smoothCadenceSeries(spiky, windowRadius = 2)
        assertEquals(spiky.size, smoothed.size)
        // Peak at index 3 should be damped noticeably below 148 while still rising above 112
        assertTrue("Expected damped peak, got ${smoothed[3]}", smoothed[3] in 118.0..130.0)
        // Unaffected flat endpoints stay at 112
        assertEquals(112.0, smoothed[0], 0.01)
        assertEquals(112.0, smoothed[6], 0.01)
    }

    @Test
    fun timeframeWindowLeftAndRightHandlesEnforceMinSpanAndBounds() {
        val full = TimeframeWindowRange.FULL
        val trimmedLeft = TimeframeWindowMath.applyLeftHandleDrag(full, 0.30f)
        assertEquals(0.30f, trimmedLeft.startFraction, 1e-5f)
        assertEquals(1.00f, trimmedLeft.endFraction, 1e-5f)

        val trimmedBoth = TimeframeWindowMath.applyRightHandleDrag(trimmedLeft, -0.35f)
        assertEquals(0.30f, trimmedBoth.startFraction, 1e-5f)
        assertEquals(0.65f, trimmedBoth.endFraction, 1e-5f)

        // Over-dragging left handle past right handle stops cleanly at MIN_WINDOW_SPAN
        val clampedLeft = TimeframeWindowMath.applyLeftHandleDrag(trimmedBoth, 0.90f)
        assertEquals(0.65f - TimeframeWindowMath.MIN_WINDOW_SPAN, clampedLeft.startFraction, 1e-5f)
        assertEquals(0.65f, clampedLeft.endFraction, 1e-5f)

        // Over-dragging right handle past left handle stops cleanly at MIN_WINDOW_SPAN
        val clampedRight = TimeframeWindowMath.applyRightHandleDrag(trimmedBoth, -0.90f)
        assertEquals(0.30f, clampedRight.startFraction, 1e-5f)
        assertEquals(0.30f + TimeframeWindowMath.MIN_WINDOW_SPAN, clampedRight.endFraction, 1e-5f)
    }

    @Test
    fun timeframeWindowSlideAndFlankCenterPreserveExactWidth() {
        val initial = TimeframeWindowRange(0.20f, 0.50f)

        val slidRight = TimeframeWindowMath.applySlideDrag(initial, 0.25f)
        assertEquals(0.45f, slidRight.startFraction, 1e-5f)
        assertEquals(0.75f, slidRight.endFraction, 1e-5f)
        assertEquals(0.30f, slidRight.spanFraction, 1e-5f)

        // Sliding past 1.0 clamps cleanly to the right wall without shrinking the box
        val hitRightWall = TimeframeWindowMath.applySlideDrag(slidRight, 0.80f)
        assertEquals(0.70f, hitRightWall.startFraction, 1e-5f)
        assertEquals(1.00f, hitRightWall.endFraction, 1e-5f)
        assertEquals(0.30f, hitRightWall.spanFraction, 1e-5f)

        // Centering near left edge clamps to 0f..0.30f preserving width
        val jumpedLeft = TimeframeWindowMath.centerWindowAt(hitRightWall, 0.05f)
        assertEquals(0.00f, jumpedLeft.startFraction, 1e-5f)
        assertEquals(0.30f, jumpedLeft.endFraction, 1e-5f)
    }

    @Test
    fun timeframeWindowResolvesIndicesDistanceAndDiscreteSliderMapping() {
        // 11 samples, 100s each (0..1000s), 150m each (0..1500m), +5m elev per step
        val samples = List(11) { i ->
            sample(
                tsMillis = 1_000_000L + i * 100_000L,
                speedMps = 1.5,
                elevation = 100.0 + i * 5.0,
            ).copy(distanceSoFarMeters = i * 150.0)
        }

        val range = TimeframeWindowRange(0.20f, 0.60f)
        val resolved = TimeframeWindowMath.resolveWindow(samples, range)
        assertTrue(resolved.isTruncated)
        assertEquals(2, resolved.startIndex)
        assertEquals(6, resolved.endIndex)
        assertEquals(200L, resolved.windowStartSec)
        assertEquals(600L, resolved.windowEndSec)
        assertEquals(1000L, resolved.totalDurationSec)
        assertEquals(600.0, resolved.windowDistanceMeters, 1e-6)
        assertEquals(20.0, resolved.windowElevationGainMeters, 1e-6)

        // Discrete slider 0f -> window start (2), 0.5f -> window mid (4), 1f -> window end (6)
        assertEquals(2, TimeframeWindowMath.resolveSampleIndexInWindow(samples, resolved, 0f))
        assertEquals(4, TimeframeWindowMath.resolveSampleIndexInWindow(samples, resolved, 0.5f))
        assertEquals(6, TimeframeWindowMath.resolveSampleIndexInWindow(samples, resolved, 1f))

        val truncatedLabel = TimeframeWindowMath.formatBarLabel(
            resolved = resolved,
            formattedDistance = "0.37 mi",
            formatClock = { s -> String.format("%02d:%02d", s / 60, s % 60) },
        )
        assertEquals("03:20–10:00 • 0.37 mi", truncatedLabel)

        val fullResolved = TimeframeWindowMath.resolveWindow(samples, TimeframeWindowRange.FULL)
        val fullLabel = TimeframeWindowMath.formatBarLabel(
            resolved = fullResolved,
            formattedDistance = "0.93 mi",
            formatClock = { s -> String.format("%02d:%02d", s / 60, s % 60) },
        )
        assertEquals("FULL (16:40) • 0.93 mi", fullLabel)
    }

    @Test
    fun computeTimeLineTicksAndDistanceBarTicksAlignWithWorkoutScale() {
        // 60-minute ruck: major ticks every 10 min (5 internal), minor every 5 min (11 internal total)
        val timeTicks = TimeframeWindowMath.computeTimeLineTicks(3_600L)
        assertEquals(11, timeTicks.size)
        val majorTimeTicks = timeTicks.filter { it.isMajor }
        assertEquals(5, majorTimeTicks.size)
        assertEquals(listOf("10m", "20m", "30m", "40m", "50m"), majorTimeTicks.map { it.label })
        assertTrue(timeTicks.filterNot { it.isMajor }.all { it.label == null })
        assertEquals(0.5f, majorTimeTicks.first { it.fraction in 0.49f..0.51f }.fraction, 1e-4f)

        // Multi-hour ruck labels format cleanly as hours/minutes (30m, 1h, 1h30, 2h, 2h30)
        val longTimeTicks = TimeframeWindowMath.computeTimeLineTicks(10_800L)
        assertEquals(listOf("30m", "1h", "1h30", "2h", "2h30"), longTimeTicks.filter { it.isMajor }.map { it.label })

        // Variable-pace 3.0 km ruck: first 1.5 km fast (20 min), second 1.5 km slower (40 min)
        val samples = buildList {
            for (i in 0..20) {
                add(
                    sample(tsMillis = i * 60_000L, speedMps = 1.25)
                        .copy(distanceSoFarMeters = i * 75.0),
                )
            }
            for (i in 1..40) {
                add(
                    sample(tsMillis = (20 + i) * 60_000L, speedMps = 0.625)
                        .copy(distanceSoFarMeters = 1500.0 + i * 37.5),
                )
            }
        }
        val distTicks = TimeframeWindowMath.computeDistanceBarTicks(
            samples = samples,
            unitMeters = 1000.0,
            unitSuffix = "km",
        )
        // For 3.0 km (<= 6.0): major every 1.0 km (1km, 2km), minor every 0.5 km (0.5, 1.0, 1.5, 2.0, 2.5)
        assertEquals(5, distTicks.size)
        val majorDistTicks = distTicks.filter { it.isMajor }
        assertEquals(2, majorDistTicks.size)
        assertEquals(listOf("1km", "2km"), majorDistTicks.map { it.label })
        assertTrue(distTicks.filterNot { it.isMajor }.all { it.label == null })
        // 1.5 km mark crossed at t = 20 min / 60 min = 0.3333
        val midTick = distTicks[2]
        assertEquals(1f / 3f, midTick.fraction, 0.01f)

        // Short 1.2-mile ruck uses 0.5mi major ticks ("0.5mi", "1mi")
        val shortMiSamples = List(13) { i ->
            sample(tsMillis = i * 60_000L, speedMps = 1.6)
                .copy(distanceSoFarMeters = i * 0.1 * 1609.344)
        }
        val miTicks = TimeframeWindowMath.computeDistanceBarTicks(
            samples = shortMiSamples,
            unitMeters = 1609.344,
            unitSuffix = "mi",
        )
        assertEquals(listOf("0.5mi", "1mi"), miTicks.filter { it.isMajor }.map { it.label })
    }
}
