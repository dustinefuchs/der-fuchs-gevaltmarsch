package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Raw GPS/GNSS fix input to [GpsLocationFilter].
 */
data class RawGpsFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMillis: Long,
    val reportedSpeedMps: Double? = null,
    val isDirectGnss: Boolean = false,
)

/**
 * Result of filtering and smoothing a [RawGpsFix].
 */
data class FilteredGpsUpdate(
    val accepted: Boolean,
    val latitude: Double,
    val longitude: Double,
    val addedDistanceMeters: Double,
    val smoothedSpeedMps: Double,
    val accuracyMeters: Float,
    val isInitialFix: Boolean = false,
    val rejectReason: String? = null,
    val fastSpeedMps: Double = smoothedSpeedMps,
)

/**
 * Stateful, pure-JVM GNSS/GPS outlier rejection, stationary-drift suppression, and
 * accuracy-weighted position smoother shared by both Phone and Wear tracking services.
 *
 * Prevents:
 * - Null Island `(0.0, 0.0)` starting coordinates before GPS lock
 * - Stale pre-start cached OS locations from polluting the first point
 * - Cold-start first-fix outliers by requiring 2 consecutive mutually consistent fixes
 * - Multi-hundred-meter jumps from coarse cell/Wi-Fi/phone-proxied fixes
 * - Ping-ponging between direct multi-constellation GNSS and noisy network fixes
 * - Stationary jitter accumulating fake distance & zig-zag tracks while paused/standing
 */
class GpsLocationFilter(
    private val maxAccuracyMeters: Float = DEFAULT_MAX_ACCURACY_METERS,
    private val initialLockMaxAccuracyMeters: Float = INITIAL_LOCK_MAX_ACCURACY_METERS,
    private val initialFallbackAccuracyMeters: Float = INITIAL_FALLBACK_ACCURACY_METERS,
    private val initialFallbackDelayMillis: Long = INITIAL_FALLBACK_DELAY_MILLIS,
    private val maxSpeedMps: Double = DEFAULT_MAX_SPEED_MPS,
    private val requiredInitialFixes: Int = DEFAULT_REQUIRED_INITIAL_FIXES,
) {
    private var startedAtMillis: Long? = null
    private var hasFix: Boolean = false
    private var pendingInitialFix: RawGpsFix? = null
    private var consecutiveConsistentInitialFixes: Int = 0
    private var lastLat: Double = 0.0
    private var lastLon: Double = 0.0
    private var lastTimeMillis: Long = 0L
    private var lastAccuracyMeters: Float = Float.MAX_VALUE
    private var lastDirectGnssTimeMillis: Long = Long.MIN_VALUE
    private var smoothedSpeedMps: Double = 0.0
    private var fastSpeedMps: Double = 0.0
    private var acceptedFomSumMeters: Double = 0.0
    private var acceptedFomCount: Int = 0

    val hasValidFix: Boolean get() = hasFix
    val isWarmingUp: Boolean get() = !hasFix && pendingInitialFix != null
    val currentLatitude: Double get() = lastLat
    val currentLongitude: Double get() = lastLon
    val currentAccuracyMeters: Float get() = if (hasFix) lastAccuracyMeters else Float.MAX_VALUE
    val averageAcceptedAccuracyMeters: Double?
        get() = if (acceptedFomCount > 0) acceptedFomSumMeters / acceptedFomCount else null
    val warmupAccuracyMeters: Float
        get() = when {
            hasFix -> lastAccuracyMeters
            pendingInitialFix != null -> pendingInitialFix!!.accuracyMeters
            else -> Float.MAX_VALUE
        }
    val currentSmoothedSpeedMps: Double get() = smoothedSpeedMps
    val currentFastSpeedMps: Double get() = fastSpeedMps

    fun reset(nowMillis: Long? = null) {
        startedAtMillis = nowMillis
        hasFix = false
        pendingInitialFix = null
        consecutiveConsistentInitialFixes = 0
        lastLat = 0.0
        lastLon = 0.0
        lastTimeMillis = 0L
        lastAccuracyMeters = Float.MAX_VALUE
        lastDirectGnssTimeMillis = Long.MIN_VALUE
        smoothedSpeedMps = 0.0
        fastSpeedMps = 0.0
        acceptedFomSumMeters = 0.0
        acceptedFomCount = 0
    }

    /**
     * Resets session-level Average GPS Figure of Merit (horizontal accuracy) accumulation
     * when active tracking begins so pre-start warmup fixes don't skew workout FOM.
     */
    fun resetSessionFom() {
        acceptedFomSumMeters = 0.0
        acceptedFomCount = 0
    }

    /**
     * Resets the GPS position and speed anchor across a pause/resume boundary WITHOUT clearing
     * session-level GPS FOM statistics.
     *
     * Guarantees that resuming at a different location never computes a straight-line teleport
     * distance from the pre-pause coordinate, and rejects stale cached OS locations timestamped
     * before [nowMillis].
     */
    fun markPauseBoundary(nowMillis: Long? = null) {
        startedAtMillis = nowMillis
        hasFix = false
        pendingInitialFix = null
        consecutiveConsistentInitialFixes = 0
        lastLat = 0.0
        lastLon = 0.0
        lastTimeMillis = 0L
        lastAccuracyMeters = Float.MAX_VALUE
        lastDirectGnssTimeMillis = Long.MIN_VALUE
        smoothedSpeedMps = 0.0
        fastSpeedMps = 0.0
    }

    /**
     * Processes an incoming GPS fix while in **auto-pause** strictly to track live position and
     * movement speed for [AutoPauseDetector] auto-resume evaluation.
     *
     * Never returns `addedDistanceMeters > 0.0`, never pollutes session FOM, and cleanly
     * re-anchors across large position jumps during a GPS dropout so auto-resume remains reliable
     * without adding straight-line distance.
     */
    fun processPausedFix(fix: RawGpsFix): FilteredGpsUpdate {
        if (!isValidCoordinate(fix.latitude, fix.longitude)) {
            return rejected("invalid_coordinates")
        }
        if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters <= 0f || fix.accuracyMeters > maxAccuracyMeters) {
            return rejected("poor_accuracy")
        }
        if (!fix.isDirectGnss &&
            lastDirectGnssTimeMillis != Long.MIN_VALUE &&
            (fix.timestampMillis - lastDirectGnssTimeMillis) <= DIRECT_GNSS_PRIORITY_WINDOW_MILLIS
        ) {
            return rejected("direct_gnss_active")
        }
        if (hasFix && fix.timestampMillis < lastTimeMillis - 250L) {
            return rejected("stale_timestamp")
        }

        if (fix.isDirectGnss) {
            lastDirectGnssTimeMillis = fix.timestampMillis
        }

        val reportedSpeed = fix.reportedSpeedMps?.takeIf { it.isFinite() && it in 0.0..maxSpeedMps }
        if (!hasFix) {
            hasFix = true
            pendingInitialFix = null
            lastLat = fix.latitude
            lastLon = fix.longitude
            lastTimeMillis = fix.timestampMillis
            lastAccuracyMeters = fix.accuracyMeters
            smoothedSpeedMps = if (reportedSpeed != null && reportedSpeed >= 0.45) reportedSpeed else 0.0
            return FilteredGpsUpdate(
                accepted = true,
                latitude = lastLat,
                longitude = lastLon,
                addedDistanceMeters = 0.0,
                smoothedSpeedMps = smoothedSpeedMps,
                accuracyMeters = lastAccuracyMeters,
                isInitialFix = true,
            )
        }

        val dtSec = ((fix.timestampMillis - lastTimeMillis).coerceAtLeast(500L)) / 1000.0
        val rawDist = haversineDistanceMeters(lastLat, lastLon, fix.latitude, fix.longitude)
        val maxAllowedDist = max(12.0, (maxSpeedMps * dtSec) + (fix.accuracyMeters * 0.5))

        // If the user moved far during a signal dropout while auto-paused, re-anchor silently
        // with zero distance and reset speed so the next consistent movement ticks trigger resume.
        if (rawDist > maxAllowedDist || (rawDist > 60.0 && dtSec < 5.0)) {
            lastLat = fix.latitude
            lastLon = fix.longitude
            lastTimeMillis = max(lastTimeMillis, fix.timestampMillis)
            lastAccuracyMeters = fix.accuracyMeters
            smoothedSpeedMps = 0.0
            return FilteredGpsUpdate(
                accepted = true,
                latitude = lastLat,
                longitude = lastLon,
                addedDistanceMeters = 0.0,
                smoothedSpeedMps = 0.0,
                accuracyMeters = lastAccuracyMeters,
                isInitialFix = true,
            )
        }

        val minMoveMeters = max(1.5, min(fix.accuracyMeters * 0.35, 4.5))
        val isLikelyMoving = rawDist >= minMoveMeters ||
            (reportedSpeed != null && reportedSpeed >= 0.45 && rawDist >= 1.0)

        if (!isLikelyMoving) {
            lastTimeMillis = max(lastTimeMillis, fix.timestampMillis)
            lastAccuracyMeters = min(lastAccuracyMeters, fix.accuracyMeters)
            smoothedSpeedMps = if (smoothedSpeedMps < 0.2) 0.0 else smoothedSpeedMps * 0.5
            fastSpeedMps = if (fastSpeedMps < 0.2) 0.0 else fastSpeedMps * 0.4
        } else {
            val acc = fix.accuracyMeters.toDouble().coerceAtLeast(2.0)
            val alpha = (36.0 / (36.0 + (acc * acc * 0.45))).coerceIn(0.32, 0.85)
            val filteredLat = lastLat + alpha * (fix.latitude - lastLat)
            val filteredLon = lastLon + alpha * (fix.longitude - lastLon)
            val stepDist = haversineDistanceMeters(lastLat, lastLon, filteredLat, filteredLon)
            val derivedSpeed = (stepDist / dtSec).coerceIn(0.0, maxSpeedMps)
            val instantSpeed = if (reportedSpeed != null && reportedSpeed > 0.2) {
                (0.6 * reportedSpeed) + (0.4 * derivedSpeed)
            } else {
                derivedSpeed
            }
            val speedAlpha = (1.0 - exp(-dtSec / SPEED_EMA_TAU_SECONDS)).coerceIn(0.14, 0.55)
            smoothedSpeedMps = if (smoothedSpeedMps <= 0.05) {
                instantSpeed
            } else {
                (speedAlpha * instantSpeed) + ((1.0 - speedAlpha) * smoothedSpeedMps)
            }
            val fastAlpha = (1.0 - exp(-dtSec / FAST_SPEED_EMA_TAU_SECONDS)).coerceIn(0.35, 0.85)
            fastSpeedMps = if (fastSpeedMps <= 0.05) {
                instantSpeed
            } else {
                (fastAlpha * instantSpeed) + ((1.0 - fastAlpha) * fastSpeedMps)
            }
            lastLat = filteredLat
            lastLon = filteredLon
            lastTimeMillis = max(lastTimeMillis, fix.timestampMillis)
            lastAccuracyMeters = fix.accuracyMeters
        }

        return FilteredGpsUpdate(
            accepted = true,
            latitude = lastLat,
            longitude = lastLon,
            addedDistanceMeters = 0.0,
            smoothedSpeedMps = smoothedSpeedMps,
            accuracyMeters = lastAccuracyMeters,
            fastSpeedMps = fastSpeedMps,
        )
    }

    fun processFix(fix: RawGpsFix): FilteredGpsUpdate {
        if (!isValidCoordinate(fix.latitude, fix.longitude)) {
            return rejected("invalid_coordinates")
        }
        if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters <= 0f) {
            return rejected("invalid_accuracy")
        }

        val startMs = startedAtMillis ?: fix.timestampMillis.also { startedAtMillis = it }

        // If direct multi-constellation GNSS is actively delivering accurate fixes, ignore
        // concurrent Fused/network/cell fixes that could cause position ping-ponging.
        if (!fix.isDirectGnss &&
            lastDirectGnssTimeMillis != Long.MIN_VALUE &&
            (fix.timestampMillis - lastDirectGnssTimeMillis) <= DIRECT_GNSS_PRIORITY_WINDOW_MILLIS
        ) {
            return rejected("direct_gnss_active")
        }

        if (!hasFix) {
            // Reject stale cached locations timestamped before the ruck/warm-up began
            if (fix.timestampMillis < startMs - MAX_PRE_START_FIX_AGE_MILLIS) {
                return rejected("stale_pre_start_fix")
            }

            val elapsedSinceStart = (fix.timestampMillis - startMs).coerceAtLeast(0L)
            val allowedInitialAcc = when {
                elapsedSinceStart >= initialFallbackDelayMillis -> initialFallbackAccuracyMeters
                !fix.isDirectGnss && elapsedSinceStart < DIRECT_GNSS_INITIAL_GRACE_MILLIS -> {
                    // During the first few seconds, prefer direct GNSS unless Fused is already tight
                    min(initialLockMaxAccuracyMeters, 12f)
                }
                else -> initialLockMaxAccuracyMeters
            }
            if (fix.accuracyMeters > allowedInitialAcc) {
                return rejected("poor_initial_accuracy")
            }

            // Require multiple consecutive mutually consistent fixes to discard cold-start first-fix outliers
            val required = requiredInitialFixes.coerceAtLeast(1)
            if (required > 1) {
                val previous = pendingInitialFix
                if (previous == null) {
                    pendingInitialFix = fix
                    consecutiveConsistentInitialFixes = 1
                    if (fix.isDirectGnss) {
                        lastDirectGnssTimeMillis = fix.timestampMillis
                    }
                    return rejected("warming_up_initial_fix", accuracyOverride = fix.accuracyMeters)
                }

                // Ignore duplicate/out-of-order timestamps while warming up
                if (fix.timestampMillis <= previous.timestampMillis) {
                    return rejected("stale_timestamp", accuracyOverride = previous.accuracyMeters)
                }

                // If previous candidate was Fused and a tight direct GNSS fix arrives, promote direct GNSS
                if (!previous.isDirectGnss && fix.isDirectGnss) {
                    val dist = haversineDistanceMeters(
                        previous.latitude,
                        previous.longitude,
                        fix.latitude,
                        fix.longitude,
                    )
                    if (dist > 15.0) {
                        pendingInitialFix = fix
                        consecutiveConsistentInitialFixes = 1
                        lastDirectGnssTimeMillis = fix.timestampMillis
                        return rejected("initial_fix_inconsistent", accuracyOverride = fix.accuracyMeters)
                    }
                }

                val dtSec = ((fix.timestampMillis - previous.timestampMillis).coerceAtLeast(500L)) / 1000.0
                val dist = haversineDistanceMeters(
                    previous.latitude,
                    previous.longitude,
                    fix.latitude,
                    fix.longitude,
                )
                val maxConsistentDist = max(
                    18.0,
                    (maxSpeedMps * dtSec) + min(fix.accuracyMeters, previous.accuracyMeters),
                )
                if (dist > maxConsistentDist) {
                    // Previous fix was likely a cold-start outlier; restart consensus from this newer fix
                    pendingInitialFix = fix
                    consecutiveConsistentInitialFixes = 1
                    if (fix.isDirectGnss) {
                        lastDirectGnssTimeMillis = fix.timestampMillis
                    }
                    return rejected("initial_fix_inconsistent", accuracyOverride = fix.accuracyMeters)
                }

                pendingInitialFix = fix
                consecutiveConsistentInitialFixes += 1
                if (fix.isDirectGnss) {
                    lastDirectGnssTimeMillis = fix.timestampMillis
                }
                if (consecutiveConsistentInitialFixes < required) {
                    return rejected("warming_up_initial_fix", accuracyOverride = fix.accuracyMeters)
                }
            }

            // Initial consensus confirmed — commit starting anchor at the settled fix
            hasFix = true
            pendingInitialFix = null
            lastLat = fix.latitude
            lastLon = fix.longitude
            lastTimeMillis = fix.timestampMillis
            lastAccuracyMeters = fix.accuracyMeters
            recordAcceptedFom(fix.accuracyMeters)
            if (fix.isDirectGnss) {
                lastDirectGnssTimeMillis = fix.timestampMillis
            }
            val initSpeed = fix.reportedSpeedMps?.takeIf { it.isFinite() && it in 0.0..maxSpeedMps } ?: 0.0
            smoothedSpeedMps = if (initSpeed >= 0.45) initSpeed else 0.0
            fastSpeedMps = smoothedSpeedMps

            return FilteredGpsUpdate(
                accepted = true,
                latitude = lastLat,
                longitude = lastLon,
                addedDistanceMeters = 0.0,
                smoothedSpeedMps = smoothedSpeedMps,
                accuracyMeters = lastAccuracyMeters,
                isInitialFix = true,
                fastSpeedMps = fastSpeedMps,
            )
        }

        // Reject out-of-order / stale fixes
        if (fix.timestampMillis < lastTimeMillis - 250L) {
            return rejected("stale_timestamp")
        }

        // Reject low-accuracy network/cell spikes
        if (fix.accuracyMeters > maxAccuracyMeters) {
            return rejected("poor_accuracy")
        }

        val dtSec = ((fix.timestampMillis - lastTimeMillis).coerceAtLeast(500L)) / 1000.0
        val rawDist = haversineDistanceMeters(lastLat, lastLon, fix.latitude, fix.longitude)

        // Speed / teleportation jump guard
        val maxAllowedDist = max(12.0, (maxSpeedMps * dtSec) + (fix.accuracyMeters * 0.5))
        if (rawDist > maxAllowedDist || (rawDist > 60.0 && dtSec < 5.0)) {
            return rejected("jump_outlier")
        }

        if (fix.isDirectGnss) {
            lastDirectGnssTimeMillis = fix.timestampMillis
        }

        val reportedSpeed = fix.reportedSpeedMps?.takeIf { it.isFinite() && it in 0.0..maxSpeedMps }
        val minMoveMeters = max(1.5, min(fix.accuracyMeters * 0.35, 4.5))
        val isLikelyMoving = rawDist >= minMoveMeters ||
            (reportedSpeed != null && reportedSpeed >= 0.45 && rawDist >= 1.0)

        if (!isLikelyMoving) {
            // Stationary drift suppression: decay speed to 0 and avoid accumulating fake jitter distance
            lastTimeMillis = max(lastTimeMillis, fix.timestampMillis)
            recordAcceptedFom(fix.accuracyMeters)
            if (fix.accuracyMeters < lastAccuracyMeters * 0.75f) {
                // Gently refine stationary anchor when a noticeably tighter lock arrives
                lastLat += 0.15 * (fix.latitude - lastLat)
                lastLon += 0.15 * (fix.longitude - lastLon)
                lastAccuracyMeters = fix.accuracyMeters
            }
            smoothedSpeedMps = if (smoothedSpeedMps < 0.2) 0.0 else smoothedSpeedMps * 0.5
            fastSpeedMps = if (fastSpeedMps < 0.2) 0.0 else fastSpeedMps * 0.4
            return FilteredGpsUpdate(
                accepted = true,
                latitude = lastLat,
                longitude = lastLon,
                addedDistanceMeters = 0.0,
                smoothedSpeedMps = smoothedSpeedMps,
                accuracyMeters = lastAccuracyMeters,
                fastSpeedMps = fastSpeedMps,
            )
        }

        // Accuracy-weighted 2D smoothing (tighter fixes trust the measurement more; noisier fixes smooth more)
        val acc = fix.accuracyMeters.toDouble().coerceAtLeast(2.0)
        val alpha = (36.0 / (36.0 + (acc * acc * 0.45))).coerceIn(0.32, 0.85)
        val filteredLat = lastLat + alpha * (fix.latitude - lastLat)
        val filteredLon = lastLon + alpha * (fix.longitude - lastLon)
        val addedDist = haversineDistanceMeters(lastLat, lastLon, filteredLat, filteredLon)

        val derivedSpeed = (addedDist / dtSec).coerceIn(0.0, maxSpeedMps)
        val instantSpeed = if (reportedSpeed != null && reportedSpeed > 0.2) {
            (0.6 * reportedSpeed) + (0.4 * derivedSpeed)
        } else {
            derivedSpeed
        }
        // Gentle time-constant EMA (tau = 3.5 s, ~0.25 alpha at 1 Hz) damps GPS speed jitter
        // for calm pace display, while fastSpeedMps (tau = 1.2 s) drives responsive live power.
        val speedAlpha = (1.0 - exp(-dtSec / SPEED_EMA_TAU_SECONDS)).coerceIn(0.14, 0.55)
        smoothedSpeedMps = if (smoothedSpeedMps <= 0.05) {
            instantSpeed
        } else {
            (speedAlpha * instantSpeed) + ((1.0 - speedAlpha) * smoothedSpeedMps)
        }
        val fastAlpha = (1.0 - exp(-dtSec / FAST_SPEED_EMA_TAU_SECONDS)).coerceIn(0.35, 0.85)
        fastSpeedMps = if (fastSpeedMps <= 0.05) {
            instantSpeed
        } else {
            (fastAlpha * instantSpeed) + ((1.0 - fastAlpha) * fastSpeedMps)
        }

        lastLat = filteredLat
        lastLon = filteredLon
        lastTimeMillis = max(lastTimeMillis, fix.timestampMillis)
        lastAccuracyMeters = fix.accuracyMeters
        recordAcceptedFom(fix.accuracyMeters)

        return FilteredGpsUpdate(
            accepted = true,
            latitude = lastLat,
            longitude = lastLon,
            addedDistanceMeters = addedDist,
            smoothedSpeedMps = smoothedSpeedMps,
            accuracyMeters = lastAccuracyMeters,
            fastSpeedMps = fastSpeedMps,
        )
    }

    private fun recordAcceptedFom(accuracyMeters: Float) {
        if (accuracyMeters.isFinite() && accuracyMeters > 0f && accuracyMeters < 500f) {
            acceptedFomSumMeters += accuracyMeters.toDouble()
            acceptedFomCount += 1
        }
    }

    private fun rejected(
        reason: String,
        accuracyOverride: Float? = null,
    ): FilteredGpsUpdate = FilteredGpsUpdate(
        accepted = false,
        latitude = lastLat,
        longitude = lastLon,
        addedDistanceMeters = 0.0,
        smoothedSpeedMps = smoothedSpeedMps,
        accuracyMeters = accuracyOverride ?: warmupAccuracyMeters,
        rejectReason = reason,
    )

    companion object {
        // Ongoing tracking allows up to 35m (accuracy-weighted smoother down-weights noisy pocket fixes)
        // while initial lock remains strict (15m + 2-fix consensus) for a sharp starting trailhead point.
        const val DEFAULT_MAX_ACCURACY_METERS = 35f
        const val INITIAL_LOCK_MAX_ACCURACY_METERS = 15f
        const val INITIAL_FALLBACK_ACCURACY_METERS = 30f
        const val INITIAL_FALLBACK_DELAY_MILLIS = 12_000L
        const val DIRECT_GNSS_INITIAL_GRACE_MILLIS = 5_000L
        const val MAX_PRE_START_FIX_AGE_MILLIS = 2_000L
        const val DEFAULT_REQUIRED_INITIAL_FIXES = 2
        const val DEFAULT_MAX_SPEED_MPS = 8.5
        const val DIRECT_GNSS_PRIORITY_WINDOW_MILLIS = 3_500L
        const val SPEED_EMA_TAU_SECONDS = 3.5
        const val FAST_SPEED_EMA_TAU_SECONDS = 1.2
        private const val EARTH_RADIUS_METERS = 6_371_000.0

        /**
         * Returns `true` when coordinates are finite, within valid WGS-84 bounds, and not
         * Null Island `(0.0, 0.0)` placeholder values emitted before GPS lock.
         */
        fun isValidCoordinate(latitude: Double, longitude: Double): Boolean {
            if (!latitude.isFinite() || !longitude.isFinite()) return false
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
            if (abs(latitude) < 1e-5 && abs(longitude) < 1e-5) return false
            return true
        }

        fun filterValidSamples(samples: List<RuckSample>): List<RuckSample> =
            samples.filter { isValidCoordinate(it.latitude, it.longitude) }

        /**
         * Returns `true` when [current] starts a brand-new discontinuous track segment after [prev]
         * due to:
         * 1. An explicit pause/resume boundary ([MetricKeys.SEGMENT_BREAK]),
         * 2. A legacy stationary/paused gap exceeding [HealthConnectOverlapResolver.PAUSE_GAP_THRESHOLD_MS]
         *    with virtually zero recorded distance (< 0.25 m/s average across the gap), preserving
         *    regular thinned tracks (e.g. 25s sample data or 30–60s thinned CSV imports), or
         * 3. A legacy moved-during-pause teleport jump (> 120 m at > 10 m/s or without proportional
         *    recorded distance accumulating during the gap).
         */
        fun isSegmentBreakBetween(prev: RuckSample, current: RuckSample): Boolean {
            val explicitBreak = current.extraMetric(MetricKeys.SEGMENT_BREAK)?.let { it >= 0.5 } == true
            if (explicitBreak) return true
            val dtMs = current.timestampEpochMillis - prev.timestampEpochMillis
            if (dtMs <= 0L) return false
            val dtSec = dtMs / 1000.0
            val deltaRecordedDist = (current.distanceSoFarMeters - prev.distanceSoFarMeters).coerceAtLeast(0.0)
            if (dtMs > HealthConnectOverlapResolver.PAUSE_GAP_THRESHOLD_MS &&
                (deltaRecordedDist / dtSec) < 0.25
            ) {
                return true
            }
            if (isValidCoordinate(prev.latitude, prev.longitude) &&
                isValidCoordinate(current.latitude, current.longitude)
            ) {
                val dist = haversineDistanceMeters(
                    prev.latitude,
                    prev.longitude,
                    current.latitude,
                    current.longitude,
                )
                if (dist > 120.0 && ((dist / dtSec) > 10.0 || deltaRecordedDist < dist * 0.4)) {
                    return true
                }
            }
            return false
        }

        /**
         * Splits [samples] into contiguous valid-GPS track segments so maps and GPX/KML exporters
         * terminate the track cleanly on pause and start a new segment on resume with zero
         * straight-line bridges across pauses.
         */
        fun splitIntoTrackSegments(samples: List<RuckSample>): List<List<RuckSample>> {
            val valid = filterValidSamples(samples)
            if (valid.isEmpty()) return emptyList()

            val segments = mutableListOf<MutableList<RuckSample>>()
            var currentSegment = mutableListOf(valid.first())
            segments.add(currentSegment)

            for (i in 1 until valid.size) {
                val prev = valid[i - 1]
                val cur = valid[i]
                if (isSegmentBreakBetween(prev, cur)) {
                    currentSegment = mutableListOf(cur)
                    segments.add(currentSegment)
                } else {
                    currentSegment.add(cur)
                }
            }
            return segments
        }

        /**
         * Resolves the best valid GPS [RuckSample] corresponding to [selectedIndex] in the full
         * [allSamples] list (falling back to the nearest valid GPS sample when the selected sample
         * predated GPS lock).
         */
        fun resolveValidSampleAt(allSamples: List<RuckSample>, selectedIndex: Int): RuckSample? {
            if (allSamples.isEmpty()) return null
            val safeIdx = selectedIndex.coerceIn(0, allSamples.lastIndex)
            val direct = allSamples[safeIdx]
            if (isValidCoordinate(direct.latitude, direct.longitude)) return direct
            // Search outward from safeIdx for the closest valid coordinate
            for (offset in 1..allSamples.size) {
                val forward = allSamples.getOrNull(safeIdx + offset)
                if (forward != null && isValidCoordinate(forward.latitude, forward.longitude)) {
                    return forward
                }
                val backward = allSamples.getOrNull(safeIdx - offset)
                if (backward != null && isValidCoordinate(backward.latitude, backward.longitude)) {
                    return backward
                }
            }
            return null
        }

        fun haversineDistanceMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val dLat = (lat2 - lat1) * PI / 180.0
            val dLon = (lon2 - lon1) * PI / 180.0
            val rLat1 = lat1 * PI / 180.0
            val rLat2 = lat2 * PI / 180.0
            val a = sin(dLat / 2.0).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2.0).pow(2)
            val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
            return EARTH_RADIUS_METERS * c
        }
    }
}
