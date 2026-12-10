package com.example.derfuchsgevaltmarsch.wear

import com.example.derfuchsgevaltmarsch.wear.presentation.WearCompassMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WearCompassMathTest {

    @Test
    fun normalizeDegrees_wrapsNegativesAndOver360() {
        assertEquals(0f, WearCompassMath.normalizeDegrees(360f), 0.001f)
        assertEquals(350f, WearCompassMath.normalizeDegrees(-10f), 0.001f)
        assertEquals(45f, WearCompassMath.normalizeDegrees(765f), 0.001f)
        assertEquals(0f, WearCompassMath.normalizeDegrees(Float.NaN), 0.001f)
    }

    @Test
    fun smoothAzimuth_takesShortestPathAcrossNorthSeam() {
        val cw = WearCompassMath.smoothAzimuth(currentDeg = 355f, targetDeg = 5f, alpha = 0.5f)
        assertEquals(0f, cw, 0.01f)

        val ccw = WearCompassMath.smoothAzimuth(currentDeg = 5f, targetDeg = 355f, alpha = 0.5f)
        assertEquals(0f, ccw, 0.01f)
    }

    @Test
    fun bezelAngleDegrees_positionsCardinalsRelativeToHeading() {
        // Facing East (90°): East is at 12 o'clock (0°), North is at 9 o'clock (270°), South at 3 o'clock (90°)
        assertEquals(0f, WearCompassMath.bezelAngleDegrees(worldBearingDeg = 90f, headingDeg = 90f), 0.001f)
        assertEquals(270f, WearCompassMath.bezelAngleDegrees(worldBearingDeg = 0f, headingDeg = 90f), 0.001f)
        assertEquals(90f, WearCompassMath.bezelAngleDegrees(worldBearingDeg = 180f, headingDeg = 90f), 0.001f)
        assertEquals(180f, WearCompassMath.bezelAngleDegrees(worldBearingDeg = 270f, headingDeg = 90f), 0.001f)
    }

    @Test
    fun cardinalDirection_andFormatHeading_matchExpectedOctants() {
        assertEquals("N", WearCompassMath.cardinalDirection(0f))
        assertEquals("N", WearCompassMath.cardinalDirection(350f))
        assertEquals("NE", WearCompassMath.cardinalDirection(42f))
        assertEquals("E", WearCompassMath.cardinalDirection(90f))
        assertEquals("SE", WearCompassMath.cardinalDirection(135f))
        assertEquals("S", WearCompassMath.cardinalDirection(180f))
        assertEquals("SW", WearCompassMath.cardinalDirection(225f))
        assertEquals("W", WearCompassMath.cardinalDirection(270f))
        assertEquals("NW", WearCompassMath.cardinalDirection(315f))

        assertEquals("042° NE", WearCompassMath.formatHeading(42.2f, hasLiveReading = true))
        assertEquals("000° N", WearCompassMath.formatHeading(359.8f, hasLiveReading = true))
        assertEquals("---°", WearCompassMath.formatHeading(42f, hasLiveReading = false))
    }

    @Test
    fun bearingBetween_computesCardinalBearingsAndIgnoresStationaryPoints() {
        // Moving due North
        val north = WearCompassMath.bearingBetween(37.0, -122.0, 37.001, -122.0)
        assertNotNull(north)
        assertEquals(0f, north!!, 0.5f)

        // Moving due East on equator
        val east = WearCompassMath.bearingBetween(0.0, 0.0, 0.0, 0.001)
        assertNotNull(east)
        assertEquals(90f, east!!, 0.5f)

        // Stationary identical points -> null
        assertNull(WearCompassMath.bearingBetween(37.0, -122.0, 37.0, -122.0))
    }
}
