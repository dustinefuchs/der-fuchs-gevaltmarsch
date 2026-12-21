package com.example.derfuchsgevaltmarsch.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewParent
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.StandardScaleGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.abs

private const val ESRI_SATELLITE_LAYER_ID = "esri-satellite-layer"
private const val ESRI_TOPO_LAYER_ID = "esri-topo-layer"

private const val TRACK_GHOST_SOURCE_ID = "ruck-track-ghost-source"
private const val TRACK_ROUTE_SOURCE_ID = "ruck-track-route-source"
private const val TRACK_SEGMENTS_SOURCE_ID = "ruck-track-segments-source"

private const val TRACK_GHOST_LAYER_ID = "ruck-track-ghost-layer"
private const val TRACK_CASING_LAYER_ID = "ruck-track-casing-layer"
private const val TRACK_GLOW_LAYER_ID = "ruck-track-glow-layer"
private const val TRACK_SPEED_LAYER_ID = "ruck-track-speed-layer"
private const val TRACK_SEGMENTS_CASING_LAYER_ID = "ruck-track-segments-casing-layer"
private const val TRACK_SEGMENTS_GLOW_LAYER_ID = "ruck-track-segments-glow-layer"
private const val TRACK_SEGMENTS_SPEED_LAYER_ID = "ruck-track-segments-speed-layer"

private const val DEFAULT_LIVE_ZOOM = 16.2

/**
 * Immutable snapshot of a MapLibre viewport (center, zoom, bearing) used to preserve
 * exact camera framing when switching between embedded and full-screen map views.
 */
@Immutable
data class MapCameraSnapshot(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
    val bearingDegrees: Double = 0.0,
) {
    fun isValid(): Boolean =
        GpsLocationFilter.isValidCoordinate(latitude, longitude) &&
            zoom.isFinite() && zoom > 0.0 &&
            bearingDegrees.isFinite()
}

private class LockedCameraTracker {
    var lastUpdateUptimeMs: Long = 0L
    var lastLat: Double = Double.NaN
    var lastLng: Double = Double.NaN
    var lastBearingDeg: Float = Float.NaN

    fun clearTarget() {
        lastLat = Double.NaN
        lastLng = Double.NaN
    }

    fun resetAll() {
        lastUpdateUptimeMs = 0L
        lastLat = Double.NaN
        lastLng = Double.NaN
        lastBearingDeg = Float.NaN
    }
}

private fun buildLineGradientExpression(stops: List<HeatmapGradientStop>): Expression {
    if (stops.size < 2) {
        return Expression.interpolate(
            Expression.linear(),
            Expression.lineProgress(),
            Expression.stop(0.0, Expression.rgb(0x00, 0xE6, 0x76)),
            Expression.stop(1.0, Expression.rgb(0x00, 0xE6, 0x76)),
        )
    }
    val exprStops = Array(stops.size) { idx ->
        val s = stops[idx]
        Expression.stop(s.progress, Expression.rgb(s.red, s.green, s.blue))
    }
    return Expression.interpolate(
        Expression.linear(),
        Expression.lineProgress(),
        *exprStops,
    )
}

/**
 * Host container enforcing two-finger minimum gestures on the embedded MapLibre [MapView].
 *
 * - Single-finger vertical drags pass through cleanly to any parent Compose `verticalScroll`.
 * - As soon as 2 or more fingers touch the map pane, parent scroll interception is disallowed
 *   and MapLibre scroll/zoom/rotate gestures are activated until all fingers lift.
 */
@SuppressLint("ViewConstructor")
private class TwoFingerMapContainer(
    context: Context,
    mapView: MapView,
) : FrameLayout(context) {

    var mapLibreMap: MapLibreMap? = null
    var allowSingleFingerPan: Boolean = false
    var isLockedMode: Boolean = false
    var onTwoFingerGestureChange: ((Boolean) -> Unit)? = null
    var onDoubleTap: (() -> Unit)? = null

    private var twoFingerGestureActive: Boolean = false
    private var suppressUntilUp: Boolean = false

    private val doubleTapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val callback = onDoubleTap ?: return false
                suppressUntilUp = true
                callback.invoke()
                return true
            }
        },
    )

    init {
        addView(
            mapView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    private fun setParentsDisallowIntercept(disallow: Boolean) {
        var current: ViewParent? = parent
        while (current != null) {
            current.requestDisallowInterceptTouchEvent(disallow)
            current = current.parent
        }
    }

    private fun setTwoFingerActive(active: Boolean) {
        if (twoFingerGestureActive != active) {
            twoFingerGestureActive = active
            onTwoFingerGestureChange?.invoke(active)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        val pointerCount = ev.pointerCount

        if (suppressUntilUp) {
            if (action == MotionEvent.ACTION_DOWN) {
                suppressUntilUp = false
            } else {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    suppressUntilUp = false
                    setParentsDisallowIntercept(false)
                }
                return true
            }
        }

        if (!twoFingerGestureActive && pointerCount == 1) {
            if (doubleTapDetector.onTouchEvent(ev) && suppressUntilUp) {
                // Cancel any partial touch sequence in MapView so micro-movement on the
                // second tap never registers as a pan gesture.
                val cancelEv = MotionEvent.obtain(ev)
                cancelEv.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancelEv)
                cancelEv.recycle()
                return true
            }
        }

        // In full-screen map mode there is no outer scrolling container, so allow natural
        // 1-finger pan + 2-finger rotate when unlocked; in locked mode only pinch-zoom and
        // double-tap unlock are permitted.
        if (allowSingleFingerPan) {
            mapLibreMap?.uiSettings?.apply {
                isScrollGesturesEnabled = !isLockedMode
                isRotateGesturesEnabled = !isLockedMode
            }
            when (action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> {
                    setParentsDisallowIntercept(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    setParentsDisallowIntercept(false)
                }
            }
            return super.dispatchTouchEvent(ev)
        }

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                setTwoFingerActive(false)
                mapLibreMap?.uiSettings?.apply {
                    isScrollGesturesEnabled = false
                    isRotateGesturesEnabled = !isLockedMode
                }
                setParentsDisallowIntercept(false)
                super.dispatchTouchEvent(ev)
                // Return true so we keep receiving ACTION_POINTER_DOWN if a second finger lands,
                // while leaving parent intercept allowed so a 1-finger vertical drag scrolls the page.
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerCount >= 2) {
                    setTwoFingerActive(true)
                    mapLibreMap?.uiSettings?.apply {
                        isScrollGesturesEnabled = !isLockedMode
                        isRotateGesturesEnabled = !isLockedMode
                    }
                    setParentsDisallowIntercept(true)
                }
                return super.dispatchTouchEvent(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                return if (pointerCount >= 2) {
                    setTwoFingerActive(true)
                    mapLibreMap?.uiSettings?.apply {
                        isScrollGesturesEnabled = !isLockedMode
                        isRotateGesturesEnabled = !isLockedMode
                    }
                    setParentsDisallowIntercept(true)
                    super.dispatchTouchEvent(ev)
                } else if (twoFingerGestureActive) {
                    // User lifted one finger at the end of a 2-finger gesture: hold scroll lock
                    // until ACTION_UP so the outer screen never jerks, but disable 1-finger map pan.
                    mapLibreMap?.uiSettings?.isScrollGesturesEnabled = false
                    setParentsDisallowIntercept(true)
                    super.dispatchTouchEvent(ev)
                } else {
                    // Single-finger drag: let the parent Compose ScrollState handle page scrolling.
                    mapLibreMap?.uiSettings?.isScrollGesturesEnabled = false
                    setParentsDisallowIntercept(false)
                    false
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Remaining pointers after this pointer leaves
                val remaining = pointerCount - 1
                if (remaining < 2) {
                    mapLibreMap?.uiSettings?.isScrollGesturesEnabled = false
                }
                return super.dispatchTouchEvent(ev)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mapLibreMap?.uiSettings?.isScrollGesturesEnabled = false
                setParentsDisallowIntercept(false)
                val handled = super.dispatchTouchEvent(ev)
                setTwoFingerActive(false)
                return handled
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

@Composable
fun SatelliteMapView(
    samples: List<RuckSample>,
    modifier: Modifier = Modifier,
    selectedSampleIndex: Int = 0,
    units: UnitPreferences = UnitPreferences(),
    mapType: MapTypePreference = MapTypePreference.SATELLITE,
    onMapTypeChange: ((MapTypePreference) -> Unit)? = null,
    isLiveMode: Boolean = false,
    showFollowToggle: Boolean = isLiveMode,
    followRucker: Boolean = isLiveMode,
    onFollowRuckerChange: ((Boolean) -> Unit)? = null,
    onMapGestureActiveChange: ((Boolean) -> Unit)? = null,
    isFullScreen: Boolean = false,
    onToggleFullScreen: (() -> Unit)? = null,
    bottomOverlayPadding: Dp = 8.dp,
    showBottomOverlays: Boolean = true,
    hintBelowMapTypeToggle: String? = null,
    targetMapBearingDegrees: Float? = null,
    onCameraBearingChange: ((Float) -> Unit)? = null,
    onMetersPerPixelChange: ((Double) -> Unit)? = null,
    initialCameraSnapshot: MapCameraSnapshot? = null,
    onCameraSnapshotChange: ((MapCameraSnapshot) -> Unit)? = null,
    cornerRadius: Dp = if (isFullScreen) 0.dp else 12.dp,
    activeWindowStartIndex: Int? = null,
    activeWindowEndIndex: Int? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    remember { MapLibre.getInstance(context) }

    val mapView = remember { MapView(context) }
    val container = remember { TwoFingerMapContainer(context, mapView) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var localMapType by remember(mapType) { mutableStateOf(mapType) }
    var localFollow by remember(isLiveMode) { mutableStateOf(isLiveMode) }
    var currentCameraBearingDeg by remember {
        mutableFloatStateOf(
            initialCameraSnapshot?.takeIf { it.isValid() }?.bearingDegrees?.toFloat() ?: 0f,
        )
    }
    var isUserScaling by remember { mutableStateOf(false) }
    var isRelocking by remember { mutableStateOf(false) }
    var mapViewportSize by remember { mutableStateOf(IntSize.Zero) }
    val foxScreenOffsetState = remember { mutableStateOf<Offset?>(null) }
    val lockedCameraTracker = remember { LockedCameraTracker() }

    // Pre-render crisp Fox marker bitmaps once for the hardware-accelerated Compose overlay
    // (avoids MapLibre GL GeoJSON SymbolLayer tile-rebuild / collision flickering during rotation).
    val foxDefaultBitmap = remember { createFoxMarkerBitmap(sizePx = 104).asImageBitmap() }
    val foxLockedBitmap = remember {
        createFoxMarkerBitmap(sizePx = 144, haloColor = 0xFF00E676.toInt()).asImageBitmap()
    }
    val foxUnlockedBitmap = remember {
        createFoxMarkerBitmap(sizePx = 144, haloColor = 0xFFFF3B30.toInt()).asImageBitmap()
    }

    val activeMapType = if (onMapTypeChange != null) mapType else localMapType
    val activeFollow = if (onFollowRuckerChange != null) followRucker else localFollow
    val isStrictlyLocked = isLiveMode && activeFollow
    container.allowSingleFingerPan = isFullScreen
    container.isLockedMode = isStrictlyLocked

    val latestFollowState by rememberUpdatedState(activeFollow)
    val latestOnFollowChange by rememberUpdatedState(onFollowRuckerChange)
    val latestOnGestureChange by rememberUpdatedState(onMapGestureActiveChange)
    val latestTargetMapBearing by rememberUpdatedState(targetMapBearingDegrees)
    val latestOnCameraBearingChange by rememberUpdatedState(onCameraBearingChange)
    val latestOnMetersPerPixelChange by rememberUpdatedState(onMetersPerPixelChange)
    val latestInitialCameraSnapshot by rememberUpdatedState(initialCameraSnapshot)
    val latestOnCameraSnapshotChange by rememberUpdatedState(onCameraSnapshotChange)
    val latestMapLibreMap by rememberUpdatedState(mapLibreMap)
    val latestShowFollowToggle by rememberUpdatedState(showFollowToggle)
    val latestIsLiveMode by rememberUpdatedState(isLiveMode)
    val latestIsFullScreen by rememberUpdatedState(isFullScreen)
    val latestIsRelocking by rememberUpdatedState(isRelocking)
    val latestViewportSize by rememberUpdatedState(mapViewportSize)

    // Filter out any pre-GPS-lock (0.0, 0.0) or non-finite samples so tracks always start at
    // the real initial GPS point instead of Null Island (0, 0).
    val validSamples = remember(samples) {
        GpsLocationFilter.filterValidSamples(samples)
    }
    val latestLiveSample = validSamples.lastOrNull()
    val latestValidSamples by rememberUpdatedState(validSamples)
    val selectedSample = remember(samples, selectedSampleIndex) {
        GpsLocationFilter.resolveValidSampleAt(samples, selectedSampleIndex)
    }
    val activeFoxSample = if (isLiveMode) latestLiveSample else selectedSample
    val latestActiveFoxSample by rememberUpdatedState(activeFoxSample)
    val (minSpeedMps, maxSpeedMps) = remember(validSamples) {
        SpeedHeatmapPalette.computeSpeedBounds(validSamples)
    }

    // Reset initial camera fit when switching to a completely different workout in Data View
    val trackIdentityKey = remember(validSamples.firstOrNull()?.timestampEpochMillis, isLiveMode) {
        if (isLiveMode) -1L else (validSamples.firstOrNull()?.timestampEpochMillis ?: 0L)
    }
    var hasInitializedCamera by remember(trackIdentityKey) { mutableStateOf(false) }

    LaunchedEffect(trackIdentityKey) {
        isRelocking = false
        lockedCameraTracker.resetAll()
    }

    fun persistCurrentCameraSnapshot(map: MapLibreMap?) {
        if (!hasInitializedCamera || map == null) return
        val camPos = map.cameraPosition
        val target = camPos.target ?: return
        val snapshot = MapCameraSnapshot(
            latitude = target.latitude,
            longitude = target.longitude,
            zoom = camPos.zoom,
            bearingDegrees = PhoneCompassAndScaleMath.normalizeDegrees(camPos.bearing.toFloat()).toDouble(),
        )
        if (snapshot.isValid()) {
            latestOnCameraSnapshotChange?.invoke(snapshot)
        }
    }

    fun updateFoxOverlayPosition() {
        val sample = latestActiveFoxSample
        if (sample == null) {
            foxScreenOffsetState.value = null
            return
        }
        val vp = latestViewportSize
        if (latestIsLiveMode && latestFollowState && !latestIsRelocking) {
            if (vp.width > 0 && vp.height > 0) {
                foxScreenOffsetState.value = Offset(vp.width / 2f, vp.height / 2f)
                return
            }
        }
        val map = latestMapLibreMap ?: return
        val projected = map.projection.toScreenLocation(LatLng(sample.latitude, sample.longitude))
        if (projected.x.isFinite() && projected.y.isFinite()) {
            foxScreenOffsetState.value = Offset(projected.x, projected.y)
        }
    }

    // Enforce strict gesture lock: in live locked mode, manual pan & rotate are disabled
    // (only pinch-to-zoom centered on the Fox and double-tap to unlock are allowed).
    LaunchedEffect(mapLibreMap, isStrictlyLocked, isFullScreen, mapViewportSize) {
        val map = mapLibreMap ?: return@LaunchedEffect
        map.uiSettings.apply {
            isScrollGesturesEnabled = !isStrictlyLocked && isFullScreen
            isRotateGesturesEnabled = !isStrictlyLocked
            isZoomGesturesEnabled = true
            isTiltGesturesEnabled = false
            isDoubleTapGesturesEnabled = false
            isQuickZoomGesturesEnabled = false
            focalPoint = if (isStrictlyLocked && mapViewportSize.width > 0 && mapViewportSize.height > 0) {
                PointF(mapViewportSize.width / 2f, mapViewportSize.height / 2f)
            } else {
                null
            }
        }
    }

    // Clear cached locked target whenever Follow is turned off so re-locking snaps cleanly
    LaunchedEffect(activeFollow) {
        if (!activeFollow) {
            isRelocking = false
            lockedCameraTracker.clearTarget()
        }
    }

    DisposableEffect(mapView) {
        container.onTwoFingerGestureChange = { active ->
            latestOnGestureChange?.invoke(active)
        }
        container.onDoubleTap = {
            if (latestIsLiveMode && latestShowFollowToggle) {
                val next = !latestFollowState
                if (latestOnFollowChange != null) {
                    latestOnFollowChange?.invoke(next)
                } else {
                    localFollow = next
                }
                container.isLockedMode = next
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val map = latestMapLibreMap
                if (next) {
                    map?.uiSettings?.apply {
                        isScrollGesturesEnabled = false
                        isRotateGesturesEnabled = false
                        val vp = latestViewportSize
                        focalPoint = if (vp.width > 0 && vp.height > 0) {
                            PointF(vp.width / 2f, vp.height / 2f)
                        } else {
                            null
                        }
                    }
                    val latest = latestValidSamples.lastOrNull()
                    if (map != null && latest != null) {
                        val zoom = map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: DEFAULT_LIVE_ZOOM
                        val bearing = PhoneCompassAndScaleMath
                            .resolveLockedMapBearing(latestTargetMapBearing)
                            .toDouble()
                        val nextPos = CameraPosition.Builder()
                            .target(LatLng(latest.latitude, latest.longitude))
                            .zoom(zoom)
                            .bearing(bearing)
                            .tilt(0.0)
                            .padding(0.0, 0.0, 0.0, 0.0)
                            .build()
                        isRelocking = true
                        lockedCameraTracker.clearTarget()
                        map.easeCamera(
                            CameraUpdateFactory.newCameraPosition(nextPos),
                            280,
                            object : MapLibreMap.CancelableCallback {
                                override fun onFinish() {
                                    isRelocking = false
                                    updateFoxOverlayPosition()
                                }

                                override fun onCancel() {
                                    isRelocking = false
                                    updateFoxOverlayPosition()
                                }
                            },
                        )
                    }
                } else {
                    isRelocking = false
                    lockedCameraTracker.clearTarget()
                    map?.uiSettings?.apply {
                        isScrollGesturesEnabled = latestIsFullScreen
                        isRotateGesturesEnabled = true
                        focalPoint = null
                    }
                }
            }
        }
        mapView.onStart()
        mapView.onResume()
        onDispose {
            persistCurrentCameraSnapshot(latestMapLibreMap)
            container.onTwoFingerGestureChange = null
            container.onDoubleTap = null
            latestOnGestureChange?.invoke(false)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val hasTruncatedWindow = !isLiveMode &&
        samples.size >= 2 &&
        activeWindowStartIndex != null &&
        activeWindowEndIndex != null &&
        (activeWindowStartIndex > 0 || activeWindowEndIndex < samples.lastIndex)

    val activeWindowValidSamples = remember(
        samples,
        validSamples,
        hasTruncatedWindow,
        activeWindowStartIndex,
        activeWindowEndIndex,
    ) {
        if (!hasTruncatedWindow) {
            validSamples
        } else {
            val safeStart = activeWindowStartIndex.coerceIn(0, samples.lastIndex)
            val safeEnd = activeWindowEndIndex.coerceIn(safeStart, samples.lastIndex)
            GpsLocationFilter.filterValidSamples(samples.subList(safeStart, safeEnd + 1))
        }
    }

    val ghostSegments = remember(validSamples) {
        GpsLocationFilter.splitIntoTrackSegments(validSamples).filter { it.size >= 2 }
    }

    val activeSegments = remember(activeWindowValidSamples) {
        GpsLocationFilter.splitIntoTrackSegments(activeWindowValidSamples).filter { it.size >= 2 }
    }

    val heatmapTrack = remember(activeSegments, minSpeedMps, maxSpeedMps) {
        if (activeSegments.size == 1) {
            SpeedHeatmapPalette.buildContinuousHeatmapTrack(
                samples = activeSegments.first(),
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
            )
        } else {
            ContinuousHeatmapTrack(emptyList(), emptyList())
        }
    }

    val segmentedHeatmapChunks = remember(activeSegments, minSpeedMps, maxSpeedMps) {
        if (activeSegments.size > 1) {
            SpeedHeatmapPalette.buildSegmentedHeatmapChunks(
                segments = activeSegments,
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
            )
        } else {
            emptyList()
        }
    }

    // Update speed-heatmap route line(s) (GPU line-gradient for continuous 1-segment tracks;
    // disjoint color-bucketed segments for paused multi-segment tracks so NO bridge line is
    // ever drawn across a pause) plus dimmed ghosted full route underneath when scrubbed.
    LaunchedEffect(
        heatmapTrack,
        segmentedHeatmapChunks,
        ghostSegments,
        validSamples,
        hasTruncatedWindow,
        loadedStyle,
        mapLibreMap,
        isLiveMode,
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect

        val ghostSource = style.getSourceAs<GeoJsonSource>(TRACK_GHOST_SOURCE_ID)
        val routeSource = style.getSourceAs<GeoJsonSource>(TRACK_ROUTE_SOURCE_ID)
        val segmentsSource = style.getSourceAs<GeoJsonSource>(TRACK_SEGMENTS_SOURCE_ID)
        val glowLayer = style.getLayerAs<LineLayer>(TRACK_GLOW_LAYER_ID)
        val speedLayer = style.getLayerAs<LineLayer>(TRACK_SPEED_LAYER_ID)

        if (hasTruncatedWindow && ghostSegments.isNotEmpty()) {
            val ghostFeatures = ghostSegments.map { seg ->
                Feature.fromGeometry(
                    LineString.fromLngLats(seg.map { Point.fromLngLat(it.longitude, it.latitude) }),
                )
            }
            ghostSource?.setGeoJson(FeatureCollection.fromFeatures(ghostFeatures))
        } else {
            ghostSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }

        if (segmentedHeatmapChunks.isNotEmpty()) {
            // Multi-segment (paused) route: emit strictly disjoint active segments, zero pause bridge
            routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            val segFeatures = segmentedHeatmapChunks.map { chunk ->
                Feature.fromGeometry(
                    LineString.fromLngLats(chunk.points.map { (lat, lon) -> Point.fromLngLat(lon, lat) }),
                ).apply {
                    addStringProperty("color", chunk.hexColor)
                }
            }
            segmentsSource?.setGeoJson(FeatureCollection.fromFeatures(segFeatures))
        } else if (heatmapTrack.points.size >= 2) {
            // Single continuous segment: GPU line-gradient fast path
            segmentsSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            val allPoints = heatmapTrack.points.map { Point.fromLngLat(it.longitude, it.latitude) }
            routeSource?.setGeoJson(LineString.fromLngLats(allPoints))

            val gradientExpr = buildLineGradientExpression(heatmapTrack.gradientStops)
            glowLayer?.setProperties(PropertyFactory.lineGradient(gradientExpr))
            speedLayer?.setProperties(PropertyFactory.lineGradient(gradientExpr))
        } else {
            routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            segmentsSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }

        if (!isLiveMode && !hasInitializedCamera) {
            if (validSamples.size >= 2) {
                val latLngs = validSamples.map { LatLng(it.latitude, it.longitude) }
                val minLat = latLngs.minOf { it.latitude }
                val maxLat = latLngs.maxOf { it.latitude }
                val minLon = latLngs.minOf { it.longitude }
                val maxLon = latLngs.maxOf { it.longitude }
                if (abs(maxLat - minLat) > 1e-6 || abs(maxLon - minLon) > 1e-6) {
                    val bounds = LatLngBounds.Builder().includes(latLngs).build()
                    map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 56))
                } else {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(latLngs.first(), DEFAULT_LIVE_ZOOM))
                }
                hasInitializedCamera = true
                updateFoxOverlayPosition()
            } else if (validSamples.size == 1) {
                val single = validSamples.first()
                val pos = CameraPosition.Builder()
                    .target(LatLng(single.latitude, single.longitude))
                    .zoom(DEFAULT_LIVE_ZOOM)
                    .tilt(0.0)
                    .padding(0.0, 0.0, 0.0, 0.0)
                    .build()
                map.moveCamera(CameraUpdateFactory.newCameraPosition(pos))
                hasInitializedCamera = true
                updateFoxOverlayPosition()
            }
        }
    }

    // Adapt dimmed ghosted full-route tint to Red Night Vision when active
    LaunchedEffect(loadedStyle, isRedNv) {
        val style = loadedStyle ?: return@LaunchedEffect
        style.getLayerAs<LineLayer>(TRACK_GHOST_LAYER_ID)?.setProperties(
            PropertyFactory.lineColor(if (isRedNv) "#AA3333" else "#CFD8DC"),
        )
    }

    // Single authoritative camera controller for live mode (both initial framing and locked follow).
    // Preserves saved center/zoom/bearing across embedded <-> full-screen transitions in BOTH
    // locked and unlocked modes, and combines GPS + live compass heading in one synchronous
    // moveCamera() call when locked so bearing updates never cancel GPS updates.
    LaunchedEffect(
        mapLibreMap,
        loadedStyle,
        isLiveMode,
        activeFollow,
        latestLiveSample,
        targetMapBearingDegrees,
        isUserScaling,
        isRelocking,
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (loadedStyle == null) return@LaunchedEffect
        if (!isLiveMode || isUserScaling || isRelocking) return@LaunchedEffect

        // Ensure a freshly mounted live MapView is NEVER left at world extent (0,0,z=0),
        // even when entering or exiting full-screen while unlocked.
        if (!hasInitializedCamera) {
            val snap = initialCameraSnapshot?.takeIf { it.isValid() }
            val initPos = when {
                !activeFollow && snap != null -> CameraPosition.Builder()
                    .target(LatLng(snap.latitude, snap.longitude))
                    .zoom(snap.zoom)
                    .bearing(snap.bearingDegrees)
                    .tilt(0.0)
                    .padding(0.0, 0.0, 0.0, 0.0)
                    .build()
                latestLiveSample != null -> {
                    val initZoom = snap?.zoom?.coerceAtLeast(10.0) ?: DEFAULT_LIVE_ZOOM
                    val initBearing = if (activeFollow) {
                        PhoneCompassAndScaleMath.resolveLockedMapBearing(targetMapBearingDegrees).toDouble()
                    } else {
                        0.0
                    }
                    CameraPosition.Builder()
                        .target(LatLng(latestLiveSample.latitude, latestLiveSample.longitude))
                        .zoom(initZoom)
                        .bearing(initBearing)
                        .tilt(0.0)
                        .padding(0.0, 0.0, 0.0, 0.0)
                        .build()
                }
                else -> return@LaunchedEffect
            }
            map.moveCamera(CameraUpdateFactory.newCameraPosition(initPos))
            hasInitializedCamera = true
            if (activeFollow && latestLiveSample != null) {
                lockedCameraTracker.lastLat = latestLiveSample.latitude
                lockedCameraTracker.lastLng = latestLiveSample.longitude
                lockedCameraTracker.lastBearingDeg = initPos.bearing.toFloat()
                lockedCameraTracker.lastUpdateUptimeMs = SystemClock.uptimeMillis()
            }
            updateFoxOverlayPosition()
            persistCurrentCameraSnapshot(map)
            return@LaunchedEffect
        }

        if (!activeFollow) return@LaunchedEffect
        val latest = latestLiveSample ?: return@LaunchedEffect

        val locationChanged = lockedCameraTracker.lastLat != latest.latitude ||
            lockedCameraTracker.lastLng != latest.longitude
        val currentCamBearing = PhoneCompassAndScaleMath.normalizeDegrees(map.cameraPosition.bearing.toFloat())
        val targetBearing = PhoneCompassAndScaleMath.resolveLockedMapBearing(targetMapBearingDegrees)
        val referenceBearing = if (lockedCameraTracker.lastBearingDeg.isFinite()) {
            lockedCameraTracker.lastBearingDeg
        } else {
            currentCamBearing
        }
        val nowMs = SystemClock.uptimeMillis()

        val shouldUpdate = PhoneCompassAndScaleMath.shouldApplyLockedCameraUpdate(
            hasInitializedCamera = hasInitializedCamera,
            locationChanged = locationChanged,
            currentBearingDeg = referenceBearing,
            targetBearingDeg = targetBearing,
            elapsedSinceLastMoveMs = nowMs - lockedCameraTracker.lastUpdateUptimeMs,
        )
        if (!shouldUpdate) return@LaunchedEffect

        val zoom = map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: DEFAULT_LIVE_ZOOM
        val nextPos = CameraPosition.Builder()
            .target(LatLng(latest.latitude, latest.longitude))
            .zoom(zoom)
            .bearing(targetBearing.toDouble())
            .tilt(0.0)
            .padding(0.0, 0.0, 0.0, 0.0)
            .build()
        map.moveCamera(CameraUpdateFactory.newCameraPosition(nextPos))
        lockedCameraTracker.lastLat = latest.latitude
        lockedCameraTracker.lastLng = latest.longitude
        lockedCameraTracker.lastBearingDeg = targetBearing
        lockedCameraTracker.lastUpdateUptimeMs = nowMs
        updateFoxOverlayPosition()
    }

    // Keep the native Compose Fox overlay aligned whenever the active sample, mode, or viewport changes
    LaunchedEffect(activeFoxSample, mapLibreMap, loadedStyle, isLiveMode, activeFollow, isRelocking, mapViewportSize) {
        updateFoxOverlayPosition()
    }

    // Zero-flicker basemap switching between Esri Satellite & Esri Topographic layers
    LaunchedEffect(activeMapType, loadedStyle) {
        val style = loadedStyle ?: return@LaunchedEffect
        val satVis = if (activeMapType == MapTypePreference.SATELLITE) Property.VISIBLE else Property.NONE
        val topoVis = if (activeMapType == MapTypePreference.TOPOGRAPHIC) Property.VISIBLE else Property.NONE
        style.getLayer(ESRI_SATELLITE_LAYER_ID)?.setProperties(PropertyFactory.visibility(satVis))
        style.getLayer(ESRI_TOPO_LAYER_ID)?.setProperties(PropertyFactory.visibility(topoVis))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .onSizeChanged { newSize ->
                mapViewportSize = newSize
            }
            // Compose-level 2-finger guard in Initial pass so parent verticalScroll locks
            // immediately before a single pixel of window scroll occurs.
            .pointerInput(isFullScreen) {
                if (isFullScreen) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            latestOnGestureChange?.invoke(true)
                        } else if (pressedCount == 0) {
                            latestOnGestureChange?.invoke(false)
                        }
                    }
                }
            },
    ) {
        AndroidView(
            factory = {
                mapView.addOnCameraIsChangingListener { updateFoxOverlayPosition() }
                mapView.addOnCameraDidChangeListener { updateFoxOverlayPosition() }

                mapView.getMapAsync { map ->
                    mapLibreMap = map
                    container.mapLibreMap = map
                    val lockedNow = latestIsLiveMode && latestFollowState
                    map.uiSettings.apply {
                        isScrollGesturesEnabled = !lockedNow && latestIsFullScreen
                        isZoomGesturesEnabled = true
                        isRotateGesturesEnabled = !lockedNow
                        isTiltGesturesEnabled = false
                        isDoubleTapGesturesEnabled = false
                        isQuickZoomGesturesEnabled = false
                        isCompassEnabled = false
                        isAttributionEnabled = false
                        isLogoEnabled = false
                        val vp = latestViewportSize
                        focalPoint = if (lockedNow && vp.width > 0 && vp.height > 0) {
                            PointF(vp.width / 2f, vp.height / 2f)
                        } else {
                            null
                        }
                    }

                    // Restore preserved camera center/zoom/bearing immediately on frame 0
                    // (before tiles load) so switching to/from full-screen never flashes world extent.
                    val savedSnap = latestInitialCameraSnapshot?.takeIf { it.isValid() }
                    if (savedSnap != null && !hasInitializedCamera) {
                        val latest = latestValidSamples.lastOrNull()
                        val restoredPos = if (lockedNow && latest != null) {
                            val bearing = PhoneCompassAndScaleMath
                                .resolveLockedMapBearing(latestTargetMapBearing)
                                .toDouble()
                            CameraPosition.Builder()
                                .target(LatLng(latest.latitude, latest.longitude))
                                .zoom(savedSnap.zoom.coerceAtLeast(10.0))
                                .bearing(bearing)
                                .tilt(0.0)
                                .padding(0.0, 0.0, 0.0, 0.0)
                                .build()
                        } else {
                            CameraPosition.Builder()
                                .target(LatLng(savedSnap.latitude, savedSnap.longitude))
                                .zoom(savedSnap.zoom)
                                .bearing(savedSnap.bearingDegrees)
                                .tilt(0.0)
                                .padding(0.0, 0.0, 0.0, 0.0)
                                .build()
                        }
                        map.moveCamera(CameraUpdateFactory.newCameraPosition(restoredPos))
                        hasInitializedCamera = true
                        if (lockedNow && latest != null) {
                            lockedCameraTracker.lastLat = latest.latitude
                            lockedCameraTracker.lastLng = latest.longitude
                            lockedCameraTracker.lastBearingDeg = restoredPos.bearing.toFloat()
                            lockedCameraTracker.lastUpdateUptimeMs = SystemClock.uptimeMillis()
                        }
                    }

                    // Pause programmatic locked-camera moves while the user pinches to zoom,
                    // then re-center cleanly on the Fox at the new zoom level when fingers lift.
                    map.addOnScaleListener(
                        object : MapLibreMap.OnScaleListener {
                            override fun onScaleBegin(detector: StandardScaleGestureDetector) {
                                isUserScaling = true
                            }

                            override fun onScale(detector: StandardScaleGestureDetector) {
                                updateFoxOverlayPosition()
                            }

                            override fun onScaleEnd(detector: StandardScaleGestureDetector) {
                                isUserScaling = false
                                lockedCameraTracker.clearTarget()
                                updateFoxOverlayPosition()
                            }
                        },
                    )

                    var lastReportedBearing = Float.NaN
                    var lastReportedMpp = Double.NaN

                    fun reportCameraState() {
                        val camPos = map.cameraPosition
                        val lat = camPos.target?.latitude
                        if (lat != null) {
                            val mpp = map.projection.getMetersPerPixelAtLatitude(lat)
                            if (mpp.isFinite() && mpp > 0.0) {
                                val mppChanged = lastReportedMpp.isNaN() ||
                                    abs(mpp - lastReportedMpp) / lastReportedMpp.coerceAtLeast(1e-9) >= 0.01
                                if (mppChanged) {
                                    lastReportedMpp = mpp
                                    latestOnMetersPerPixelChange?.invoke(mpp)
                                }
                            }
                        }
                        val bearing = PhoneCompassAndScaleMath.normalizeDegrees(camPos.bearing.toFloat())
                        if (!latestIsFullScreen &&
                            abs(PhoneCompassAndScaleMath.shortestAngleDelta(currentCameraBearingDeg, bearing)) >= 0.5f
                        ) {
                            currentCameraBearingDeg = bearing
                        }
                        if (lastReportedBearing.isNaN() ||
                            abs(PhoneCompassAndScaleMath.shortestAngleDelta(lastReportedBearing, bearing)) >= 0.5f
                        ) {
                            lastReportedBearing = bearing
                            latestOnCameraBearingChange?.invoke(bearing)
                        }
                        persistCurrentCameraSnapshot(map)
                    }

                    map.addOnCameraMoveListener {
                        reportCameraState()
                        updateFoxOverlayPosition()
                    }
                    map.addOnCameraIdleListener {
                        reportCameraState()
                        updateFoxOverlayPosition()
                    }

                    val initialSatVis = if (activeMapType == MapTypePreference.SATELLITE) "visible" else "none"
                    val initialTopoVis = if (activeMapType == MapTypePreference.TOPOGRAPHIC) "visible" else "none"
                    val esriRasterStyleJson = """
                        {
                          "version": 8,
                          "sources": {
                            "esri-satellite": {
                              "type": "raster",
                              "tiles": ["https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"],
                              "tileSize": 256,
                              "attribution": "Tiles © Esri"
                            },
                            "esri-topo": {
                              "type": "raster",
                              "tiles": ["https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/{z}/{y}/{x}"],
                              "tileSize": 256,
                              "attribution": "Tiles © Esri"
                            }
                          },
                          "layers": [
                            {
                              "id": "$ESRI_SATELLITE_LAYER_ID",
                              "type": "raster",
                              "source": "esri-satellite",
                              "minzoom": 0,
                              "maxzoom": 19,
                              "layout": {
                                "visibility": "$initialSatVis"
                              }
                            },
                            {
                              "id": "$ESRI_TOPO_LAYER_ID",
                              "type": "raster",
                              "source": "esri-topo",
                              "minzoom": 0,
                              "maxzoom": 19,
                              "layout": {
                                "visibility": "$initialTopoVis"
                              }
                            }
                          ]
                        }
                    """.trimIndent()

                    map.setStyle(Style.Builder().fromJson(esriRasterStyleJson)) { style ->
                        style.transition = TransitionOptions(0L, 0L, false)

                        // Ghosted full-route source rendered dimmed underneath when inspecting
                        // a truncated timeframe window in Workout Details.
                        style.addSource(
                            GeoJsonSource(
                                TRACK_GHOST_SOURCE_ID,
                                GeoJsonOptions().withTolerance(0.2f),
                            ),
                        )

                        // Single continuous GeoJsonSource with lineMetrics enabled so GPU line-gradient
                        // renders seamlessly at every zoom level without dropping zoomed-out segments.
                        style.addSource(
                            GeoJsonSource(
                                TRACK_ROUTE_SOURCE_ID,
                                GeoJsonOptions()
                                    .withLineMetrics(true)
                                    .withTolerance(0.2f),
                            ),
                        )

                        // Disjoint multi-segment GeoJsonSource used whenever a workout contains one or
                        // more pause breaks so no straight line ever bridges across a pause gap.
                        style.addSource(
                            GeoJsonSource(
                                TRACK_SEGMENTS_SOURCE_ID,
                                GeoJsonOptions().withTolerance(0.2f),
                            ),
                        )

                        val initialGradient = buildLineGradientExpression(emptyList())

                        // Dimmed ghosted full-route underlay (visible only when a truncated timeframe window is active)
                        style.addLayer(
                            LineLayer(TRACK_GHOST_LAYER_ID, TRACK_GHOST_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor(if (isRedNv) "#AA3333" else "#CFD8DC"),
                                PropertyFactory.lineOpacity(0.42f),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 2.6f),
                                        Expression.stop(13.0, 3.6f),
                                        Expression.stop(17.0, 4.6f),
                                    ),
                                ),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )

                        // Zoom-adaptive subtle dark casing underneath for contrast without overpowering
                        // the heatmap colors when zoomed out
                        style.addLayer(
                            LineLayer(TRACK_CASING_LAYER_ID, TRACK_ROUTE_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor("#94000000"),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 4.4f),
                                        Expression.stop(13.0, 6.4f),
                                        Expression.stop(17.0, 8.2f),
                                    ),
                                ),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )

                        // Soft blurred continuous speed-heatmap glow aura
                        style.addLayer(
                            LineLayer(TRACK_GLOW_LAYER_ID, TRACK_ROUTE_SOURCE_ID).withProperties(
                                PropertyFactory.lineGradient(initialGradient),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 7.5f),
                                        Expression.stop(13.0, 11.0f),
                                        Expression.stop(17.0, 14.0f),
                                    ),
                                ),
                                PropertyFactory.lineBlur(4.5f),
                                PropertyFactory.lineOpacity(0.42f),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )

                        // Crisp core continuous GPU-interpolated speed-heatmap track
                        style.addLayer(
                            LineLayer(TRACK_SPEED_LAYER_ID, TRACK_ROUTE_SOURCE_ID).withProperties(
                                PropertyFactory.lineGradient(initialGradient),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 3.2f),
                                        Expression.stop(13.0, 4.6f),
                                        Expression.stop(17.0, 5.8f),
                                    ),
                                ),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )

                        // Multi-segment (paused) track layers with per-feature heatmap colors
                        style.addLayer(
                            LineLayer(TRACK_SEGMENTS_CASING_LAYER_ID, TRACK_SEGMENTS_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor("#94000000"),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 4.4f),
                                        Expression.stop(13.0, 6.4f),
                                        Expression.stop(17.0, 8.2f),
                                    ),
                                ),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )
                        style.addLayer(
                            LineLayer(TRACK_SEGMENTS_GLOW_LAYER_ID, TRACK_SEGMENTS_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor(Expression.get("color")),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 7.5f),
                                        Expression.stop(13.0, 11.0f),
                                        Expression.stop(17.0, 14.0f),
                                    ),
                                ),
                                PropertyFactory.lineBlur(4.5f),
                                PropertyFactory.lineOpacity(0.42f),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )
                        style.addLayer(
                            LineLayer(TRACK_SEGMENTS_SPEED_LAYER_ID, TRACK_SEGMENTS_SOURCE_ID).withProperties(
                                PropertyFactory.lineColor(Expression.get("color")),
                                PropertyFactory.lineWidth(
                                    Expression.interpolate(
                                        Expression.linear(),
                                        Expression.zoom(),
                                        Expression.stop(9.0, 3.2f),
                                        Expression.stop(13.0, 4.6f),
                                        Expression.stop(17.0, 5.8f),
                                    ),
                                ),
                                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                            ),
                        )

                        loadedStyle = style
                        reportCameraState()
                        updateFoxOverlayPosition()
                    }
                }
                container
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Zero-flicker native Compose Fox marker overlay positioned via GPU graphicsLayer
        // (immune to MapLibre GeoJSON symbol tile rebuilds & placement drops during rotation/pan).
        if (activeFoxSample != null && validSamples.isNotEmpty()) {
            val foxSizeDp = if (isLiveMode) 26.dp else 20.dp
            val foxSizePx = with(density) { foxSizeDp.toPx() }
            val foxBitmap = when {
                !isLiveMode -> foxDefaultBitmap
                activeFollow -> foxLockedBitmap
                else -> foxUnlockedBitmap
            }
            Image(
                bitmap = foxBitmap,
                contentDescription = "Rucker position",
                modifier = Modifier
                    .size(foxSizeDp)
                    .graphicsLayer {
                        val pos = foxScreenOffsetState.value
                        if (pos == null) {
                            alpha = 0f
                        } else {
                            alpha = 1f
                            translationX = pos.x - foxSizePx / 2f
                            translationY = pos.y - foxSizePx / 2f
                        }
                    },
            )
        }

        // Cover Null Island (0,0) default tiles until the first valid GPS coordinate arrives
        if (validSamples.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A2421)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Waiting for initial GPS fix...",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Track starts from your first locked GPS position",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                    )
                }
            }
        }

        val topChromeModifier = if (isFullScreen) {
            Modifier.statusBarsPadding().padding(12.dp)
        } else {
            Modifier.padding(8.dp)
        }

        // Top-left Full-Screen Enter / Exit toggle button + compact North arrow on non-full-screen maps
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .then(topChromeModifier),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onToggleFullScreen != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(if (isFullScreen) 10.dp else 8.dp))
                        .background(Color(0xE00D161D))
                        .border(
                            width = 1.dp,
                            color = if (isFullScreen) Color(0xCCFFFFFF) else Color(0x66FFFFFF),
                            shape = RoundedCornerShape(if (isFullScreen) 10.dp else 8.dp),
                        )
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                persistCurrentCameraSnapshot(latestMapLibreMap)
                                onToggleFullScreen()
                            },
                        )
                        .padding(
                            horizontal = if (isFullScreen) 12.dp else 9.dp,
                            vertical = if (isFullScreen) 7.dp else 5.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = if (isFullScreen) "✕ Exit" else "⛶ Full",
                        fontSize = if (isFullScreen) 12.sp else 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }

            if (!isFullScreen) {
                SmallMapNorthArrowBadge(
                    mapBearingDegrees = currentCameraBearingDeg,
                    isLiveMode = isLiveMode,
                    followRucker = activeFollow,
                )
            }
        }

        // Interactive Satellite / Topographic map-type toggle + optional gesture hint card below
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .then(topChromeModifier),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MapTypeToggleOverlay(
                selectedMapType = activeMapType,
                onSelectMapType = { chosen ->
                    localMapType = chosen
                    onMapTypeChange?.invoke(chosen)
                },
            )

            if (hintBelowMapTypeToggle != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isRedNv) Color(0xE0140303) else Color(0xD90D161D))
                        .border(
                            width = 1.dp,
                            color = if (isRedNv) Color(0x77CC3333) else Color(0x44FFFFFF),
                            shape = RoundedCornerShape(7.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = hintBelowMapTypeToggle,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isRedNv) Color(0xFFFF7A7A) else Color(0xFFCFD8DC),
                    )
                }
            }
        }

        if (showBottomOverlays) {
            val bottomChromeModifier = if (isFullScreen) {
                Modifier.navigationBarsPadding()
            } else {
                Modifier
            }

            if (validSamples.size >= 2) {
                SpeedHeatmapLegend(
                    minSpeedMps = minSpeedMps,
                    maxSpeedMps = maxSpeedMps,
                    units = units,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .then(bottomChromeModifier)
                        .padding(start = 10.dp, bottom = bottomOverlayPadding),
                )
            }

            // Subtle navigation hint in bottom-right corner
            if (validSamples.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .then(bottomChromeModifier)
                        .padding(end = 10.dp, bottom = bottomOverlayPadding)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xB80D161D))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = when {
                            isLiveMode && showFollowToggle && activeFollow -> "2× tap unlock • Pinch zoom"
                            isFullScreen && isLiveMode && showFollowToggle -> "2× tap lock • Pan, rotate & pinch"
                            isFullScreen -> "Pan, rotate & pinch"
                            isLiveMode && showFollowToggle -> "2× tap lock • 2-finger pan/rotate"
                            else -> "2-finger pan/zoom"
                        },
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFCFD8DC),
                    )
                }
            }
        }
    }
}

/**
 * Compact circular North arrow badge for non-full-screen maps.
 * The bright-green North pointer rotates with `-mapBearingDegrees` so it always points to
 * North on the map, while the ring subtly reflects lock state in live mode (green = locked,
 * red = unlocked).
 */
@Composable
private fun SmallMapNorthArrowBadge(
    mapBearingDegrees: Float,
    isLiveMode: Boolean,
    followRucker: Boolean,
    modifier: Modifier = Modifier,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val bgColor = if (isRedNv) Color(0xE6140303) else Color(0xE00D161D)
    val ringColor = when {
        isLiveMode && followRucker -> Color(0xAA00E676)
        isLiveMode && !followRucker -> Color(0xB3FF3B30)
        isRedNv -> Color(0x88CC3333)
        else -> Color(0x77FFFFFF)
    }
    val alwaysGreenNorth = Color(0xFF00E676)

    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.25.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            rotate(degrees = -mapBearingDegrees, pivot = Offset(cx, cy)) {
                val arrowPath = Path().apply {
                    moveTo(cx, 2.dp.toPx())
                    lineTo(cx - 4.dp.toPx(), 8.5.dp.toPx())
                    lineTo(cx + 4.dp.toPx(), 8.5.dp.toPx())
                    close()
                }
                drawPath(path = arrowPath, color = alwaysGreenNorth)
            }
        }
        Text(
            text = "N",
            fontSize = 9.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = alwaysGreenNorth,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
fun SpeedHeatmapLegend(
    minSpeedMps: Double,
    maxSpeedMps: Double,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val slowPaceSecPerMile = if (minSpeedMps > 0.1) SplitCalculator.METERS_PER_MILE / minSpeedMps else 0.0
    val fastPaceSecPerMile = if (maxSpeedMps > 0.1) SplitCalculator.METERS_PER_MILE / maxSpeedMps else 0.0

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xCC0D161D))
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = "SPEED HEATMAP (${units.paceUnit.shortLabel})",
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFB0BEC5),
        )
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(124.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.horizontalGradient(SpeedHeatmapPalette.gradientStops)),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.width(124.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = UnitFormatter.formatPaceValue(slowPaceSecPerMile, units.paceUnit),
                fontSize = 9.sp,
                color = Color(0xFF90CAF9),
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = UnitFormatter.formatPaceValue(fastPaceSecPerMile, units.paceUnit),
                fontSize = 9.sp,
                color = Color(0xFFFF8A65),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun MapTypeToggleOverlay(
    selectedMapType: MapTypePreference,
    onSelectMapType: (MapTypePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xDD0D161D))
            .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(8.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MapTypePreference.entries.forEach { option ->
            val isSelected = selectedMapType == option
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isSelected) Color(0xFFFF9800) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelectMapType(option) }
                    .semantics { selected = isSelected }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.shortLabel,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) Color.Black else Color(0xFFE0E0E0),
                )
            }
        }
    }
}
