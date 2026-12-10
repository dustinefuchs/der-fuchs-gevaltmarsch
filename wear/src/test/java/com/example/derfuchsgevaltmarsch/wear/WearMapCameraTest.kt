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
}
