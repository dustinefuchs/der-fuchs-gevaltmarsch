package com.example.derfuchsgevaltmarsch.ui

import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCompassAndScaleMathTest {

    @Test
    fun magneticVsTrueNorthAppliesDeclinationOnlyWhenTrueSelected() {
        // Magnetic 350° with +15° East declination -> True 5°, Magnetic remains 350°
        val trueHeading = PhoneCompassAndScaleMath.applyMagneticOrTrue(
            magneticAzimuthDeg = 350f,
            declinationDeg = 15f,
            useTrueNorth = true,
        )
        val magHeading = PhoneCompassAndScaleMath.applyMagneticOrTrue(
            magneticAzimuthDeg = 350f,
            declinationDeg = 15f,
            useTrueNorth = false,
        )

        assertEquals(5f, trueHeading, 0.001f)
        assertEquals(350f, magHeading, 0.001f)
    }

    @Test
    fun gpsTrueCourseConvertsToMagneticWhenMagSelected() {
        // True course 10° with +14° East declination -> Magnetic 356°
        val magCourse = PhoneCompassAndScaleMath.convertTrueCourseToReference(
            trueCourseDeg = 10f,
            declinationDeg = 14f,
            useTrueNorth = false,
        )
        val trueCourse = PhoneCompassAndScaleMath.convertTrueCourseToReference(
            trueCourseDeg = 10f,
            declinationDeg = 14f,
            useTrueNorth = true,
        )

        assertEquals(356f, magCourse, 0.001f)
        assertEquals(10f, trueCourse, 0.001f)
    }

    @Test
    fun smoothAzimuthWrapsShortestWayAcrossNorth() {
        val smoothed = PhoneCompassAndScaleMath.smoothAzimuth(
            currentDeg = 355f,
            targetDeg = 5f,
            alpha = 0.5f,
        )
        assertEquals(0f, smoothed, 0.01f)
    }

    @Test
    fun formatBearingHandlesLiveAndUnavailableStates() {
        assertEquals("028° NE", PhoneCompassAndScaleMath.formatBearing(28.2f, hasLiveReading = true))
        assertEquals("000° N", PhoneCompassAndScaleMath.formatBearing(359.8f, hasLiveReading = true))
        assertEquals("---°", PhoneCompassAndScaleMath.formatBearing(45f, hasLiveReading = false))
    }

    @Test
    fun dynamicScaleBarSelectsCleanMetricAndImperialSteps() {
        // 1.0 m/px * 1000 px = 1000 m max width -> 750 m fits under 96% (960 m)
        val metricSpec = PhoneCompassAndScaleMath.computeDynamicScaleBar(
            metersPerPixel = 1.0,
            maxWidthPx = 1000f,
            distanceUnit = DistanceUnit.KILOMETERS,
        )
        assertEquals("750 m", metricSpec.label)
        assertEquals(0.75f, metricSpec.widthFraction, 0.01f)

        // 0.2 m/px * 1000 px = 200 m (~656 ft) -> 500 ft (152.4 m) fits cleanly
        val imperialSpec = PhoneCompassAndScaleMath.computeDynamicScaleBar(
            metersPerPixel = 0.2,
            maxWidthPx = 1000f,
            distanceUnit = DistanceUnit.MILES,
        )
        assertEquals("500 ft", imperialSpec.label)
        assertTrue(imperialSpec.widthFraction in 0.70f..0.80f)

        // Yards unit selects yard step
        val yardSpec = PhoneCompassAndScaleMath.computeDynamicScaleBar(
            metersPerPixel = 0.2,
            maxWidthPx = 1000f,
            distanceUnit = DistanceUnit.YARDS,
        )
        assertEquals("200 yd", yardSpec.label)
    }

    @Test
    fun dynamicScaleBarHandlesUninitializedMapGracefully() {
        val fallback = PhoneCompassAndScaleMath.computeDynamicScaleBar(
            metersPerPixel = 0.0,
            maxWidthPx = 1000f,
            distanceUnit = DistanceUnit.MILES,
        )
        assertEquals("--", fallback.label)
    }

    @Test
    fun resolveCompassHeadingForModeSyncsLockedToSensorAndUnlockedToMapBearing() {
        // Declination +14° East: physical 040° Magnetic == 054° True
        val sensorMag = PhoneCompassHeadingState(
            azimuthDegrees = 40f,
            trueAzimuthDegrees = 54f,
            declinationDegrees = 14f,
            hasLiveReading = true,
            isTrueNorth = false,
        )
        val sensorTrue = sensorMag.copy(azimuthDegrees = 54f, isTrueNorth = true)

        // Locked: compass follows live sensor heading (map rotates to trueAzimuthDegrees = 54°)
        val lockedMag = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
            followRucker = true,
            sensorHeading = sensorMag,
            mapTrueBearingDeg = 180f,
            useTrueNorth = false,
        )
        assertEquals(40f, lockedMag.azimuthDegrees, 0.001f)
        assertEquals(54f, lockedMag.trueAzimuthDegrees, 0.001f)

        val lockedTrue = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
            followRucker = true,
            sensorHeading = sensorTrue,
            mapTrueBearingDeg = 180f,
            useTrueNorth = true,
        )
        assertEquals(54f, lockedTrue.azimuthDegrees, 0.001f)

        // Unlocked with map still facing 54° True -> zero jump on unlock in both Mag and True!
        val unlockedSameMag = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
            followRucker = false,
            sensorHeading = sensorMag,
            mapTrueBearingDeg = 54f,
            useTrueNorth = false,
        )
        assertEquals(40f, unlockedSameMag.azimuthDegrees, 0.001f)
        assertEquals(54f, unlockedSameMag.trueAzimuthDegrees, 0.001f)

        // Unlocked after user rotates map to 10° True -> True shows 10°, Mag shows 356° (10 - 14)
        val unlockedRotatedTrue = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
            followRucker = false,
            sensorHeading = sensorTrue,
            mapTrueBearingDeg = 10f,
            useTrueNorth = true,
        )
        val unlockedRotatedMag = PhoneCompassAndScaleMath.resolveCompassHeadingForMode(
            followRucker = false,
            sensorHeading = sensorMag,
            mapTrueBearingDeg = 10f,
            useTrueNorth = false,
        )
        assertEquals(10f, unlockedRotatedTrue.azimuthDegrees, 0.001f)
        assertEquals(356f, unlockedRotatedMag.azimuthDegrees, 0.001f)
        assertTrue(unlockedRotatedMag.hasLiveReading)
    }

    @Test
    fun resolveUprightOrientationAppliesHysteresisBand() {
        // Flat phone (zAxisUp = 0.85) stays flat; crossing 0.35 stays flat until < 0.28
        assertEquals(false, PhoneCompassAndScaleMath.resolveUprightOrientation(false, 0.85f))
        assertEquals(false, PhoneCompassAndScaleMath.resolveUprightOrientation(false, 0.35f))
        assertEquals(true, PhoneCompassAndScaleMath.resolveUprightOrientation(false, 0.25f))

        // Upright phone stays upright inside the deadband (0.35) until > 0.45
        assertEquals(true, PhoneCompassAndScaleMath.resolveUprightOrientation(true, 0.35f))
        assertEquals(true, PhoneCompassAndScaleMath.resolveUprightOrientation(true, 0.44f))
        assertEquals(false, PhoneCompassAndScaleMath.resolveUprightOrientation(true, 0.50f))
    }

    @Test
    fun shouldApplyLockedCameraUpdatePrioritizesGpsAndThrottlesBearingOnlyTicks() {
        // Initial placement always applies immediately
        assertTrue(
            PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
                hasInitializedCamera = false,
                locationChanged = false,
                currentBearingDeg = 0f,
                targetBearingDeg = 0f,
                elapsedSinceLastMoveMs = 0L,
            ),
        )

        // New GPS coordinate always applies immediately regardless of bearing delta or elapsed time
        assertTrue(
            PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
                hasInitializedCamera = true,
                locationChanged = true,
                currentBearingDeg = 90f,
                targetBearingDeg = 90.2f,
                elapsedSinceLastMoveMs = 5L,
            ),
        )

        // Small bearing jitter (< 1.5°) is ignored when GPS did not move
        assertEquals(
            false,
            PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
                hasInitializedCamera = true,
                locationChanged = false,
                currentBearingDeg = 90f,
                targetBearingDeg = 91.0f,
                elapsedSinceLastMoveMs = 100L,
            ),
        )

        // Bearing change >= 1.5° is throttled until >= 33ms elapsed, then applies cleanly (even across 360°/0°)
        assertEquals(
            false,
            PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
                hasInitializedCamera = true,
                locationChanged = false,
                currentBearingDeg = 359f,
                targetBearingDeg = 2f,
                elapsedSinceLastMoveMs = 15L,
            ),
        )
        assertTrue(
            PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
                hasInitializedCamera = true,
                locationChanged = false,
                currentBearingDeg = 359f,
                targetBearingDeg = 2f,
                elapsedSinceLastMoveMs = 40L,
            ),
        )
    }

    @Test
    fun resolveLockedMapBearingUsesLiveHeadingOrFallsBackToNorthUp() {
        assertEquals(0f, PhoneCompassAndScaleMath.resolveLockedMapBearing(null), 0.001f)
        assertEquals(0f, PhoneCompassAndScaleMath.resolveLockedMapBearing(Float.NaN), 0.001f)
        assertEquals(215f, PhoneCompassAndScaleMath.resolveLockedMapBearing(215f), 0.001f)
        assertEquals(350f, PhoneCompassAndScaleMath.resolveLockedMapBearing(-10f), 0.001f)
    }

    @Test
    fun mapCameraSnapshotRejectsWorldExtentAndAcceptsValidViewport() {
        // MapLibre default uninitialized world extent (0, 0, zoom 0) must be rejected
        assertEquals(false, MapCameraSnapshot(0.0, 0.0, 0.0, 0.0).isValid())
        assertEquals(false, MapCameraSnapshot(35.68, 139.76, 0.0, 45.0).isValid())
        assertEquals(false, MapCameraSnapshot(35.68, 139.76, Double.NaN, 45.0).isValid())

        // Valid preserved viewport across embedded <-> full-screen transitions
        assertTrue(MapCameraSnapshot(35.6812, 139.7671, 16.4, 128.5).isValid())
    }

    @Test
    fun powerGaugeFormatsHorsepowerAndWattsAndMapsZonesCleanly() {
        val idle = PhoneCompassAndScaleMath.computePowerGaugeState(0.0, useImperialHp = true)
        assertEquals(0f, idle.fraction, 0.001f)
        assertEquals(false, idle.isActive)
        assertEquals("--", idle.displayPower)

        // 1.00 mechanical horsepower = 745.7 W -> 66.7% of 1.50 hp full scale -> zone 3 (60..80%)
        val oneHp = PhoneCompassAndScaleMath.computePowerGaugeState(
            powerWatts = PhoneCompassAndScaleMath.WATTS_PER_HORSEPOWER,
            useImperialHp = true,
        )
        assertEquals(true, oneHp.isActive)
        assertEquals("1.00 hp", oneHp.displayPower)
        assertEquals(3, oneHp.zoneIndex)
        assertEquals(2f / 3f, oneHp.fraction, 0.01f)

        // Same physical wattage in Metric/Standard formats as Watts with identical needle fraction
        val metricWatts = PhoneCompassAndScaleMath.computePowerGaugeState(
            powerWatts = 635.4,
            useImperialHp = false,
        )
        val imperialSameWatts = PhoneCompassAndScaleMath.computePowerGaugeState(
            powerWatts = 635.4,
            useImperialHp = true,
        )
        assertEquals("635 W", metricWatts.displayPower)
        assertEquals("0.85 hp", imperialSameWatts.displayPower)
        assertEquals(metricWatts.fraction, imperialSameWatts.fraction, 0.0001f)
        assertEquals(2, metricWatts.zoneIndex)

        // Clamps cleanly at 1.50 hp / 1118.55 W full scale
        val maxPower = PhoneCompassAndScaleMath.computePowerGaugeState(1500.0, useImperialHp = false)
        assertEquals(1f, maxPower.fraction, 0.001f)
        assertEquals(4, maxPower.zoneIndex)
        assertEquals("1500 W", maxPower.displayPower)

        // Guards non-finite and negative readings
        val invalid = PhoneCompassAndScaleMath.computePowerGaugeState(Double.NaN, useImperialHp = false)
        assertEquals(0f, invalid.fraction, 0.001f)
        assertEquals(false, invalid.isActive)
        assertEquals("--", invalid.displayPower)
    }
}
