package com.example.derfuchsgevaltmarsch.wear

import com.example.derfuchsgevaltmarsch.wear.presentation.WearMapCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WearMapCameraTest {

    @Test
    fun twoFingerTransformIsIgnoredWhenLockedToRucker() {
        val initial = WearMapCamera(centerWorldX = 0.25, centerWorldY = 0.40, zoom = 16.0)
        val result = initial.applyTwoFingerTransform(
            panDeltaX = 120f,
            panDeltaY = -80f,
            zoomFactor = 1.5f,
            baseTileSizePx = 420f,
            followRucker = true,
        )
        assertEquals(initial, result)
    }

    @Test
    fun twoFingerPanAndZoomUpdateCameraWhenUnlocked() {
        val initial = WearMapCamera(centerWorldX = 0.50, centerWorldY = 0.50, zoom = 15.0)

        // Dragging two fingers right (+panDeltaX) & down (+panDeltaY) pans map right/down,
        // so camera center shifts left (smaller X) and up (smaller Y).
        // Spreading fingers (zoomFactor = 2.0f) increases zoom by +1.0 level.
        val updated = initial.applyTwoFingerTransform(
            panDeltaX = 100f,
            panDeltaY = 50f,
            zoomFactor = 2.0f,
            baseTileSizePx = 256f,
            followRucker = false,
        )

        assertEquals(16.0, updated.zoom, 0.0001)
        assertEquals(16, updated.tileZoom)
        assertTrue(updated.centerWorldX < initial.centerWorldX)
        assertTrue(updated.centerWorldY < initial.centerWorldY)
    }

    @Test
    fun twoFingerZoomClampsWithinSupportedTileRange() {
        val initial = WearMapCamera(centerWorldX = 0.50, centerWorldY = 0.50, zoom = 15.0)

        val zoomedIn = initial.applyTwoFingerTransform(
            panDeltaX = 0f,
            panDeltaY = 0f,
            zoomFactor = 100f,
            baseTileSizePx = 256f,
            followRucker = false,
        )
        assertEquals(WearMapCamera.MAX_ZOOM, zoomedIn.zoom, 0.0001)

        val zoomedOut = initial.applyTwoFingerTransform(
            panDeltaX = 0f,
            panDeltaY = 0f,
            zoomFactor = 0.06f,
            baseTileSizePx = 256f,
            followRucker = false,
        )
        assertEquals(WearMapCamera.MIN_ZOOM, zoomedOut.zoom, 0.0001)
    }

    @Test
    fun twoFingerRotationAndBearingAwarePanUpdateCameraCorrectly() {
        // Map rotated to 90° True (East at 12 o'clock, North at 9 o'clock)
        val eastUp = WearMapCamera(
            centerWorldX = 0.50,
            centerWorldY = 0.50,
            zoom = 15.0,
            bearingDegrees = 90.0,
        )

        // Dragging down (+panDeltaY) pulls East (top of screen) toward center -> camera moves East (+X)
        val pannedDown = eastUp.applyTwoFingerTransform(
            panDeltaX = 0f,
            panDeltaY = 100f,
            zoomFactor = 1f,
            baseTileSizePx = 256f,
            followRucker = false,
        )
        assertTrue(pannedDown.centerWorldX > eastUp.centerWorldX)
        assertEquals(eastUp.centerWorldY, pannedDown.centerWorldY, 1e-9)

        // Dragging right (+panDeltaX) pulls North (left of screen) toward center -> camera moves North (-Y)
        val pannedRight = eastUp.applyTwoFingerTransform(
            panDeltaX = 100f,
            panDeltaY = 0f,
            zoomFactor = 1f,
            baseTileSizePx = 256f,
            followRucker = false,
        )
        assertEquals(eastUp.centerWorldX, pannedRight.centerWorldX, 1e-9)
        assertTrue(pannedRight.centerWorldY < eastUp.centerWorldY)

        // Clockwise two-finger twist (+30°) rotates map clockwise -> bearing decreases from 90° to 60°
        val twisted = eastUp.applyTwoFingerTransform(
            panDeltaX = 0f,
            panDeltaY = 0f,
            zoomFactor = 1f,
            baseTileSizePx = 256f,
            followRucker = false,
            rotationDeltaDeg = 30f,
        )
        assertEquals(60.0, twisted.bearingDegrees, 0.01)
    }
}
