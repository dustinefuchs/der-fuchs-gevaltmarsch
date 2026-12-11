package com.example.derfuchsgevaltmarsch.wear.presentation

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.wear.service.TrackPoint
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Immutable
data class CompassHeadingState(
    val azimuthDegrees: Float = 0f,
    val hasLiveReading: Boolean = false,
    val isTrueNorth: Boolean = false,
    val trueAzimuthDegrees: Float = azimuthDegrees,
    val declinationDegrees: Float = 0f,
)

/**
 * Pure compass angle math and formatting helpers for the Wear OS perimeter compass.
 */
object WearCompassMath {

    fun normalizeDegrees(degrees: Float): Float {
        if (!degrees.isFinite()) return 0f
        val mod = degrees % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    /**
     * Returns the signed shortest angular difference from [fromDeg] to [toDeg] in [-180, 180].
     */
    fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        val diff = (normalizeDegrees(toDeg) - normalizeDegrees(fromDeg) + 540f) % 360f - 180f
        return diff
    }

    /**
     * Exponentially smooths compass azimuth across the 0° / 360° wrap boundary.
     */
    fun smoothAzimuth(currentDeg: Float, targetDeg: Float, alpha: Float = 0.22f): Float {
        val clampedAlpha = alpha.coerceIn(0.01f, 1f)
        val delta = shortestAngleDelta(currentDeg, targetDeg)
        return normalizeDegrees(currentDeg + delta * clampedAlpha)
    }

    /**
     * Applies local magnetic declination when [useTrueNorth] is true, or returns magnetic heading.
     */
    fun applyMagneticOrTrue(
        magneticAzimuthDeg: Float,
        declinationDeg: Float,
        useTrueNorth: Boolean,
    ): Float {
        val safeDeclination = if (declinationDeg.isFinite()) declinationDeg else 0f
        return if (useTrueNorth) {
            normalizeDegrees(magneticAzimuthDeg + safeDeclination)
        } else {
            normalizeDegrees(magneticAzimuthDeg)
        }
    }

    /**
     * Converts a True-North bearing (such as map bearing or GPS course) into True or Magnetic reference.
     */
    fun convertTrueCourseToReference(
        trueCourseDeg: Float,
        declinationDeg: Float,
        useTrueNorth: Boolean,
    ): Float {
        val safeDeclination = if (declinationDeg.isFinite()) declinationDeg else 0f
        return if (useTrueNorth) {
            normalizeDegrees(trueCourseDeg)
        } else {
            normalizeDegrees(trueCourseDeg - safeDeclination)
        }
    }

    /**
     * Resolves the compass display heading so the watch map and perimeter compass stay synchronized:
     * - Locked (`followRucker == true`): compass displays live sensor heading (True or Magnetic)
     *   and the map rotates to face that exact physical direction.
     * - Unlocked (`followRucker == false`): compass locks to the map's current bearing, converted
     *   to True or Magnetic reference using local declination.
     */
    fun resolveCompassHeadingForMode(
        followRucker: Boolean,
        sensorHeading: CompassHeadingState,
        mapTrueBearingDeg: Float,
        useTrueNorth: Boolean,
    ): CompassHeadingState {
        return if (followRucker) {
            sensorHeading
        } else {
            val normalizedMapTrue = normalizeDegrees(mapTrueBearingDeg)
            CompassHeadingState(
                azimuthDegrees = convertTrueCourseToReference(
                    trueCourseDeg = normalizedMapTrue,
                    declinationDeg = sensorHeading.declinationDegrees,
                    useTrueNorth = useTrueNorth,
                ),
                hasLiveReading = true,
                isTrueNorth = useTrueNorth,
                trueAzimuthDegrees = normalizedMapTrue,
                declinationDegrees = sensorHeading.declinationDegrees,
            )
        }
    }

    /**
     * Clockwise angle (in degrees, where 0° = 12 o'clock top of watch) at which a world direction
     * [worldBearingDeg] (e.g., 0° = North, 90° = East) should appear on the watch bezel when the
     * top of the watch is pointing toward [headingDeg].
     */
    fun bezelAngleDegrees(worldBearingDeg: Float, headingDeg: Float): Float {
        return normalizeDegrees(worldBearingDeg - headingDeg)
    }

    /**
     * Returns the 8-point cardinal direction label for an azimuth in degrees.
     */
    fun cardinalDirection(azimuthDeg: Float): String {
        val normalized = normalizeDegrees(azimuthDeg)
        val index = (((normalized + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        return CARDINALS_8[index]
    }

    /**
     * Formats a concise tactical heading string like `"042° NE"` or `"---°"` when no fix exists.
     */
    fun formatHeading(azimuthDeg: Float, hasLiveReading: Boolean): String {
        if (!hasLiveReading) return "---°"
        val rounded = normalizeDegrees(azimuthDeg).roundToInt() % 360
        return String.format(Locale.US, "%03d° %s", rounded, cardinalDirection(rounded.toFloat()))
    }

    /**
     * Computes initial forward bearing (0..360° clockwise from True North) between two lat/lon
     * coordinates, or null if the points are essentially identical (< ~1m apart).
     */
    fun bearingBetween(
        lat1Deg: Double,
        lon1Deg: Double,
        lat2Deg: Double,
        lon2Deg: Double,
    ): Float? {
        val dLat = lat2Deg - lat1Deg
        val dLon = lon2Deg - lon1Deg
        if (dLat * dLat + dLon * dLon < 1e-10) return null

        val lat1 = Math.toRadians(lat1Deg)
        val lat2 = Math.toRadians(lat2Deg)
        val dLonRad = Math.toRadians(dLon)

        val y = sin(dLonRad) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLonRad)
        val bearingDeg = Math.toDegrees(atan2(y, x)).toFloat()
        return normalizeDegrees(bearingDeg)
    }

    private val CARDINALS_8 = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
}

/**
 * Observes the watch's fused orientation sensor (`TYPE_ROTATION_VECTOR`, with fallback to
 * accelerometer + magnetometer and finally GPS track course) while composed, automatically
 * unregistering when the user leaves the data page or enters ambient mode.
 */
@Composable
fun rememberWearCompassHeading(
    trackPoints: List<TrackPoint>,
    altitudeMeters: Double,
    useTrueNorth: Boolean = true,
): CompassHeadingState {
    val context = LocalContext.current

    val latestPoint = trackPoints.lastOrNull()
    val declinationDeg = remember(
        latestPoint?.latitude?.let { (it * 10.0).roundToInt() },
        latestPoint?.longitude?.let { (it * 10.0).roundToInt() },
    ) {
        if (latestPoint != null) {
            runCatching {
                GeomagneticField(
                    latestPoint.latitude.toFloat(),
                    latestPoint.longitude.toFloat(),
                    altitudeMeters.toFloat(),
                    System.currentTimeMillis(),
                ).declination
            }.getOrDefault(0f)
        } else {
            0f
        }
    }

    val gpsFallbackBearing = remember(trackPoints.size) {
        if (trackPoints.size >= 2) {
            val prev = trackPoints[trackPoints.lastIndex - 1]
            val curr = trackPoints.last()
            WearCompassMath.bearingBetween(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
        } else {
            null
        }
    }

    var sensorAzimuth by remember { mutableFloatStateOf(0f) }
    var hasSensorFix by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sensorManager == null) {
            return@DisposableEffect onDispose {}
        }

        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = if (rotationSensor == null) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } else {
            null
        }
        val magSensor = if (rotationSensor == null) {
            sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        } else {
            null
        }

        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasGeomagnetic = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                var matrixReady = false
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        matrixReady = true
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, min(event.values.size, 3))
                        hasGravity = true
                        if (hasGeomagnetic) {
                            matrixReady = SensorManager.getRotationMatrix(
                                rotationMatrix,
                                null,
                                gravity,
                                geomagnetic,
                            )
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, min(event.values.size, 3))
                        hasGeomagnetic = true
                        if (hasGravity) {
                            matrixReady = SensorManager.getRotationMatrix(
                                rotationMatrix,
                                null,
                                gravity,
                                geomagnetic,
                            )
                        }
                    }
                }

                if (!matrixReady) return

                val displayRotation = runCatching { context.display.rotation }.getOrNull()
                    ?: Surface.ROTATION_0
                val activeMatrix = when (displayRotation) {
                    Surface.ROTATION_90 -> {
                        SensorManager.remapCoordinateSystem(
                            rotationMatrix,
                            SensorManager.AXIS_Y,
                            SensorManager.AXIS_MINUS_X,
                            remappedMatrix,
                        )
                        remappedMatrix
                    }
                    Surface.ROTATION_180 -> {
                        SensorManager.remapCoordinateSystem(
                            rotationMatrix,
                            SensorManager.AXIS_MINUS_X,
                            SensorManager.AXIS_MINUS_Y,
                            remappedMatrix,
                        )
                        remappedMatrix
                    }
                    Surface.ROTATION_270 -> {
                        SensorManager.remapCoordinateSystem(
                            rotationMatrix,
                            SensorManager.AXIS_MINUS_Y,
                            SensorManager.AXIS_X,
                            remappedMatrix,
                        )
                        remappedMatrix
                    }
                    else -> rotationMatrix
                }

                SensorManager.getOrientation(activeMatrix, orientationAngles)
                val rawMagneticDeg = WearCompassMath.normalizeDegrees(
                    Math.toDegrees(orientationAngles[0].toDouble()).toFloat(),
                )
                sensorAzimuth = if (hasSensorFix) {
                    WearCompassMath.smoothAzimuth(sensorAzimuth, rawMagneticDeg, alpha = 0.22f)
                } else {
                    hasSensorFix = true
                    rawMagneticDeg
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else if (accelSensor != null && magSensor != null) {
            sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
            sensorManager.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return when {
        hasSensorFix -> {
            val trueAzimuth = WearCompassMath.normalizeDegrees(sensorAzimuth + declinationDeg)
            val displayedAzimuth = WearCompassMath.applyMagneticOrTrue(
                magneticAzimuthDeg = sensorAzimuth,
                declinationDeg = declinationDeg,
                useTrueNorth = useTrueNorth,
            )
            CompassHeadingState(
                azimuthDegrees = displayedAzimuth,
                hasLiveReading = true,
                isTrueNorth = useTrueNorth && latestPoint != null,
                trueAzimuthDegrees = trueAzimuth,
                declinationDegrees = declinationDeg,
            )
        }
        gpsFallbackBearing != null -> CompassHeadingState(
            azimuthDegrees = WearCompassMath.convertTrueCourseToReference(
                trueCourseDeg = gpsFallbackBearing,
                declinationDeg = declinationDeg,
                useTrueNorth = useTrueNorth,
            ),
            hasLiveReading = true,
            isTrueNorth = useTrueNorth,
            trueAzimuthDegrees = gpsFallbackBearing,
            declinationDegrees = declinationDeg,
        )
        else -> CompassHeadingState(
            azimuthDegrees = 0f,
            hasLiveReading = false,
            isTrueNorth = useTrueNorth,
            trueAzimuthDegrees = 0f,
            declinationDegrees = declinationDeg,
        )
    }
}

private val COMPASS_NORTH_GREEN = Color(0xFF00E676)
private val COMPASS_SYNC_GREEN = Color(0xFF00E676)
private val COMPASS_SYNC_RED = Color(0xFFFF3B30)

/**
 * Draws a circular tactical compass bezel around the outer perimeter of the watch screen.
 *
 * - Rotating tick ring (`5°`, `15°`, `45°`, `90°`) with an always-green North arrow and enlarged
 *   upright `N / E / S / W` cardinal labels (`N` largest and always green, even in Red Night Vision).
 * - Fixed 12 o'clock lubber triangle indicating the watch's current heading direction.
 * - Optional [ringCoordinationTint]: when non-null (on the navigation map), tints the outer ring
 *   slight green when coordinated with live compass (`true`, locked to rucker) and slight red when
 *   coordinated with map direction (`false`, unlocked).
 */
@Composable
fun WearPerimeterCompassOverlay(
    headingDegrees: Float,
    hasLiveReading: Boolean,
    modifier: Modifier = Modifier,
    ringCoordinationTint: Boolean? = null,
) {
    val palette = LocalWearColors.current
    val isMapOverlay = ringCoordinationTint != null
    // Keep North ("N") and North arrow bright green across all themes, including Red Night Vision
    val northColor = COMPASS_NORTH_GREEN
    val cardinalColor = palette.textPrimary.copy(alpha = if (hasLiveReading) 0.94f else 0.55f)
    val majorTickColor = if (isMapOverlay) {
        palette.textPrimary.copy(alpha = if (hasLiveReading) 0.82f else 0.42f)
    } else {
        palette.textMuted.copy(alpha = if (hasLiveReading) 0.78f else 0.35f)
    }
    val minorTickColor = if (isMapOverlay) {
        palette.textMuted.copy(alpha = if (hasLiveReading) 0.68f else 0.35f)
    } else {
        palette.surfaceBorder.copy(alpha = if (hasLiveReading) 0.60f else 0.28f)
    }
    val ringStrokeColor = when (ringCoordinationTint) {
        true -> COMPASS_SYNC_GREEN.copy(alpha = 0.62f)
        false -> COMPASS_SYNC_RED.copy(alpha = 0.65f)
        null -> palette.surfaceBorder.copy(alpha = 0.40f)
    }
    val ringGlowColor = when (ringCoordinationTint) {
        true -> COMPASS_SYNC_GREEN.copy(alpha = 0.22f)
        false -> COMPASS_SYNC_RED.copy(alpha = 0.24f)
        null -> Color.Transparent
    }
    val lubberColor = when (ringCoordinationTint) {
        true -> COMPASS_SYNC_GREEN
        false -> COMPASS_SYNC_RED
        null -> palette.primaryAccent
    }
    val scrimBandColor = if (isMapOverlay) palette.mapScrim.copy(alpha = 0.42f) else Color.Transparent

    val northPaint = remember(northColor, isMapOverlay) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = northColor.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (isMapOverlay) {
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
            }
        }
    }
    val cardinalPaint = remember(cardinalColor, isMapOverlay) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardinalColor.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (isMapOverlay) {
                setShadowLayer(4f, 0f, 1f, android.graphics.Color.BLACK)
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerRadius = min(cx, cy) - 1.5.dp.toPx()
        if (outerRadius <= 0f) return@Canvas

        // Soft readability bezel scrim when rendered over live satellite/topo map tiles
        if (isMapOverlay) {
            val bandWidth = 17.dp.toPx()
            drawCircle(
                color = scrimBandColor,
                radius = outerRadius - bandWidth / 2f + 1.5.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = bandWidth),
            )
            // Slight green (compass-synced) or slight red (map-synced) soft outer glow
            drawCircle(
                color = ringGlowColor,
                radius = outerRadius - 0.5.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 4.5.dp.toPx()),
            )
        }

        // Outer bezel ring (subtle neutral on data screen, slight green/red on navigation map)
        drawCircle(
            color = ringStrokeColor,
            radius = outerRadius,
            center = Offset(cx, cy),
            style = Stroke(width = if (isMapOverlay) 1.75.dp.toPx() else 1.dp.toPx()),
        )

        val minorLen = 2.dp.toPx()
        val mediumLen = 3.2.dp.toPx()
        val intercardinalLen = 4.5.dp.toPx()
        val cardinalLen = 5.5.dp.toPx()

        // 72 perimeter ticks every 5° rotating relative to current watch heading
        for (worldDeg in 0 until 360 step 5) {
            val bezelDeg = WearCompassMath.bezelAngleDegrees(worldDeg.toFloat(), headingDegrees)
            val rad = (bezelDeg - 90f) * (PI.toFloat() / 180f)
            val cosA = cos(rad)
            val sinA = sin(rad)

            val isNorth = worldDeg == 0
            val isCardinal = worldDeg % 90 == 0
            val isIntercardinal = worldDeg % 45 == 0 && !isCardinal
            val isMedium = worldDeg % 15 == 0 && !isCardinal && !isIntercardinal

            if (isNorth) {
                // Always-green triangular North arrow pointing outward on the rotating ring
                val tipR = outerRadius + 0.5.dp.toPx()
                val baseR = outerRadius - 6.0.dp.toPx()
                val halfBaseDeg = 3.2f * (PI.toFloat() / 180f)
                val path = Path().apply {
                    moveTo(cx + tipR * cosA, cy + tipR * sinA)
                    lineTo(cx + baseR * cos(rad - halfBaseDeg), cy + baseR * sin(rad - halfBaseDeg))
                    lineTo(cx + baseR * cos(rad + halfBaseDeg), cy + baseR * sin(rad + halfBaseDeg))
                    close()
                }
                drawPath(path = path, color = northColor)
            } else {
                val tickLen = when {
                    isCardinal -> cardinalLen
                    isIntercardinal -> intercardinalLen
                    isMedium -> mediumLen
                    else -> minorLen
                }
                val strokeW = when {
                    isCardinal -> 1.5.dp.toPx()
                    isIntercardinal -> 1.2.dp.toPx()
                    isMedium -> 0.95.dp.toPx()
                    else -> 0.7.dp.toPx()
                }
                val color = when {
                    isCardinal -> cardinalColor
                    isIntercardinal -> majorTickColor
                    else -> minorTickColor
                }
                drawLine(
                    color = color,
                    start = Offset(cx + outerRadius * cosA, cy + outerRadius * sinA),
                    end = Offset(cx + (outerRadius - tickLen) * cosA, cy + (outerRadius - tickLen) * sinA),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Enlarged upright N / E / S / W cardinal letters tucked cleanly inside the tick ring (N largest)
        val northLabelRadius = outerRadius - 12.5.dp.toPx()
        val cardinalLabelRadius = outerRadius - 11.5.dp.toPx()
        northPaint.textSize = 13.sp.toPx()
        cardinalPaint.textSize = 10.5.sp.toPx()

        val cardinals = listOf(
            0f to "N",
            90f to "E",
            180f to "S",
            270f to "W",
        )
        for ((worldDeg, label) in cardinals) {
            val bezelDeg = WearCompassMath.bezelAngleDegrees(worldDeg, headingDegrees)
            val rad = (bezelDeg - 90f) * (PI.toFloat() / 180f)
            val radius = if (label == "N") northLabelRadius else cardinalLabelRadius
            val tx = cx + radius * cos(rad)
            val ty = cy + radius * sin(rad)
            val paint = if (label == "N") northPaint else cardinalPaint
            val fm = paint.fontMetrics
            val baselineY = ty - (fm.ascent + fm.descent) / 2f
            drawContext.canvas.nativeCanvas.drawText(label, tx, baselineY, paint)
        }

        // Fixed 12 o'clock lubber pointer (current heading reference at top of bezel)
        val lubberTipY = cy - outerRadius + 4.5.dp.toPx()
        val lubberBaseY = cy - outerRadius - 0.5.dp.toPx()
        val lubberHalfW = 3.4.dp.toPx()
        val lubberPath = Path().apply {
            moveTo(cx, lubberTipY)
            lineTo(cx - lubberHalfW, lubberBaseY)
            lineTo(cx + lubberHalfW, lubberBaseY)
            close()
        }
        drawPath(path = lubberPath, color = lubberColor)
    }
}
