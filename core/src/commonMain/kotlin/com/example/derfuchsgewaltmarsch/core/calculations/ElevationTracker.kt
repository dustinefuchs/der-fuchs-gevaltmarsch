package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.platform.PlatformLock
import com.example.derfuchsgewaltmarsch.core.platform.withLock
import kotlin.math.exp
import kotlin.math.pow

enum class ElevationSource {
    BAROMETER,
    DIRECT_GNSS,
    FUSED_LOCATION,
}

/**
 * Shared smoothed elevation & climb-gain tracker used independently by both the phone and watch
 * tracking services.
 *
 * Eliminates the main causes of inflated elevation gain on phones vs. watches:
 * 1. Time-constant exponential smoothing (EMA) attenuates pocket barometer pressure pulses
 *    and raw GPS vertical jitter before computing elevation deltas.
 * 2. Source-aware hysteresis thresholds (2.0 m for barometer, 4.0 m for GPS altitude) prevent
 *    flat-ground micro-oscillations from ratcheting cumulative gain.
 * 3. Source priority & clean re-baselining prevent WGS84 ellipsoid vs. MSL/geoid or ISA
 *    barometric offsets (often 20-60 m) from being counted as climb when switching sources.
 * 4. Vertical accuracy filtering, max climb-rate clamping (3.0 m/s), and stationary gating on
 *    GPS-only altitude block impossible spikes and standing-still vertical drift.
 */
class ElevationTracker {

    companion object {
        const val BAROMETER_EMA_TAU_SEC = 4.0
        const val GPS_EMA_TAU_SEC = 8.0

        const val BAROMETER_GAIN_THRESHOLD_METERS = 2.0
        const val GPS_GAIN_THRESHOLD_METERS = 4.0

        const val MAX_VERTICAL_SPEED_MPS = 3.0
        const val MAX_GPS_VERTICAL_ACCURACY_METERS = 25.0f
        const val DIRECT_GNSS_STICKINESS_MS = 10_000L
        const val MIN_GPS_MOVING_SPEED_MPS = 0.3

        const val MIN_VALID_PRESSURE_HPA = 300.0f
        const val MAX_VALID_PRESSURE_HPA = 1100.0f
        const val MIN_VALID_ELEVATION_METERS = -500.0
        const val MAX_VALID_ELEVATION_METERS = 9000.0

        // Gentle barometer-to-DEM MSL calibration (eliminates ISA 1013.25 hPa weather offset
        // without injecting steps into relative climb gain or GradeEstimator).
        const val MAX_BARO_DEM_OFFSET_METERS = 350.0
        const val INITIAL_DEM_CALIBRATION_EMA_TAU_SEC = 20.0
        const val INITIAL_DEM_CALIBRATION_MAX_SLEW_MPS = 1.0
        const val DRIFT_DEM_CALIBRATION_EMA_TAU_SEC = 60.0
        const val DRIFT_DEM_CALIBRATION_MAX_SLEW_MPS = 0.25

        fun pressureToAltitudeMeters(pressureHpa: Float): Double {
            return 44330.0 * (1.0 - (pressureHpa.toDouble() / 1013.25).pow(0.1903))
        }
    }

    private val lock = PlatformLock()
    private var _activeSource: ElevationSource? = null
    private var _smoothedElevationMeters: Double = 0.0
    private var _anchorElevationMeters: Double = 0.0
    private var _totalElevationGainMeters: Double = 0.0
    private var _demCalibrationOffsetMeters: Double = 0.0
    private var _hasDemCalibration: Boolean = false
    private var lastDemCalibrationTimestampMs: Long = 0L
    private var lastAcceptedRawMeters: Double = 0.0
    private var lastUpdateTimestampMs: Long = 0L
    private var lastDirectGnssTimestampMs: Long = 0L
    private var pendingRebaseline: Boolean = false

    val hasElevationFix: Boolean
        get() = lock.withLock { _activeSource != null }

    val activeSource: ElevationSource?
        get() = lock.withLock { _activeSource }

    /**
     * Displayed & recorded MSL elevation in meters. When a hardware barometer is active and
     * open-source DEM ground elevation is available, includes a gentle QNH/weather offset
     * calibration toward true DEM MSL.
     */
    val currentElevationMeters: Double
        get() = lock.withLock {
            if (_activeSource != null) {
                val offset = if (_activeSource == ElevationSource.BAROMETER) _demCalibrationOffsetMeters else 0.0
                _smoothedElevationMeters + offset
            } else {
                0.0
            }
        }

    /**
     * Pure, unshifted relative sensor elevation in meters (never stepped by DEM MSL calibration).
     * Feed this into [GradeEstimator] so calibrating the barometer offset never injects a fake
     * slope spike or power meter rev.
     */
    val relativeElevationMeters: Double
        get() = lock.withLock { if (_activeSource != null) _smoothedElevationMeters else 0.0 }

    val isDemCalibrated: Boolean
        get() = lock.withLock { _activeSource == ElevationSource.BAROMETER && _hasDemCalibration }

    val totalElevationGainMeters: Double
        get() = lock.withLock { _totalElevationGainMeters }

    fun reset() = lock.withLock {
        _activeSource = null
        _smoothedElevationMeters = 0.0
        _anchorElevationMeters = 0.0
        _totalElevationGainMeters = 0.0
        _demCalibrationOffsetMeters = 0.0
        _hasDemCalibration = false
        lastDemCalibrationTimestampMs = 0L
        lastAcceptedRawMeters = 0.0
        lastUpdateTimestampMs = 0L
        lastDirectGnssTimestampMs = 0L
        pendingRebaseline = false
    }

    /**
     * Calibrates the hardware barometer's ISA (`1013.25 hPa`) altitude offset to true DEM ground
     * elevation without altering [relativeElevationMeters] or [totalElevationGainMeters].
     *
     * - If [allowInitialSnap] is `true` on the first DEM reading (e.g. during pre-start GPS
     *   warm-up before samples are recorded), locks onto DEM MSL immediately.
     * - Otherwise slews smoothly (max `1.0 m/s` during initial convergence, then `0.25 m/s`
     *   weather-drift tracking) so entering/leaving service mid-ruck never creates an elevation
     *   cliff on the profile chart.
     */
    fun calibrateBarometerToDem(
        demElevationMeters: Double,
        timestampMillis: Long,
        allowInitialSnap: Boolean = false,
    ) = lock.withLock {
        if (_activeSource != ElevationSource.BAROMETER) return@withLock
        if (!demElevationMeters.isFinite() ||
            demElevationMeters !in MIN_VALID_ELEVATION_METERS..MAX_VALID_ELEVATION_METERS
        ) {
            return@withLock
        }

        val targetOffset = demElevationMeters - _smoothedElevationMeters
        if (!targetOffset.isFinite() ||
            targetOffset !in -MAX_BARO_DEM_OFFSET_METERS..MAX_BARO_DEM_OFFSET_METERS
        ) {
            return@withLock
        }

        if (!_hasDemCalibration && allowInitialSnap) {
            _demCalibrationOffsetMeters = targetOffset
            _hasDemCalibration = true
            lastDemCalibrationTimestampMs = timestampMillis
            return@withLock
        }

        val dtSec = if (lastDemCalibrationTimestampMs > 0L && timestampMillis > lastDemCalibrationTimestampMs) {
            ((timestampMillis - lastDemCalibrationTimestampMs) / 1000.0).coerceIn(0.1, 15.0)
        } else {
            1.0
        }
        lastDemCalibrationTimestampMs = timestampMillis

        val remainingError = targetOffset - _demCalibrationOffsetMeters
        val isConverging = !_hasDemCalibration || kotlin.math.abs(remainingError) > 5.0
        val tauSec = if (isConverging) INITIAL_DEM_CALIBRATION_EMA_TAU_SEC else DRIFT_DEM_CALIBRATION_EMA_TAU_SEC
        val maxSlewMps = if (isConverging) INITIAL_DEM_CALIBRATION_MAX_SLEW_MPS else DRIFT_DEM_CALIBRATION_MAX_SLEW_MPS
        val alpha = (1.0 - exp(-dtSec / tauSec)).coerceIn(0.01, 1.0)
        val rawStep = alpha * remainingError
        val maxStep = maxSlewMps * dtSec
        _demCalibrationOffsetMeters += rawStep.coerceIn(-maxStep, maxStep)
        if (!_hasDemCalibration && kotlin.math.abs(targetOffset - _demCalibrationOffsetMeters) <= 2.0) {
            _hasDemCalibration = true
        }
    }

    /**
     * Marks the next valid reading to re-baseline smoothed & anchor elevation without adding
     * elevation gain (used when resuming from a pause).
     */
    fun markRebaselineOnNextReading() = lock.withLock {
        pendingRebaseline = true
    }

    /**
     * Feeds a hardware barometer pressure sample in hPa (e.g. from Sensor.TYPE_PRESSURE).
     */
    fun recordBarometerPressure(
        pressureHpa: Float,
        timestampMillis: Long,
    ) = lock.withLock {
        if (!pressureHpa.isFinite() || pressureHpa !in MIN_VALID_PRESSURE_HPA..MAX_VALID_PRESSURE_HPA) {
            return@withLock
        }
        val altitudeMeters = pressureToAltitudeMeters(pressureHpa)
        recordElevation(
            rawElevationMeters = altitudeMeters,
            source = ElevationSource.BAROMETER,
            timestampMillis = timestampMillis,
            speedMps = Double.NaN,
        )
    }

    /**
     * Feeds a GPS/Fused location altitude sample in meters.
     * Ignored once a hardware barometer is active, or if [verticalAccuracyMeters] indicates
     * poor 3D fix quality (> 25 m).
     */
    fun recordLocationAltitude(
        altitudeMeters: Double,
        isDirectGnss: Boolean,
        timestampMillis: Long,
        verticalAccuracyMeters: Float? = null,
        speedMps: Double = Double.NaN,
    ) = lock.withLock {
        if (verticalAccuracyMeters != null &&
            verticalAccuracyMeters > 0f &&
            verticalAccuracyMeters > MAX_GPS_VERTICAL_ACCURACY_METERS
        ) {
            return@withLock
        }
        val source = if (isDirectGnss) ElevationSource.DIRECT_GNSS else ElevationSource.FUSED_LOCATION
        recordElevation(
            rawElevationMeters = altitudeMeters,
            source = source,
            timestampMillis = timestampMillis,
            speedMps = speedMps,
        )
    }

    fun recordElevation(
        rawElevationMeters: Double,
        source: ElevationSource,
        timestampMillis: Long,
        speedMps: Double = Double.NaN,
    ) = lock.withLock {
        if (!rawElevationMeters.isFinite() ||
            rawElevationMeters !in MIN_VALID_ELEVATION_METERS..MAX_VALID_ELEVATION_METERS
        ) {
            return@withLock
        }

        // 1. Source priority: never downgrade from hardware barometer to GPS altitude.
        if (_activeSource == ElevationSource.BAROMETER && source != ElevationSource.BAROMETER) {
            return@withLock
        }

        // 2. Direct GNSS stickiness: avoid WGS84 ellipsoid vs. MSL ping-pong with Fused Location.
        if (source == ElevationSource.DIRECT_GNSS) {
            lastDirectGnssTimestampMs = timestampMillis
        } else if (_activeSource == ElevationSource.DIRECT_GNSS &&
            source == ElevationSource.FUSED_LOCATION &&
            (timestampMillis - lastDirectGnssTimestampMs) <= DIRECT_GNSS_STICKINESS_MS
        ) {
            return@withLock
        }

        // 3. Initial fix, resume re-baseline, or legitimate source switch -> reset baseline cleanly.
        if (_activeSource == null || _activeSource != source || pendingRebaseline) {
            _activeSource = source
            _smoothedElevationMeters = rawElevationMeters
            _anchorElevationMeters = rawElevationMeters
            lastAcceptedRawMeters = rawElevationMeters
            lastUpdateTimestampMs = timestampMillis
            pendingRebaseline = false
            return@withLock
        }

        // 4. Reject out-of-order / duplicate timestamps
        val rawDtMs = timestampMillis - lastUpdateTimestampMs
        if (rawDtMs <= 0L) {
            return@withLock
        }
        val dtSeconds = rawDtMs / 1000.0

        // 5. Clamp physically impossible single-step vertical spikes relative to previous raw reading
        val maxStep = MAX_VERTICAL_SPEED_MPS * dtSeconds.coerceIn(0.5, 15.0)
        val clampedRaw = rawElevationMeters.coerceIn(
            lastAcceptedRawMeters - maxStep,
            lastAcceptedRawMeters + maxStep,
        )
        lastAcceptedRawMeters = clampedRaw

        // 6. Time-constant exponential moving average (works consistently at 5 Hz, 1 Hz, or slower)
        val tauSec = if (source == ElevationSource.BAROMETER) BAROMETER_EMA_TAU_SEC else GPS_EMA_TAU_SEC
        val alpha = (1.0 - exp(-dtSeconds / tauSec)).coerceIn(0.02, 1.0)
        _smoothedElevationMeters += alpha * (clampedRaw - _smoothedElevationMeters)
        lastUpdateTimestampMs = timestampMillis

        // 7. Hysteresis climb accumulation
        val threshold = if (source == ElevationSource.BAROMETER) {
            BAROMETER_GAIN_THRESHOLD_METERS
        } else {
            GPS_GAIN_THRESHOLD_METERS
        }

        // On GPS-only devices, ignore standing-still vertical drift
        val canAccumulate = source == ElevationSource.BAROMETER ||
            speedMps.isNaN() ||
            speedMps >= MIN_GPS_MOVING_SPEED_MPS

        if (canAccumulate) {
            val delta = _smoothedElevationMeters - _anchorElevationMeters
            if (delta >= threshold) {
                _totalElevationGainMeters += delta
                _anchorElevationMeters = _smoothedElevationMeters
            } else if (delta <= -threshold) {
                _anchorElevationMeters = _smoothedElevationMeters
            }
        }
    }
}
