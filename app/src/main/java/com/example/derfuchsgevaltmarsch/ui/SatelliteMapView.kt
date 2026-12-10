package com.example.derfuchsgevaltmarsch.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewParent
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.abs

private const val ESRI_SATELLITE_LAYER_ID = "esri-satellite-layer"
private const val ESRI_TOPO_LAYER_ID = "esri-topo-layer"

private const val TRACK_ROUTE_SOURCE_ID = "ruck-track-route-source"
private const val FOX_MARKER_SOURCE_ID = "ruck-fox-marker-source"

private const val TRACK_CASING_LAYER_ID = "ruck-track-casing-layer"
private const val TRACK_GLOW_LAYER_ID = "ruck-track-glow-layer"
private const val TRACK_SPEED_LAYER_ID = "ruck-track-speed-layer"
private const val FOX_MARKER_LAYER_ID = "ruck-fox-marker-layer"
private const val FOX_ICON_IMAGE_ID = "ruck-fox-scrubber-icon"

private const val DEFAULT_LIVE_ZOOM = 16.2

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
    var onTwoFingerGestureChange: ((Boolean) -> Unit)? = null

    private var twoFingerGestureActive: Boolean = false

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

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                setTwoFingerActive(false)
                mapLibreMap?.uiSettings?.isScrollGesturesEnabled = false
                setParentsDisallowIntercept(false)
                super.dispatchTouchEvent(ev)
                // Return true so we keep receiving ACTION_POINTER_DOWN if a second finger lands,
                // while leaving parent intercept allowed so a 1-finger vertical drag scrolls the page.
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerCount >= 2) {
                    setTwoFingerActive(true)
                    mapLibreMap?.uiSettings?.isScrollGesturesEnabled = true
                    setParentsDisallowIntercept(true)
                }
                return super.dispatchTouchEvent(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                return if (pointerCount >= 2) {
                    setTwoFingerActive(true)
                    mapLibreMap?.uiSettings?.isScrollGesturesEnabled = true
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
    selectedSampleIndex: Int = 0,
    units: UnitPreferences = UnitPreferences(),
    mapType: MapTypePreference = MapTypePreference.SATELLITE,
    onMapTypeChange: ((MapTypePreference) -> Unit)? = null,
    isLiveMode: Boolean = false,
    showFollowToggle: Boolean = isLiveMode,
    followRucker: Boolean = isLiveMode,
    onFollowRuckerChange: ((Boolean) -> Unit)? = null,
    onMapGestureActiveChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(250.dp),
) {
    val context = LocalContext.current
    remember { MapLibre.getInstance(context) }

    val mapView = remember { MapView(context) }
    val container = remember { TwoFingerMapContainer(context, mapView) }
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var localMapType by remember(mapType) { mutableStateOf(mapType) }
    var localFollow by remember(isLiveMode) { mutableStateOf(isLiveMode) }
    var hasInitializedCamera by remember { mutableStateOf(false) }

    val activeMapType = if (onMapTypeChange != null) mapType else localMapType
    val activeFollow = if (onFollowRuckerChange != null) followRucker else localFollow
    val latestFollowState by rememberUpdatedState(activeFollow)
    val latestOnFollowChange by rememberUpdatedState(onFollowRuckerChange)
    val latestOnGestureChange by rememberUpdatedState(onMapGestureActiveChange)

    // Filter out any pre-GPS-lock (0.0, 0.0) or non-finite samples so tracks always start at
    // the real initial GPS point instead of Null Island (0, 0).
    val validSamples = remember(samples) {
        GpsLocationFilter.filterValidSamples(samples)
    }
    val selectedSample = remember(samples, selectedSampleIndex) {
        GpsLocationFilter.resolveValidSampleAt(samples, selectedSampleIndex)
    }
    val (minSpeedMps, maxSpeedMps) = remember(validSamples) {
        SpeedHeatmapPalette.computeSpeedBounds(validSamples)
    }

    // Reset initial camera fit when switching to a completely different workout in Data View
    val trackIdentityKey = remember(validSamples.firstOrNull()?.timestampEpochMillis, isLiveMode) {
        if (isLiveMode) -1L else (validSamples.firstOrNull()?.timestampEpochMillis ?: 0L)
    }
    LaunchedEffect(trackIdentityKey) {
        hasInitializedCamera = false
    }

    DisposableEffect(mapView) {
        container.onTwoFingerGestureChange = { active ->
            latestOnGestureChange?.invoke(active)
        }
        mapView.onStart()
        mapView.onResume()
        onDispose {
            container.onTwoFingerGestureChange = null
            latestOnGestureChange?.invoke(false)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val heatmapTrack = remember(validSamples, minSpeedMps, maxSpeedMps) {
        SpeedHeatmapPalette.buildContinuousHeatmapTrack(
            samples = validSamples,
            minSpeedMps = minSpeedMps,
            maxSpeedMps = maxSpeedMps,
        )
    }

    // Update single continuous speed-heatmap route line, GPU line-gradient & camera position
    LaunchedEffect(heatmapTrack, validSamples, loadedStyle, mapLibreMap, isLiveMode, activeFollow) {
        val style = loadedStyle ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect

        val routeSource = style.getSourceAs<GeoJsonSource>(TRACK_ROUTE_SOURCE_ID)
        val glowLayer = style.getLayerAs<LineLayer>(TRACK_GLOW_LAYER_ID)
        val speedLayer = style.getLayerAs<LineLayer>(TRACK_SPEED_LAYER_ID)

        if (heatmapTrack.points.size >= 2) {
            val allPoints = heatmapTrack.points.map { Point.fromLngLat(it.longitude, it.latitude) }
            routeSource?.setGeoJson(LineString.fromLngLats(allPoints))

            val gradientExpr = buildLineGradientExpression(heatmapTrack.gradientStops)
            glowLayer?.setProperties(PropertyFactory.lineGradient(gradientExpr))
            speedLayer?.setProperties(PropertyFactory.lineGradient(gradientExpr))

            if (isLiveMode) {
                val latest = validSamples.last()
                val target = LatLng(latest.latitude, latest.longitude)
                if (!hasInitializedCamera) {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(target, DEFAULT_LIVE_ZOOM))
                    hasInitializedCamera = true
                } else if (activeFollow) {
                    val currentZoom = map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: DEFAULT_LIVE_ZOOM
                    map.easeCamera(CameraUpdateFactory.newLatLngZoom(target, currentZoom), 400)
                }
            } else if (!hasInitializedCamera) {
                val latLngs = heatmapTrack.points.map { LatLng(it.latitude, it.longitude) }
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
            }
        } else if (validSamples.size == 1) {
            val single = validSamples.first()
            routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            if (!hasInitializedCamera || (isLiveMode && activeFollow)) {
                val target = LatLng(single.latitude, single.longitude)
                val zoom = if (hasInitializedCamera) {
                    map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: DEFAULT_LIVE_ZOOM
                } else {
                    DEFAULT_LIVE_ZOOM
                }
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(target, zoom))
                hasInitializedCamera = true
            }
        } else {
            routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }
    }

    // Smoothly reposition ONLY the Fox GeoJSON point as the time slider or live GPS moves
    LaunchedEffect(selectedSample, loadedStyle) {
        val style = loadedStyle ?: return@LaunchedEffect
        val foxSource = style.getSourceAs<GeoJsonSource>(FOX_MARKER_SOURCE_ID) ?: return@LaunchedEffect
        if (selectedSample != null) {
            foxSource.setGeoJson(Point.fromLngLat(selectedSample.longitude, selectedSample.latitude))
        } else {
            foxSource.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }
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
            .clip(RoundedCornerShape(12.dp))
            // Compose-level 2-finger guard in Initial pass so parent verticalScroll locks
            // immediately before a single pixel of window scroll occurs.
            .pointerInput(Unit) {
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
                mapView.getMapAsync { map ->
                    mapLibreMap = map
                    container.mapLibreMap = map
                    map.uiSettings.apply {
                        isScrollGesturesEnabled = false // Enabled dynamically only for 2+ fingers
                        isZoomGesturesEnabled = true
                        isRotateGesturesEnabled = true
                        isTiltGesturesEnabled = false
                        isDoubleTapGesturesEnabled = false
                        isQuickZoomGesturesEnabled = false
                        isCompassEnabled = false
                        isAttributionEnabled = false
                        isLogoEnabled = false
                    }

                    // If user manually pans the map with 2 fingers while Follow is ON,
                    // turn Follow OFF so the map stays where they navigated until re-enabled.
                    map.addOnMoveListener(
                        object : MapLibreMap.OnMoveListener {
                            override fun onMoveBegin(detector: MoveGestureDetector) {}

                            override fun onMove(detector: MoveGestureDetector) {
                                if (detector.pointersCount >= 2 && latestFollowState) {
                                    if (latestOnFollowChange != null) {
                                        latestOnFollowChange?.invoke(false)
                                    } else {
                                        localFollow = false
                                    }
                                }
                            }

                            override fun onMoveEnd(detector: MoveGestureDetector) {}
                        },
                    )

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
                        style.addImage(FOX_ICON_IMAGE_ID, createFoxMarkerBitmap(sizePx = 88))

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
                        style.addSource(GeoJsonSource(FOX_MARKER_SOURCE_ID))

                        val initialGradient = buildLineGradientExpression(emptyList())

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

                        // Fox icon scrubber marker on top of the route
                        style.addLayer(
                            SymbolLayer(FOX_MARKER_LAYER_ID, FOX_MARKER_SOURCE_ID).withProperties(
                                PropertyFactory.iconImage(FOX_ICON_IMAGE_ID),
                                PropertyFactory.iconSize(0.72f),
                                PropertyFactory.iconAllowOverlap(true),
                                PropertyFactory.iconIgnorePlacement(true),
                                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                            ),
                        )

                        loadedStyle = style
                    }
                }
                container
            },
            modifier = Modifier.fillMaxSize(),
        )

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

        // Top-left Follow / Center-on-Rucker on/off checkbox during live operation
        if (showFollowToggle) {
            FollowRuckerCheckboxOverlay(
                checked = activeFollow,
                onCheckedChange = { next ->
                    if (onFollowRuckerChange != null) {
                        onFollowRuckerChange(next)
                    } else {
                        localFollow = next
                    }
                    // Immediately snap back to rucker's current GPS position when toggled ON
                    if (next) {
                        val map = mapLibreMap
                        val latest = validSamples.lastOrNull()
                        if (map != null && latest != null) {
                            val zoom = map.cameraPosition.zoom.takeIf { it >= 10.0 } ?: DEFAULT_LIVE_ZOOM
                            map.easeCamera(
                                CameraUpdateFactory.newLatLngZoom(LatLng(latest.latitude, latest.longitude), zoom),
                                350,
                            )
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            )
        }

        // Interactive Satellite / Topographic map-type toggle buttons in top-right corner
        MapTypeToggleOverlay(
            selectedMapType = activeMapType,
            onSelectMapType = { chosen ->
                localMapType = chosen
                onMapTypeChange?.invoke(chosen)
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
        )

        if (validSamples.size >= 2) {
            SpeedHeatmapLegend(
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
                units = units,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
            )
        }

        // Subtle 2-finger navigation hint in bottom-right corner
        if (validSamples.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB80D161D))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "2-finger pan/zoom",
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFCFD8DC),
                )
            }
        }
    }
}

@Composable
fun FollowRuckerCheckboxOverlay(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xDD0D161D))
            .border(
                width = 1.dp,
                color = if (checked) Color(0xFFFF9800) else Color(0x66FFFFFF),
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .semantics { selected = checked }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (checked) Color(0xFFFF9800) else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (checked) Color(0xFFFF9800) else Color(0xFFB0BEC5),
                    shape = RoundedCornerShape(3.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text(
                    text = "✓",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.Black,
                )
            }
        }
        Text(
            text = "Follow",
            fontSize = 10.sp,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
            color = if (checked) Color(0xFFFFCC80) else Color(0xFFE0E0E0),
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
