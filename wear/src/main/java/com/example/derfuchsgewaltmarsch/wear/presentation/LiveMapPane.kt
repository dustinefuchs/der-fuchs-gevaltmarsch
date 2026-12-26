package com.example.derfuchsgewaltmarsch.wear.presentation

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.example.derfuchsgewaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgewaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgewaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgewaltmarsch.core.models.NightModePreference
import com.example.derfuchsgewaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgewaltmarsch.wear.service.LiveMetrics
import com.example.derfuchsgewaltmarsch.wear.service.TrackPoint
import com.example.derfuchsgewaltmarsch.wear.service.TrackingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

private object WearMapTileCache {
    private const val MAX_TILES = 48
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun key(mapType: MapTypePreference, z: Int, x: Int, y: Int): String = "${mapType.name}/$z/$x/$y"

    fun get(mapType: MapTypePreference, z: Int, x: Int, y: Int): ImageBitmap? =
        cache[key(mapType, z, x, y)]

    suspend fun fetchIfMissing(mapType: MapTypePreference, z: Int, x: Int, y: Int): Boolean {
        val k = key(mapType, z, x, y)
        if (cache.containsKey(k)) return false
        val tileUrl = when (mapType) {
            MapTypePreference.SATELLITE ->
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
            MapTypePreference.TOPOGRAPHIC ->
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/$z/$y/$x"
        }
        return withContext(Dispatchers.IO) {
            try {
                val conn = (URL(tileUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    setRequestProperty("User-Agent", "DerFuchsGewaltmarsch-Wear/1.0")
                }
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    conn.inputStream.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        if (bmp != null) {
                            if (cache.size >= MAX_TILES) {
                                cache.keys.firstOrNull()?.let { cache.remove(it) }
                            }
                            cache[k] = bmp.asImageBitmap()
                            return@withContext true
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            false
        }
    }
}

internal data class WearMapCamera(
    val centerWorldX: Double,
    val centerWorldY: Double,
    val zoom: Double,
    val bearingDegrees: Double = 0.0,
) {
    val tileZoom: Int
        get() = floor(zoom).toInt().coerceIn(MIN_TILE_ZOOM, MAX_TILE_ZOOM)

    val centerTileX: Double
        get() = centerWorldX * 2.0.pow(tileZoom)

    val centerTileY: Double
        get() = centerWorldY * 2.0.pow(tileZoom)

    val fractionalTileScale: Double
        get() = 2.0.pow((zoom - tileZoom).coerceIn(0.0, 1.5))

    /**
     * Applies a two-finger pan, pinch-to-zoom, and twist-rotation delta when NOT locked to track
     * the rucker. In locked/follow mode (`followRucker == true`), returns this camera unchanged.
     */
    fun applyTwoFingerTransform(
        panDeltaX: Float,
        panDeltaY: Float,
        zoomFactor: Float,
        baseTileSizePx: Float,
        followRucker: Boolean,
        rotationDeltaDeg: Float = 0f,
    ): WearMapCamera {
        if (followRucker || baseTileSizePx <= 0f) return this
        val safeZoomFactor = if (zoomFactor.isFinite() && zoomFactor > 0.05f) zoomFactor.toDouble() else 1.0
        val nextZoom = (zoom + log2(safeZoomFactor)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val safeRotDelta = if (rotationDeltaDeg.isFinite()) rotationDeltaDeg.toDouble() else 0.0
        val nextBearing = WearCompassMath.normalizeDegrees((bearingDegrees - safeRotDelta).toFloat()).toDouble()
        val bRad = Math.toRadians(nextBearing)
        val cosB = cos(bRad)
        val sinB = sin(bRad)
        val worldPanX = panDeltaX.toDouble() * cosB - panDeltaY.toDouble() * sinB
        val worldPanY = panDeltaX.toDouble() * sinB + panDeltaY.toDouble() * cosB
        val worldPixels = baseTileSizePx.toDouble() * 2.0.pow(nextZoom)
        val nextWorldX = (centerWorldX - worldPanX / worldPixels).coerceIn(0.0, 1.0)
        val nextWorldY = (centerWorldY - worldPanY / worldPixels).coerceIn(0.0, 1.0)
        return copy(
            centerWorldX = nextWorldX,
            centerWorldY = nextWorldY,
            zoom = nextZoom,
            bearingDegrees = nextBearing,
        )
    }

    companion object {
        const val MIN_TILE_ZOOM = 11
        const val MAX_TILE_ZOOM = 18
        const val MIN_ZOOM = 11.0
        const val MAX_ZOOM = 18.5
    }
}

private fun latLonToWorldCoords(lat: Double, lon: Double): Pair<Double, Double> {
    val clampedLat = lat.coerceIn(-85.0511, 85.0511)
    val x = (lon + 180.0) / 360.0
    val latRad = Math.toRadians(clampedLat)
    val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0
    return x to y
}

private fun latLonToTileCoords(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val (wx, wy) = latLonToWorldCoords(lat, lon)
    val n = 2.0.pow(zoom)
    return (wx * n) to (wy * n)
}

private fun computeAutoCamera(
    trackPoints: List<TrackPoint>,
    followRucker: Boolean,
): WearMapCamera? {
    if (trackPoints.isEmpty()) return null
    if (followRucker) {
        val latest = trackPoints.last()
        val (wx, wy) = latLonToWorldCoords(latest.latitude, latest.longitude)
        return WearMapCamera(centerWorldX = wx, centerWorldY = wy, zoom = 16.0)
    }

    var minLat = Double.MAX_VALUE
    var maxLat = -Double.MAX_VALUE
    var minLon = Double.MAX_VALUE
    var maxLon = -Double.MAX_VALUE
    for ((lat, lon) in trackPoints) {
        if (lat < minLat) minLat = lat
        if (lat > maxLat) maxLat = lat
        if (lon < minLon) minLon = lon
        if (lon > maxLon) maxLon = lon
    }
    val centerLat = (minLat + maxLat) / 2.0
    val centerLon = (minLon + maxLon) / 2.0

    val metersPerDegLat = 111_320.0
    val metersPerDegLon = 111_320.0 * cos(Math.toRadians(centerLat)).coerceAtLeast(0.01)
    val spanMeters = max(
        max((maxLat - minLat) * metersPerDegLat, (maxLon - minLon) * metersPerDegLon),
        120.0,
    )
    // Pick a crisp slippy tile zoom level (12..17) based on track extent
    val zoom = when {
        spanMeters < 280.0 -> 17.0
        spanMeters < 650.0 -> 16.0
        spanMeters < 1400.0 -> 15.0
        spanMeters < 3200.0 -> 14.0
        spanMeters < 7000.0 -> 13.0
        else -> 12.0
    }
    val (wx, wy) = latLonToWorldCoords(centerLat, centerLon)
    return WearMapCamera(centerWorldX = wx, centerWorldY = wy, zoom = zoom)
}

private class RuckerMarkerPositionHolder(
    var offset: Offset? = null,
    var canvasWidth: Float = 0f,
    var canvasHeight: Float = 0f,
)

private val RUCKER_LOCKED_COLOR = Color(0xFF00E676)
private val RUCKER_LOCKED_HALO = Color(0x5500E676)
private val RUCKER_UNLOCKED_COLOR = Color(0xFFFF3B30)
private val RUCKER_UNLOCKED_HALO = Color(0x55FF3B30)

@Composable
fun LiveMapPane(
    trackingState: TrackingState,
    liveMetrics: LiveMetrics,
    modifier: Modifier = Modifier,
    units: UnitPreferences = UnitPreferences(),
    mapType: MapTypePreference = MapTypePreference.SATELLITE,
    nightMode: NightModePreference = NightModePreference.DARK,
    onMapTypeChange: ((MapTypePreference) -> Unit)? = null,
    onMapGestureActiveChange: (Boolean) -> Unit = {},
    initialFollowRucker: Boolean = true,
    useTrueNorth: Boolean = true,
    onUseTrueNorthChange: ((Boolean) -> Unit)? = null,
    headingOverride: CompassHeadingState? = null,
) {
    val palette = LocalWearColors.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val curPaceStr = UnitFormatter.formatPaceValue(liveMetrics.currentPaceSecPerMile, units.paceUnit)
    val avgPaceStr = UnitFormatter.formatPaceValue(liveMetrics.avgPaceSecPerMile, units.paceUnit)
    val distStr = UnitFormatter.formatDistanceValue(liveMetrics.distanceMeters, units.distanceUnit)

    var localMapType by remember(mapType) { mutableStateOf(mapType) }
    val activeMapType = if (onMapTypeChange != null) mapType else localMapType
    var localUseTrueNorth by remember(useTrueNorth) { mutableStateOf(useTrueNorth) }
    val activeUseTrueNorth = if (onUseTrueNorthChange != null) useTrueNorth else localUseTrueNorth

    var followRucker by remember(initialFollowRucker) { mutableStateOf(initialFollowRucker) }
    var manualCamera by remember { mutableStateOf<WearMapCamera?>(null) }
    var unlockedMapBearing by remember { mutableFloatStateOf(0f) }
    val ruckerMarkerPos = remember { RuckerMarkerPositionHolder() }
    val baseTileSizePx = remember(density) { with(density) { 210.dp.toPx() } }

    val validTrackPoints = remember(liveMetrics.trackPoints) {
        liveMetrics.trackPoints.filter { GpsLocationFilter.isValidCoordinate(it.latitude, it.longitude) }
    }

    val sensorHeading = headingOverride ?: rememberWearCompassHeading(
        trackPoints = validTrackPoints,
        altitudeMeters = liveMetrics.elevationMeters,
        useTrueNorth = activeUseTrueNorth,
    )
    // True-North bearing that physically faces the user's current heading (both True & Mag aligned)
    val lockedMapTrueBearing = if (sensorHeading.hasLiveReading) {
        sensorHeading.trueAzimuthDegrees
    } else {
        0f
    }

    val baseAutoCamera = remember(validTrackPoints, followRucker) {
        computeAutoCamera(validTrackPoints, followRucker = followRucker)
    }
    val activeCamera = if (followRucker) {
        baseAutoCamera?.copy(bearingDegrees = lockedMapTrueBearing.toDouble())
    } else {
        manualCamera ?: baseAutoCamera?.copy(bearingDegrees = unlockedMapBearing.toDouble())
    }
    val currentMapTrueBearing = if (followRucker) {
        lockedMapTrueBearing
    } else {
        (activeCamera?.bearingDegrees ?: unlockedMapBearing.toDouble()).toFloat()
    }
    val displayedCompassHeading = remember(
        followRucker,
        sensorHeading,
        currentMapTrueBearing,
        activeUseTrueNorth,
    ) {
        WearCompassMath.resolveCompassHeadingForMode(
            followRucker = followRucker,
            sensorHeading = sensorHeading,
            mapTrueBearingDeg = currentMapTrueBearing,
            useTrueNorth = activeUseTrueNorth,
        )
    }

    val latestActiveCamera by rememberUpdatedState(activeCamera)
    val latestFollowRucker by rememberUpdatedState(followRucker)
    val latestMapTrueBearing by rememberUpdatedState(currentMapTrueBearing)
    val latestGestureCallback by rememberUpdatedState(onMapGestureActiveChange)

    LaunchedEffect(followRucker) {
        if (followRucker) {
            manualCamera = null
            latestGestureCallback(false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            latestGestureCallback(false)
        }
    }

    var tileLoadRevision by remember { mutableIntStateOf(0) }

    // Fetch surrounding slippy map tiles for the active Satellite or Topographic style
    LaunchedEffect(
        activeMapType,
        activeCamera?.tileZoom,
        activeCamera?.centerTileX?.let { floor(it).toInt() },
        activeCamera?.centerTileY?.let { floor(it).toInt() },
    ) {
        val cam = activeCamera ?: return@LaunchedEffect
        val z = cam.tileZoom
        val maxTile = (1 shl z) - 1
        val cx = floor(cam.centerTileX).toInt()
        val cy = floor(cam.centerTileY).toInt()
        var loadedAny = false
        for (dx in -1..1) {
            for (dy in -1..1) {
                val tx = (cx + dx).coerceIn(0, maxTile)
                val ty = (cy + dy).coerceIn(0, maxTile)
                if (WearMapTileCache.fetchIfMissing(activeMapType, z, tx, ty)) {
                    loadedAny = true
                }
            }
        }
        if (loadedAny) {
            tileLoadRevision++
        }
    }

    val alertText = when {
        liveMetrics.isPaceOffTarget -> "PACE DRIFT"
        trackingState == TrackingState.PAUSED -> "PAUSED"
        else -> null
    }
    val alertColor = if (liveMetrics.isPaceOffTarget) palette.alertColor else palette.pausedColor
    val headingBadgeText = "${WearCompassMath.formatHeading(displayedCompassHeading.azimuthDegrees, displayedCompassHeading.hasLiveReading)} • ${if (activeUseTrueNorth) "T" else "M"}"
    val syncAccentColor = if (followRucker) RUCKER_LOCKED_COLOR else RUCKER_UNLOCKED_COLOR

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.mapBackground),
    ) {
        // Full-bleed Satellite or Topographic GPS track map canvas.
        // Locked (Green): rotates heading-up to live compass bearing (True/Mag aligned).
        // Unlocked (Red): double-tap to unlock; 2-finger pan, pinch-zoom & twist-rotate freely
        // while the perimeter compass locks to the map's direction.
        TrackMapCanvas(
            trackPoints = validTrackPoints,
            camera = activeCamera,
            fallbackBearingDeg = currentMapTrueBearing,
            baseTileSizePx = baseTileSizePx,
            mapType = activeMapType,
            nightMode = nightMode,
            tileLoadRevision = tileLoadRevision,
            followRucker = followRucker,
            ruckerMarkerPos = ruckerMarkerPos,
            palette = palette,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(baseTileSizePx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var twoFingerActive = false
                        var prevCentroid: Offset? = null
                        var prevSpan: Float? = null
                        var prevAngleDeg: Float? = null

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }

                            if (pressed.isEmpty()) {
                                if (twoFingerActive) {
                                    latestGestureCallback(false)
                                }
                                break
                            }

                            if (!latestFollowRucker && pressed.size >= 2) {
                                if (!twoFingerActive) {
                                    twoFingerActive = true
                                    latestGestureCallback(true)
                                }
                                var sumX = 0f
                                var sumY = 0f
                                for (change in pressed) {
                                    sumX += change.position.x
                                    sumY += change.position.y
                                }
                                val centroid = Offset(sumX / pressed.size, sumY / pressed.size)
                                var distSum = 0f
                                for (change in pressed) {
                                    distSum += hypot(
                                        change.position.x - centroid.x,
                                        change.position.y - centroid.y,
                                    )
                                }
                                val span = distSum / pressed.size
                                val ordered = pressed.sortedBy { it.id.value }
                                val p1 = ordered[0].position
                                val p2 = ordered[1].position
                                val angleDeg = Math.toDegrees(
                                    atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble()),
                                ).toFloat()

                                val lastCentroid = prevCentroid
                                val lastSpan = prevSpan
                                val lastAngle = prevAngleDeg
                                if (lastCentroid != null && lastSpan != null) {
                                    val panDelta = centroid - lastCentroid
                                    val zoomFactor = if (lastSpan > 2f && span > 2f) {
                                        span / lastSpan
                                    } else {
                                        1f
                                    }
                                    val rotDelta = if (lastAngle != null) {
                                        WearCompassMath.shortestAngleDelta(lastAngle, angleDeg)
                                    } else {
                                        0f
                                    }
                                    val baseCam = manualCamera ?: latestActiveCamera
                                    if (baseCam != null) {
                                        val updated = baseCam.applyTwoFingerTransform(
                                            panDeltaX = panDelta.x,
                                            panDeltaY = panDelta.y,
                                            zoomFactor = zoomFactor,
                                            baseTileSizePx = baseTileSizePx,
                                            followRucker = false,
                                            rotationDeltaDeg = rotDelta,
                                        )
                                        manualCamera = updated
                                        unlockedMapBearing = updated.bearingDegrees.toFloat()
                                    } else {
                                        unlockedMapBearing = WearCompassMath.normalizeDegrees(
                                            unlockedMapBearing - rotDelta,
                                        )
                                    }
                                }
                                prevCentroid = centroid
                                prevSpan = span
                                prevAngleDeg = angleDeg
                                // Consume in Initial pass so VerticalPager never scrolls during 2-finger navigation
                                event.changes.forEach { it.consume() }
                            } else {
                                prevCentroid = null
                                prevSpan = null
                                prevAngleDeg = null
                                if (twoFingerActive) {
                                    // Keep consuming until the last finger lifts so release doesn't trigger a page swipe
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            val nextFollow = !latestFollowRucker
                            if (!nextFollow) {
                                // Preserve current centered viewport & heading seamlessly when unlocking
                                unlockedMapBearing = latestMapTrueBearing
                                manualCamera = latestActiveCamera?.copy(
                                    bearingDegrees = latestMapTrueBearing.toDouble(),
                                )
                            } else {
                                manualCamera = null
                            }
                            followRucker = nextFollow
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                    )
                },
        )

        // Top fade + compact SAT/TOPO & MAG/TRUE controls inset inside the perimeter compass ring
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            palette.mapScrim.copy(alpha = 0.85f),
                            Color.Transparent,
                        ),
                    ),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.mapScrim.copy(alpha = 0.80f))
                            .border(1.dp, palette.surfaceBorder, RoundedCornerShape(10.dp))
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        MapTypePreference.entries.forEach { option ->
                            val isSelected = activeMapType == option
                            val shortBtnLabel = if (option == MapTypePreference.SATELLITE) "SAT" else "TOPO"
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) palette.primaryAccent else Color.Transparent)
                                    .clickable(role = Role.RadioButton) {
                                        localMapType = option
                                        onMapTypeChange?.invoke(option)
                                    }
                                    .semantics { selected = isSelected }
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = shortBtnLabel,
                                    fontSize = 8.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) palette.onPrimaryAccent else palette.textPrimary,
                                )
                            }
                        }
                    }

                    // Compact one-tap Magnetic / True North switch
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.mapScrim.copy(alpha = 0.82f))
                            .border(
                                width = 1.dp,
                                color = syncAccentColor.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable(role = Role.Button) {
                                val next = !activeUseTrueNorth
                                localUseTrueNorth = next
                                onUseTrueNorthChange?.invoke(next)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            .padding(horizontal = 6.dp, vertical = 2.5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (activeUseTrueNorth) "TRUE" else "MAG",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = syncAccentColor,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (alertText != null) "$headingBadgeText • $alertText" else headingBadgeText,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (alertText != null) alertColor else syncAccentColor.copy(alpha = 0.92f),
                )
            }
        }

        // Empty GPS state overlay (positioned cleanly below the centered beacon)
        if (validTrackPoints.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Acquiring GPS...",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textMuted,
                )
            }
        }

        // Bottom Current Pace, Average Pace & Distance HUD scrim (inset cleanly within round bezel)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.mapScrim.copy(alpha = 0.86f),
                            palette.mapScrim.copy(alpha = 0.96f),
                        ),
                    ),
                )
                .padding(top = 8.dp, bottom = 26.dp, start = 28.dp, end = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Current Pace readout
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CUR ${units.paceUnit.shortLabel}",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = curPaceStr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (liveMetrics.isPaceOffTarget) palette.alertColor else palette.textPrimary,
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(palette.surfaceBorder),
                )

                // Average Pace readout
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "AVG ${units.paceUnit.shortLabel}",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = avgPaceStr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.avgPaceColor,
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(palette.surfaceBorder),
                )

                // Distance readout
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "DIST (${units.distanceUnit.shortLabel})",
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textMuted,
                    )
                    Text(
                        text = distStr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.distanceColor,
                    )
                }
            }
        }

        // Live perimeter compass synchronized with map bearing (always-green N & North arrow;
        // slight green outer ring when locked/compass-coordinated, slight red when unlocked/map-coordinated).
        WearPerimeterCompassOverlay(
            headingDegrees = displayedCompassHeading.azimuthDegrees,
            hasLiveReading = displayedCompassHeading.hasLiveReading,
            ringCoordinationTint = followRucker,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun TrackMapCanvas(
    trackPoints: List<TrackPoint>,
    camera: WearMapCamera?,
    fallbackBearingDeg: Float,
    baseTileSizePx: Float,
    mapType: MapTypePreference,
    nightMode: NightModePreference,
    tileLoadRevision: Int,
    followRucker: Boolean,
    ruckerMarkerPos: RuckerMarkerPositionHolder,
    palette: WearColorPalette,
    modifier: Modifier = Modifier,
) {
    // Red Night Vision monochrome red matrix so map tiles emit zero blue/green glare
    val redNvFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.32f, 0.45f, 0.13f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }

    val ruckerColor = if (followRucker) RUCKER_LOCKED_COLOR else RUCKER_UNLOCKED_COLOR
    val ruckerHaloColor = if (followRucker) RUCKER_LOCKED_HALO else RUCKER_UNLOCKED_HALO

    Canvas(modifier = modifier) {
        // Read revision so Canvas redraws as tiles complete loading
        val unusedRevision = tileLoadRevision
        val w = size.width
        val h = size.height
        ruckerMarkerPos.canvasWidth = w
        ruckerMarkerPos.canvasHeight = h

        val leftPad = 32.dp.toPx()
        val rightPad = 32.dp.toPx()
        val topPad = 40.dp.toPx()
        val bottomPad = 76.dp.toPx()

        val plotWidth = (w - leftPad - rightPad).coerceAtLeast(1f)
        val plotHeight = (h - topPad - bottomPad).coerceAtLeast(1f)
        val plotCenterX = leftPad + (plotWidth / 2f)
        val plotCenterY = topPad + (plotHeight / 2f)
        val pivot = Offset(plotCenterX, plotCenterY)
        val bearingDeg = (camera?.bearingDegrees?.toFloat() ?: fallbackBearingDeg)

        // Draw offline / fallback map backdrop matching Satellite vs Topographic style
        // Solid base stays unrotated so no blank corners appear; contour/grid lines rotate with map bearing.
        if (mapType == MapTypePreference.TOPOGRAPHIC) {
            val topoBase = when (nightMode) {
                NightModePreference.RED_NIGHT_VISION -> Color(0xFF0A0202)
                NightModePreference.LIGHT -> Color(0xFFF0ECDF)
                else -> Color(0xFF141A15)
            }
            drawRect(color = topoBase)
            rotate(degrees = -bearingDeg, pivot = pivot) {
                drawTopoFallbackContours(w, h, nightMode)
            }
        } else {
            rotate(degrees = -bearingDeg, pivot = pivot) {
                drawSatelliteFallbackBackground(w, h, palette)
            }
        }

        if (trackPoints.isEmpty()) {
            val center = Offset(w / 2f, h * 0.44f)
            ruckerMarkerPos.offset = center
            drawCircle(color = ruckerHaloColor, radius = 14.dp.toPx(), center = center)
            drawCircle(color = ruckerColor, radius = 4.5.dp.toPx(), center = center)
            return@Canvas
        }

        // Compute Web Mercator screen scale so tiles AND GPS track share exact pixel alignment
        // during both locked heading-up tracking and smooth two-finger pan/zoom/rotate navigation
        val cam = camera ?: return@Canvas
        val tileZoom = cam.tileZoom
        val centerTileX = cam.centerTileX
        val centerTileY = cam.centerTileY
        val tileCoords = trackPoints.map { latLonToTileCoords(it.latitude, it.longitude, tileZoom) }
        val tileSizePx = (baseTileSizePx * cam.fractionalTileScale).toFloat()

        // Draw cached Esri Satellite or Topographic slippy map tiles rotated to match compass bearing
        val maxTile = (1 shl tileZoom) - 1
        val centerTileXi = floor(centerTileX).toInt()
        val centerTileYi = floor(centerTileY).toInt()
        val tileFilter = if (nightMode == NightModePreference.RED_NIGHT_VISION) redNvFilter else null
        val tileAlpha = when {
            nightMode == NightModePreference.RED_NIGHT_VISION -> 0.85f
            mapType == MapTypePreference.TOPOGRAPHIC -> 0.90f
            else -> 0.85f
        }
        var drewAnyTile = false
        rotate(degrees = -bearingDeg, pivot = pivot) {
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = (centerTileXi + dx).coerceIn(0, maxTile)
                    val ty = (centerTileYi + dy).coerceIn(0, maxTile)
                    val tileBmp = WearMapTileCache.get(mapType, tileZoom, tx, ty) ?: continue
                    val left = (plotCenterX + ((tx - centerTileX) * tileSizePx)).roundToInt()
                    val top = (plotCenterY + ((ty - centerTileY) * tileSizePx)).roundToInt()
                    val sizeInt = (tileSizePx + 1f).roundToInt()
                    drawImage(
                        image = tileBmp,
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(sizeInt, sizeInt),
                        alpha = tileAlpha,
                        colorFilter = tileFilter,
                    )
                    drewAnyTile = true
                }
            }
        }
        if (drewAnyTile && nightMode != NightModePreference.LIGHT && nightMode != NightModePreference.RED_NIGHT_VISION) {
            // Subtle contrast scrim so the track pops crisply over bright imagery/topo tiles
            drawRect(color = Color.Black.copy(alpha = 0.22f))
        }
        if (unusedRevision < 0) return@Canvas

        rotate(degrees = -bearingDeg, pivot = pivot) {
            if (trackPoints.size == 1) {
                val (tx, ty) = tileCoords.first()
                val pos = Offset(
                    x = plotCenterX + ((tx - centerTileX) * tileSizePx).toFloat(),
                    y = plotCenterY + ((ty - centerTileY) * tileSizePx).toFloat(),
                )
                ruckerMarkerPos.offset = pos
                drawCircle(color = ruckerHaloColor, radius = 14.dp.toPx(), center = pos)
                drawCircle(color = palette.mapMarkerOutline, radius = 6.dp.toPx(), center = pos)
                drawCircle(color = ruckerColor, radius = 4.2.dp.toPx(), center = pos)
                return@rotate
            }

            val screenPoints = tileCoords.map { (tx, ty) ->
                Offset(
                    x = plotCenterX + ((tx - centerTileX) * tileSizePx).toFloat(),
                    y = plotCenterY + ((ty - centerTileY) * tileSizePx).toFloat(),
                )
            }

            val path = Path().apply {
                moveTo(screenPoints.first().x, screenPoints.first().y)
                for (i in 1 until screenPoints.size) {
                    if (trackPoints[i].isSegmentBreak) {
                        moveTo(screenPoints[i].x, screenPoints[i].y)
                    } else {
                        lineTo(screenPoints[i].x, screenPoints[i].y)
                    }
                }
            }

            // Glow halo beneath track
            drawPath(
                path = path,
                color = palette.mapTrackGlow,
                style = Stroke(
                    width = 8.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Crisp primary route polyline
            drawPath(
                path = path,
                color = palette.mapTrackStroke,
                style = Stroke(
                    width = 3.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Start marker
            val startPt = screenPoints.first()
            drawCircle(color = palette.mapMarkerOutline, radius = 4.5.dp.toPx(), center = startPt)
            drawCircle(color = palette.mapStartMarker, radius = 3.dp.toPx(), center = startPt)

            // Current rucker position marker (green when map follows/centers on rucker, red when unlocked)
            val currentPt = screenPoints.last()
            ruckerMarkerPos.offset = currentPt
            drawCircle(color = ruckerHaloColor, radius = 12.dp.toPx(), center = currentPt)

            var prevPt: Offset? = null
            if (!trackPoints.last().isSegmentBreak) {
                for (i in (screenPoints.size - 2) downTo 0) {
                    val candidate = screenPoints[i]
                    val dx = currentPt.x - candidate.x
                    val dy = currentPt.y - candidate.y
                    if ((dx * dx + dy * dy) > 4f) {
                        prevPt = candidate
                        break
                    }
                    if (trackPoints[i].isSegmentBreak) break
                }
            }
            if (prevPt != null) {
                val angle = atan2(
                    (currentPt.y - prevPt.y).toDouble(),
                    (currentPt.x - prevPt.x).toDouble(),
                )
                val tipDist = 11.5.dp.toPx()
                val wingDist = 5.8.dp.toPx()
                val tip = Offset(
                    currentPt.x + (cos(angle) * tipDist).toFloat(),
                    currentPt.y + (sin(angle) * tipDist).toFloat(),
                )
                val leftWing = Offset(
                    currentPt.x + (cos(angle + 2.35) * wingDist).toFloat(),
                    currentPt.y + (sin(angle + 2.35) * wingDist).toFloat(),
                )
                val rightWing = Offset(
                    currentPt.x + (cos(angle - 2.35) * wingDist).toFloat(),
                    currentPt.y + (sin(angle - 2.35) * wingDist).toFloat(),
                )
                val arrowPath = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(leftWing.x, leftWing.y)
                    lineTo(rightWing.x, rightWing.y)
                    close()
                }
                drawPath(path = arrowPath, color = ruckerColor)
            }

            drawCircle(color = palette.mapMarkerOutline, radius = 5.2.dp.toPx(), center = currentPt)
            drawCircle(color = ruckerColor, radius = 3.5.dp.toPx(), center = currentPt)
        }
    }
}

private fun DrawScope.drawSatelliteFallbackBackground(w: Float, h: Float, palette: WearColorPalette) {
    val gridStep = 28.dp.toPx()
    val startX = -w * 0.5f
    val endX = w * 1.5f
    val startY = -h * 0.5f
    val endY = h * 1.5f
    var x = startX
    while (x < endX) {
        drawLine(color = palette.mapGrid, start = Offset(x, startY), end = Offset(x, endY), strokeWidth = 1f)
        x += gridStep
    }
    var y = startY
    while (y < endY) {
        drawLine(color = palette.mapGrid, start = Offset(startX, y), end = Offset(endX, y), strokeWidth = 1f)
        y += gridStep
    }
    val center = Offset(w / 2f, h * 0.44f)
    listOf(0.18f, 0.34f).forEach { fraction ->
        drawCircle(
            color = palette.mapRing,
            radius = min(w, h) * fraction,
            center = center,
            style = Stroke(width = 1f),
        )
    }
}

private fun DrawScope.drawTopoFallbackContours(
    w: Float,
    h: Float,
    nightMode: NightModePreference,
) {
    val contourMinor = when (nightMode) {
        NightModePreference.RED_NIGHT_VISION -> Color(0xFF330A0A)
        NightModePreference.LIGHT -> Color(0xFFC9BEA5)
        else -> Color(0xFF283629)
    }
    val contourIndex = when (nightMode) {
        NightModePreference.RED_NIGHT_VISION -> Color(0xFF521212)
        NightModePreference.LIGHT -> Color(0xFFA89674)
        else -> Color(0xFF3E5240)
    }

    // Smooth organic topographic elevation contour loops (index + intermediate contours)
    val peaks = listOf(
        Triple(w * 0.32f, h * 0.34f, 6),
        Triple(w * 0.72f, h * 0.56f, 5),
    )
    for ((px, py, rings) in peaks) {
        for (ring in 1..rings) {
            val rx = ring * 22.dp.toPx()
            val ry = ring * 16.dp.toPx()
            val isIndex = ring % 3 == 0
            val contourPath = Path()
            val steps = 36
            for (s in 0..steps) {
                val theta = (s.toDouble() / steps.toDouble()) * 2.0 * PI
                val wobble = 1.0 + 0.14 * sin(theta * 3.0 + ring) + 0.08 * cos(theta * 2.0)
                val cx = px + (cos(theta) * rx * wobble).toFloat()
                val cy = py + (sin(theta) * ry * wobble).toFloat()
                if (s == 0) contourPath.moveTo(cx, cy) else contourPath.lineTo(cx, cy)
            }
            contourPath.close()
            drawPath(
                path = contourPath,
                color = if (isIndex) contourIndex else contourMinor,
                style = Stroke(width = if (isIndex) 1.5.dp.toPx() else 0.9.dp.toPx()),
            )
        }
    }
}

@Preview(name = "Live Track Map (Centered / Green)", device = "id:wearos_large_round")
@Composable
private fun LiveMapPanePreview() {
    val sampleTrack = listOf(
        TrackPoint(37.4220, -122.0840),
        TrackPoint(37.4226, -122.0835),
        TrackPoint(37.4234, -122.0831),
        TrackPoint(37.4242, -122.0820),
        TrackPoint(37.4248, -122.0808),
        TrackPoint(37.4245, -122.0796),
        TrackPoint(37.4236, -122.0792),
        TrackPoint(37.4228, -122.0799),
        TrackPoint(37.4223, -122.0811),
        TrackPoint(37.4231, -122.0817),
    )
    MaterialTheme {
        LiveMapPane(
            trackingState = TrackingState.TRACKING,
            liveMetrics = LiveMetrics(
                durationSeconds = 2645L,
                distanceMeters = 4828.0,
                currentPaceSecPerMile = 865.0,
                avgPaceSecPerMile = 882.0,
                trackPoints = sampleTrack,
            ),
            mapType = MapTypePreference.TOPOGRAPHIC,
            initialFollowRucker = true,
        )
    }
}

@Preview(name = "Live Track Map (Unlocked / Red)", device = "id:wearos_large_round")
@Composable
private fun LiveMapPaneUnlockedPreview() {
    val sampleTrack = listOf(
        TrackPoint(37.4220, -122.0840),
        TrackPoint(37.4226, -122.0835),
        TrackPoint(37.4234, -122.0831),
        TrackPoint(37.4242, -122.0820),
        TrackPoint(37.4248, -122.0808),
        TrackPoint(37.4245, -122.0796),
        TrackPoint(37.4236, -122.0792),
        TrackPoint(37.4228, -122.0799),
        TrackPoint(37.4223, -122.0811),
        TrackPoint(37.4231, -122.0817),
    )
    MaterialTheme {
        LiveMapPane(
            trackingState = TrackingState.TRACKING,
            liveMetrics = LiveMetrics(
                durationSeconds = 2645L,
                distanceMeters = 4828.0,
                currentPaceSecPerMile = 865.0,
                avgPaceSecPerMile = 882.0,
                trackPoints = sampleTrack,
            ),
            mapType = MapTypePreference.TOPOGRAPHIC,
            initialFollowRucker = false,
        )
    }
}
