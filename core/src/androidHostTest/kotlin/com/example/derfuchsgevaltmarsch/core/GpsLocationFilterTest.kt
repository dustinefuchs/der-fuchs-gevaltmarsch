package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.RawGpsFix
import com.example.derfuchsgevaltmarsch.core.export.GpxExporter
import com.example.derfuchsgevaltmarsch.core.export.KmlExporter
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.Workout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsLocationFilterTest {

    private fun lockInitialFix(
        filter: GpsLocationFilter,
        lat: Double,
        lon: Double,
        t0: Long,
        accuracyMeters: Float = 5f,
        reportedSpeedMps: Double? = null,
        isDirectGnss: Boolean = true,
    ) {
        val candidate = filter.processFix(
            RawGpsFix(lat, lon, accuracyMeters, t0, reportedSpeedMps, isDirectGnss),
        )
        assertFalse(candidate.accepted)
        assertEquals("warming_up_initial_fix", candidate.rejectReason)
        assertTrue(filter.isWarmingUp)

        val confirmed = filter.processFix(
            RawGpsFix(lat, lon, accuracyMeters, t0 + 1000L, reportedSpeedMps, isDirectGnss),
        )
        assertTrue(confirmed.accepted)
        assertTrue(confirmed.isInitialFix)
        assertEquals(0.0, confirmed.addedDistanceMeters, 1e-6)
        assertTrue(filter.hasValidFix)
        assertFalse(filter.isWarmingUp)
    }

    @Test
    fun isValidCoordinate_rejectsNullIslandAndOutOfBounds() {
        assertFalse(GpsLocationFilter.isValidCoordinate(0.0, 0.0))
        assertFalse(GpsLocationFilter.isValidCoordinate(1e-7, -1e-7))
        assertFalse(GpsLocationFilter.isValidCoordinate(Double.NaN, -122.0))
        assertFalse(GpsLocationFilter.isValidCoordinate(95.0, 10.0))
        assertFalse(GpsLocationFilter.isValidCoordinate(37.0, 185.0))

        assertTrue(GpsLocationFilter.isValidCoordinate(37.7749, -122.4194))
        assertTrue(GpsLocationFilter.isValidCoordinate(0.0, 32.5825)) // Equator (Kampala), valid!
        assertTrue(GpsLocationFilter.isValidCoordinate(51.5074, 0.0)) // Prime Meridian (London), valid!
    }

    @Test
    fun processFix_rejectsStalePreStartCachedFix() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        // Cached OS fix from 30 seconds before tapping Start must be rejected
        val stale = filter.processFix(
            RawGpsFix(37.7700, -122.4100, accuracyMeters = 6f, timestampMillis = t0 - 30_000L, isDirectGnss = false),
        )
        assertFalse(stale.accepted)
        assertEquals("stale_pre_start_fix", stale.rejectReason)
        assertFalse(filter.hasValidFix)
        assertFalse(filter.isWarmingUp)
    }

    @Test
    fun processFix_discardsBadFirstColdStartFixAndLocksOnSettledTrailhead() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        // Fix #1: Wild cold-start point ~90m south of real trailhead
        val badFirst = filter.processFix(
            RawGpsFix(37.7741, -122.4194, accuracyMeters = 12f, timestampMillis = t0 + 1000L, isDirectGnss = true),
        )
        assertFalse(badFirst.accepted)
        assertEquals("warming_up_initial_fix", badFirst.rejectReason)
        assertFalse(filter.hasValidFix)

        // Fix #2: Real trailhead (~90m away from bad first fix) -> discards bad Fix #1 and restarts consensus
        val realSecond = filter.processFix(
            RawGpsFix(37.77490, -122.41940, accuracyMeters = 5f, timestampMillis = t0 + 2000L, isDirectGnss = true),
        )
        assertFalse(realSecond.accepted)
        assertEquals("initial_fix_inconsistent", realSecond.rejectReason)
        assertFalse(filter.hasValidFix)

        // Fix #3: 1.5m from Fix #2 -> consensus confirmed right at the real trailhead!
        val realThird = filter.processFix(
            RawGpsFix(37.77491, -122.41940, accuracyMeters = 4f, timestampMillis = t0 + 3000L, isDirectGnss = true),
        )
        assertTrue(realThird.accepted)
        assertTrue(realThird.isInitialFix)
        assertEquals(0.0, realThird.addedDistanceMeters, 1e-6)
        assertEquals(37.77491, filter.currentLatitude, 1e-5)
        assertEquals(-122.41940, filter.currentLongitude, 1e-5)
    }

    @Test
    fun processFix_rejectsNullIslandAndPoorAccuracySpikes() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        // Null Island rejected
        val nullIsland = filter.processFix(
            RawGpsFix(0.0, 0.0, accuracyMeters = 4f, timestampMillis = t0 + 1000L, isDirectGnss = true),
        )
        assertFalse(nullIsland.accepted)
        assertEquals("invalid_coordinates", nullIsland.rejectReason)
        assertFalse(filter.hasValidFix)

        // Poor initial accuracy (45m) rejected within first 12s
        val coarseInitial = filter.processFix(
            RawGpsFix(37.7749, -122.4194, accuracyMeters = 45f, timestampMillis = t0 + 2000L),
        )
        assertFalse(coarseInitial.accepted)
        assertEquals("poor_initial_accuracy", coarseInitial.rejectReason)

        // Tight 2-fix initial GPS lock accepted
        lockInitialFix(filter, 37.7749, -122.4194, t0 + 3000L, accuracyMeters = 6f)

        // Subsequent poor-accuracy spike (60m) rejected
        val coarseSpike = filter.processFix(
            RawGpsFix(37.7760, -122.4180, accuracyMeters = 60f, timestampMillis = t0 + 8000L, isDirectGnss = true),
        )
        assertFalse(coarseSpike.accepted)
        assertEquals("poor_accuracy", coarseSpike.rejectReason)
    }

    @Test
    fun processFix_rejectsTeleportationJumpOutliers() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        lockInitialFix(filter, 37.7749, -122.4194, t0, accuracyMeters = 5f)

        // ~330m teleportation jump in 1 second -> rejected
        val jump = filter.processFix(
            RawGpsFix(37.7779, -122.4194, accuracyMeters = 10f, timestampMillis = t0 + 2000L, isDirectGnss = true),
        )
        assertFalse(jump.accepted)
        assertEquals("jump_outlier", jump.rejectReason)
        assertEquals(0.0, jump.addedDistanceMeters, 1e-6)
    }

    @Test
    fun processFix_suppressesStationaryDriftAndTracksSteadyRucking() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        val baseLat = 37.774900
        val baseLon = -122.419400
        lockInitialFix(filter, baseLat, baseLon, t0, accuracyMeters = 6f, reportedSpeedMps = 0.0)

        // Standing still with 0.8m GPS jitter over 5 seconds should not add fake distance
        var jitterDist = 0.0
        for (i in 2..6) {
            val offsetLat = if (i % 2 == 0) 0.000007 else -0.000007 // ~0.78m
            val update = filter.processFix(
                RawGpsFix(
                    latitude = baseLat + offsetLat,
                    longitude = baseLon,
                    accuracyMeters = 6f,
                    timestampMillis = t0 + (i * 1000L),
                    reportedSpeedMps = 0.0,
                    isDirectGnss = true,
                ),
            )
            assertTrue(update.accepted)
            jitterDist += update.addedDistanceMeters
        }
        assertEquals(0.0, jitterDist, 1e-6)
        assertEquals(0.0, filter.currentSmoothedSpeedMps, 0.05)

        // Walking north at ~1.6 m/s (0.0000145 deg/s) for 10 seconds should accumulate realistic distance (~13-17m)
        var totalWalkDist = 0.0
        var lat = baseLat
        for (i in 7..16) {
            lat += 0.0000145
            val update = filter.processFix(
                RawGpsFix(
                    latitude = lat,
                    longitude = baseLon,
                    accuracyMeters = 5f,
                    timestampMillis = t0 + (i * 1000L),
                    reportedSpeedMps = 1.6,
                    isDirectGnss = true,
                ),
            )
            assertTrue(update.accepted)
            totalWalkDist += update.addedDistanceMeters
        }
        assertTrue("Expected realistic ruck distance, got $totalWalkDist", totalWalkDist in 11.0..18.0)
        assertTrue("Expected positive smoothed speed, got ${filter.currentSmoothedSpeedMps}", filter.currentSmoothedSpeedMps in 1.0..2.0)
    }

    @Test
    fun processFix_prioritizesDirectGnssOverFusedWithinWindowAndFallsBackAfter() {
        val filter = GpsLocationFilter()
        val t0 = 1_700_000_000_000L
        filter.reset(t0)

        // Direct GNSS lock at t0..t0+1000
        lockInitialFix(filter, 37.7749, -122.4194, t0, accuracyMeters = 5f, isDirectGnss = true)

        // Concurrent Fused fix 1s later is ignored while direct GNSS is active
        val fusedDuringGnss = filter.processFix(
            RawGpsFix(37.77495, -122.4194, accuracyMeters = 12f, timestampMillis = t0 + 2000L, isDirectGnss = false),
        )
        assertFalse(fusedDuringGnss.accepted)
        assertEquals("direct_gnss_active", fusedDuringGnss.rejectReason)

        // Once 4s pass without direct GNSS, Fused fallback is accepted seamlessly
        val fusedFallback = filter.processFix(
            RawGpsFix(37.77496, -122.4194, accuracyMeters = 10f, timestampMillis = t0 + 5000L, reportedSpeedMps = 1.5, isDirectGnss = false),
        )
        assertTrue(fusedFallback.accepted)
        assertTrue(fusedFallback.addedDistanceMeters > 0.0)
    }

    @Test
    fun resolveValidSampleAt_andExporters_ignorePreFixNullIslandSamples() {
        val preFix = RuckSample(
            timestampEpochMillis = 1_700_000_000_000L,
            latitude = 0.0,
            longitude = 0.0,
            elevationMeters = 100.0,
            heartRate = 110,
            speedMetersPerSec = 0.0,
            paceSecPerKm = 0.0,
            paceSecPerMile = 0.0,
            gradePercent = 0.0,
            distanceSoFarMeters = 0.0,
            elevationGainSoFarMeters = 0.0,
            caloriesPandolfSoFar = 1.0,
            caloriesHeartRateSoFar = 1.0,
        )
        val firstValid = preFix.copy(
            timestampEpochMillis = 1_700_000_001_000L,
            latitude = 37.7749,
            longitude = -122.4194,
        )
        val secondValid = firstValid.copy(
            timestampEpochMillis = 1_700_000_002_000L,
            latitude = 37.7751,
            longitude = -122.4192,
        )
        val samples = listOf(preFix, firstValid, secondValid)

        val resolvedAtZero = GpsLocationFilter.resolveValidSampleAt(samples, 0)
        assertNotNull(resolvedAtZero)
        assertEquals(37.7749, resolvedAtZero!!.latitude, 1e-6)

        val workout = Workout(
            id = "test-gps-start",
            startTimeEpochMillis = preFix.timestampEpochMillis,
            endTimeEpochMillis = secondValid.timestampEpochMillis,
            durationSeconds = 3L,
            distanceMeters = 30.0,
            totalElevationGainMeters = 0.0,
            caloriesPandolf = 5.0,
            caloriesHeartRate = 5.0,
            packWeightKg = 14.0,
            bodyWeightKg = 80.0,
            avgPaceSecPerKm = 600.0,
            avgPaceSecPerMile = 965.0,
            avgHeartRate = 110,
            maxHeartRate = 115,
            sweatLossMl = 10.0,
            recoveryTimeHours = 1.0,
            samples = samples,
        )

        val gpx = GpxExporter.exportToGpx(workout)
        assertFalse("GPX must not contain Null Island (0,0)", gpx.contains("lat=\"0.0\" lon=\"0.0\""))
        assertTrue(gpx.contains("lat=\"37.7749\" lon=\"-122.4194\""))

        val kml = KmlExporter.exportToKml(workout)
        assertFalse("KML must not contain Null Island (0,0)", kml.contains("0.0,0.0,"))
        assertTrue(kml.contains("-122.4194,37.7749,"))
    }
}
