package com.example.derfuchsgewaltmarsch.core

import com.example.derfuchsgewaltmarsch.core.calculations.DemTileKey
import com.example.derfuchsgewaltmarsch.core.calculations.DemTileLookup
import com.example.derfuchsgewaltmarsch.core.calculations.DemTileRaster
import com.example.derfuchsgewaltmarsch.core.calculations.ElevationTracker
import com.example.derfuchsgewaltmarsch.core.calculations.GradeEstimator
import com.example.derfuchsgewaltmarsch.core.calculations.SlopeSource
import com.example.derfuchsgewaltmarsch.core.calculations.TerrainDemSlopeEngine
import com.example.derfuchsgewaltmarsch.core.calculations.TerrainSlopeFusion
import com.example.derfuchsgewaltmarsch.core.models.ProfileStoreRepository
import com.example.derfuchsgewaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgewaltmarsch.core.platform.KeyValueStore
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Cross-platform tests for [TerrainDemSlopeEngine], [TerrainSlopeFusion], DEM barometer
 * calibration in [ElevationTracker], and the `isDemTerrainSlopeEnabled` settings toggle.
 */
class TerrainDemSlopeEngineTest {

    private class InMemoryStore : KeyValueStore {
        private val data = mutableMapOf<String, String>()
        override fun getString(key: String): String? = data[key]
        override fun putString(key: String, value: String) {
            data[key] = value
        }
    }

    /**
     * Builds a synthetic Terrarium tile raster whose elevation increases linearly toward True North
     * at exactly [northSlopePercent] (and optionally East at [eastSlopePercent]).
     */
    private fun buildSlopedTileLookup(
        originLat: Double,
        originLon: Double,
        baseElevationM: Double,
        northSlopePercent: Double,
        eastSlopePercent: Double = 0.0,
        zoom: Int = TerrainDemSlopeEngine.DEFAULT_ZOOM,
    ): DemTileLookup {
        val keys = TerrainDemSlopeEngine.surroundingTileKeys(originLat, originLon, radiusTiles = 1, zoom = zoom)
        val n = (1 shl zoom).toDouble()
        val cosOriginLat = cos(originLat * PI / 180.0)
        val tiles = HashMap<DemTileKey, DemTileRaster>()

        for (key in keys) {
            val size = TerrainDemSlopeEngine.TILE_SIZE
            val elevations = FloatArray(size * size)
            for (py in 0 until size) {
                val yf = (key.y + (py + 0.5) / size) / n
                val mercY = PI * (1.0 - 2.0 * yf)
                val lat = (kotlin.math.atan(kotlin.math.sinh(mercY)) * 180.0 / PI)
                val dNorth = (lat - originLat) * 111_320.0
                for (px in 0 until size) {
                    val xf = (key.x + (px + 0.5) / size) / n
                    val lon = xf * 360.0 - 180.0
                    val dEast = (lon - originLon) * 111_320.0 * cosOriginLat
                    val elev = baseElevationM +
                        dNorth * (northSlopePercent / 100.0) +
                        dEast * (eastSlopePercent / 100.0)
                    elevations[py * size + px] = elev.toFloat()
                }
            }
            tiles[key] = DemTileRaster(key = key, width = size, height = size, elevationsMeters = elevations)
        }
        return DemTileLookup { key -> tiles[key] }
    }

    @Test
    fun terrariumRgbDecodingMatchesSpecification() {
        // Sea level (0.0 m): 32768 = 128 * 256 + 0 + 0/256
        assertEquals(0.0, TerrainDemSlopeEngine.decodeTerrariumRgb(128, 0, 0), 1e-6)
        // +1000.5 m: 33768.5 = 131 * 256 + 232 + 128/256
        assertEquals(1000.5, TerrainDemSlopeEngine.decodeTerrariumRgb(131, 232, 128), 1e-6)
        // -100.0 m: 32668 = 127 * 256 + 156 + 0/256
        assertEquals(-100.0, TerrainDemSlopeEngine.decodeTerrariumRgb(127, 156, 0), 1e-6)

        // Verify ARGB and RGBA batch decoders produce identical results
        val key = DemTileKey(zoom = 14, x = 3400, y = 6200)
        val argb = IntArray(4) { (0xFF shl 24) or (131 shl 16) or (232 shl 8) or 128 }
        val rgba = ByteArray(16) { idx ->
            when (idx % 4) {
                0 -> 131.toByte()
                1 -> 232.toByte()
                2 -> 128.toByte()
                else -> 0xFF.toByte()
            }
        }
        val rasterArgb = TerrainDemSlopeEngine.decodeTerrariumArgbPixels(argb, key, width = 2, height = 2)
        val rasterRgba = TerrainDemSlopeEngine.decodeTerrariumRgbaBytes(rgba, key, width = 2, height = 2)
        assertEquals(1000.5, rasterArgb.elevationAtPixel(1, 1)!!, 0.01)
        assertEquals(1000.5, rasterRgba.elevationAtPixel(1, 1)!!, 0.01)
        assertTrue(key.terrariumUrl.endsWith("/terrarium/14/3400/6200.png"))
        assertEquals("terrarium_14_3400_6200.png", key.cacheFileName)
    }

    @Test
    fun directionalSlopeMatchesHeadingOnSyntheticTiltedPlane() {
        val lat = 39.7392
        val lon = -104.9903
        // 10% uphill heading North (0 deg), flat East-West
        val lookup = buildSlopedTileLookup(
            originLat = lat,
            originLon = lon,
            baseElevationM = 1600.0,
            northSlopePercent = 10.0,
            eastSlopePercent = 0.0,
        )

        val elev = TerrainDemSlopeEngine.sampleElevationMeters(lat, lon, lookup)
        assertNotNull(elev)
        assertEquals(1600.0, elev, 0.25)

        // Heading North (0°) -> +10%
        val gradeNorth = TerrainDemSlopeEngine.computeDirectionalGradePercent(lat, lon, 0.0, lookup)
        assertNotNull(gradeNorth)
        assertTrue(abs(gradeNorth - 10.0) < 0.35, "Expected ~+10% North, got $gradeNorth")

        // Heading South (180°) -> -10%
        val gradeSouth = TerrainDemSlopeEngine.computeDirectionalGradePercent(lat, lon, 180.0, lookup)
        assertNotNull(gradeSouth)
        assertTrue(abs(gradeSouth - (-10.0)) < 0.35, "Expected ~-10% South, got $gradeSouth")

        // Heading East (90°) -> 0% contour traverse
        val gradeEast = TerrainDemSlopeEngine.computeDirectionalGradePercent(lat, lon, 90.0, lookup)
        assertNotNull(gradeEast)
        assertTrue(abs(gradeEast) < 0.35, "Expected ~0% East, got $gradeEast")

        // Missing tiles return null cleanly
        val emptyLookup = DemTileLookup { null }
        assertNull(TerrainDemSlopeEngine.computeDirectionalGradePercent(lat, lon, 0.0, emptyLookup))
    }

    @Test
    fun terrainSlopeFusionRespondsInstantlyFallsBackOfflineAndGuardsBridges() {
        val lat = 39.7392
        val lon = -104.9903
        val lookup = buildSlopedTileLookup(
            originLat = lat,
            originLon = lon,
            baseElevationM = 1600.0,
            northSlopePercent = 12.0,
        )
        val fusion = TerrainSlopeFusion()
        val t0 = 1_750_000_000_000L

        // 1. Fresh start with DEM already cached -> immediate ~12% grade with zero 20 m lag
        val instant = fusion.update(
            timestampMs = t0,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = false,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = lookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.DEM, instant.source)
        assertTrue(instant.gradePercent > 10.5, "Expected immediate ~12% DEM grade, got ${instant.gradePercent}")

        // 2. When user toggles DEM off -> instant fallback to barometer grade
        val disabled = fusion.update(
            timestampMs = t0 + 1_000L,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 3.5,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = false,
            tileLookup = lookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.BAROMETER, disabled.source)
        assertEquals(3.5, disabled.gradePercent, 1e-6)

        // 3. Offline (no cached tiles) -> seamless fallback to GPS/BARO grade
        val offline = fusion.update(
            timestampMs = t0 + 2_000L,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 4.2,
            sensorHasReliableSpan = true,
            hasBarometer = false,
            demEnabled = true,
            tileLookup = { null },
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.GPS, offline.source)
        assertEquals(4.2, offline.gradePercent, 1e-6)

        // 4. In-flight bridge sanity guard: already in DEM, barometer says 0% while DEM says +12%
        // -> attenuates smoothly and suppresses DEM within 3 seconds
        fusion.reset()
        var lastResult = fusion.update(
            timestampMs = t0,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = lookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.DEM, lastResult.source)
        for (sec in 1..4) {
            lastResult = fusion.update(
                timestampMs = t0 + sec * 1_000L,
                latitude = lat,
                longitude = lon,
                currentSpeedMps = 1.4,
                sensorGradePercent = 0.0,
                sensorHasReliableSpan = true,
                hasBarometer = true,
                demEnabled = true,
                tileLookup = lookup,
                gpsBearingDegrees = 0.0,
            )
        }
        assertEquals(SlopeSource.BAROMETER, lastResult.source)
        assertTrue(lastResult.gradePercent < 1.0, "Expected suppressed DEM to settle near 0%, got ${lastResult.gradePercent}")
    }

    @Test
    fun baroToDemHandoffNeverRevsAndBlocksDivergentSpikesOnServiceReturn() {
        val lat = 39.7392
        val lon = -104.9903
        val emptyLookup = DemTileLookup { null }
        val mildHillLookup = buildSlopedTileLookup(
            originLat = lat,
            originLon = lon,
            baseElevationM = 1600.0,
            northSlopePercent = 6.0,
        )
        val steepEmbankmentLookup = buildSlopedTileLookup(
            originLat = lat,
            originLon = lon,
            baseElevationM = 1600.0,
            northSlopePercent = 14.0,
        )
        val flatLookup = buildSlopedTileLookup(
            originLat = lat,
            originLon = lon,
            baseElevationM = 1600.0,
            northSlopePercent = 0.0,
        )
        val fusion = TerrainSlopeFusion()
        val t0 = 1_750_000_000_000L

        // 1. Start offline on a flat road (BARO = 0%, reliable 20 m span)
        val baroTick = fusion.update(
            timestampMs = t0,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = emptyLookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.BAROMETER, baroTick.source)
        assertEquals(0.0, baroTick.gradePercent, 1e-6)

        // 2. Service returns, but newly downloaded tile reads +14% embankment while BARO = 0%:
        // Entry sanity gate must hold BARO with ZERO rev!
        val blockedSpike = fusion.update(
            timestampMs = t0 + 1_000L,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = steepEmbankmentLookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.BAROMETER, blockedSpike.source)
        assertEquals(0.0, blockedSpike.gradePercent, 1e-6)

        // 3. Legitimate BARO (0%) -> DEM (+6% hill) handoff must ramp smoothly over ~3s (no instant snap!)
        fusion.reset()
        fusion.update(
            timestampMs = t0,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = emptyLookup,
            gpsBearingDegrees = 0.0,
        )
        val handoff1 = fusion.update(
            timestampMs = t0 + 1_000L,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = mildHillLookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.DEM, handoff1.source)
        assertTrue(
            handoff1.gradePercent in 0.2..2.5,
            "First BARO->DEM tick must crossfade gently instead of snapping to 6%, got ${handoff1.gradePercent}",
        )
        var settled = handoff1
        for (sec in 2..5) {
            settled = fusion.update(
                timestampMs = t0 + sec * 1_000L,
                latitude = lat,
                longitude = lon,
                currentSpeedMps = 1.4,
                sensorGradePercent = 0.0,
                sensorHasReliableSpan = true,
                hasBarometer = true,
                demEnabled = true,
                tileLookup = mildHillLookup,
                gpsBearingDegrees = 0.0,
            )
        }
        assertTrue(settled.gradePercent > 5.0, "After ~4s DEM should converge to ~6%, got ${settled.gradePercent}")

        // 4. Drop back out of service on flat ground, then regain service on flat ground:
        // Stale +6% hill grade must NEVER resurface!
        for (sec in 6..12) {
            fusion.update(
                timestampMs = t0 + sec * 1_000L,
                latitude = lat,
                longitude = lon,
                currentSpeedMps = 1.4,
                sensorGradePercent = 0.0,
                sensorHasReliableSpan = true,
                hasBarometer = true,
                demEnabled = true,
                tileLookup = emptyLookup,
                gpsBearingDegrees = 0.0,
            )
        }
        val flatReturn = fusion.update(
            timestampMs = t0 + 13_000L,
            latitude = lat,
            longitude = lon,
            currentSpeedMps = 1.4,
            sensorGradePercent = 0.0,
            sensorHasReliableSpan = true,
            hasBarometer = true,
            demEnabled = true,
            tileLookup = flatLookup,
            gpsBearingDegrees = 0.0,
        )
        assertEquals(SlopeSource.DEM, flatReturn.source)
        assertTrue(abs(flatReturn.gradePercent) < 0.5, "Returning to flat DEM must not resurface stale grade, got ${flatReturn.gradePercent}")
    }

    @Test
    fun barometerCalibratesToDemMslWithoutCorruptingGainOrGradeEstimator() {
        val tracker = ElevationTracker()
        val gradeEstimator = GradeEstimator()
        val t0 = 1_750_000_000_000L

        // Barometer reads 1013.25 hPa (0.0 m ISA), while true DEM terrain is +60.0 m MSL
        tracker.recordBarometerPressure(1013.25f, t0)
        assertEquals(0.0, tracker.currentElevationMeters, 0.1)
        assertEquals(0.0, tracker.relativeElevationMeters, 0.1)
        assertFalse(tracker.isDemCalibrated)

        // Initial snap before samples start locks displayed MSL to 60.0 m without touching relative elevation or gain
        tracker.calibrateBarometerToDem(60.0, t0, allowInitialSnap = true)
        assertTrue(tracker.isDemCalibrated)
        assertEquals(60.0, tracker.currentElevationMeters, 0.1)
        assertEquals(0.0, tracker.relativeElevationMeters, 0.1)
        assertEquals(0.0, tracker.totalElevationGainMeters, 1e-6)

        // Mid-ruck calibration (no snap) slews smoothly while GradeEstimator on relativeElevationMeters stays flat at 0%
        tracker.reset()
        tracker.recordBarometerPressure(1013.25f, t0)
        var dist = 0.0
        for (sec in 1..25) {
            val ts = t0 + sec * 1_000L
            dist += 1.4
            tracker.recordBarometerPressure(1013.25f, ts)
            tracker.calibrateBarometerToDem(50.0, ts, allowInitialSnap = false)
            val sensorGrade = gradeEstimator.update(
                timestampMs = ts,
                totalDistanceMeters = dist,
                elevationMeters = tracker.relativeElevationMeters,
                currentSpeedMps = 1.4,
            )
            assertEquals(0.0, sensorGrade, 1e-6, "DEM MSL calibration must never inject fake grade into GradeEstimator")
        }
        assertTrue(
            tracker.currentElevationMeters in 15.0..45.0,
            "Mid-ruck DEM calibration should slew smoothly without a cliff, got ${tracker.currentElevationMeters}",
        )
        assertEquals(0.0, tracker.totalElevationGainMeters, 1e-6)
    }

    @Test
    fun demTerrainSlopePreferenceDefaultsOffAndPersistsToggle() {
        val repo = ProfileStoreRepository(InMemoryStore())
        val initial = repo.loadState()
        assertFalse(initial.isDemTerrainSlopeEnabled, "Experimental DEM terrain slope must default OFF")

        val enabled = repo.updateDemTerrainSlopeEnabled(true)
        assertTrue(enabled.isDemTerrainSlopeEnabled)
        assertTrue(repo.loadState().isDemTerrainSlopeEnabled)

        val disabled = repo.updateDemTerrainSlopeEnabled(false)
        assertFalse(disabled.isDemTerrainSlopeEnabled)
        assertFalse(repo.loadState().isDemTerrainSlopeEnabled)

        // Default state and legacy JSON containing old `disableDemTerrainSlope` key must default OFF
        assertFalse(ProfileStoreState.defaultState().isDemTerrainSlopeEnabled)
        val legacyStore = InMemoryStore().apply {
            val baseJson = repo.toJson(ProfileStoreState.defaultState())
            val legacyJson = baseJson.replace("\"enableDemTerrainSlope\":false", "\"disableDemTerrainSlope\":false")
            putString(ProfileStoreRepository.KEY_PROFILES_JSON, legacyJson)
        }
        assertFalse(
            ProfileStoreRepository(legacyStore).loadState().isDemTerrainSlopeEnabled,
            "Legacy ProfileStoreState JSON without enableDemTerrainSlope must default OFF",
        )
    }
}
