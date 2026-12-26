package com.example.derfuchsgewaltmarsch.core.calculations

import com.example.derfuchsgewaltmarsch.core.platform.PlatformLock
import com.example.derfuchsgewaltmarsch.core.platform.withLock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tan

/**
 * Active source supplying slope grade to the live Pandolf power model.
 */
enum class SlopeSource(val shortBadge: String) {
    DEM("DEM"),
    BAROMETER("BARO"),
    GPS("GPS"),
}

/**
 * Slippy-map tile coordinates for AWS Open Data / Mapzen Terrarium RGB elevation tiles.
 *
 * Tile source: USGS 3DEP (1–10 m), SRTM (30 m / DTED Level 1), EU-DEM, ALOS — free, open data,
 * no API key required.
 */
data class DemTileKey(
    val zoom: Int,
    val x: Int,
    val y: Int,
) {
    val terrariumUrl: String
        get() = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$zoom/$x/$y.png"

    val cacheFileName: String
        get() = "terrarium_${zoom}_${x}_${y}.png"
}

/**
 * Fractional pixel position inside a 256×256 slippy-map tile.
 */
data class TilePixelCoord(
    val key: DemTileKey,
    val pixelX: Double,
    val pixelY: Double,
)

/**
 * Pre-decoded 256×256 elevation raster in meters (FloatArray = ~256 KB in memory) for O(1)
 * bilinear lookups without repeated PNG decoding on 1 Hz tracking ticks.
 */
class DemTileRaster(
    val key: DemTileKey,
    val width: Int,
    val height: Int,
    val elevationsMeters: FloatArray,
) {
    fun elevationAtPixel(px: Int, py: Int): Double? {
        if (px !in 0 until width || py !in 0 until height) return null
        val v = elevationsMeters[py * width + px].toDouble()
        if (!v.isFinite() || v < TerrainDemSlopeEngine.MIN_VALID_ELEVATION_M || v > TerrainDemSlopeEngine.MAX_VALID_ELEVATION_M) {
            return null
        }
        return v
    }
}

/**
 * Platform-backed RAM/disk tile cache lookup (implemented natively on Android & iOS).
 */
fun interface DemTileLookup {
    fun getTile(key: DemTileKey): DemTileRaster?
}

/**
 * Result of fusing open-source DEM directional terrain slope with barometric/GPS fallback grade.
 */
data class FusedSlopeResult(
    val gradePercent: Double,
    val source: SlopeSource,
    val demGradePercent: Double?,
    val sensorGradePercent: Double,
    val demElevationMeters: Double? = null,
)

/**
 * Pure KMP open-source DTED/DEM elevation & directional slope engine using Mapzen Terrarium
 * RGB encoding (`elevation_m = (R * 256 + G + B / 256) - 32768.0`).
 *
 * Computes zero-lag directional terrain slope along the rucker's travel bearing directly from
 * cached local elevation tiles, eliminating the 15–25 s trailing window lag of barometric/GPS
 * grade estimation while automatically falling back when offline or on bridges/overpasses.
 */
object TerrainDemSlopeEngine {

    const val DEFAULT_ZOOM = 14
    const val TILE_SIZE = 256
    const val DEFAULT_HALF_SPAN_METERS = 12.0
    const val MIN_VALID_ELEVATION_M = -500.0
    const val MAX_VALID_ELEVATION_M = 9_000.0
    private const val MAX_MERCATOR_LAT = 85.05112878
    private const val METERS_PER_DEGREE_LAT = 111_320.0

    /**
     * Decodes a single Mapzen Terrarium RGB triplet into elevation in meters (~4 mm resolution).
     */
    fun decodeTerrariumRgb(r: Int, g: Int, b: Int): Double {
        val rr = r and 0xFF
        val gg = g and 0xFF
        val bb = b and 0xFF
        return (rr * 256.0 + gg + bb / 256.0) - 32768.0
    }

    /**
     * Decodes an Android `Bitmap.getPixels` ARGB_8888 integer array into a [DemTileRaster].
     */
    fun decodeTerrariumArgbPixels(
        argbPixels: IntArray,
        key: DemTileKey,
        width: Int = TILE_SIZE,
        height: Int = TILE_SIZE,
    ): DemTileRaster {
        val count = (width * height).coerceAtMost(argbPixels.size)
        val out = FloatArray(width * height) { Float.NaN }
        for (i in 0 until count) {
            val px = argbPixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            out[i] = decodeTerrariumRgb(r, g, b).toFloat()
        }
        return DemTileRaster(key = key, width = width, height = height, elevationsMeters = out)
    }

    /**
     * Decodes an Apple CoreGraphics RGBA8888 byte buffer (`4 * width * height` bytes) into a
     * [DemTileRaster].
     */
    fun decodeTerrariumRgbaBytes(
        rgbaBytes: ByteArray,
        key: DemTileKey,
        width: Int = TILE_SIZE,
        height: Int = TILE_SIZE,
    ): DemTileRaster {
        val totalPixels = width * height
        val maxPixels = (rgbaBytes.size / 4).coerceAtMost(totalPixels)
        val out = FloatArray(totalPixels) { Float.NaN }
        for (i in 0 until maxPixels) {
            val base = i * 4
            val r = rgbaBytes[base].toInt() and 0xFF
            val g = rgbaBytes[base + 1].toInt() and 0xFF
            val b = rgbaBytes[base + 2].toInt() and 0xFF
            out[i] = decodeTerrariumRgb(r, g, b).toFloat()
        }
        return DemTileRaster(key = key, width = width, height = height, elevationsMeters = out)
    }

    /**
     * Converts WGS-84 `(latitude, longitude)` into slippy-map tile coordinates and fractional
     * pixel coordinates within `[0.0, TILE_SIZE)`.
     */
    fun latLonToTilePixel(
        latitude: Double,
        longitude: Double,
        zoom: Int = DEFAULT_ZOOM,
    ): TilePixelCoord {
        val n = (1 shl zoom).toDouble()
        val clampedLat = latitude.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val normalizedLon = ((longitude + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        val latRad = clampedLat * PI / 180.0

        val xf = ((normalizedLon + 180.0) / 360.0) * n
        val yf = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n

        val maxIdx = (1 shl zoom) - 1
        val tileX = floor(xf).toInt().coerceIn(0, maxIdx)
        val tileY = floor(yf).toInt().coerceIn(0, maxIdx)
        val pixelX = ((xf - tileX) * TILE_SIZE).coerceIn(0.0, TILE_SIZE - 1e-6)
        val pixelY = ((yf - tileY) * TILE_SIZE).coerceIn(0.0, TILE_SIZE - 1e-6)

        return TilePixelCoord(
            key = DemTileKey(zoom = zoom, x = tileX, y = tileY),
            pixelX = pixelX,
            pixelY = pixelY,
        )
    }

    /**
     * Returns the center tile first followed by the surrounding `[radiusTiles]` neighborhood
     * (e.g. 3×3 = 9 tiles for `radiusTiles = 1`, covering ~4.5 mi × 4.5 mi at zoom 14).
     */
    fun surroundingTileKeys(
        latitude: Double,
        longitude: Double,
        radiusTiles: Int = 1,
        zoom: Int = DEFAULT_ZOOM,
    ): List<DemTileKey> {
        val center = latLonToTilePixel(latitude, longitude, zoom).key
        val n = 1 shl zoom
        val keys = ArrayList<DemTileKey>((2 * radiusTiles + 1) * (2 * radiusTiles + 1))
        keys.add(center)
        for (dy in -radiusTiles..radiusTiles) {
            val ty = center.y + dy
            if (ty !in 0 until n) continue
            for (dx in -radiusTiles..radiusTiles) {
                if (dx == 0 && dy == 0) continue
                val tx = ((center.x + dx) % n + n) % n
                keys.add(DemTileKey(zoom = zoom, x = tx, y = ty))
            }
        }
        return keys
    }

    /**
     * Bilinearly samples terrain elevation in meters at `(latitude, longitude)`, seamlessly
     * stepping into neighboring cached tiles when near a tile edge.
     */
    fun sampleElevationMeters(
        latitude: Double,
        longitude: Double,
        lookup: DemTileLookup,
        zoom: Int = DEFAULT_ZOOM,
    ): Double? {
        if (!GpsLocationFilter.isValidCoordinate(latitude, longitude)) return null
        val coord = latLonToTilePixel(latitude, longitude, zoom)
        val centerTile = lookup.getTile(coord.key) ?: return null

        // Shift to pixel-center space so (0.5, 0.5) aligns exactly with pixel (0, 0)
        val gx = coord.pixelX - 0.5
        val gy = coord.pixelY - 0.5
        val x0 = floor(gx).toInt()
        val y0 = floor(gy).toInt()
        val x1 = x0 + 1
        val y1 = y0 + 1
        val fx = (gx - x0).coerceIn(0.0, 1.0)
        val fy = (gy - y0).coerceIn(0.0, 1.0)

        val e00 = samplePixelWithNeighborFallback(centerTile, x0, y0, lookup)
        val e10 = samplePixelWithNeighborFallback(centerTile, x1, y0, lookup)
        val e01 = samplePixelWithNeighborFallback(centerTile, x0, y1, lookup)
        val e11 = samplePixelWithNeighborFallback(centerTile, x1, y1, lookup)

        if (e00 == null || e10 == null || e01 == null || e11 == null) {
            return e00 ?: e10 ?: e01 ?: e11
        }
        val top = e00 + (e10 - e00) * fx
        val bottom = e01 + (e11 - e01) * fx
        return top + (bottom - top) * fy
    }

    private fun samplePixelWithNeighborFallback(
        baseTile: DemTileRaster,
        px: Int,
        py: Int,
        lookup: DemTileLookup,
    ): Double? {
        val w = baseTile.width
        val h = baseTile.height
        if (px in 0 until w && py in 0 until h) {
            return baseTile.elevationAtPixel(px, py)
        }
        val n = 1 shl baseTile.key.zoom
        val tileDx = when {
            px < 0 -> -1
            px >= w -> 1
            else -> 0
        }
        val tileDy = when {
            py < 0 -> -1
            py >= h -> 1
            else -> 0
        }
        val neighborY = baseTile.key.y + tileDy
        if (neighborY in 0 until n) {
            val neighborX = ((baseTile.key.x + tileDx) % n + n) % n
            val neighborTile = lookup.getTile(
                DemTileKey(zoom = baseTile.key.zoom, x = neighborX, y = neighborY),
            )
            if (neighborTile != null) {
                val localX = ((px % w) + w) % w
                val localY = ((py % h) + h) % h
                val v = neighborTile.elevationAtPixel(localX, localY)
                if (v != null) return v
            }
        }
        // Edge-clamp to base tile if adjacent tile isn't cached yet
        return baseTile.elevationAtPixel(px.coerceIn(0, w - 1), py.coerceIn(0, h - 1))
    }

    /**
     * Offsets `(latitude, longitude)` by [distanceMeters] along clockwise True North [bearingDegrees].
     */
    fun offsetLatLon(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Double,
        distanceMeters: Double,
    ): Pair<Double, Double> {
        val bearingRad = bearingDegrees * PI / 180.0
        val dNorth = distanceMeters * cos(bearingRad)
        val dEast = distanceMeters * sin(bearingRad)
        val latRad = latitude * PI / 180.0
        val cosLat = cos(latRad).coerceAtLeast(0.01)
        val newLat = (latitude + dNorth / METERS_PER_DEGREE_LAT).coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val newLon = longitude + dEast / (METERS_PER_DEGREE_LAT * cosLat)
        return newLat to newLon
    }

    /**
     * Computes clockwise True North bearing in `[0.0, 360.0)` from `(lat1, lon1)` to `(lat2, lon2)`.
     */
    fun bearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val phi1 = lat1 * PI / 180.0
        val phi2 = lat2 * PI / 180.0
        val dLambda = (lon2 - lon1) * PI / 180.0
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val deg = atan2(y, x) * 180.0 / PI
        return ((deg % 360.0) + 360.0) % 360.0
    }

    /**
     * Computes instantaneous directional terrain slope (%) at `(latitude, longitude)` along
     * [bearingDegrees] using central-difference sampling (`-halfSpanMeters` to `+halfSpanMeters`).
     *
     * Returns `null` when DEM tiles are unavailable for the location.
     */
    fun computeDirectionalGradePercent(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Double,
        lookup: DemTileLookup,
        halfSpanMeters: Double = DEFAULT_HALF_SPAN_METERS,
        zoom: Int = DEFAULT_ZOOM,
    ): Double? {
        if (!bearingDegrees.isFinite() || halfSpanMeters <= 0.5) return null
        val (aheadLat, aheadLon) = offsetLatLon(latitude, longitude, bearingDegrees, halfSpanMeters)
        val (behindLat, behindLon) = offsetLatLon(latitude, longitude, bearingDegrees + 180.0, halfSpanMeters)
        val elevAhead = sampleElevationMeters(aheadLat, aheadLon, lookup, zoom) ?: return null
        val elevBehind = sampleElevationMeters(behindLat, behindLon, lookup, zoom) ?: return null
        val span = 2.0 * halfSpanMeters
        return (((elevAhead - elevBehind) / span) * 100.0)
            .coerceIn(GradeEstimator.MIN_GRADE_PERCENT, GradeEstimator.MAX_GRADE_PERCENT)
    }
}

/**
 * Stateful hybrid slope fusion combining zero-lag DEM directional slope with the existing
 * barometric/GPS [GradeEstimator] fallback and a bridge/overpass divergence guard.
 */
class TerrainSlopeFusion(
    private val demEmaTauSec: Double = DEM_EMA_TAU_SEC,
    private val stationaryDecayTauSec: Double = STATIONARY_DECAY_TAU_SEC,
    private val halfSpanMeters: Double = TerrainDemSlopeEngine.DEFAULT_HALF_SPAN_METERS,
) {
    companion object {
        const val DEM_EMA_TAU_SEC = 1.2
        const val STATIONARY_DECAY_TAU_SEC = 2.5
        const val SOURCE_BLEND_DURATION_SEC = 3.0
        const val SOURCE_EXIT_EMA_TAU_SEC = 1.5
        const val MIN_BEARING_DISPLACEMENT_M = 4.0
        const val FAST_GPS_BEARING_SPEED_MPS = 1.0
        const val ENTRY_DIVERGENCE_THRESHOLD_PCT = 8.0
        const val BRIDGE_DIVERGENCE_THRESHOLD_PCT = 8.5
        const val BRIDGE_RECOVERY_THRESHOLD_PCT = 6.0
        const val BRIDGE_SUSPECT_TRIGGER_SEC = 2.5
    }

    private val lock = PlatformLock()
    private var anchorLat: Double = 0.0
    private var anchorLon: Double = 0.0
    private var hasAnchor: Boolean = false
    private var lastTravelBearingDeg: Double? = null
    private var smoothedDemGradePercent: Double = 0.0
    private var hasDemGrade: Boolean = false
    private var lastOutputGradePercent: Double = 0.0
    private var hasOutputGrade: Boolean = false
    private var demBlendWeight: Double = 0.0
    private var lastTickUsedDem: Boolean = false
    private var lastTimestampMs: Long = 0L
    private var divergenceDurationSec: Double = 0.0
    private var demSuppressedForBridge: Boolean = false

    fun reset() = lock.withLock {
        anchorLat = 0.0
        anchorLon = 0.0
        hasAnchor = false
        lastTravelBearingDeg = null
        smoothedDemGradePercent = 0.0
        hasDemGrade = false
        lastOutputGradePercent = 0.0
        hasOutputGrade = false
        demBlendWeight = 0.0
        lastTickUsedDem = false
        lastTimestampMs = 0L
        divergenceDurationSec = 0.0
        demSuppressedForBridge = false
    }

    /**
     * Updates the fused slope estimate on each tracking tick.
     *
     * When [demEnabled] is `true` and a cached DEM tile is available (and not overridden by the
     * entry or bridge/overpass sanity guard), returns fast-response DEM directional slope.
     * Transitions between `BARO`/`GPS` and `DEM` are smoothly seeded and crossfaded so going in
     * and out of cell service never causes a power-meter "rev" or sudden cliff.
     */
    fun update(
        timestampMs: Long,
        latitude: Double,
        longitude: Double,
        currentSpeedMps: Double,
        sensorGradePercent: Double,
        sensorHasReliableSpan: Boolean,
        hasBarometer: Boolean,
        demEnabled: Boolean,
        tileLookup: DemTileLookup?,
        gpsBearingDegrees: Double? = null,
        compassHeadingDegrees: Double? = null,
    ): FusedSlopeResult = lock.withLock {
        val fallbackSource = if (hasBarometer) SlopeSource.BAROMETER else SlopeSource.GPS
        val safeSensorGrade = if (sensorGradePercent.isFinite()) {
            sensorGradePercent.coerceIn(GradeEstimator.MIN_GRADE_PERCENT, GradeEstimator.MAX_GRADE_PERCENT)
        } else {
            0.0
        }
        val safeSpeed = if (currentSpeedMps.isFinite() && currentSpeedMps > 0.0) currentSpeedMps else 0.0
        val dtSec = if (lastTimestampMs > 0L && timestampMs > lastTimestampMs) {
            ((timestampMs - lastTimestampMs) / 1000.0).coerceIn(0.1, 10.0)
        } else {
            1.0
        }
        lastTimestampMs = timestampMs

        // Maintain travel bearing from real GPS displacement (>= 4 m) so slope direction stays stable
        if (GpsLocationFilter.isValidCoordinate(latitude, longitude)) {
            if (!hasAnchor) {
                anchorLat = latitude
                anchorLon = longitude
                hasAnchor = true
            } else {
                val moved = GpsLocationFilter.haversineDistanceMeters(
                    anchorLat,
                    anchorLon,
                    latitude,
                    longitude,
                )
                if (moved >= MIN_BEARING_DISPLACEMENT_M) {
                    lastTravelBearingDeg = TerrainDemSlopeEngine.bearingDegrees(
                        anchorLat,
                        anchorLon,
                        latitude,
                        longitude,
                    )
                    anchorLat = latitude
                    anchorLon = longitude
                }
            }
        }

        if (!demEnabled || tileLookup == null || !GpsLocationFilter.isValidCoordinate(latitude, longitude)) {
            hasDemGrade = false
            demBlendWeight = 0.0
            lastTickUsedDem = false
            divergenceDurationSec = 0.0
            demSuppressedForBridge = false
            smoothedDemGradePercent = safeSensorGrade
            lastOutputGradePercent = safeSensorGrade
            hasOutputGrade = true
            return@withLock FusedSlopeResult(
                gradePercent = safeSensorGrade,
                source = fallbackSource,
                demGradePercent = null,
                sensorGradePercent = safeSensorGrade,
            )
        }

        val demElevation = TerrainDemSlopeEngine.sampleElevationMeters(latitude, longitude, tileLookup)

        // Resolve travel direction: brisk GPS course (>= 1.0 m/s) -> real >= 4 m GPS displacement
        // vector -> slower GPS course -> compass heading (avoids sideways embankment spikes at slow paces)
        val effectiveBearing: Double? = when {
            safeSpeed >= FAST_GPS_BEARING_SPEED_MPS && gpsBearingDegrees != null && gpsBearingDegrees.isFinite() -> {
                gpsBearingDegrees
            }
            lastTravelBearingDeg != null -> lastTravelBearingDeg
            gpsBearingDegrees != null && gpsBearingDegrees.isFinite() -> gpsBearingDegrees
            compassHeadingDegrees != null && compassHeadingDegrees.isFinite() -> compassHeadingDegrees
            else -> null
        }

        // Stationary: decay DEM grade smoothly toward 0% (consistent with GradeEstimator)
        if (safeSpeed < GradeEstimator.MIN_MOVING_SPEED_MPS) {
            val decayAlpha = (1.0 - exp(-dtSec / stationaryDecayTauSec)).coerceIn(0.05, 1.0)
            if (hasDemGrade) {
                smoothedDemGradePercent += decayAlpha * (0.0 - smoothedDemGradePercent)
                if (abs(smoothedDemGradePercent) < 0.05) smoothedDemGradePercent = 0.0
            }
            val stillHasTile = demElevation != null
            if (!stillHasTile || demSuppressedForBridge) {
                hasDemGrade = false
                demBlendWeight = 0.0
                lastTickUsedDem = false
                lastOutputGradePercent = safeSensorGrade
                hasOutputGrade = true
                return@withLock FusedSlopeResult(
                    gradePercent = safeSensorGrade,
                    source = fallbackSource,
                    demGradePercent = null,
                    sensorGradePercent = safeSensorGrade,
                    demElevationMeters = demElevation,
                )
            }
            val output = if (hasDemGrade) smoothedDemGradePercent else safeSensorGrade
            lastOutputGradePercent = output
            hasOutputGrade = true
            lastTickUsedDem = hasDemGrade
            return@withLock FusedSlopeResult(
                gradePercent = output,
                source = SlopeSource.DEM,
                demGradePercent = smoothedDemGradePercent,
                sensorGradePercent = safeSensorGrade,
                demElevationMeters = demElevation,
            )
        }

        val rawDemGrade = if (effectiveBearing != null) {
            TerrainDemSlopeEngine.computeDirectionalGradePercent(
                latitude = latitude,
                longitude = longitude,
                bearingDegrees = effectiveBearing,
                lookup = tileLookup,
                halfSpanMeters = halfSpanMeters,
            )
        } else {
            null
        }

        if (rawDemGrade == null) {
            // Tile not cached yet or unavailable offline -> clear stale DEM state and glide
            // cleanly onto the sensor grade so re-entering service later never resurfaces old hills.
            val nextOutput = if (lastTickUsedDem && hasOutputGrade) {
                val exitAlpha = (1.0 - exp(-dtSec / SOURCE_EXIT_EMA_TAU_SEC)).coerceIn(0.08, 1.0)
                lastOutputGradePercent + exitAlpha * (safeSensorGrade - lastOutputGradePercent)
            } else {
                safeSensorGrade
            }
            hasDemGrade = false
            demBlendWeight = 0.0
            lastTickUsedDem = false
            divergenceDurationSec = 0.0
            demSuppressedForBridge = false
            smoothedDemGradePercent = nextOutput
            lastOutputGradePercent = nextOutput
            hasOutputGrade = true
            return@withLock FusedSlopeResult(
                gradePercent = nextOutput,
                source = fallbackSource,
                demGradePercent = null,
                sensorGradePercent = safeSensorGrade,
                demElevationMeters = demElevation,
            )
        }

        val speedWeight = (
            (safeSpeed - GradeEstimator.MIN_MOVING_SPEED_MPS) /
                (GradeEstimator.FULL_SPEED_THRESHOLD_MPS - GradeEstimator.MIN_MOVING_SPEED_MPS)
            ).coerceIn(0.0, 1.0)
        val weightedDemGrade = rawDemGrade * speedWeight

        // Entry & recovery gate when currently on BARO/GPS:
        // If the barometer already has a matured 20 m span and the newly available DEM disagrees
        // sharply (e.g. bridge, overpass, or roadside embankment), stay on BARO instead of
        // revving the Power Meter for several seconds before suppressing DEM.
        if (!lastTickUsedDem && hasOutputGrade && sensorHasReliableSpan) {
            val entryDiff = abs(weightedDemGrade - safeSensorGrade)
            val entryThreshold = if (demSuppressedForBridge) {
                BRIDGE_RECOVERY_THRESHOLD_PCT
            } else {
                ENTRY_DIVERGENCE_THRESHOLD_PCT
            }
            if (entryDiff > entryThreshold) {
                demSuppressedForBridge = true
                hasDemGrade = false
                demBlendWeight = 0.0
                smoothedDemGradePercent = safeSensorGrade
                lastOutputGradePercent = safeSensorGrade
                return@withLock FusedSlopeResult(
                    gradePercent = safeSensorGrade,
                    source = fallbackSource,
                    demGradePercent = weightedDemGrade,
                    sensorGradePercent = safeSensorGrade,
                    demElevationMeters = demElevation,
                )
            } else {
                demSuppressedForBridge = false
                divergenceDurationSec = 0.0
            }
        } else if (demSuppressedForBridge) {
            if (!sensorHasReliableSpan || abs(weightedDemGrade - safeSensorGrade) <= BRIDGE_RECOVERY_THRESHOLD_PCT) {
                demSuppressedForBridge = false
                divergenceDurationSec = 0.0
            } else {
                hasDemGrade = false
                demBlendWeight = 0.0
                smoothedDemGradePercent = safeSensorGrade
                lastOutputGradePercent = safeSensorGrade
                hasOutputGrade = true
                lastTickUsedDem = false
                return@withLock FusedSlopeResult(
                    gradePercent = safeSensorGrade,
                    source = fallbackSource,
                    demGradePercent = weightedDemGrade,
                    sensorGradePercent = safeSensorGrade,
                    demElevationMeters = demElevation,
                )
            }
        }

        // Smoothly seed and crossfade BARO -> DEM transitions over 3.0 s; fresh starts with DEM
        // already available initialize directly for immediate zero-lag response.
        if (!hasDemGrade) {
            hasDemGrade = true
            if (!hasOutputGrade) {
                smoothedDemGradePercent = weightedDemGrade
                demBlendWeight = 1.0
            } else {
                val alpha = (1.0 - exp(-dtSec / demEmaTauSec)).coerceIn(0.05, 1.0)
                smoothedDemGradePercent = (lastOutputGradePercent + alpha * (weightedDemGrade - lastOutputGradePercent))
                    .coerceIn(GradeEstimator.MIN_GRADE_PERCENT, GradeEstimator.MAX_GRADE_PERCENT)
                demBlendWeight = (dtSec / SOURCE_BLEND_DURATION_SEC).coerceIn(0.05, 1.0)
            }
        } else {
            val alpha = (1.0 - exp(-dtSec / demEmaTauSec)).coerceIn(0.05, 1.0)
            smoothedDemGradePercent = (smoothedDemGradePercent + alpha * (weightedDemGrade - smoothedDemGradePercent))
                .coerceIn(GradeEstimator.MIN_GRADE_PERCENT, GradeEstimator.MAX_GRADE_PERCENT)
            demBlendWeight = (demBlendWeight + dtSec / SOURCE_BLEND_DURATION_SEC).coerceIn(0.0, 1.0)
        }

        // In-flight bridge / overpass / embankment sanity guard:
        // If sustained barometer/GPS grade strongly disagrees (> 8.5%) with DEM, attenuate DEM
        // immediately as divergence builds and switch cleanly to the physical sensor at 2.5 s.
        if (sensorHasReliableSpan) {
            val diff = abs(smoothedDemGradePercent - safeSensorGrade)
            if (diff > BRIDGE_DIVERGENCE_THRESHOLD_PCT) {
                divergenceDurationSec += dtSec
                if (divergenceDurationSec >= BRIDGE_SUSPECT_TRIGGER_SEC) {
                    demSuppressedForBridge = true
                    hasDemGrade = false
                    demBlendWeight = 0.0
                    lastTickUsedDem = false
                    val exitAlpha = (1.0 - exp(-dtSec / SOURCE_EXIT_EMA_TAU_SEC)).coerceIn(0.15, 1.0)
                    val nextOutput = lastOutputGradePercent + exitAlpha * (safeSensorGrade - lastOutputGradePercent)
                    lastOutputGradePercent = nextOutput
                    hasOutputGrade = true
                    return@withLock FusedSlopeResult(
                        gradePercent = nextOutput,
                        source = fallbackSource,
                        demGradePercent = smoothedDemGradePercent,
                        sensorGradePercent = safeSensorGrade,
                        demElevationMeters = demElevation,
                    )
                }
            } else if (diff <= BRIDGE_RECOVERY_THRESHOLD_PCT) {
                divergenceDurationSec = (divergenceDurationSec - dtSec).coerceAtLeast(0.0)
                demSuppressedForBridge = false
            }
        } else {
            divergenceDurationSec = 0.0
        }

        val divergenceAttenuation = if (divergenceDurationSec > 0.0) {
            (1.0 - (divergenceDurationSec / BRIDGE_SUSPECT_TRIGGER_SEC)).coerceIn(0.0, 1.0)
        } else {
            1.0
        }
        val effectiveBlend = (demBlendWeight * divergenceAttenuation).coerceIn(0.0, 1.0)
        val outputGrade = (safeSensorGrade + effectiveBlend * (smoothedDemGradePercent - safeSensorGrade))
            .coerceIn(GradeEstimator.MIN_GRADE_PERCENT, GradeEstimator.MAX_GRADE_PERCENT)

        lastOutputGradePercent = outputGrade
        hasOutputGrade = true
        lastTickUsedDem = true

        FusedSlopeResult(
            gradePercent = outputGrade,
            source = SlopeSource.DEM,
            demGradePercent = smoothedDemGradePercent,
            sensorGradePercent = safeSensorGrade,
            demElevationMeters = demElevation,
        )
    }
}
