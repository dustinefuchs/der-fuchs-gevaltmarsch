package com.example.derfuchsgevaltmarsch.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.tracking.PaceDriftStatus
import com.example.derfuchsgevaltmarsch.tracking.PhoneLiveMetrics
import com.example.derfuchsgevaltmarsch.tracking.PhoneTrackingState
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Immutable
data class PhoneCompassHeadingState(
    val azimuthDegrees: Float = 0f,
    val trueAzimuthDegrees: Float = 0f,
    val declinationDegrees: Float = 0f,
    val hasLiveReading: Boolean = false,
    val isTrueNorth: Boolean = true,
)

@Immutable
data class DynamicScaleBarSpec(
    val label: String,
    val widthFraction: Float,
    val distanceMeters: Double,
)

@Immutable
data class PowerGaugeState(
    val fraction: Float,
    val zoneIndex: Int,
    val displayPower: String,
    val isActive: Boolean,
)

/**
 * Pure compass heading (Magnetic vs True North) and dynamic cartographic scale bar math
 * for the live phone Full-Screen Map HUD.
 */
object PhoneCompassAndScaleMath {

    private val CARDINALS_8 = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    private const val METERS_PER_FOOT = 0.3048
    private const val METERS_PER_YARD = 0.9144
    private const val METERS_PER_MILE = 1609.344
    const val WATTS_PER_HORSEPOWER = 745.699872

    /** Full-scale power calibration: 1.50 mechanical horsepower = 1118.55 W. */
    const val POWER_GAUGE_MAX_WATTS = 1118.55

    /**
     * Maps live Pandolf metabolic power ([powerWatts], combining speed, uphill grade,
     * pack load, and terrain factor) onto a normalized 0..1 speedometer arc with 5 equal
     * 20% intensity zones, formatted in mechanical Horsepower (`hp`) for Imperial or
     * Watts (`W`) for Metric/Standard distance units.
     */
    fun computePowerGaugeState(
        powerWatts: Double,
        useImperialHp: Boolean,
    ): PowerGaugeState {
        val safeWatts = if (powerWatts.isFinite() && powerWatts > 0.0) powerWatts else 0.0
        val isActive = safeWatts > 1.0
        val fraction = if (isActive) {
            (safeWatts / POWER_GAUGE_MAX_WATTS).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val zoneIndex = if (isActive) {
            (fraction * 5f).toInt().coerceIn(0, 4)
        } else {
            0
        }
        val displayPower = when {
            !isActive -> "--"
            useImperialHp -> String.format(Locale.US, "%.2f hp", safeWatts / WATTS_PER_HORSEPOWER)
            else -> "${safeWatts.roundToInt()} W"
        }
        return PowerGaugeState(
            fraction = fraction,
            zoneIndex = zoneIndex,
            displayPower = displayPower,
            isActive = isActive,
        )
    }

    private data class ScaleCandidate(val meters: Double, val label: String)

    private val METRIC_CANDIDATES = listOf(
        ScaleCandidate(10.0, "10 m"),
        ScaleCandidate(20.0, "20 m"),
        ScaleCandidate(25.0, "25 m"),
        ScaleCandidate(50.0, "50 m"),
        ScaleCandidate(100.0, "100 m"),
        ScaleCandidate(150.0, "150 m"),
        ScaleCandidate(200.0, "200 m"),
        ScaleCandidate(250.0, "250 m"),
        ScaleCandidate(300.0, "300 m"),
        ScaleCandidate(500.0, "500 m"),
        ScaleCandidate(750.0, "750 m"),
        ScaleCandidate(1000.0, "1 km"),
        ScaleCandidate(1500.0, "1.5 km"),
        ScaleCandidate(2000.0, "2 km"),
        ScaleCandidate(3000.0, "3 km"),
        ScaleCandidate(5000.0, "5 km"),
        ScaleCandidate(10_000.0, "10 km"),
        ScaleCandidate(20_000.0, "20 km"),
        ScaleCandidate(50_000.0, "50 km"),
        ScaleCandidate(100_000.0, "100 km"),
    )

    private val IMPERIAL_CANDIDATES = listOf(
        ScaleCandidate(25.0 * METERS_PER_FOOT, "25 ft"),
        ScaleCandidate(50.0 * METERS_PER_FOOT, "50 ft"),
        ScaleCandidate(100.0 * METERS_PER_FOOT, "100 ft"),
        ScaleCandidate(200.0 * METERS_PER_FOOT, "200 ft"),
        ScaleCandidate(250.0 * METERS_PER_FOOT, "250 ft"),
        ScaleCandidate(300.0 * METERS_PER_FOOT, "300 ft"),
        ScaleCandidate(500.0 * METERS_PER_FOOT, "500 ft"),
        ScaleCandidate(750.0 * METERS_PER_FOOT, "750 ft"),
        ScaleCandidate(1000.0 * METERS_PER_FOOT, "1000 ft"),
        ScaleCandidate(0.25 * METERS_PER_MILE, "0.25 mi"),
        ScaleCandidate(0.5 * METERS_PER_MILE, "0.5 mi"),
        ScaleCandidate(1.0 * METERS_PER_MILE, "1 mi"),
        ScaleCandidate(2.0 * METERS_PER_MILE, "2 mi"),
        ScaleCandidate(3.0 * METERS_PER_MILE, "3 mi"),
        ScaleCandidate(5.0 * METERS_PER_MILE, "5 mi"),
        ScaleCandidate(10.0 * METERS_PER_MILE, "10 mi"),
        ScaleCandidate(20.0 * METERS_PER_MILE, "20 mi"),
        ScaleCandidate(50.0 * METERS_PER_MILE, "50 mi"),
    )

    private val YARD_CANDIDATES = listOf(
        ScaleCandidate(10.0 * METERS_PER_YARD, "10 yd"),
        ScaleCandidate(25.0 * METERS_PER_YARD, "25 yd"),
        ScaleCandidate(50.0 * METERS_PER_YARD, "50 yd"),
        ScaleCandidate(100.0 * METERS_PER_YARD, "100 yd"),
        ScaleCandidate(200.0 * METERS_PER_YARD, "200 yd"),
        ScaleCandidate(250.0 * METERS_PER_YARD, "250 yd"),
        ScaleCandidate(500.0 * METERS_PER_YARD, "500 yd"),
        ScaleCandidate(1000.0 * METERS_PER_YARD, "1000 yd"),
        ScaleCandidate(2000.0 * METERS_PER_YARD, "2000 yd"),
        ScaleCandidate(5000.0 * METERS_PER_YARD, "5000 yd"),
        ScaleCandidate(10_000.0 * METERS_PER_YARD, "10k yd"),
    )

    fun normalizeDegrees(degrees: Float): Float {
        if (!degrees.isFinite()) return 0f
        val mod = degrees % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float {
        return (normalizeDegrees(toDeg) - normalizeDegrees(fromDeg) + 540f) % 360f - 180f
    }

    fun smoothAzimuth(currentDeg: Float, targetDeg: Float, alpha: Float = 0.20f): Float {
        val clamped = alpha.coerceIn(0.01f, 1f)
        val delta = shortestAngleDelta(currentDeg, targetDeg)
        return normalizeDegrees(currentDeg + delta * clamped)
    }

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
     * Resolves the compass display heading so the map and compass stay synchronized:
     * - When locked to the rucker (`followRucker == true`), the compass shows the live sensor
     *   heading (in True or Magnetic reference) and the map rotates to face that exact direction.
     * - When unlocked (`followRucker == false`), the compass locks to the map's current bearing,
     *   converted to True or Magnetic reference using local magnetic declination.
     */
    fun resolveCompassHeadingForMode(
        followRucker: Boolean,
        sensorHeading: PhoneCompassHeadingState,
        mapTrueBearingDeg: Float,
        useTrueNorth: Boolean,
    ): PhoneCompassHeadingState {
        return if (followRucker) {
            sensorHeading
        } else {
            val normalizedMapTrue = normalizeDegrees(mapTrueBearingDeg)
            PhoneCompassHeadingState(
                azimuthDegrees = convertTrueCourseToReference(
                    trueCourseDeg = normalizedMapTrue,
                    declinationDeg = sensorHeading.declinationDegrees,
                    useTrueNorth = useTrueNorth,
                ),
                trueAzimuthDegrees = normalizedMapTrue,
                declinationDegrees = sensorHeading.declinationDegrees,
                hasLiveReading = true,
                isTrueNorth = useTrueNorth,
            )
        }
    }

    fun cardinalDirection(azimuthDeg: Float): String {
        val normalized = normalizeDegrees(azimuthDeg)
        val index = (((normalized + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        return CARDINALS_8[index]
    }

    /**
     * Hysteresis filter for switching between flat and upright compass coordinate remapping
     * based on the world-up component of the device's Z axis (`rotationMatrix[8]`).
     * Prevents erratic heading flips when holding the phone near the ~70° tilt boundary.
     */
    fun resolveUprightOrientation(
        currentUpright: Boolean,
        zAxisUpComponent: Float,
    ): Boolean {
        val absZ = abs(zAxisUpComponent)
        return when {
            !currentUpright && absZ < 0.28f -> true
            currentUpright && absZ > 0.45f -> false
            else -> currentUpright
        }
    }

    /**
     * Resolves the target MapLibre camera bearing (in degrees clockwise from True North)
     * for live locked mode: faces the live heading when available, and falls back to
     * North-up (`0f`) when no live heading reading is available.
     */
    fun resolveLockedMapBearing(targetMapBearingDegrees: Float?): Float {
        return targetMapBearingDegrees?.takeIf { it.isFinite() }?.let { normalizeDegrees(it) } ?: 0f
    }

    /**
     * Determines whether the live locked-mode map camera should execute a synchronous `moveCamera`.
     * GPS coordinate changes and initial camera placement are always applied immediately;
     * bearing-only updates require both a minimum angular deadband and minimum frame interval.
     */
    fun shouldApplyLockedCameraUpdate(
        hasInitializedCamera: Boolean,
        locationChanged: Boolean,
        currentBearingDeg: Float,
        targetBearingDeg: Float,
        elapsedSinceLastMoveMs: Long,
        minBearingDeltaDeg: Float = 1.5f,
        minBearingIntervalMs: Long = 33L,
    ): Boolean {
        if (!hasInitializedCamera || locationChanged) return true
        val bearingDelta = abs(shortestAngleDelta(currentBearingDeg, targetBearingDeg))
        return bearingDelta >= minBearingDeltaDeg && elapsedSinceLastMoveMs >= minBearingIntervalMs
    }

    fun formatBearing(azimuthDeg: Float, hasLiveReading: Boolean): String {
        if (!hasLiveReading) return "---°"
        val rounded = normalizeDegrees(azimuthDeg).roundToInt() % 360
        return String.format(Locale.US, "%03d° %s", rounded, cardinalDirection(rounded.toFloat()))
    }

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
        return normalizeDegrees(Math.toDegrees(atan2(y, x)).toFloat())
    }

    /**
     * Picks the largest clean tactical ground distance whose pixel width fits within
     * [maxWidthPx] at the current map resolution [metersPerPixel], returning both the
     * formatted label and exact bar width fraction so the heatmap key doubles as an
     * accurate cartographic scale bar.
     */
    fun computeDynamicScaleBar(
        metersPerPixel: Double,
        maxWidthPx: Float,
        distanceUnit: DistanceUnit,
    ): DynamicScaleBarSpec {
        if (!metersPerPixel.isFinite() || metersPerPixel <= 0.0 || !maxWidthPx.isFinite() || maxWidthPx <= 1f) {
            return DynamicScaleBarSpec(label = "--", widthFraction = 0.78f, distanceMeters = 0.0)
        }

        val candidates = when (distanceUnit) {
            DistanceUnit.MILES -> IMPERIAL_CANDIDATES
            DistanceUnit.YARDS -> YARD_CANDIDATES
            DistanceUnit.KILOMETERS, DistanceUnit.METERS -> METRIC_CANDIDATES
        }

        val maxGroundMeters = metersPerPixel * maxWidthPx.toDouble()
        val chosen = candidates.lastOrNull { it.meters <= maxGroundMeters * 0.96 } ?: candidates.first()
        val exactFraction = (chosen.meters / maxGroundMeters).toFloat().coerceIn(0.32f, 0.98f)
        return DynamicScaleBarSpec(
            label = chosen.label,
            widthFraction = exactFraction,
            distanceMeters = chosen.meters,
        )
    }
}

/**
 * Observes the phone's fused orientation sensor (`TYPE_ROTATION_VECTOR` with accel+mag fallback
 * and GPS course fallback) while the Full-Screen Map is open, supporting live switching between
 * Magnetic North (`useTrueNorth = false`) and True North (`useTrueNorth = true`).
 */
@Composable
fun rememberPhoneCompassHeading(
    samples: List<RuckSample>,
    altitudeMeters: Double,
    useTrueNorth: Boolean,
): PhoneCompassHeadingState {
    val context = LocalContext.current
    val latestSample = samples.lastOrNull()

    val declinationDeg = remember(
        latestSample?.latitude?.let { (it * 10.0).roundToInt() },
        latestSample?.longitude?.let { (it * 10.0).roundToInt() },
    ) {
        if (latestSample != null) {
            runCatching {
                GeomagneticField(
                    latestSample.latitude.toFloat(),
                    latestSample.longitude.toFloat(),
                    altitudeMeters.toFloat(),
                    System.currentTimeMillis(),
                ).declination
            }.getOrDefault(0f)
        } else {
            0f
        }
    }

    val gpsTrueFallbackBearing = remember(samples.size) {
        if (samples.size >= 2) {
            val prev = samples[samples.lastIndex - 1]
            val curr = samples.last()
            PhoneCompassAndScaleMath.bearingBetween(
                prev.latitude,
                prev.longitude,
                curr.latitude,
                curr.longitude,
            )
        } else {
            null
        }
    }

    var smoothedMagneticAzimuth by remember { mutableFloatStateOf(0f) }
    var hasSensorFix by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sensorManager == null) {
            return@DisposableEffect onDispose {}
        }

        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val lastAccel = FloatArray(3)
        val lastMag = FloatArray(3)
        var hasAccel = false
        var hasMag = false
        var isUpright = false

        fun updateFromRotationMatrix(rawMatrix: FloatArray) {
            val rotation = readDisplayRotation(context)
            // If phone is tilted nearly vertical in front of the rucker, remap Z onto Y
            // with hysteresis so heading stays stable pointing out the top/back of the phone.
            isUpright = PhoneCompassAndScaleMath.resolveUprightOrientation(
                currentUpright = isUpright,
                zAxisUpComponent = rawMatrix[8],
            )
            val (axisX, axisY) = if (isUpright) {
                when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Z to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Z to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
                }
            } else {
                when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
            }

            if (!SensorManager.remapCoordinateSystem(rawMatrix, axisX, axisY, remappedMatrix)) {
                return
            }
            SensorManager.getOrientation(remappedMatrix, orientationAngles)
            val magneticAzimuth = PhoneCompassAndScaleMath.normalizeDegrees(
                Math.toDegrees(orientationAngles[0].toDouble()).toFloat(),
            )
            if (!hasSensorFix) {
                smoothedMagneticAzimuth = magneticAzimuth
                hasSensorFix = true
            } else {
                val nextSmoothed = PhoneCompassAndScaleMath.smoothAzimuth(
                    currentDeg = smoothedMagneticAzimuth,
                    targetDeg = magneticAzimuth,
                    alpha = 0.20f,
                )
                if (abs(PhoneCompassAndScaleMath.shortestAngleDelta(smoothedMagneticAzimuth, nextSmoothed)) >= 0.35f) {
                    smoothedMagneticAzimuth = nextSmoothed
                }
            }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        updateFromRotationMatrix(rotationMatrix)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, lastAccel, 0, 3)
                        hasAccel = true
                        if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMag)) {
                            updateFromRotationMatrix(rotationMatrix)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, lastMag, 0, 3)
                        hasMag = true
                        if (hasAccel && SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMag)) {
                            updateFromRotationMatrix(rotationMatrix)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (accel != null && mag != null) {
                sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
                sensorManager.registerListener(listener, mag, SensorManager.SENSOR_DELAY_UI)
            }
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return when {
        hasSensorFix -> {
            val trueDeg = PhoneCompassAndScaleMath.applyMagneticOrTrue(
                magneticAzimuthDeg = smoothedMagneticAzimuth,
                declinationDeg = declinationDeg,
                useTrueNorth = true,
            )
            PhoneCompassHeadingState(
                azimuthDegrees = PhoneCompassAndScaleMath.applyMagneticOrTrue(
                    magneticAzimuthDeg = smoothedMagneticAzimuth,
                    declinationDeg = declinationDeg,
                    useTrueNorth = useTrueNorth,
                ),
                trueAzimuthDegrees = trueDeg,
                declinationDegrees = declinationDeg,
                hasLiveReading = true,
                isTrueNorth = useTrueNorth,
            )
        }
        gpsTrueFallbackBearing != null -> PhoneCompassHeadingState(
            azimuthDegrees = PhoneCompassAndScaleMath.convertTrueCourseToReference(
                trueCourseDeg = gpsTrueFallbackBearing,
                declinationDeg = declinationDeg,
                useTrueNorth = useTrueNorth,
            ),
            trueAzimuthDegrees = PhoneCompassAndScaleMath.normalizeDegrees(gpsTrueFallbackBearing),
            declinationDegrees = declinationDeg,
            hasLiveReading = true,
            isTrueNorth = useTrueNorth,
        )
        else -> PhoneCompassHeadingState(
            azimuthDegrees = 0f,
            trueAzimuthDegrees = 0f,
            declinationDegrees = declinationDeg,
            hasLiveReading = false,
            isTrueNorth = useTrueNorth,
        )
    }
}

@Suppress("DEPRECATION")
private fun readDisplayRotation(context: Context): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { context.display.rotation }.getOrNull() ?: Surface.ROTATION_0
    } else {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
    }
}

/**
 * Semicircular tactical half-compass rising from the bottom of the live Full-Screen Map,
 * featuring a rotating 180° bearing arc (always-green N & North arrow in all themes),
 * apex bearing readout + pointer, interactive MAG / TRUE North toggle, and live ruck metrics
 * contoured cleanly inside the dome.
 */
@Composable
fun HalfCompassMetricsDome(
    trackingState: PhoneTrackingState,
    liveMetrics: PhoneLiveMetrics,
    units: UnitPreferences,
    headingState: PhoneCompassHeadingState,
    isCoordinatedWithCompass: Boolean,
    useTrueNorth: Boolean,
    onUseTrueNorthChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val hudBg = if (isRedNv) Color(0xEE140303) else Color(0xEA0D161D)
    val hudBorder = if (isRedNv) Color(0x99CC3333) else Color(0x55FFFFFF)
    // Outer ring turns a slight green when coordinated with live compass (locked),
    // and a slight red when coordinated with the map direction (unlocked).
    val outerRingColor = if (isCoordinatedWithCompass) {
        if (isRedNv) Color(0x8800E676) else Color(0xAD00E676)
    } else {
        if (isRedNv) Color(0xAAFF3B30) else Color(0xB8FF3B30)
    }
    val outerRingGlowColor = if (isCoordinatedWithCompass) {
        if (isRedNv) Color(0x2200E676) else Color(0x3300E676)
    } else {
        if (isRedNv) Color(0x28FF3B30) else Color(0x36FF3B30)
    }
    val innerRingColor = if (isCoordinatedWithCompass) {
        Color(0x4500E676)
    } else {
        Color(0x4DFF3B30)
    }
    val labelColor = if (isRedNv) Color(0xFFAA4444) else Color(0xFF90A4AE)
    val heroLabelColor = if (isRedNv) Color(0xFFFF7A7A) else Color(0xFFCFD8DC)
    val valueColor = if (isRedNv) Color(0xFFFF4D4D) else Color.White
    val accentColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800)
    // Standing preference: N and North arrow stay bright green in ALL themes including Red Night Vision
    val alwaysGreenNorth = Color(0xFF00E676)

    val activeDriftStatus = if (trackingState == PhoneTrackingState.TRACKING) {
        liveMetrics.paceDriftStatus
    } else {
        PaceDriftStatus.ON_TARGET
    }
    val curPaceColor = when {
        activeDriftStatus == PaceDriftStatus.TOO_SLOW -> Color(0xFFFF5252)
        activeDriftStatus == PaceDriftStatus.TOO_FAST -> Color(0xFFFFD54F)
        else -> valueColor
    }

    val headingDegrees = headingState.azimuthDegrees
    val bearingLabel = PhoneCompassAndScaleMath.formatBearing(
        azimuthDeg = headingDegrees,
        hasLiveReading = headingState.hasLiveReading,
    )
    val hrColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF8A80)
    val useImperialPower = units.distanceUnit == DistanceUnit.MILES || units.distanceUnit == DistanceUnit.YARDS
    val livePowerWatts = if (trackingState == PhoneTrackingState.TRACKING) {
        liveMetrics.currentPowerWatts
    } else {
        0.0
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(242.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val topHeadroomDp = 28.dp
        val radiusDp = minOf(maxWidth * 0.495f, maxHeight - topHeadroomDp)
        val apexYDp = (maxHeight - radiusDp).coerceAtLeast(topHeadroomDp)
        val bearingPillTopPadding = (apexYDp - 27.dp).coerceAtLeast(0.dp)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val radius = radiusDp.toPx()
            val center = Offset(w / 2f, h)

            // 1. Semicircular dark translucent dome backdrop
            val domeRect = Rect(
                left = center.x - radius,
                top = center.y - radius,
                right = center.x + radius,
                bottom = center.y + radius,
            )
            val domePath = Path().apply {
                arcTo(domeRect, startAngleDegrees = 180f, sweepAngleDegrees = 180f, forceMoveTo = true)
                close()
            }
            drawPath(path = domePath, color = hudBg)

            // Subtle perimeter compass band tint (slight green = compass-synced, slight red = map-synced)
            val bandMidRadius = radius - 16.dp.toPx()
            drawArc(
                color = outerRingGlowColor.copy(alpha = outerRingGlowColor.alpha * 0.45f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - bandMidRadius, center.y - bandMidRadius),
                size = Size(bandMidRadius * 2f, bandMidRadius * 2f),
                style = Stroke(width = 32.dp.toPx()),
            )

            // Inner arc dividing perimeter compass band from metric interior
            val innerArcRadius = radius - 32.dp.toPx()
            drawArc(
                color = innerRingColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - innerArcRadius, center.y - innerArcRadius),
                size = Size(innerArcRadius * 2f, innerArcRadius * 2f),
                style = Stroke(width = 1.1.dp.toPx()),
            )

            // Soft outer ring halo + crisp slight-green (compass) / slight-red (map) outer rim
            drawArc(
                color = outerRingGlowColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = 5.dp.toPx()),
            )
            drawArc(
                color = outerRingColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = 2.dp.toPx()),
            )

            // 2. Rotating perimeter ticks, green North arrow, and upright cardinal/degree labels
            val tickOuterR = radius - 2.dp.toPx()
            val majorTickColor = if (isRedNv) Color(0xFFFF6E66) else Color(0xFFE0F2F1)
            val minorTickColor = if (isRedNv) Color(0x77CC3333) else Color(0x77B0BEC5)

            for (worldDeg in 0 until 360 step 5) {
                val relDeg = PhoneCompassAndScaleMath.shortestAngleDelta(headingDegrees, worldDeg.toFloat())
                if (relDeg < -86f || relDeg > 86f) continue

                val screenAngleRad = Math.toRadians((relDeg - 90f).toDouble())
                val cosA = cos(screenAngleRad).toFloat()
                val sinA = sin(screenAngleRad).toFloat()

                val isCardinal = worldDeg % 90 == 0
                val isIntercardinal = worldDeg % 45 == 0 && !isCardinal
                val isMajor15 = worldDeg % 15 == 0
                val tickLen = when {
                    isCardinal -> 10.dp.toPx()
                    isIntercardinal -> 8.dp.toPx()
                    isMajor15 -> 6.dp.toPx()
                    else -> 3.5.dp.toPx()
                }
                val tickColor = when {
                    worldDeg == 0 -> alwaysGreenNorth
                    isCardinal || isIntercardinal -> majorTickColor
                    else -> minorTickColor
                }
                val strokeW = when {
                    worldDeg == 0 -> 2.4.dp.toPx()
                    isCardinal -> 1.8.dp.toPx()
                    isMajor15 -> 1.2.dp.toPx()
                    else -> 0.85.dp.toPx()
                }

                val pOuter = Offset(center.x + tickOuterR * cosA, center.y + tickOuterR * sinA)
                val pInner = Offset(
                    center.x + (tickOuterR - tickLen) * cosA,
                    center.y + (tickOuterR - tickLen) * sinA,
                )
                drawLine(
                    color = tickColor,
                    start = pOuter,
                    end = pInner,
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )

                // Always-green North triangle pointer
                if (worldDeg == 0) {
                    val tipR = radius - 1.dp.toPx()
                    val baseR = radius - 10.dp.toPx()
                    val perpX = -sinA
                    val perpY = cosA
                    val halfBase = 4.5.dp.toPx()
                    val northArrow = Path().apply {
                        moveTo(center.x + tipR * cosA, center.y + tipR * sinA)
                        lineTo(
                            center.x + baseR * cosA + perpX * halfBase,
                            center.y + baseR * sinA + perpY * halfBase,
                        )
                        lineTo(
                            center.x + baseR * cosA - perpX * halfBase,
                            center.y + baseR * sinA - perpY * halfBase,
                        )
                        close()
                    }
                    drawPath(northArrow, color = alwaysGreenNorth)
                }

                val labelText: String? = when (worldDeg) {
                    0 -> "N"
                    45 -> "NE"
                    90 -> "E"
                    135 -> "SE"
                    180 -> "S"
                    225 -> "SW"
                    270 -> "W"
                    315 -> "NW"
                    else -> if (worldDeg % 30 == 0) worldDeg.toString() else null
                }
                if (labelText != null && relDeg in -80f..80f) {
                    val labelR = radius - 20.5.dp.toPx()
                    val lx = center.x + labelR * cosA
                    val ly = center.y + labelR * sinA
                    val textPaint = Paint().apply {
                        isAntiAlias = true
                        textAlign = Paint.Align.CENTER
                        typeface = if (isCardinal) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        textSize = when {
                            worldDeg == 0 -> 14.sp.toPx()
                            isCardinal -> 11.sp.toPx()
                            isIntercardinal -> 9.sp.toPx()
                            else -> 8.sp.toPx()
                        }
                        color = when {
                            worldDeg == 0 -> alwaysGreenNorth.toArgb()
                            isCardinal -> valueColor.toArgb()
                            isIntercardinal -> labelColor.toArgb()
                            else -> labelColor.copy(alpha = 0.8f).toArgb()
                        }
                    }
                    val fm = textPaint.fontMetrics
                    val baselineY = ly - (fm.ascent + fm.descent) / 2f
                    drawContext.canvas.nativeCanvas.drawText(labelText, lx, baselineY, textPaint)
                }
            }

            // 3. Fixed 12 o'clock Lubber Pointer right at the apex of the dome
            val apexY = center.y - radius
            val lubber = Path().apply {
                moveTo(center.x, apexY + 7.dp.toPx())
                lineTo(center.x - 5.5.dp.toPx(), apexY - 2.dp.toPx())
                lineTo(center.x + 5.5.dp.toPx(), apexY - 2.dp.toPx())
                close()
            }
            drawPath(lubber, color = accentColor)
        }

        // Numbered heading indicator perched snugly right above the compass apex pointer
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = bearingPillTopPadding)
                .clip(RoundedCornerShape(11.dp))
                .background(if (isRedNv) Color(0xF5200505) else Color(0xF512202A))
                .border(1.3.dp, accentColor, RoundedCornerShape(11.dp))
                .padding(horizontal = 12.dp, vertical = 3.dp),
        ) {
            Text(
                text = bearingLabel,
                fontSize = 14.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
            )
        }

        // Balanced arched interior cockpit contoured cleanly inside the semicircle
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Interactive Magnetic / True North toggle at the very top of the data
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isRedNv) Color(0xFF1F0606) else Color(0xFF15232E))
                    .border(1.dp, hudBorder.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "MAG",
                    fontSize = 9.sp,
                    lineHeight = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (!useTrueNorth) Color.Black else labelColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (!useTrueNorth) accentColor else Color.Transparent)
                        .clickable(role = Role.Button) { onUseTrueNorthChange(false) }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Text(
                    text = "TRUE",
                    fontSize = 9.sp,
                    lineHeight = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (useTrueNorth) Color.Black else labelColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (useTrueNorth) accentColor else Color.Transparent)
                        .clickable(role = Role.Button) { onUseTrueNorthChange(true) }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Tier 1: Hero TIME & DIST with bold headers placed below the numbers
            Row(
                modifier = Modifier.fillMaxWidth(0.54f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DomeHeroMetricCell(
                    value = formatDomeClock(liveMetrics.durationSeconds),
                    headerBelow = "TIME",
                    valueColor = valueColor,
                    headerColor = heroLabelColor,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(20.dp))
                DomeHeroMetricCell(
                    value = UnitFormatter.formatDistance(liveMetrics.distanceMeters, units.distanceUnit),
                    headerBelow = "DIST",
                    valueColor = valueColor,
                    headerColor = heroLabelColor,
                    modifier = Modifier.weight(1f),
                )
            }

            // Lower arched cockpit:
            // Symmetric left/right wings flanking dead-center lifted AVG + Power Gauge (+ ♥ BPM below)
            Row(
                modifier = Modifier.fillMaxWidth(0.86f),
                verticalAlignment = Alignment.Bottom,
            ) {
                // Left wing: CUR tucked up & inward, ENERGY cleanly anchored bottom-left
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DomeMetricCell(
                        label = "CUR ${units.paceUnit.shortLabel}",
                        value = UnitFormatter.formatPaceValue(liveMetrics.currentPaceSecPerMile, units.paceUnit),
                        labelColor = labelColor,
                        valueColor = curPaceColor,
                        modifier = Modifier.padding(start = 18.dp),
                    )
                    DomeMetricCell(
                        label = "ENERGY",
                        value = UnitFormatter.formatEnergy(liveMetrics.caloriesPandolf, units.energyUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        compact = true,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }

                // Dead-center spine: AVG lifted into upper pocket, Power Speedometer Gauge centered below,
                // and strictly HR-gated ♥ BPM directly beneath Power with clear vertical separation.
                Column(
                    modifier = Modifier
                        .width(104.dp)
                        .offset(y = (-6).dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DomeMetricCell(
                        label = "AVG ${units.paceUnit.shortLabel}",
                        value = UnitFormatter.formatPaceValue(liveMetrics.avgPaceSecPerMile, units.paceUnit),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.offset(y = (-4).dp),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    DomePowerSpeedometerGauge(
                        powerWatts = livePowerWatts,
                        useImperialHp = useImperialPower,
                        isRedNv = isRedNv,
                        labelColor = labelColor,
                        hrColor = hrColor,
                        showHr = liveMetrics.isExternalHrSynced,
                        hrBpm = liveMetrics.currentHeartRate,
                    )
                }

                // Right wing (exact mirror of Left wing): ELEV tucked up & inward, CAD bottom-right
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DomeMetricCell(
                        label = "ELEV",
                        value = "+${UnitFormatter.formatElevation(liveMetrics.elevationGainMeters, units.elevationUnit)}",
                        labelColor = labelColor,
                        valueColor = valueColor,
                        modifier = Modifier.padding(end = 18.dp),
                    )
                    DomeMetricCell(
                        label = "CAD",
                        value = UnitFormatter.formatCadence(liveMetrics.currentCadenceSpm),
                        labelColor = labelColor,
                        valueColor = valueColor,
                        compact = true,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DomeHeroMetricCell(
    value: String,
    headerBelow: String,
    valueColor: Color,
    headerColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            fontSize = 17.5.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = headerBelow,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            color = headerColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DomeMetricCell(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = if (compact) 14.5.sp else 15.5.sp,
            lineHeight = if (compact) 16.sp else 17.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Centered speedometer-style live Power gauge driven by Pandolf metabolic power output
 * (`hp` for Imperial units, `W` for Metric/Standard units; 1.50 hp / 1118.55 W full-scale),
 * with strictly HR-gated `♥ BPM` displayed cleanly below when synced.
 */
@Composable
private fun DomePowerSpeedometerGauge(
    powerWatts: Double,
    useImperialHp: Boolean,
    isRedNv: Boolean,
    labelColor: Color,
    hrColor: Color,
    showHr: Boolean,
    hrBpm: Int,
) {
    val state = remember(powerWatts, useImperialHp) {
        PhoneCompassAndScaleMath.computePowerGaugeState(
            powerWatts = powerWatts,
            useImperialHp = useImperialHp,
        )
    }
    val animatedFraction by animateFloatAsState(
        targetValue = state.fraction,
        animationSpec = tween(durationMillis = 320),
        label = "powerGaugeNeedle",
    )

    val zoneColors = if (isRedNv) {
        listOf(
            Color(0xFF5C1515),
            Color(0xFF8C1D1D),
            Color(0xFFC62828),
            Color(0xFFE53935),
            Color(0xFFFF3B30),
        )
    } else {
        listOf(
            Color(0xFF29B6F6), // 0..20%
            Color(0xFF00E676), // 20..40%
            Color(0xFFFFD600), // 40..60%
            Color(0xFFFF9100), // 60..80%
            Color(0xFFFF3D00), // 80..100%
        )
    }
    val activeZoneColor = if (state.isActive) {
        zoneColors[state.zoneIndex.coerceIn(0, zoneColors.lastIndex)]
    } else {
        labelColor
    }
    val needleColor = if (isRedNv) Color(0xFFFF6E66) else Color.White

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(100.dp),
    ) {
        Canvas(
            modifier = Modifier
                .width(80.dp)
                .height(36.dp),
        ) {
            val strokeW = 5.6.dp.toPx()
            val radius = minOf(size.width / 2f - strokeW / 2f - 1.dp.toPx(), size.height - strokeW / 2f - 3.dp.toPx())
                .coerceAtLeast(10f)
            val cx = size.width / 2f
            val cy = size.height - 3.dp.toPx()
            val topLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            // 5 segmented intensity bands across the 180° semicircle
            val segmentCount = zoneColors.size
            val gapDeg = 3f
            val totalGap = gapDeg * (segmentCount - 1)
            val segSweep = (180f - totalGap) / segmentCount
            val needleAngleDeg = 180f + animatedFraction * 180f

            for (i in 0 until segmentCount) {
                val segStart = 180f + i * (segSweep + gapDeg)
                val isLit = state.isActive && (segStart <= needleAngleDeg)
                drawArc(
                    color = zoneColors[i].copy(alpha = if (isLit) 0.96f else 0.28f),
                    startAngle = segStart,
                    sweepAngle = segSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Butt),
                )
            }

            // Subtle inner tick marks at 0%, 25%, 50%, 75%, 100%
            val tickOuterR = radius - strokeW * 0.65f
            val tickInnerR = (tickOuterR - 3.dp.toPx()).coerceAtLeast(3f)
            for (t in 0..4) {
                val rad = Math.toRadians(180.0 + t * 45.0)
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                drawLine(
                    color = labelColor.copy(alpha = 0.6f),
                    start = Offset(cx + tickOuterR * cosA, cy + tickOuterR * sinA),
                    end = Offset(cx + tickInnerR * cosA, cy + tickInnerR * sinA),
                    strokeWidth = 1.1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Tapered speedometer needle + glowing pivot hub
            val needleRad = Math.toRadians(needleAngleDeg.toDouble())
            val cosN = cos(needleRad).toFloat()
            val sinN = sin(needleRad).toFloat()
            val perpX = -sinN
            val tipR = radius - 1.5.dp.toPx()
            val halfBase = 1.9.dp.toPx()

            val needlePath = Path().apply {
                moveTo(cx + tipR * cosN, cy + tipR * sinN)
                lineTo(cx + perpX * halfBase, cy + cosN * halfBase)
                lineTo(cx - perpX * halfBase, cy - cosN * halfBase)
                close()
            }
            drawPath(path = needlePath, color = needleColor)
            drawCircle(
                color = activeZoneColor,
                radius = 3.3.dp.toPx(),
                center = Offset(cx, cy),
            )
            drawCircle(
                color = needleColor,
                radius = 1.4.dp.toPx(),
                center = Offset(cx, cy),
            )
        }

        Text(
            text = state.displayPower,
            fontSize = 12.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = activeZoneColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showHr) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (hrBpm > 0) "♥ $hrBpm bpm" else "♥ --",
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = hrColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = "POWER",
                fontSize = 7.5.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

/**
 * Multifunctional far-bottom bar serving simultaneously as the continuous Speed Heatmap key
 * (Slow -> Fast pace) and an accurate, zoom-responsive Map Scale Bar whose exact pixel width
 * represents the displayed ground distance at the current map latitude & zoom.
 */
@Composable
fun MultifunctionalHeatmapScaleBar(
    metersPerPixel: Double,
    minSpeedMps: Double,
    maxSpeedMps: Double,
    hasSpeedBounds: Boolean,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val hudBg = if (isRedNv) Color(0xEE140303) else Color(0xEA0D161D)
    val hudBorder = if (isRedNv) Color(0x99CC3333) else Color(0x55FFFFFF)
    val labelColor = if (isRedNv) Color(0xFFAA4444) else Color(0xFF90A4AE)
    val valueColor = if (isRedNv) Color(0xFFFF4D4D) else Color.White

    val barColors = if (isRedNv) {
        listOf(
            Color(0xFF4A0E0E),
            Color(0xFF8C1919),
            Color(0xFFCC2929),
            Color(0xFFFF4D4D),
        )
    } else {
        listOf(
            Color(0xFF2979FF),
            Color(0xFF00E5FF),
            Color(0xFF00E676),
            Color(0xFFFFC107),
            Color(0xFFFF5722),
        )
    }

    val slowLabel = if (hasSpeedBounds && minSpeedMps > 0.1) {
        val secPerMile = SplitCalculator.METERS_PER_MILE / minSpeedMps
        "Slow ${UnitFormatter.formatPace(secPerMile, units.paceUnit)}"
    } else {
        "Slow"
    }
    val fastLabel = if (hasSpeedBounds && maxSpeedMps > 0.1) {
        val secPerMile = SplitCalculator.METERS_PER_MILE / maxSpeedMps
        "Fast ${UnitFormatter.formatPace(secPerMile, units.paceUnit)}"
    } else {
        "Fast"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(hudBg)
            .border(width = 1.dp, color = hudBorder)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        val density = LocalDensity.current
        val maxBarPx = with(density) { maxWidth.toPx() }
        val scaleSpec = remember(metersPerPixel, maxBarPx, units.distanceUnit) {
            PhoneCompassAndScaleMath.computeDynamicScaleBar(
                metersPerPixel = metersPerPixel,
                maxWidthPx = maxBarPx,
                distanceUnit = units.distanceUnit,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = slowLabel,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "SCALE: ${scaleSpec.label}",
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = valueColor,
                    maxLines = 1,
                )
                Text(
                    text = fastLabel,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth(scaleSpec.widthFraction)
                    .height(12.dp),
            ) {
                val barTop = 3.dp.toPx()
                val barHeight = 6.dp.toPx()
                drawRoundRect(
                    brush = Brush.horizontalGradient(barColors),
                    topLeft = Offset(0f, barTop),
                    size = Size(size.width, barHeight),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )

                val tickColor = if (isRedNv) Color(0xFFFF6666) else Color.White
                val fractions = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
                fractions.forEachIndexed { idx, frac ->
                    val x = (size.width * frac).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
                    val isEndOrMid = idx == 0 || idx == 2 || idx == 4
                    val topY = if (isEndOrMid) 0f else 2.5.dp.toPx()
                    val botY = if (isEndOrMid) size.height else size.height - 2.5.dp.toPx()
                    drawLine(
                        color = tickColor,
                        start = Offset(x, topY),
                        end = Offset(x, botY),
                        strokeWidth = if (isEndOrMid) 1.8.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private fun formatDomeClock(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val mins = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
