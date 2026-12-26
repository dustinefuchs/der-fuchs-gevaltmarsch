package com.example.derfuchsgewaltmarsch.core.testdata

import com.example.derfuchsgewaltmarsch.core.calculations.KeytelCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.SplitCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.RuckSample
import com.example.derfuchsgewaltmarsch.core.models.TerrainType
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.platform.currentTimeMillis
import com.example.derfuchsgewaltmarsch.core.platform.degreesToRadians
import com.example.derfuchsgewaltmarsch.core.platform.padZero
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates a realistic 1.5-year (~548 day) dataset of 38 ruck workouts (23 with HR + 15
 * phone-only without HR) across all 7 [TerrainType] options — including 3 overlapping Phone+Watch
 * test pairs right at the front of the history (1 already-merged stack, 1 clean unmerged overlap,
 * and 1 pack-weight/terrain conflict overlap) — paired with 35 body-composition check-ins.
 */
object TestRuckDataGenerator {

    const val TEST_WORKOUT_ID_PREFIX = "test-ruck-"
    const val TEST_BODY_COMP_ID_PREFIX = "test-body-comp-"
    const val OVERLAP_TEST_PAIR_COUNT = 3
    const val SAMPLE_WITH_HR_COUNT = 23
    const val SAMPLE_WITHOUT_HR_COUNT = 15
    const val SAMPLE_COUNT = SAMPLE_WITH_HR_COUNT + SAMPLE_WITHOUT_HR_COUNT
    const val SAMPLE_BODY_COMP_COUNT = 35
    const val SAMPLE_SPAN_DAYS = 548L // ~1.5 years

    fun isTestWorkoutId(id: String): Boolean = id.startsWith(TEST_WORKOUT_ID_PREFIX)

    fun isTestBodyCompositionId(id: String): Boolean = id.startsWith(TEST_BODY_COMP_ID_PREFIX)

    private data class Waypoint(val lat: Double, val lon: Double, val elevationMeters: Double)

    private data class RouteTemplate(
        val slug: String,
        val terrain: TerrainType,
        val centerLat: Double,
        val centerLon: Double,
        val baseRadiusLat: Double,
        val baseRadiusLon: Double,
        val baseElevationMeters: Double,
        val elevAmplitude: Double,
        val baseSpeedMps: Double,
        val baseHr: Int,
        val packKgBase: Double,
    )

    private data class ScenarioConfig(
        val id: String,
        val hoursAgo: Long,
        val packWeightKg: Double,
        val bodyWeightKg: Double,
        val userAge: Int,
        val targetSpeedMps: Double,
        val speedPhaseOffset: Double,
        val baseHeartRate: Int,
        val includeHeartRate: Boolean,
        val includeSteps: Boolean = true,
        val terrain: TerrainType,
        val sampleIntervalSec: Int,
        val startTimeOffsetSec: Long = 0L,
        val extraMetrics: Map<String, Double> = emptyMap(),
        val waypoints: List<Waypoint>,
    )

    // 35 timestamps (in hours ago) spanning 1.5 years (~548 days = 13,152 hours):
    // - 3 in last 7 days (Weekly)
    // - 6 in last 30 days (Monthly)
    // - 24 in last 365 days (Yearly)
    // - 35 total across 1.5 years (All)
    private val scheduleHoursAgo: List<Long> = listOf(
        4L,      // Day 0   (Weekly)
        54L,     // Day 2   (Weekly)
        132L,    // Day 5   (Weekly)
        264L,    // Day 11  (Monthly)
        432L,    // Day 18  (Monthly)
        624L,    // Day 26  (Monthly)
        912L,    // Day 38  (Yearly)
        1224L,   // Day 51  (Yearly)
        1584L,   // Day 66  (Yearly)
        1968L,   // Day 82  (Yearly)
        2376L,   // Day 99  (Yearly)
        2808L,   // Day 117 (Yearly)
        3264L,   // Day 136 (Yearly)
        3744L,   // Day 156 (Yearly)
        4200L,   // Day 175 (Yearly)
        4680L,   // Day 195 (Yearly)
        5184L,   // Day 216 (Yearly)
        5688L,   // Day 237 (Yearly)
        6216L,   // Day 259 (Yearly)
        6720L,   // Day 280 (Yearly)
        7248L,   // Day 302 (Yearly)
        7728L,   // Day 322 (Yearly)
        8184L,   // Day 341 (Yearly)
        8616L,   // Day 359 (Yearly)
        9096L,   // Day 379 (1.5y)
        9552L,   // Day 398 (1.5y)
        10008L,  // Day 417 (1.5y)
        10440L,  // Day 435 (1.5y)
        10872L,  // Day 453 (1.5y)
        11280L,  // Day 470 (1.5y)
        11688L,  // Day 487 (1.5y)
        12072L,  // Day 503 (1.5y)
        12456L,  // Day 519 (1.5y)
        12816L,  // Day 534 (1.5y)
        13152L,  // Day 548 (1.5y)
    )

    // Exactly 13 indices without HR (phone-only) and 22 with HR (watch / BLE HR strap)
    private val noHrIndices: Set<Int> = setOf(
        1, 4, 7, 10, 13, 16, 19, 22, 25, 28, 30, 32, 34,
    )

    private val routeTemplates: List<RouteTemplate> = listOf(
        RouteTemplate(
            slug = "central-park-paved",
            terrain = TerrainType.PAVED_ROAD,
            centerLat = 40.7855,
            centerLon = -73.9626,
            baseRadiusLat = 0.0068,
            baseRadiusLon = 0.0090,
            baseElevationMeters = 36.0,
            elevAmplitude = 18.0,
            baseSpeedMps = 1.88,
            baseHr = 128,
            packKgBase = 10.0,
        ),
        RouteTemplate(
            slug = "valley-forge-dirt",
            terrain = TerrainType.DIRT_ROAD,
            centerLat = 40.1003,
            centerLon = -75.4428,
            baseRadiusLat = 0.0080,
            baseRadiusLon = 0.0108,
            baseElevationMeters = 78.0,
            elevAmplitude = 48.0,
            baseSpeedMps = 1.74,
            baseHr = 136,
            packKgBase = 12.5,
        ),
        RouteTemplate(
            slug = "garden-of-gods-dirt",
            terrain = TerrainType.DIRT_ROAD,
            centerLat = 38.8784,
            centerLon = -104.8698,
            baseRadiusLat = 0.0094,
            baseRadiusLon = 0.0124,
            baseElevationMeters = 1925.0,
            elevAmplitude = 76.0,
            baseSpeedMps = 1.66,
            baseHr = 142,
            packKgBase = 14.5,
        ),
        RouteTemplate(
            slug = "shenandoah-light-brush",
            terrain = TerrainType.LIGHT_BRUSH,
            centerLat = 38.5290,
            centerLon = -78.4355,
            baseRadiusLat = 0.0102,
            baseRadiusLon = 0.0132,
            baseElevationMeters = 810.0,
            elevAmplitude = 105.0,
            baseSpeedMps = 1.56,
            baseHr = 146,
            packKgBase = 15.5,
        ),
        RouteTemplate(
            slug = "red-rocks-light-brush",
            terrain = TerrainType.LIGHT_BRUSH,
            centerLat = 39.6654,
            centerLon = -105.2057,
            baseRadiusLat = 0.0112,
            baseRadiusLon = 0.0145,
            baseElevationMeters = 1860.0,
            elevAmplitude = 130.0,
            baseSpeedMps = 1.50,
            baseHr = 150,
            packKgBase = 16.5,
        ),
        RouteTemplate(
            slug = "marin-heavy-brush",
            terrain = TerrainType.HEAVY_BRUSH,
            centerLat = 37.8270,
            centerLon = -122.4994,
            baseRadiusLat = 0.0116,
            baseRadiusLon = 0.0150,
            baseElevationMeters = 145.0,
            elevAmplitude = 148.0,
            baseSpeedMps = 1.44,
            baseHr = 154,
            packKgBase = 18.0,
        ),
        RouteTemplate(
            slug = "olympic-mud",
            terrain = TerrainType.MUD,
            centerLat = 47.8609,
            centerLon = -123.9348,
            baseRadiusLat = 0.0086,
            baseRadiusLon = 0.0120,
            baseElevationMeters = 188.0,
            elevAmplitude = 58.0,
            baseSpeedMps = 1.38,
            baseHr = 151,
            packKgBase = 15.0,
        ),
        RouteTemplate(
            slug = "white-sands-dunes",
            terrain = TerrainType.SAND,
            centerLat = 32.7872,
            centerLon = -106.3257,
            baseRadiusLat = 0.0098,
            baseRadiusLon = 0.0122,
            baseElevationMeters = 1210.0,
            elevAmplitude = 42.0,
            baseSpeedMps = 1.32,
            baseHr = 158,
            packKgBase = 14.0,
        ),
        RouteTemplate(
            slug = "lakefront-heavy-paved",
            terrain = TerrainType.PAVED_ROAD,
            centerLat = 41.9088,
            centerLon = -87.6240,
            baseRadiusLat = 0.0135,
            baseRadiusLon = 0.0170,
            baseElevationMeters = 181.0,
            elevAmplitude = 24.0,
            baseSpeedMps = 1.78,
            baseHr = 138,
            packKgBase = 20.5,
        ),
        RouteTemplate(
            slug = "black-forest-alpine-snow",
            terrain = TerrainType.SNOW,
            centerLat = 47.8738,
            centerLon = 8.0040,
            baseRadiusLat = 0.0148,
            baseRadiusLon = 0.0220,
            baseElevationMeters = 1180.0,
            elevAmplitude = 185.0,
            baseSpeedMps = 1.30,
            baseHr = 160,
            packKgBase = 21.5,
        ),
    )

    /**
     * Evaluates the athlete's realistic downward body-weight curve across the 1.5-year span
     * (`progress = 0.0` at 1.5 years ago -> `1.0` today).
     */
    private fun bodyWeightForProgress(progress: Double, stepIdx: Int): Double {
        val baseTrend = 92.4 - (14.4 * progress) // 92.4 kg -> 78.0 kg downward trend
        val naturalWave = 0.28 * sin(stepIdx * 0.95)
        return ((baseTrend + naturalWave) * 10.0).roundToInt() / 10.0
    }

    /**
     * Generates 35 body-composition check-ins spanning 1.5 years (~548 days):
     * - Weight is ALWAYS present on every check-in, showing a clear downward trend (~92.4 kg -> 78.0 kg).
     * - Body Fat % is mixed (present on 25 of 35 check-ins, null on 10), showing a clear downward trend (~24.6% -> 15.2%).
     * - Muscle Mass % is mixed (present on 23 of 35 check-ins, null on 12), showing a clear upward trend (~38.4% -> 46.2%).
     */
    fun generateSampleBodyCompositionSamples(
        nowEpochMillis: Long = currentTimeMillis(),
    ): List<BodyCompositionSample> {
        val hourMs = 3_600_000L
        val maxHours = scheduleHoursAgo.last().toDouble()
        val heightCm = 180.0

        return scheduleHoursAgo.mapIndexed { idx, hoursAgo ->
            // progress: 0.0 at 548 days ago -> 1.0 today
            val progress = 1.0 - (hoursAgo.toDouble() / maxHours)
            val weightKg = bodyWeightForProgress(progress, idx)

            // Mix of present and missing Body Fat % (~71% present: skip indices where idx % 7 == 2 or idx % 11 == 5)
            // Always keep oldest (last) and newest (0) present so timeframe deltas are crisp
            val includeBodyFat = idx == 0 || idx == scheduleHoursAgo.lastIndex ||
                (idx % 7 != 2 && idx % 11 != 5)
            val bodyFatPct = if (includeBodyFat) {
                val trend = 24.6 - (9.4 * progress) + (0.18 * cos(idx * 0.85))
                (trend * 10.0).roundToInt() / 10.0
            } else {
                null
            }

            // Mix of present and missing Muscle Mass % (~66% present, staggered independently from Body Fat %)
            val includeMuscle = idx == 0 || idx == scheduleHoursAgo.lastIndex ||
                (idx % 3 != 1)
            val musclePct = if (includeMuscle) {
                val trend = 38.4 + (7.8 * progress) + (0.15 * sin(idx * 0.75))
                (trend * 10.0).roundToInt() / 10.0
            } else {
                null
            }
            val leanMassKg = musclePct?.let { pct ->
                ((weightKg * (pct / 100.0)) * 100.0).roundToInt() / 100.0
            }

            // Slightly offset timestamp (1 hour after the ruck's morning weigh-in) so both line up cleanly
            val sampleTime = nowEpochMillis - (max(1L, hoursAgo - 1L) * hourMs)

            BodyCompositionSample(
                id = "${TEST_BODY_COMP_ID_PREFIX}$idx",
                timestampEpochMillis = sampleTime,
                heightCm = if (idx == 0 || idx % 8 == 0) heightCm else null,
                weightKg = weightKg,
                bodyFatPercent = bodyFatPct,
                leanBodyMassKg = leanMassKg,
                muscleMassPercent = musclePct,
                source = BodyCompositionSample.SOURCE_TEST,
            )
        }
    }

    /**
     * Produces 35 diverse ruck workouts (22 with HR + 13 phone-only without HR) covering all 7
     * [TerrainType] options across 1.5 years (~548 days) with realistic fitness progression.
     */
    fun generateSampleWorkouts(nowEpochMillis: Long = currentTimeMillis()): List<Workout> {
        val maxHours = scheduleHoursAgo.last().toDouble()

        val scenarios = mutableListOf<ScenarioConfig>()
        scheduleHoursAgo.forEachIndexed { idx, hoursAgo ->
            val template = routeTemplates[idx % routeTemplates.size]
            // progress: 0.0 at 1.5 years ago -> 1.0 today
            val progress = 1.0 - (hoursAgo.toDouble() / maxHours)
            val includeHr = idx !in noHrIndices

            // Gradual rucking progression: distance scale & pack weight trend slightly upward with periodic recovery weeks
            val cycleMod = when (idx % 4) {
                0 -> 1.08
                1 -> 0.88
                2 -> 1.00
                else -> 1.15
            }
            val distanceScale = (0.82 + 0.30 * progress) * cycleMod
            val packWeightKg = ((template.packKgBase * (0.85 + 0.25 * progress)) * 10.0).roundToInt() / 10.0
            val speedMps = (template.baseSpeedMps * (0.94 + 0.12 * progress)).coerceIn(1.15, 2.05)
            // As fitness improves over 1.5 years, heart rate at similar work drops slightly
            val baseHr = (template.baseHr + ((1.0 - progress) * 8.0) - (idx % 3) * 2.0)
                .roundToInt()
                .coerceIn(118, 166)
            val bodyWeightKg = bodyWeightForProgress(progress, idx)
            val waypoints = buildLoopWaypoints(
                centerLat = template.centerLat,
                centerLon = template.centerLon,
                radiusLat = template.baseRadiusLat * distanceScale,
                radiusLon = template.baseRadiusLon * distanceScale,
                baseElevationMeters = template.baseElevationMeters,
                elevationProfile = { t ->
                    val amp = template.elevAmplitude * (0.85 + 0.25 * cycleMod)
                    (amp * sin(t * PI)) +
                        (amp * 0.35 * sin(t * 3.0 * PI)) +
                        (amp * 0.14 * cos(t * 5.0 * PI))
                },
                numControlPoints = 64,
            )

            // Tag the first 3 weekly rucks to serve as the base half of 3 overlapping test pairs:
            //   idx 0 (4h ago):  Already-merged Phone+Watch stack (SENT_MERGED)
            //   idx 1 (54h ago): Clean overlapping Phone+Watch pair (NOT_SENT — ready to manually merge)
            //   idx 2 (132h ago): Pack-weight + Terrain conflict pair (HELD_CONFLICT — tests conflict rectifier)
            val baseExtras = when (idx) {
                0 -> mapOf(
                    MetricKeys.GPS_AVG_FOM_METERS to 7.8,
                    MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_SENT_MERGED,
                    MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS to (nowEpochMillis - 3_600_000L).toDouble(),
                )
                1 -> mapOf(
                    MetricKeys.GPS_AVG_FOM_METERS to 3.5,
                    MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_NOT_SENT,
                )
                2 -> mapOf(
                    MetricKeys.GPS_AVG_FOM_METERS to 7.4,
                    MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_HELD_CONFLICT,
                )
                else -> emptyMap()
            }

            scenarios.add(
                ScenarioConfig(
                    id = "${TEST_WORKOUT_ID_PREFIX}${padZero(idx + 1, 2)}-${template.slug}",
                    hoursAgo = hoursAgo,
                    packWeightKg = packWeightKg,
                    bodyWeightKg = bodyWeightKg,
                    userAge = 32,
                    targetSpeedMps = speedMps,
                    speedPhaseOffset = (idx * 0.85) % (2.0 * PI),
                    baseHeartRate = if (includeHr) baseHr else 0,
                    includeHeartRate = includeHr,
                    includeSteps = idx != 1, // idx 1 is the phone-only half of Pair #2
                    terrain = template.terrain,
                    sampleIntervalSec = 25,
                    extraMetrics = baseExtras,
                    waypoints = waypoints,
                ),
            )

            // Add the 3 overlapping companion recordings right at the front of the dataset
            when (idx) {
                0 -> {
                    // Pair #1 companion: Phone-only recording with tighter FOM (3.2 m), already merged with idx 0 Watch
                    scenarios.add(
                        ScenarioConfig(
                            id = "${TEST_WORKOUT_ID_PREFIX}01b-overlap-merged-phone",
                            hoursAgo = hoursAgo,
                            packWeightKg = packWeightKg,
                            bodyWeightKg = bodyWeightKg,
                            userAge = 32,
                            targetSpeedMps = (speedMps * 1.01).coerceIn(1.15, 2.05),
                            speedPhaseOffset = (idx * 0.85) % (2.0 * PI),
                            baseHeartRate = 0,
                            includeHeartRate = false,
                            includeSteps = false,
                            terrain = template.terrain,
                            sampleIntervalSec = 25,
                            startTimeOffsetSec = 15L,
                            extraMetrics = mapOf(
                                MetricKeys.GPS_AVG_FOM_METERS to 3.2,
                                MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_SENT_MERGED,
                                MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS to (nowEpochMillis - 3_600_000L).toDouble(),
                            ),
                            waypoints = waypoints,
                        ),
                    )
                }
                1 -> {
                    // Pair #2 companion: Watch recording with HR + steps, same pack weight & terrain, unmerged
                    scenarios.add(
                        ScenarioConfig(
                            id = "${TEST_WORKOUT_ID_PREFIX}02b-overlap-clean-watch",
                            hoursAgo = hoursAgo,
                            packWeightKg = packWeightKg,
                            bodyWeightKg = bodyWeightKg,
                            userAge = 32,
                            targetSpeedMps = (speedMps * 0.99).coerceIn(1.15, 2.05),
                            speedPhaseOffset = (idx * 0.85) % (2.0 * PI),
                            baseHeartRate = baseHr,
                            includeHeartRate = true,
                            includeSteps = true,
                            terrain = template.terrain,
                            sampleIntervalSec = 25,
                            startTimeOffsetSec = -12L,
                            extraMetrics = mapOf(
                                MetricKeys.GPS_AVG_FOM_METERS to 8.1,
                                MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_NOT_SENT,
                            ),
                            waypoints = waypoints,
                        ),
                    )
                }
                2 -> {
                    // Pair #3 companion: Phone-only recording with tighter FOM (3.6 m) AND conflicting pack weight + terrain
                    val conflictTerrain = if (template.terrain == TerrainType.PAVED_ROAD) {
                        TerrainType.LIGHT_BRUSH
                    } else {
                        TerrainType.PAVED_ROAD
                    }
                    scenarios.add(
                        ScenarioConfig(
                            id = "${TEST_WORKOUT_ID_PREFIX}03b-overlap-conflict-phone",
                            hoursAgo = hoursAgo,
                            packWeightKg = ((packWeightKg + 4.5) * 10.0).roundToInt() / 10.0,
                            bodyWeightKg = bodyWeightKg,
                            userAge = 32,
                            targetSpeedMps = (speedMps * 1.01).coerceIn(1.15, 2.05),
                            speedPhaseOffset = (idx * 0.85) % (2.0 * PI),
                            baseHeartRate = 0,
                            includeHeartRate = false,
                            includeSteps = false,
                            terrain = conflictTerrain,
                            sampleIntervalSec = 25,
                            startTimeOffsetSec = 18L,
                            extraMetrics = mapOf(
                                MetricKeys.GPS_AVG_FOM_METERS to 3.6,
                                MetricKeys.HEALTH_CONNECT_SYNC_STATE to MetricKeys.HC_STATE_HELD_CONFLICT,
                            ),
                            waypoints = waypoints,
                        ),
                    )
                }
            }
        }

        return scenarios.map { synthesizeWorkout(it, nowEpochMillis) }
    }

    private fun buildLoopWaypoints(
        centerLat: Double,
        centerLon: Double,
        radiusLat: Double,
        radiusLon: Double,
        baseElevationMeters: Double,
        elevationProfile: (Double) -> Double,
        numControlPoints: Int,
    ): List<Waypoint> {
        val points = ArrayList<Waypoint>(numControlPoints + 1)
        for (i in 0..numControlPoints) {
            val t = i.toDouble() / numControlPoints.toDouble()
            val angle = t * 2.0 * PI
            val radialMod = 1.0 + 0.14 * sin(3.0 * angle) + 0.08 * cos(5.0 * angle)
            val lat = centerLat + radiusLat * radialMod * sin(angle)
            val lon = centerLon + radiusLon * radialMod * cos(angle)
            val elev = (baseElevationMeters + elevationProfile(t)).coerceAtLeast(1.0)
            points.add(Waypoint(lat, lon, elev))
        }
        return points
    }

    private fun synthesizeWorkout(
        config: ScenarioConfig,
        nowEpochMillis: Long,
    ): Workout {
        val cumDist = DoubleArray(config.waypoints.size)
        for (i in 1 until config.waypoints.size) {
            val (prevLat, prevLon) = config.waypoints[i - 1]
            val (currLat, currLon) = config.waypoints[i]
            cumDist[i] = cumDist[i - 1] + haversineMeters(prevLat, prevLon, currLat, currLon)
        }
        val totalRouteMeters = cumDist.last().coerceAtLeast(3500.0)

        val estimatedDurationSec = (totalRouteMeters / config.targetSpeedMps).roundToInt()
            .coerceAtLeast(config.sampleIntervalSec * 52)
        val startTimeMillis = nowEpochMillis - (config.hoursAgo * 3_600_000L) -
            (estimatedDurationSec * 1000L) + (config.startTimeOffsetSec * 1000L)

        val samples = mutableListOf<RuckSample>()
        var elapsedSec = 0L
        var distSoFar = 0.0
        var elevGainSoFar = 0.0
        var pandolfSoFar = 0.0
        var hrCalSoFar = 0.0
        var hrSum = 0L

        val startPoint = config.waypoints.first()
        var prevLat = startPoint.lat
        var prevLon = startPoint.lon
        var prevElev = startPoint.elevationMeters
        val initialHr = if (config.includeHeartRate) (config.baseHeartRate - 8).coerceAtLeast(100) else 0
        var maxHr = initialHr
        val initialSpeedMps = (config.targetSpeedMps * 0.82).coerceIn(0.75, 2.50)
        // Typical rucking stride length ~0.76 m, slightly shorter with heavier pack load
        val baseStrideMeters = (0.80 - (config.packWeightKg / 250.0)).coerceIn(0.66, 0.84)
        val initialCadenceSpm = if (config.includeSteps) {
            ((initialSpeedMps / baseStrideMeters) * 60.0).coerceIn(85.0, 155.0)
        } else {
            0.0
        }
        val initialWatts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = config.bodyWeightKg,
            packWeightKg = config.packWeightKg,
            speedMetersPerSec = initialSpeedMps,
            gradePercent = 0.0,
            terrain = config.terrain,
        )

        samples.add(
            RuckSample(
                timestampEpochMillis = startTimeMillis,
                latitude = prevLat,
                longitude = prevLon,
                elevationMeters = prevElev,
                heartRate = initialHr,
                speedMetersPerSec = initialSpeedMps,
                paceSecPerKm = 1000.0 / initialSpeedMps,
                paceSecPerMile = SplitCalculator.METERS_PER_MILE / initialSpeedMps,
                gradePercent = 0.0,
                distanceSoFarMeters = 0.0,
                elevationGainSoFarMeters = 0.0,
                caloriesPandolfSoFar = 0.0,
                caloriesHeartRateSoFar = 0.0,
                stepsSoFar = 0L,
                cadenceSpm = initialCadenceSpm,
                powerWatts = initialWatts,
            ),
        )
        if (config.includeHeartRate) {
            hrSum += initialHr
        }

        val dtSec = config.sampleIntervalSec.toDouble()
        var routeDist = 0.0
        var stepsSoFarDouble = 0.0
        var stepIndex = 0
        val maxSteps = 600

        while (routeDist < totalRouteMeters - 1e-3 && stepIndex < maxSteps) {
            stepIndex++
            val routeFrac = (routeDist / totalRouteMeters).coerceIn(0.0, 1.0)

            // Preview upcoming grade along the loop so climbs slow down and descents speed up naturally
            val previewSpan = (config.targetSpeedMps * dtSec).coerceAtLeast(15.0)
            val previewPt = interpolateAlongRoute(
                config.waypoints,
                cumDist,
                min(totalRouteMeters, routeDist + previewSpan),
            )
            val previewGradePct = (((previewPt.elevationMeters - prevElev) / previewSpan) * 100.0)
                .coerceIn(-18.0, 22.0)

            val gradeSpeedFactor = if (previewGradePct >= 0.0) {
                (1.0 - previewGradePct * 0.032).coerceAtLeast(0.68)
            } else {
                (1.0 + (-previewGradePct) * 0.032).coerceAtMost(1.32)
            }

            // Smooth pacing waves + warmup dip + closing surge so every route spans the full speed heatmap
            val paceWave = (0.28 * sin(routeFrac * 3.0 * PI + config.speedPhaseOffset)) +
                (0.14 * cos(routeFrac * 6.0 * PI + config.speedPhaseOffset * 0.5))
            val warmupDip = if (routeFrac < 0.08) -0.12 * (1.0 - (routeFrac / 0.08)) else 0.0
            val finishKick = if (routeFrac > 0.86) 0.16 * ((routeFrac - 0.86) / 0.14) else 0.0

            // Offset baseline (+0.08) to compensate for harmonic-mean time weighting on slower segments
            val speedMultiplier = (gradeSpeedFactor + 0.08 + paceWave + warmupDip + finishKick)
                .coerceIn(0.60, 1.56)
            val desiredSpeed = (config.targetSpeedMps * speedMultiplier).coerceIn(0.78, 2.95)
            val desiredStepDist = desiredSpeed * dtSec

            val nextRouteDist = min(totalRouteMeters, routeDist + desiredStepDist)
            val pt = interpolateAlongRoute(config.waypoints, cumDist, nextRouteDist)
            val rawDeltaDist = haversineMeters(prevLat, prevLon, pt.lat, pt.lon)

            val isFinalPartialStep = nextRouteDist >= totalRouteMeters - 1e-3 && rawDeltaDist < desiredStepDist * 0.85
            if (isFinalPartialStep && rawDeltaDist < 2.0) {
                break
            }

            val stepDtSecLong = if (isFinalPartialStep) {
                max(1L, (rawDeltaDist / desiredSpeed).roundToInt().toLong())
            } else {
                config.sampleIntervalSec.toLong()
            }
            val stepDtSec = stepDtSecLong.toDouble()
            val actualDeltaDist = max(rawDeltaDist, 1.0)
            val deltaElev = pt.elevationMeters - prevElev
            val gradePct = ((deltaElev / actualDeltaDist) * 100.0).coerceIn(-20.0, 25.0)
            val actualSpeed = actualDeltaDist / stepDtSec

            distSoFar += actualDeltaDist
            routeDist = nextRouteDist
            if (deltaElev > 0.0) {
                elevGainSoFar += deltaElev
            }

            val stepWatts = PandolfCalculator.calculateMetabolicRateWatts(
                bodyWeightKg = config.bodyWeightKg,
                packWeightKg = config.packWeightKg,
                speedMetersPerSec = actualSpeed,
                gradePercent = gradePct,
                terrain = config.terrain,
            )
            pandolfSoFar += PandolfCalculator.wattsToCalories(stepWatts, stepDtSec)

            val gradeStrideFactor = if (gradePct > 0.0) (1.0 - gradePct * 0.012).coerceAtLeast(0.80) else 1.0
            val stepStrideM = (baseStrideMeters * gradeStrideFactor).coerceIn(0.55, 0.95)
            val deltaSteps = if (config.includeSteps) (actualDeltaDist / stepStrideM).coerceAtLeast(0.0) else 0.0
            stepsSoFarDouble += deltaSteps
            val sampleCadenceSpm = if (config.includeSteps) {
                ((deltaSteps / stepDtSec) * 60.0).coerceIn(75.0, 175.0)
            } else {
                0.0
            }

            val hr = if (config.includeHeartRate) {
                val warmupRamp = (elapsedSec / 300.0).coerceIn(0.0, 1.0)
                val cardiacDrift = 8.0 * routeFrac
                val gradeHrBoost = max(0.0, gradePct) * 2.2
                val speedEffortBoost = ((actualSpeed - config.targetSpeedMps) * 14.0).coerceIn(-10.0, 14.0)
                (
                    (config.baseHeartRate - 6) +
                        (10.0 * warmupRamp) +
                        cardiacDrift +
                        gradeHrBoost +
                        speedEffortBoost +
                        (3.0 * sin(stepIndex * 0.35))
                    ).roundToInt().coerceIn(102, 180)
            } else {
                0
            }

            if (config.includeHeartRate && hr > 0) {
                hrCalSoFar += KeytelCalculator.calculateSegmentCalories(
                    heartRate = hr,
                    bodyWeightKg = config.bodyWeightKg,
                    ageYears = config.userAge,
                    isMale = true,
                    durationSeconds = stepDtSec,
                )
                hrSum += hr
                if (hr > maxHr) maxHr = hr
            }

            elapsedSec += stepDtSecLong

            samples.add(
                RuckSample(
                    timestampEpochMillis = startTimeMillis + (elapsedSec * 1000L),
                    latitude = pt.lat,
                    longitude = pt.lon,
                    elevationMeters = pt.elevationMeters,
                    heartRate = hr,
                    speedMetersPerSec = actualSpeed,
                    paceSecPerKm = if (actualSpeed > 0.05) 1000.0 / actualSpeed else 0.0,
                    paceSecPerMile = if (actualSpeed > 0.05) SplitCalculator.METERS_PER_MILE / actualSpeed else 0.0,
                    gradePercent = gradePct,
                    distanceSoFarMeters = distSoFar,
                    elevationGainSoFarMeters = elevGainSoFar,
                    caloriesPandolfSoFar = pandolfSoFar,
                    caloriesHeartRateSoFar = if (config.includeHeartRate) hrCalSoFar else 0.0,
                    stepsSoFar = stepsSoFarDouble.roundToLong(),
                    cadenceSpm = sampleCadenceSpm,
                    powerWatts = stepWatts,
                ),
            )

            prevLat = pt.lat
            prevLon = pt.lon
            prevElev = pt.elevationMeters
        }

        val endTimeMillis = startTimeMillis + (elapsedSec * 1000L)
        val totalSteps = stepsSoFarDouble.roundToLong()
        val avgCadenceSpm = if (totalSteps > 0L && elapsedSec > 0L) {
            totalSteps.toDouble() / (elapsedSec.toDouble() / 60.0)
        } else {
            0.0
        }
        val avgStrideMeters = if (totalSteps > 0L && distSoFar > 0.0) {
            (distSoFar / totalSteps.toDouble()).coerceIn(0.2, 2.5)
        } else {
            0.0
        }
        val avgHr = if (config.includeHeartRate && samples.isNotEmpty()) {
            (hrSum / samples.size).toInt()
        } else {
            0
        }
        val finalMaxHr = if (config.includeHeartRate) maxHr else 0
        val finalCaloriesHr = if (config.includeHeartRate) hrCalSoFar else 0.0

        val avgPaceSecPerKm = if (distSoFar > 0.0) (elapsedSec / distSoFar) * 1000.0 else 0.0
        val avgPaceSecPerMile = if (distSoFar > 0.0) (elapsedSec / distSoFar) * SplitCalculator.METERS_PER_MILE else 0.0

        val splits = SplitCalculator.computeSplits(
            samples = samples,
            splitUnitMeters = SplitCalculator.METERS_PER_MILE,
            unitLabel = "mile",
        )

        val sweatLossMl = PostWorkoutInsightsCalculator.estimateSweatLossMl(
            durationSeconds = elapsedSec,
            totalCaloriesBurned = pandolfSoFar,
            packWeightKg = config.packWeightKg,
        )
        val recoveryHours = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = elapsedSec,
            bodyWeightKg = config.bodyWeightKg,
            packWeightKg = config.packWeightKg,
            avgHeartRate = avgHr,
            userAge = config.userAge,
        )
        val avgMet = PandolfCalculator.calculateAverageMet(
            totalCaloriesKcal = pandolfSoFar,
            bodyWeightKg = config.bodyWeightKg,
            durationSeconds = elapsedSec,
        )
        val estimatedVo2Max = if (config.includeHeartRate && avgHr > 0) {
            Vo2MaxCalculator.estimateVo2Max(
                avgMet = avgMet,
                avgHeartRate = avgHr,
                ageYears = config.userAge,
                durationSeconds = elapsedSec,
                distanceMeters = distSoFar,
            )
        } else {
            0.0
        }

        return Workout(
            id = config.id,
            startTimeEpochMillis = startTimeMillis,
            endTimeEpochMillis = endTimeMillis,
            durationSeconds = elapsedSec,
            distanceMeters = distSoFar,
            totalElevationGainMeters = elevGainSoFar,
            caloriesPandolf = pandolfSoFar,
            caloriesHeartRate = finalCaloriesHr,
            packWeightKg = config.packWeightKg,
            bodyWeightKg = config.bodyWeightKg,
            avgPaceSecPerKm = avgPaceSecPerKm,
            avgPaceSecPerMile = avgPaceSecPerMile,
            avgHeartRate = avgHr,
            maxHeartRate = finalMaxHr,
            sweatLossMl = sweatLossMl,
            recoveryTimeHours = recoveryHours,
            estimatedVo2Max = estimatedVo2Max,
            terrain = config.terrain,
            samples = samples,
            splits = splits,
            totalSteps = totalSteps,
            avgCadenceSpm = avgCadenceSpm,
            avgStrideLengthMeters = avgStrideMeters,
            extraMetrics = config.extraMetrics,
        )
    }

    private fun interpolateAlongRoute(
        waypoints: List<Waypoint>,
        cumDist: DoubleArray,
        targetDist: Double,
    ): Waypoint {
        if (targetDist <= 0.0) return waypoints.first()
        if (targetDist >= cumDist.last()) return waypoints.last()

        var idx = 1
        while (idx < cumDist.size - 1 && cumDist[idx] < targetDist) {
            idx++
        }
        val segStart = cumDist[idx - 1]
        val segEnd = cumDist[idx]
        val frac = if (segEnd > segStart) ((targetDist - segStart) / (segEnd - segStart)).coerceIn(0.0, 1.0) else 0.0
        val a = waypoints[idx - 1]
        val b = waypoints[idx]
        return Waypoint(
            lat = a.lat + (b.lat - a.lat) * frac,
            lon = a.lon + (b.lon - a.lon) * frac,
            elevationMeters = a.elevationMeters + (b.elevationMeters - a.elevationMeters) * frac,
        )
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusM = 6_371_000.0
        val dLat = degreesToRadians(lat2 - lat1)
        val dLon = degreesToRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(degreesToRadians(lat1)) * cos(degreesToRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return earthRadiusM * c
    }
}
