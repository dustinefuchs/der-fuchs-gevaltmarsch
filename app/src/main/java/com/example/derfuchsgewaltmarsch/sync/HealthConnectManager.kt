package com.example.derfuchsgewaltmarsch.sync

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import androidx.health.connect.client.units.Velocity
import com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration
import com.example.derfuchsgewaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgewaltmarsch.core.calculations.HealthConnectOverlapResolver
import com.example.derfuchsgewaltmarsch.core.calculations.HealthConnectSyncBadgeState
import com.example.derfuchsgewaltmarsch.core.calculations.OverlapCluster
import com.example.derfuchsgewaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.TimeIntervalMillis
import com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutMergeOverride
import com.example.derfuchsgewaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionMerger
import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.MetricKeys
import com.example.derfuchsgewaltmarsch.core.models.MileSplit
import com.example.derfuchsgewaltmarsch.core.models.RuckSample
import com.example.derfuchsgewaltmarsch.core.models.TerrainType
import com.example.derfuchsgewaltmarsch.core.models.TimestampedValue
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.testdata.TestRuckDataGenerator
import com.example.derfuchsgewaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgewaltmarsch.db.toDomainModel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.reflect.KClass

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE,
}

data class HealthConnectConnectionState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNAVAILABLE,
    val grantedPermissions: Set<String> = emptySet(),
    val canWriteWorkouts: Boolean = false,
    val canReadBodyStats: Boolean = false,
    val canWriteBodyStats: Boolean = false,
    val canReadRestingHeartRate: Boolean = false,
    val canWriteRoutes: Boolean = false,
    val canWriteSteps: Boolean = false,
    val canCheckStepOverlaps: Boolean = false,
    val hasHistoryAccess: Boolean = false,
) {
    val isConnected: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE &&
            (canWriteWorkouts || canReadBodyStats || canReadRestingHeartRate)

    val isFullyConnected: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE &&
            canWriteWorkouts &&
            (canReadBodyStats || canReadRestingHeartRate)
}

data class HealthConnectBodySyncResult(
    val samples: List<BodyCompositionSample> = emptyList(),
    val latestHeightCm: Double? = null,
    val latestWeightKg: Double? = null,
    val latestBodyFatPercent: Double? = null,
    val latestMuscleMassPercent: Double? = null,
    val latestRestingHeartRateBpm: Int? = null,
    val latestRestingHeartRateTimestampMillis: Long? = null,
    val importedRecordCount: Int = 0,
    val used30DayFallback: Boolean = false,
    val errorMessage: String? = null,
)

data class HealthConnectWorkoutSyncResult(
    val syncedCount: Int = 0,
    val mergedClusterCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val heldShortClusters: List<OverlapCluster> = emptyList(),
    val conflictClusters: List<OverlapCluster> = emptyList(),
    val updatedWorkoutStates: Map<String, HealthConnectSyncBadgeState> = emptyMap(),
    val syncedAtMillis: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
) {
    val hasPendingApprovals: Boolean
        get() = conflictClusters.isNotEmpty() || heldShortClusters.isNotEmpty()
}

object HealthConnectManager {

    private const val HEALTH_CONNECT_PROVIDER_PACKAGE = "com.google.android.apps.healthdata"

    val WORKOUT_WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ElevationGainedRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(SpeedRecord::class),
        HealthPermission.getWritePermission(PowerRecord::class),
        // READ_STEPS is requested alongside WRITE_STEPS so we can check existing Health Connect
        // step/cadence intervals before writing and guarantee zero overlapping step data.
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(Vo2MaxRecord::class),
    )

    val BODY_READ_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(HeightRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
    )

    val BODY_WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(HeightRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(BodyFatRecord::class),
        HealthPermission.getWritePermission(LeanBodyMassRecord::class),
    )

    val CORE_PERMISSIONS: Set<String> =
        WORKOUT_WRITE_PERMISSIONS + BODY_READ_PERMISSIONS + BODY_WRITE_PERMISSIONS

    fun getAvailability(context: Context): HealthConnectAvailability {
        return when (HealthConnectClient.getSdkStatus(context, HEALTH_CONNECT_PROVIDER_PACKAGE)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    fun isAvailable(context: Context): Boolean {
        return getAvailability(context) == HealthConnectAvailability.AVAILABLE
    }

    /**
     * Returns the full set of Health Connect permissions to request, adding historical read
     * permission (>30 days) whenever the device's Health Connect provider supports it.
     */
    fun getPermissionsToRequest(context: Context): Set<String> {
        if (!isAvailable(context)) return CORE_PERMISSIONS
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val historyAvailable = client.features.getFeatureStatus(
                HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY,
            ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            if (historyAvailable) {
                CORE_PERMISSIONS + HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
            } else {
                CORE_PERMISSIONS
            }
        } catch (_: Exception) {
            CORE_PERMISSIONS
        }
    }

    suspend fun getConnectionState(context: Context): HealthConnectConnectionState {
        val availability = getAvailability(context)
        if (availability != HealthConnectAvailability.AVAILABLE) {
            return HealthConnectConnectionState(availability = availability)
        }
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val canWriteWorkouts = granted.contains(HealthPermission.getWritePermission(ExerciseSessionRecord::class)) &&
                granted.contains(HealthPermission.getWritePermission(DistanceRecord::class)) &&
                (
                    granted.contains(HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)) ||
                        granted.contains(HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class))
                    )
            val canReadBodyStats = BODY_READ_PERMISSIONS.any { it in granted }
            val canWriteBodyStats = BODY_WRITE_PERMISSIONS.any { it in granted }
            val canReadRhr = HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted
            val canWriteRoutes = HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted
            val canWriteSteps = HealthPermission.getWritePermission(StepsRecord::class) in granted
            val canCheckStepOverlaps = HealthPermission.getReadPermission(StepsRecord::class) in granted
            val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            HealthConnectConnectionState(
                availability = availability,
                grantedPermissions = granted,
                canWriteWorkouts = canWriteWorkouts,
                canReadBodyStats = canReadBodyStats,
                canWriteBodyStats = canWriteBodyStats,
                canReadRestingHeartRate = canReadRhr,
                canWriteRoutes = canWriteRoutes,
                canWriteSteps = canWriteSteps,
                canCheckStepOverlaps = canCheckStepOverlaps,
                hasHistoryAccess = hasHistory,
            )
        } catch (_: Exception) {
            HealthConnectConnectionState(availability = availability)
        }
    }

    fun buildHealthConnectSettingsIntent(context: Context): Intent {
        return if (getAvailability(context) == HealthConnectAvailability.UPDATE_REQUIRED) {
            Intent(Intent.ACTION_VIEW).apply {
                setPackage("com.android.vending")
                data = "market://details?id=$HEALTH_CONNECT_PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"
                    .toUri()
                putExtra("overlay", true)
                putExtra("callerId", context.packageName)
            }
        } else {
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        }
    }

    /**
     * Writes a single ruck workout to Health Connect using deterministic `clientRecordId`s
     * so re-sending updates rather than duplicates records:
     *
     * - [ExerciseSessionRecord] with [ExerciseRoute] (GPS track) and [ExerciseLap] (splits);
     *   omits `EXERCISE_SEGMENT_TYPE_PAUSE` for Samsung Health compatibility and splits all
     *   interval/series records strictly across active (non-paused) segments
     * - [DistanceRecord], [ElevationGainedRecord]
     * - [TotalCaloriesBurnedRecord] + [ActiveCaloriesBurnedRecord] (cleanly split via resting RMR)
     * - [SpeedRecord] & [PowerRecord] (Pandolf metabolic Watts)
     * - Overlap-free [StepsRecord] & [StepsCadenceRecord] (checks existing Health Connect records
     *   first and subtracts occupied intervals so we never double-count steps/cadence)
     * - Strictly HR-gated [HeartRateRecord] & [Vo2MaxRecord] (only written when real HR exists)
     */
    suspend fun writeWorkoutToHealthConnect(
        context: Context,
        workout: Workout,
        occupiedStepIntervalsExtra: MutableList<TimeIntervalMillis>? = null,
        occupiedCadenceIntervalsExtra: MutableList<TimeIntervalMillis>? = null,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        restingHeartRateBpm: Int? = null,
    ): Boolean {
        if (!isAvailable(context)) return false
        val normalized = workout.normalized()
        if (normalized.endTimeEpochMillis <= normalized.startTimeEpochMillis) return false

        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val startMs = normalized.startTimeEpochMillis
            val endMs = normalized.endTimeEpochMillis
            val zoneRules = ZoneId.systemDefault().rules
            val sortedSamples = normalized.samples
                .filter { it.timestampEpochMillis in startMs..endMs }
                .sortedBy { it.timestampEpochMillis }

            // Partition into strictly active (non-paused) intervals and trim any trailing dead
            // pause time when stopped while paused.
            val activeSegments = HealthConnectOverlapResolver.buildActiveSegments(
                workoutStartMs = startMs,
                workoutEndMs = endMs,
                sortedSamples = sortedSamples,
            )
            val sessionStartMs = activeSegments.firstOrNull()?.startEpochMillis ?: startMs
            val sessionEndMs = activeSegments.lastOrNull()?.endEpochMillis
                ?.coerceAtLeast(sessionStartMs + 1000L)
                ?: endMs
            val startTime = Instant.ofEpochMilli(sessionStartMs)
            val endTime = Instant.ofEpochMilli(sessionEndMs)
            val startZoneOffset = zoneRules.getOffset(startTime)
            val endZoneOffset = zoneRules.getOffset(endTime)
            val totalActiveMs = activeSegments.sumOf { it.durationMillis }
            val pausedDurationSec = (((sessionEndMs - sessionStartMs) - totalActiveMs) / 1000L)
                .coerceAtLeast(0L)

            // Clean up any prior single-record or _segN interval/series records for this workout ID
            // so switching between continuous and multi-segment paused exports never leaves orphans.
            deleteOwnIntervalAndSeriesRecords(client, granted, normalized.id)

            val recordsToWrite = mutableListOf<Record>()

            // 1. ExerciseSessionRecord (Samsung Health compatible: omits EXERCISE_SEGMENT_TYPE_PAUSE
            //    and mismatched segment types which Samsung Health's HC importer rejects; pause
            //    windows are respected cleanly via disjoint per-segment interval/series records and
            //    documented in session notes).
            if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted) {
                val exerciseType = if (normalized.terrain == TerrainType.PAVED_ROAD) {
                    ExerciseSessionRecord.EXERCISE_TYPE_WALKING
                } else {
                    ExerciseSessionRecord.EXERCISE_TYPE_HIKING
                }

                val exerciseRoute = if (HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in granted) {
                    buildExerciseRoute(sortedSamples, sessionStartMs, sessionEndMs)
                } else {
                    null
                }

                val laps = buildExerciseLaps(normalized, sortedSamples, sessionStartMs, sessionEndMs)
                val notes = buildWorkoutNotes(normalized, pausedDurationSec)

                recordsToWrite.add(
                    ExerciseSessionRecord(
                        startTime = startTime,
                        startZoneOffset = startZoneOffset,
                        endTime = endTime,
                        endZoneOffset = endZoneOffset,
                        exerciseType = exerciseType,
                        title = "Ruck (${normalized.packWeightKg.roundToInt()} kg • ${normalized.terrain.displayName})",
                        notes = notes,
                        segments = emptyList(),
                        laps = laps,
                        exerciseRoute = exerciseRoute,
                        metadata = activeMetadata("dfg_session_${normalized.id}"),
                    ),
                )
            }

            fun segmentClientId(prefix: String, index: Int, totalCount: Int): String =
                if (totalCount <= 1) "${prefix}_${normalized.id}" else "${prefix}_${normalized.id}_seg$index"

            // 2. Distance & Elevation (strictly per active segment — zero records span a pause)
            if (normalized.distanceMeters > 0.0 &&
                HealthPermission.getWritePermission(DistanceRecord::class) in granted
            ) {
                val distSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
                    activeSegments = activeSegments,
                    totalValue = normalized.distanceMeters,
                    sortedSamples = sortedSamples,
                ) { it.distanceSoFarMeters }
                distSlices.forEachIndexed { idx, slice ->
                    val sStart = Instant.ofEpochMilli(slice.interval.startEpochMillis)
                    val sEnd = Instant.ofEpochMilli(slice.interval.endEpochMillis)
                    recordsToWrite.add(
                        DistanceRecord(
                            startTime = sStart,
                            startZoneOffset = zoneRules.getOffset(sStart),
                            endTime = sEnd,
                            endZoneOffset = zoneRules.getOffset(sEnd),
                            distance = Length.meters(slice.value),
                            metadata = activeMetadata(segmentClientId("dfg_dist", idx, distSlices.size)),
                        ),
                    )
                }
            }

            if (normalized.totalElevationGainMeters > 0.0 &&
                HealthPermission.getWritePermission(ElevationGainedRecord::class) in granted
            ) {
                val elevSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
                    activeSegments = activeSegments,
                    totalValue = normalized.totalElevationGainMeters,
                    sortedSamples = sortedSamples,
                ) { it.elevationGainSoFarMeters }
                elevSlices.forEachIndexed { idx, slice ->
                    val sStart = Instant.ofEpochMilli(slice.interval.startEpochMillis)
                    val sEnd = Instant.ofEpochMilli(slice.interval.endEpochMillis)
                    recordsToWrite.add(
                        ElevationGainedRecord(
                            startTime = sStart,
                            startZoneOffset = zoneRules.getOffset(sStart),
                            endTime = sEnd,
                            endZoneOffset = zoneRules.getOffset(sEnd),
                            elevation = Length.meters(slice.value),
                            metadata = activeMetadata(segmentClientId("dfg_elev", idx, elevSlices.size)),
                        ),
                    )
                }
            }

            // 3. Total & Active Calories (cleanly separated via resting RMR and sliced per active segment)
            if (normalized.caloriesPandolf > 0.0) {
                val breakdown = PandolfCalculator.splitActiveAndTotalCalories(
                    totalCaloriesKcal = normalized.caloriesPandolf,
                    bodyWeightKg = normalized.bodyWeightKg,
                    durationSeconds = normalized.durationSeconds,
                    metCalibration = metCalibration,
                )
                val totalKcal = normalized.extraMetric(MetricKeys.TOTAL_CALORIES_KCAL)
                    ?.takeIf { it > 0.0 }
                    ?: breakdown.totalKcal
                val activeKcal = normalized.extraMetric(MetricKeys.ACTIVE_CALORIES_KCAL)
                    ?.takeIf { it > 0.0 }
                    ?: breakdown.activeKcal.takeIf { it > 0.0 }
                    ?: totalKcal

                if (totalKcal > 0.0 &&
                    HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class) in granted
                ) {
                    val totSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
                        activeSegments = activeSegments,
                        totalValue = totalKcal,
                        sortedSamples = sortedSamples,
                    ) { it.caloriesPandolfSoFar }
                    totSlices.forEachIndexed { idx, slice ->
                        val sStart = Instant.ofEpochMilli(slice.interval.startEpochMillis)
                        val sEnd = Instant.ofEpochMilli(slice.interval.endEpochMillis)
                        recordsToWrite.add(
                            TotalCaloriesBurnedRecord(
                                startTime = sStart,
                                startZoneOffset = zoneRules.getOffset(sStart),
                                endTime = sEnd,
                                endZoneOffset = zoneRules.getOffset(sEnd),
                                energy = Energy.kilocalories(slice.value),
                                metadata = activeMetadata(segmentClientId("dfg_totkcal", idx, totSlices.size)),
                            ),
                        )
                    }
                }

                if (activeKcal > 0.0 &&
                    HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class) in granted
                ) {
                    val actSlices = HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments(
                        activeSegments = activeSegments,
                        totalValue = activeKcal,
                        sortedSamples = sortedSamples,
                    ) { it.caloriesPandolfSoFar }
                    actSlices.forEachIndexed { idx, slice ->
                        val sStart = Instant.ofEpochMilli(slice.interval.startEpochMillis)
                        val sEnd = Instant.ofEpochMilli(slice.interval.endEpochMillis)
                        recordsToWrite.add(
                            ActiveCaloriesBurnedRecord(
                                startTime = sStart,
                                startZoneOffset = zoneRules.getOffset(sStart),
                                endTime = sEnd,
                                endZoneOffset = zoneRules.getOffset(sEnd),
                                energy = Energy.kilocalories(slice.value),
                                metadata = activeMetadata(segmentClientId("dfg_kcal", idx, actSlices.size)),
                            ),
                        )
                    }
                }
            }

            // 4. Speed series (split per active segment so no SpeedRecord spans across a pause)
            if (HealthPermission.getWritePermission(SpeedRecord::class) in granted) {
                val perSegSpeed = activeSegments.mapNotNull { seg ->
                    val segSamples = sortedSamples.filter {
                        it.timestampEpochMillis in seg.startEpochMillis..seg.endEpochMillis
                    }
                    buildSpeedSamples(segSamples).takeIf { it.isNotEmpty() }
                }
                perSegSpeed.forEachIndexed { idx, speedSamples ->
                    val recStart = speedSamples.first().time
                    val recEnd = speedSamples.last().time.let {
                        if (it.isAfter(recStart)) it else recStart.plusMillis(1000L)
                    }
                    recordsToWrite.add(
                        SpeedRecord(
                            startTime = recStart,
                            startZoneOffset = zoneRules.getOffset(recStart),
                            endTime = recEnd,
                            endZoneOffset = zoneRules.getOffset(recEnd),
                            samples = speedSamples,
                            metadata = activeMetadata(segmentClientId("dfg_speed", idx, perSegSpeed.size)),
                        ),
                    )
                }
            }

            // 5. Power series (Pandolf metabolic Watts, split per active segment)
            if (HealthPermission.getWritePermission(PowerRecord::class) in granted) {
                val perSegPower = activeSegments.mapNotNull { seg ->
                    val segSamples = sortedSamples.filter {
                        it.timestampEpochMillis in seg.startEpochMillis..seg.endEpochMillis
                    }
                    buildPowerSamples(normalized, segSamples, metCalibration).takeIf { it.isNotEmpty() }
                }
                perSegPower.forEachIndexed { idx, powerSamples ->
                    val recStart = powerSamples.first().time
                    val recEnd = powerSamples.last().time.let {
                        if (it.isAfter(recStart)) it else recStart.plusMillis(1000L)
                    }
                    recordsToWrite.add(
                        PowerRecord(
                            startTime = recStart,
                            startZoneOffset = zoneRules.getOffset(recStart),
                            endTime = recEnd,
                            endZoneOffset = zoneRules.getOffset(recEnd),
                            samples = powerSamples,
                            metadata = activeMetadata(segmentClientId("dfg_power", idx, perSegPower.size)),
                        ),
                    )
                }
            }

            // 6. Overlap-free Steps & StepsCadence records
            // Requires BOTH WRITE_STEPS and READ_STEPS so we always verify existing Health Connect
            // windows before writing and never create overlapping step or cadence data.
            val canWriteStepsSafely =
                HealthPermission.getWritePermission(StepsRecord::class) in granted &&
                    HealthPermission.getReadPermission(StepsRecord::class) in granted
            if (canWriteStepsSafely) {
                appendNonOverlappingStepAndCadenceRecords(
                    context = context,
                    client = client,
                    workout = normalized,
                    sortedSamples = sortedSamples,
                    startTime = startTime,
                    endTime = endTime,
                    zoneRules = zoneRules,
                    occupiedStepIntervalsExtra = occupiedStepIntervalsExtra,
                    occupiedCadenceIntervalsExtra = occupiedCadenceIntervalsExtra,
                    recordsOut = recordsToWrite,
                )
            }

            // 7. Strictly HR-gated HeartRateRecord (split per active segment) & Vo2MaxRecord
            val hrSamples = sortedSamples.filter { it.heartRate > 0 }
            if (hrSamples.isNotEmpty()) {
                if (HealthPermission.getWritePermission(HeartRateRecord::class) in granted) {
                    val perSegHr = activeSegments.mapNotNull { seg ->
                        val segHr = hrSamples.filter {
                            it.timestampEpochMillis in seg.startEpochMillis..seg.endEpochMillis
                        }
                        deduplicateMonotonic(segHr) { it.timestampEpochMillis }.map { sample ->
                            HeartRateRecord.Sample(
                                time = Instant.ofEpochMilli(sample.timestampEpochMillis),
                                beatsPerMinute = sample.heartRate.toLong().coerceIn(1L, 300L),
                            )
                        }.takeIf { it.isNotEmpty() }
                    }
                    perSegHr.forEachIndexed { idx, monotonicHr ->
                        val hrStart = monotonicHr.first().time
                        val hrEnd = monotonicHr.last().time.let {
                            if (it.isAfter(hrStart)) it else hrStart.plusMillis(1000L)
                        }
                        recordsToWrite.add(
                            HeartRateRecord(
                                startTime = hrStart,
                                startZoneOffset = zoneRules.getOffset(hrStart),
                                endTime = hrEnd,
                                endZoneOffset = zoneRules.getOffset(hrEnd),
                                samples = monotonicHr,
                                metadata = activeMetadata(segmentClientId("dfg_hr", idx, perSegHr.size)),
                            ),
                        )
                    }
                }

                if (HealthPermission.getWritePermission(Vo2MaxRecord::class) in granted) {
                    val workoutRhr = normalized.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()
                        ?: restingHeartRateBpm
                        ?: Vo2MaxCalculator.DEFAULT_RESTING_HR
                    val vo2 = normalized.estimatedVo2Max.takeIf { it in 20.0..85.0 }
                        ?: Vo2MaxCalculator.estimateFromWorkout(
                            workout = normalized,
                            restingHeartRate = workoutRhr,
                        ).takeIf { it in 20.0..85.0 }
                    if (vo2 != null) {
                        recordsToWrite.add(
                            Vo2MaxRecord(
                                time = endTime,
                                zoneOffset = endZoneOffset,
                                vo2MillilitersPerMinuteKilogram = vo2,
                                measurementMethod = Vo2MaxRecord.MEASUREMENT_METHOD_HEART_RATE_RATIO,
                                metadata = activeMetadata("dfg_vo2_${normalized.id}"),
                            ),
                        )
                    }
                }
            }

            if (recordsToWrite.isEmpty()) return false
            client.insertRecords(recordsToWrite)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Automatic post-workout export helper used by [PhoneRuckTrackingService] and
     * [WearWorkoutSyncManager].
     *
     * - Checks Room for any overlapping local workouts (e.g., simultaneous Phone + Watch ruck).
     * - Holds back unusually short rucks (< 2 min or < 100 m) and clusters with pack-weight or
     *   terrain conflicts instead of sending without user approval, persisting the held badge
     *   state in Room so the user is clearly notified.
     * - When safe, automatically merges overlapping workouts into a single union export,
     *   surgically deletes any previously exported individual duplicate records for absorbed IDs,
     *   and persists `SENT` / `SENT_MERGED` status on every workout in the cluster.
     */
    suspend fun autoExportWorkoutWithOverlapGuard(
        context: Context,
        targetWorkout: Workout,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        restingHeartRateBpm: Int? = null,
        userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
    ): HealthConnectWorkoutSyncResult {
        if (!isAvailable(context)) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Health Connect is not available.")
        }
        val state = getConnectionState(context)
        if (!state.canWriteWorkouts) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Workout write permission not granted.")
        }

        if (TestRuckDataGenerator.isTestWorkoutId(targetWorkout.id)) {
            return HealthConnectWorkoutSyncResult(skippedCount = 1)
        }
        val allLocalWorkouts = loadAllLocalWorkouts(context)
            .filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
        val cluster = WorkoutUnionMerger.findClusterForWorkout(targetWorkout, allLocalWorkouts)
        val nowMs = System.currentTimeMillis()
        val updatedStates = linkedMapOf<String, HealthConnectSyncBadgeState>()

        if (cluster.conflict.hasConflict) {
            cluster.workouts.forEach { updatedStates[it.id] = HealthConnectSyncBadgeState.HELD_CONFLICT }
            persistSyncStatesToDb(context, updatedStates, nowMs)
            return HealthConnectWorkoutSyncResult(
                skippedCount = cluster.workouts.size,
                conflictClusters = listOf(cluster),
                updatedWorkoutStates = updatedStates,
                syncedAtMillis = nowMs,
            )
        }

        if (cluster.isUnusuallyShort) {
            cluster.workouts.forEach { updatedStates[it.id] = HealthConnectSyncBadgeState.HELD_SHORT }
            persistSyncStatesToDb(context, updatedStates, nowMs)
            return HealthConnectWorkoutSyncResult(
                skippedCount = cluster.workouts.size,
                heldShortClusters = listOf(cluster),
                updatedWorkoutStates = updatedStates,
                syncedAtMillis = nowMs,
            )
        }

        val ok = exportClusterToHealthConnectInternal(
            context = context,
            cluster = cluster,
            override = null,
            metCalibration = metCalibration,
            restingHeartRateBpm = restingHeartRateBpm,
            userAgeYears = userAgeYears,
            occupiedStepIntervalsExtra = mutableListOf(),
            occupiedCadenceIntervalsExtra = mutableListOf(),
        )
        if (ok) {
            val badge = if (cluster.isOverlappingGroup) {
                HealthConnectSyncBadgeState.SENT_MERGED
            } else {
                HealthConnectSyncBadgeState.SENT
            }
            cluster.workouts.forEach { updatedStates[it.id] = badge }
            persistSyncStatesToDb(context, updatedStates, nowMs)
            return HealthConnectWorkoutSyncResult(
                syncedCount = 1,
                mergedClusterCount = if (cluster.isOverlappingGroup) 1 else 0,
                updatedWorkoutStates = updatedStates,
                syncedAtMillis = nowMs,
            )
        }
        return HealthConnectWorkoutSyncResult(failedCount = 1, syncedAtMillis = nowMs)
    }

    /**
     * Explicitly exports a user-approved cluster (e.g., after rectifying a pack-weight / terrain
     * conflict or confirming a short ruck / manual send) and updates Room sync status badges.
     */
    suspend fun exportApprovedClusterToHealthConnect(
        context: Context,
        cluster: OverlapCluster,
        override: WorkoutMergeOverride? = null,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        restingHeartRateBpm: Int? = null,
        userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
    ): Boolean {
        if (!isAvailable(context)) return false
        val state = getConnectionState(context)
        if (!state.canWriteWorkouts) return false

        val ok = exportClusterToHealthConnectInternal(
            context = context,
            cluster = cluster,
            override = override,
            metCalibration = metCalibration,
            restingHeartRateBpm = restingHeartRateBpm,
            userAgeYears = userAgeYears,
            occupiedStepIntervalsExtra = mutableListOf(),
            occupiedCadenceIntervalsExtra = mutableListOf(),
        )
        if (ok) {
            val nowMs = System.currentTimeMillis()
            val badge = if (cluster.isOverlappingGroup) {
                HealthConnectSyncBadgeState.SENT_MERGED
            } else {
                HealthConnectSyncBadgeState.SENT
            }
            val states = cluster.workouts.associate { it.id to badge }
            persistSyncStatesToDb(context, states, nowMs)
        }
        return ok
    }

    /**
     * Batch-exports workouts to Health Connect with automatic overlap deduplication (union merge
     * for overlapping Phone+Watch recordings), surgical cleanup of absorbed duplicate records,
     * and safety guardrails holding back unusually short rucks or pack-weight/terrain conflicts
     * until explicitly approved/rectified by the user.
     */
    suspend fun syncWorkoutsToHealthConnect(
        context: Context,
        workouts: List<Workout>,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        restingHeartRateBpm: Int? = null,
        userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
        overridesByPrimaryId: Map<String, WorkoutMergeOverride> = emptyMap(),
        approvedShortClusterPrimaryIds: Set<String> = emptySet(),
    ): HealthConnectWorkoutSyncResult {
        if (!isAvailable(context)) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Health Connect is not available on this device.")
        }
        val state = getConnectionState(context)
        if (!state.canWriteWorkouts) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Grant Health Connect workout write permissions first.")
        }

        val realWorkouts = workouts.filter { !TestRuckDataGenerator.isTestWorkoutId(it.id) }
        val clusters = WorkoutUnionMerger.clusterOverlappingWorkouts(realWorkouts)
        var synced = 0
        var mergedCount = 0
        var skipped = 0
        var failed = 0
        val heldShort = mutableListOf<OverlapCluster>()
        val conflicts = mutableListOf<OverlapCluster>()
        val updatedStates = linkedMapOf<String, HealthConnectSyncBadgeState>()
        val batchStepIntervals = mutableListOf<TimeIntervalMillis>()
        val batchCadenceIntervals = mutableListOf<TimeIntervalMillis>()
        val nowMs = System.currentTimeMillis()

        for (cluster in clusters) {
            val override = overridesByPrimaryId[cluster.primaryId]
            if (cluster.conflict.hasConflict && override == null) {
                conflicts.add(cluster)
                skipped += cluster.workouts.size
                cluster.workouts.forEach { updatedStates[it.id] = HealthConnectSyncBadgeState.HELD_CONFLICT }
                continue
            }
            if (cluster.isUnusuallyShort && cluster.primaryId !in approvedShortClusterPrimaryIds) {
                heldShort.add(cluster)
                skipped += cluster.workouts.size
                cluster.workouts.forEach { updatedStates[it.id] = HealthConnectSyncBadgeState.HELD_SHORT }
                continue
            }

            val ok = exportClusterToHealthConnectInternal(
                context = context,
                cluster = cluster,
                override = override,
                metCalibration = metCalibration,
                restingHeartRateBpm = restingHeartRateBpm,
                userAgeYears = userAgeYears,
                occupiedStepIntervalsExtra = batchStepIntervals,
                occupiedCadenceIntervalsExtra = batchCadenceIntervals,
            )
            if (ok) {
                synced++
                if (cluster.isOverlappingGroup) mergedCount++
                val badge = if (cluster.isOverlappingGroup) {
                    HealthConnectSyncBadgeState.SENT_MERGED
                } else {
                    HealthConnectSyncBadgeState.SENT
                }
                cluster.workouts.forEach { updatedStates[it.id] = badge }
            } else {
                failed++
            }
        }

        if (updatedStates.isNotEmpty()) {
            persistSyncStatesToDb(context, updatedStates, nowMs)
        }

        return HealthConnectWorkoutSyncResult(
            syncedCount = synced,
            mergedClusterCount = mergedCount,
            skippedCount = skipped,
            failedCount = failed,
            heldShortClusters = heldShort,
            conflictClusters = conflicts,
            updatedWorkoutStates = updatedStates,
            syncedAtMillis = nowMs,
        )
    }

    private suspend fun exportClusterToHealthConnectInternal(
        context: Context,
        cluster: OverlapCluster,
        override: WorkoutMergeOverride?,
        metCalibration: CorrectedMetCalibration,
        restingHeartRateBpm: Int?,
        userAgeYears: Int,
        occupiedStepIntervalsExtra: MutableList<TimeIntervalMillis>,
        occupiedCadenceIntervalsExtra: MutableList<TimeIntervalMillis>,
    ): Boolean {
        val exportWorkout = if (cluster.isOverlappingGroup || override != null) {
            val merged = WorkoutUnionMerger.mergeWorkouts(
                workouts = cluster.workouts,
                override = override,
                outputId = cluster.primaryId,
                metCalibration = metCalibration,
                userAgeYears = userAgeYears,
                restingHeartRateBpm = restingHeartRateBpm,
            )
            // Surgically delete any previously exported Health Connect records for absorbed
            // secondary workout IDs so Health Connect never sums duplicate calories/distance.
            if (merged.absorbedWorkoutIds.isNotEmpty()) {
                val client = HealthConnectClient.getOrCreate(context)
                val granted = client.permissionController.getGrantedPermissions()
                for (secWorkout in cluster.workouts.filter { it.id in merged.absorbedWorkoutIds }) {
                    deleteOwnWorkoutRecords(
                        client = client,
                        granted = granted,
                        workoutId = secWorkout.id,
                        startMs = secWorkout.startTimeEpochMillis,
                        endMs = secWorkout.endTimeEpochMillis,
                    )
                }
            }
            merged.mergedWorkout
        } else {
            cluster.primaryGpsWorkout
        }

        return writeWorkoutToHealthConnect(
            context = context,
            workout = exportWorkout,
            occupiedStepIntervalsExtra = occupiedStepIntervalsExtra,
            occupiedCadenceIntervalsExtra = occupiedCadenceIntervalsExtra,
            metCalibration = metCalibration,
            restingHeartRateBpm = restingHeartRateBpm,
        )
    }

    private suspend fun deleteOwnIntervalAndSeriesRecords(
        client: HealthConnectClient,
        granted: Set<String>,
        workoutId: String,
    ) {
        suspend fun deleteBaseAndSegments(recordType: KClass<out Record>, prefix: String) {
            if (HealthPermission.getWritePermission(recordType) !in granted) return
            val baseId = "${prefix}_$workoutId"
            val ids = buildList(33) {
                add(baseId)
                for (i in 0 until 32) {
                    add("${baseId}_seg$i")
                }
            }
            runCatching {
                client.deleteRecords(
                    recordType = recordType,
                    recordIdsList = emptyList(),
                    clientRecordIdsList = ids,
                )
            }
        }

        deleteBaseAndSegments(DistanceRecord::class, "dfg_dist")
        deleteBaseAndSegments(ElevationGainedRecord::class, "dfg_elev")
        deleteBaseAndSegments(TotalCaloriesBurnedRecord::class, "dfg_totkcal")
        deleteBaseAndSegments(ActiveCaloriesBurnedRecord::class, "dfg_kcal")
        deleteBaseAndSegments(SpeedRecord::class, "dfg_speed")
        deleteBaseAndSegments(PowerRecord::class, "dfg_power")
        deleteBaseAndSegments(HeartRateRecord::class, "dfg_hr")
    }

    /**
     * Deletes only THIS app's previously written Health Connect records for [workoutId] using
     * our deterministic `clientRecordId`s (including per-segment `_segN` and step/cadence chunk
     * prefixes). Never affects any other app's data.
     */
    private suspend fun deleteOwnWorkoutRecords(
        client: HealthConnectClient,
        granted: Set<String>,
        workoutId: String,
        startMs: Long,
        endMs: Long,
    ) {
        suspend fun deleteSingle(recordType: KClass<out Record>, clientRecordId: String) {
            if (HealthPermission.getWritePermission(recordType) !in granted) return
            runCatching {
                client.deleteRecords(
                    recordType = recordType,
                    recordIdsList = emptyList(),
                    clientRecordIdsList = listOf(clientRecordId),
                )
            }
        }

        deleteSingle(ExerciseSessionRecord::class, "dfg_session_$workoutId")
        deleteOwnIntervalAndSeriesRecords(client, granted, workoutId)
        deleteSingle(Vo2MaxRecord::class, "dfg_vo2_$workoutId")

        if (HealthPermission.getWritePermission(StepsRecord::class) in granted &&
            HealthPermission.getReadPermission(StepsRecord::class) in granted &&
            endMs > startMs
        ) {
            val range = TimeRangeFilter.between(
                Instant.ofEpochMilli(startMs).minusMillis(60_000L),
                Instant.ofEpochMilli(endMs).plusMillis(60_000L),
            )
            val stepPrefix = "dfg_steps_${workoutId}_"
            runCatching {
                val stepRecs = readAllPages(client, StepsRecord::class, range)
                val ownIds = stepRecs
                    .filter { it.metadata.clientRecordId?.startsWith(stepPrefix) == true }
                    .map { it.metadata.id }
                if (ownIds.isNotEmpty()) {
                    client.deleteRecords(StepsRecord::class, ownIds, emptyList())
                }
            }
            val cadPrefix = "dfg_cadence_${workoutId}_"
            runCatching {
                val cadRecs = readAllPages(client, StepsCadenceRecord::class, range)
                val ownIds = cadRecs
                    .filter { it.metadata.clientRecordId?.startsWith(cadPrefix) == true }
                    .map { it.metadata.id }
                if (ownIds.isNotEmpty()) {
                    client.deleteRecords(StepsCadenceRecord::class, ownIds, emptyList())
                }
            }
        }
    }

    private fun loadAllLocalWorkouts(context: Context): List<Workout> {
        val db = WorkoutDatabase.getDatabase(context.applicationContext)
        val gson = Gson()
        val sampleListType = object : TypeToken<List<RuckSample>>() {}.type
        val splitListType = object : TypeToken<List<MileSplit>>() {}.type
        return db.workoutDao().getAllWorkoutsSync().map { entity ->
            val samples: List<RuckSample> = runCatching {
                gson.fromJson<List<RuckSample>>(entity.samplesJson, sampleListType) ?: emptyList()
            }.getOrDefault(emptyList())
            val splits: List<MileSplit> = runCatching {
                gson.fromJson<List<MileSplit>>(entity.splitsJson, splitListType) ?: emptyList()
            }.getOrDefault(emptyList())
            entity.toDomainModel(samples, splits)
        }
    }

    private fun persistSyncStatesToDb(
        context: Context,
        statesById: Map<String, HealthConnectSyncBadgeState>,
        syncedAtMillis: Long,
    ) {
        if (statesById.isEmpty()) return
        val db = WorkoutDatabase.getDatabase(context.applicationContext)
        val dao = db.workoutDao()
        val gson = Gson()
        val mapType = object : TypeToken<Map<String, Double>>() {}.type
        for ((workoutId, badgeState) in statesById) {
            runCatching {
                val entity = dao.getWorkoutById(workoutId) ?: return@runCatching
                val currentMap: MutableMap<String, Double> = try {
                    if (entity.extraMetricsJson.isBlank() || entity.extraMetricsJson == "{}") {
                        linkedMapOf()
                    } else {
                        MetricKeys.sanitize(gson.fromJson(entity.extraMetricsJson, mapType)).toMutableMap()
                    }
                } catch (_: Exception) {
                    linkedMapOf()
                }
                val code = when (badgeState) {
                    HealthConnectSyncBadgeState.NOT_SENT -> MetricKeys.HC_STATE_NOT_SENT
                    HealthConnectSyncBadgeState.SENT -> MetricKeys.HC_STATE_SENT
                    HealthConnectSyncBadgeState.SENT_MERGED -> MetricKeys.HC_STATE_SENT_MERGED
                    HealthConnectSyncBadgeState.HELD_SHORT -> MetricKeys.HC_STATE_HELD_SHORT
                    HealthConnectSyncBadgeState.HELD_CONFLICT -> MetricKeys.HC_STATE_HELD_CONFLICT
                }
                currentMap[MetricKeys.HEALTH_CONNECT_SYNC_STATE] = code
                if (badgeState == HealthConnectSyncBadgeState.SENT ||
                    badgeState == HealthConnectSyncBadgeState.SENT_MERGED
                ) {
                    currentMap[MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS] = syncedAtMillis.toDouble()
                }
                dao.updateExtraMetricsJson(workoutId, gson.toJson(currentMap))
            }
        }
    }

    /**
     * Writes a body composition snapshot (height, weight, body fat %, and lean/muscle mass)
     * to Health Connect for any fields that are non-null and permitted.
     */
    suspend fun writeBodyCompositionToHealthConnect(
        context: Context,
        sample: BodyCompositionSample,
    ): Boolean {
        if (!isAvailable(context)) return false
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val time = Instant.ofEpochMilli(sample.timestampEpochMillis)
            val zoneOffset = ZoneId.systemDefault().rules.getOffset(time)
            val records = mutableListOf<Record>()

            val heightCm = sample.heightCm?.takeIf { it in 50.0..280.0 }
            if (heightCm != null && HealthPermission.getWritePermission(HeightRecord::class) in granted) {
                records.add(
                    HeightRecord(
                        time = time,
                        zoneOffset = zoneOffset,
                        height = Length.meters(heightCm / 100.0),
                        metadata = manualMetadata("dfg_height_${sample.id}"),
                    ),
                )
            }

            val weightKg = sample.weightKg?.takeIf { it in 20.0..350.0 }
            if (weightKg != null && HealthPermission.getWritePermission(WeightRecord::class) in granted) {
                records.add(
                    WeightRecord(
                        time = time,
                        zoneOffset = zoneOffset,
                        weight = Mass.kilograms(weightKg),
                        metadata = manualMetadata("dfg_weight_${sample.id}"),
                    ),
                )
            }

            val bodyFatPct = sample.bodyFatPercent?.takeIf { it in 1.0..80.0 }
            if (bodyFatPct != null && HealthPermission.getWritePermission(BodyFatRecord::class) in granted) {
                records.add(
                    BodyFatRecord(
                        time = time,
                        zoneOffset = zoneOffset,
                        percentage = Percentage(bodyFatPct),
                        metadata = manualMetadata("dfg_bf_${sample.id}"),
                    ),
                )
            }

            val leanKg = sample.leanBodyMassKg?.takeIf { it > 0.0 }
                ?: run {
                    val pct = sample.muscleMassPercent?.takeIf { it in 5.0..95.0 }
                    if (pct != null && weightKg != null) weightKg * (pct / 100.0) else null
                }
            if (leanKg != null && HealthPermission.getWritePermission(LeanBodyMassRecord::class) in granted) {
                records.add(
                    LeanBodyMassRecord(
                        time = time,
                        zoneOffset = zoneOffset,
                        mass = Mass.kilograms(leanKg),
                        metadata = manualMetadata("dfg_lean_${sample.id}"),
                    ),
                )
            }

            if (records.isEmpty()) return false
            client.insertRecords(records)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads Height, Weight, Body Fat %, Lean Body Mass, and Resting Heart Rate records from Health
     * Connect, merging body composition into unified [BodyCompositionSample] snapshots and returning
     * the latest Resting Heart Rate (bpm) for VO2 Max / Karvonen HR zone / recovery calibration.
     */
    suspend fun readBodyCompositionFromHealthConnect(
        context: Context,
        fallbackWeightKg: Double? = null,
        lookbackDays: Long = 365L * 5L,
    ): HealthConnectBodySyncResult {
        if (!isAvailable(context)) {
            return HealthConnectBodySyncResult(errorMessage = "Health Connect is not available on this device.")
        }

        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (BODY_READ_PERMISSIONS.none { it in granted }) {
                return HealthConnectBodySyncResult(
                    errorMessage = "Grant Health Connect Height, Weight, Body Fat, Lean Body Mass, or Resting HR read permissions first.",
                )
            }

            val now = Instant.now()
            val hasHistoryPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            val effectiveLookbackDays = if (hasHistoryPermission) lookbackDays else minOf(lookbackDays, 30L)
            val start = now.minus(effectiveLookbackDays, ChronoUnit.DAYS)
            val timeRange = TimeRangeFilter.between(start, now)

            val heights = if (HealthPermission.getReadPermission(HeightRecord::class) in granted) {
                readAllPages(client, HeightRecord::class, timeRange).map { record ->
                    TimestampedValue(record.time.toEpochMilli(), record.height.inMeters * 100.0)
                }
            } else {
                emptyList()
            }

            val weights = if (HealthPermission.getReadPermission(WeightRecord::class) in granted) {
                readAllPages(client, WeightRecord::class, timeRange).map { record ->
                    TimestampedValue(record.time.toEpochMilli(), record.weight.inKilograms)
                }
            } else {
                emptyList()
            }

            val bodyFats = if (HealthPermission.getReadPermission(BodyFatRecord::class) in granted) {
                readAllPages(client, BodyFatRecord::class, timeRange).map { record ->
                    TimestampedValue(record.time.toEpochMilli(), record.percentage.value)
                }
            } else {
                emptyList()
            }

            val leanMasses = if (HealthPermission.getReadPermission(LeanBodyMassRecord::class) in granted) {
                readAllPages(client, LeanBodyMassRecord::class, timeRange).map { record ->
                    TimestampedValue(record.time.toEpochMilli(), record.mass.inKilograms)
                }
            } else {
                emptyList()
            }

            val restingHeartRates = if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted) {
                readAllPages(client, RestingHeartRateRecord::class, timeRange)
                    .filter { it.beatsPerMinute in 35L..110L }
            } else {
                emptyList()
            }

            val mergedSamples = BodyCompositionMerger.mergeMeasurements(
                heightsCm = heights,
                weightsKg = weights,
                bodyFatPercents = bodyFats,
                leanBodyMassesKg = leanMasses,
                fallbackWeightKg = fallbackWeightKg,
                source = BodyCompositionSample.SOURCE_HEALTH_CONNECT,
            )

            val latestHeight = heights.maxByOrNull { it.timestampEpochMillis }?.value
            val latestWeight = weights.maxByOrNull { it.timestampEpochMillis }?.value
            val latestBodyFat = bodyFats.maxByOrNull { it.timestampEpochMillis }?.value
            val latestMusclePct = mergedSamples
                .filter { it.effectiveMuscleMassPercent() != null }
                .maxByOrNull { it.timestampEpochMillis }
                ?.effectiveMuscleMassPercent()
            val latestRhrRecord = restingHeartRates.maxByOrNull { it.time.toEpochMilli() }

            HealthConnectBodySyncResult(
                samples = mergedSamples,
                latestHeightCm = latestHeight,
                latestWeightKg = latestWeight,
                latestBodyFatPercent = latestBodyFat,
                latestMuscleMassPercent = latestMusclePct,
                latestRestingHeartRateBpm = latestRhrRecord?.beatsPerMinute?.toInt(),
                latestRestingHeartRateTimestampMillis = latestRhrRecord?.time?.toEpochMilli(),
                importedRecordCount = heights.size + weights.size + bodyFats.size + leanMasses.size + restingHeartRates.size,
                used30DayFallback = !hasHistoryPermission && lookbackDays > 30L,
            )
        } catch (e: Exception) {
            HealthConnectBodySyncResult(
                errorMessage = "Health Connect sync failed: ${e.localizedMessage ?: e.javaClass.simpleName}",
            )
        }
    }

    private suspend fun appendNonOverlappingStepAndCadenceRecords(
        context: Context,
        client: HealthConnectClient,
        workout: Workout,
        sortedSamples: List<com.example.derfuchsgewaltmarsch.core.models.RuckSample>,
        startTime: Instant,
        endTime: Instant,
        zoneRules: java.time.zone.ZoneRules,
        occupiedStepIntervalsExtra: MutableList<TimeIntervalMillis>?,
        occupiedCadenceIntervalsExtra: MutableList<TimeIntervalMillis>?,
        recordsOut: MutableList<Record>,
    ) {
        val ownPackage = context.packageName
        val timeRange = TimeRangeFilter.between(startTime, endTime)
        val ownStepPrefix = "dfg_steps_${workout.id}_"
        val ownCadencePrefix = "dfg_cadence_${workout.id}_"

        // --- StepsRecord ---
        val totalSteps = workout.effectiveTotalSteps()
        if (totalSteps > 0L) {
            val existingSteps = runCatching {
                readAllPages(client, StepsRecord::class, timeRange)
            }.getOrNull()

            // Only write if overlap verification succeeded so we never blindly duplicate steps.
            if (existingSteps != null) {
                val ownOldStepRecordIds = mutableListOf<String>()
                val occupiedStepWindows = mutableListOf<TimeIntervalMillis>()
                occupiedStepIntervalsExtra?.let { occupiedStepWindows.addAll(it) }

                for (existing in existingSteps) {
                    val isSameWorkout = existing.metadata.dataOrigin.packageName == ownPackage &&
                        existing.metadata.clientRecordId?.startsWith(ownStepPrefix) == true
                    if (isSameWorkout) {
                        ownOldStepRecordIds.add(existing.metadata.id)
                    } else {
                        occupiedStepWindows.add(
                            TimeIntervalMillis(
                                startEpochMillis = existing.startTime.toEpochMilli(),
                                endEpochMillis = existing.endTime.toEpochMilli(),
                            ),
                        )
                    }
                }

                if (ownOldStepRecordIds.isNotEmpty()) {
                    runCatching {
                        client.deleteRecords(
                            recordType = StepsRecord::class,
                            recordIdsList = ownOldStepRecordIds,
                            clientRecordIdsList = emptyList(),
                        )
                    }
                }

                val buckets = HealthConnectOverlapResolver.buildNonOverlappingStepBuckets(
                    workoutStartMs = workout.startTimeEpochMillis,
                    workoutEndMs = workout.endTimeEpochMillis,
                    totalSteps = totalSteps,
                    samples = sortedSamples,
                    occupiedIntervals = occupiedStepWindows,
                )

                buckets.forEachIndexed { index, bucket ->
                    val bStart = Instant.ofEpochMilli(bucket.startEpochMillis)
                    val bEnd = Instant.ofEpochMilli(bucket.endEpochMillis)
                    if (bEnd.isAfter(bStart) && bucket.stepCount > 0L) {
                        recordsOut.add(
                            StepsRecord(
                                startTime = bStart,
                                startZoneOffset = zoneRules.getOffset(bStart),
                                endTime = bEnd,
                                endZoneOffset = zoneRules.getOffset(bEnd),
                                count = bucket.stepCount,
                                metadata = activeMetadata("$ownStepPrefix$index"),
                            ),
                        )
                        occupiedStepIntervalsExtra?.add(
                            TimeIntervalMillis(bucket.startEpochMillis, bucket.endEpochMillis),
                        )
                    }
                }
            }
        }

        // --- StepsCadenceRecord ---
        if (sortedSamples.any { it.cadenceSpm > 0.0 }) {
            val existingCadence = runCatching {
                readAllPages(client, StepsCadenceRecord::class, timeRange)
            }.getOrNull()

            if (existingCadence != null) {
                val ownOldCadenceRecordIds = mutableListOf<String>()
                val occupiedCadenceWindows = mutableListOf<TimeIntervalMillis>()
                occupiedCadenceIntervalsExtra?.let { occupiedCadenceWindows.addAll(it) }

                for (existing in existingCadence) {
                    val isSameWorkout = existing.metadata.dataOrigin.packageName == ownPackage &&
                        existing.metadata.clientRecordId?.startsWith(ownCadencePrefix) == true
                    if (isSameWorkout) {
                        ownOldCadenceRecordIds.add(existing.metadata.id)
                    } else {
                        occupiedCadenceWindows.add(
                            TimeIntervalMillis(
                                startEpochMillis = existing.startTime.toEpochMilli(),
                                endEpochMillis = existing.endTime.toEpochMilli(),
                            ),
                        )
                    }
                }

                if (ownOldCadenceRecordIds.isNotEmpty()) {
                    runCatching {
                        client.deleteRecords(
                            recordType = StepsCadenceRecord::class,
                            recordIdsList = ownOldCadenceRecordIds,
                            clientRecordIdsList = emptyList(),
                        )
                    }
                }

                val filteredPoints = HealthConnectOverlapResolver.buildNonOverlappingCadencePoints(
                    workoutStartMs = workout.startTimeEpochMillis,
                    workoutEndMs = workout.endTimeEpochMillis,
                    samples = sortedSamples,
                    occupiedIntervals = occupiedCadenceWindows,
                )

                // Split cadence points into disjoint slices along active non-overlapping windows
                // so the StepsCadenceRecord [startTime, endTime] envelope never crosses an occupied gap.
                val activeSegments = HealthConnectOverlapResolver.buildActiveSegments(
                    workoutStartMs = workout.startTimeEpochMillis,
                    workoutEndMs = workout.endTimeEpochMillis,
                    sortedSamples = sortedSamples,
                )
                val uncoveredSlices = activeSegments.flatMap { seg ->
                    HealthConnectOverlapResolver.subtractIntervals(
                        candidate = seg,
                        occupied = occupiedCadenceWindows,
                        minSliceMillis = 1_000L,
                    )
                }

                var sliceIndex = 0
                for (slice in uncoveredSlices) {
                    val slicePoints = filteredPoints.filter {
                        it.timestampEpochMillis in slice.startEpochMillis..slice.endEpochMillis
                    }
                    if (slicePoints.isEmpty()) continue
                    val hcSamples = slicePoints.map { pt ->
                        StepsCadenceRecord.Sample(
                            time = Instant.ofEpochMilli(pt.timestampEpochMillis),
                            rate = pt.rateSpm,
                        )
                    }
                    val recStart = hcSamples.first().time
                    val recEnd = hcSamples.last().time.let {
                        val candidateEnd = if (it.isAfter(recStart)) it else recStart.plusMillis(1000L)
                        val maxEnd = Instant.ofEpochMilli(slice.endEpochMillis)
                        if (candidateEnd.isAfter(maxEnd) && maxEnd.isAfter(recStart)) maxEnd else candidateEnd
                    }
                    if (recEnd.isAfter(recStart)) {
                        recordsOut.add(
                            StepsCadenceRecord(
                                startTime = recStart,
                                startZoneOffset = zoneRules.getOffset(recStart),
                                endTime = recEnd,
                                endZoneOffset = zoneRules.getOffset(recEnd),
                                samples = hcSamples,
                                metadata = activeMetadata("$ownCadencePrefix$sliceIndex"),
                            ),
                        )
                        occupiedCadenceIntervalsExtra?.add(
                            TimeIntervalMillis(recStart.toEpochMilli(), recEnd.toEpochMilli()),
                        )
                        sliceIndex++
                    }
                }
            }
        }
    }

    private fun buildExerciseRoute(
        sortedSamples: List<com.example.derfuchsgewaltmarsch.core.models.RuckSample>,
        startMs: Long,
        endMs: Long,
    ): ExerciseRoute? {
        val validGps = deduplicateMonotonic(
            GpsLocationFilter.filterValidSamples(sortedSamples)
                .filter { it.timestampEpochMillis in startMs..endMs },
        ) { it.timestampEpochMillis }

        if (validGps.isEmpty()) return null
        val locations = validGps.map { sample ->
            ExerciseRoute.Location(
                time = Instant.ofEpochMilli(sample.timestampEpochMillis),
                latitude = sample.latitude,
                longitude = sample.longitude,
                altitude = sample.elevationMeters.takeIf { it.isFinite() && it != 0.0 }?.let { Length.meters(it) },
            )
        }
        return ExerciseRoute(route = locations)
    }

    private fun buildExerciseLaps(
        workout: Workout,
        sortedSamples: List<com.example.derfuchsgewaltmarsch.core.models.RuckSample>,
        startMs: Long,
        endMs: Long,
    ): List<ExerciseLap> {
        if (workout.splits.isEmpty() || endMs <= startMs) return emptyList()
        val sortedSplits = workout.splits.sortedBy { it.index }
        val hasSampleDist = sortedSamples.any { it.distanceSoFarMeters > 0.0 }
        val laps = mutableListOf<ExerciseLap>()
        var cursorMs = startMs
        var cumulativeDistMeters = 0.0

        for ((idx, split) in sortedSplits.withIndex()) {
            cumulativeDistMeters += split.distanceMeters.coerceAtLeast(0.0)
            val isLast = idx == sortedSplits.lastIndex
            val rawLapEndMs = if (isLast) {
                endMs
            } else if (hasSampleDist && cumulativeDistMeters > 0.0) {
                sortedSamples.firstOrNull {
                    it.timestampEpochMillis > cursorMs &&
                        it.distanceSoFarMeters >= cumulativeDistMeters - 1e-3
                }?.timestampEpochMillis
                    ?: (cursorMs + (split.durationSeconds * 1000L).coerceAtLeast(1000L))
            } else {
                cursorMs + (split.durationSeconds * 1000L).coerceAtLeast(1000L)
            }

            val lapEndMs = rawLapEndMs.coerceIn(cursorMs, endMs)
            if (lapEndMs > cursorMs) {
                laps.add(
                    ExerciseLap(
                        startTime = Instant.ofEpochMilli(cursorMs),
                        endTime = Instant.ofEpochMilli(lapEndMs),
                        length = split.distanceMeters.takeIf { it > 0.0 }?.let { Length.meters(it) },
                    ),
                )
                cursorMs = lapEndMs
            }
            if (cursorMs >= endMs) break
        }
        return laps
    }

    private fun buildSpeedSamples(
        sortedSamples: List<com.example.derfuchsgewaltmarsch.core.models.RuckSample>,
    ): List<SpeedRecord.Sample> {
        val valid = deduplicateMonotonic(
            sortedSamples.filter { it.speedMetersPerSec.isFinite() && it.speedMetersPerSec in 0.0..15.0 },
        ) { it.timestampEpochMillis }
        return valid.map { sample ->
            SpeedRecord.Sample(
                time = Instant.ofEpochMilli(sample.timestampEpochMillis),
                speed = Velocity.metersPerSecond(sample.speedMetersPerSec.coerceAtLeast(0.0)),
            )
        }
    }

    private fun buildPowerSamples(
        workout: Workout,
        sortedSamples: List<com.example.derfuchsgewaltmarsch.core.models.RuckSample>,
        metCalibration: CorrectedMetCalibration,
    ): List<PowerRecord.Sample> {
        val monotonic = deduplicateMonotonic(sortedSamples) { it.timestampEpochMillis }
        return monotonic.mapNotNull { sample ->
            val watts = if (sample.powerWatts.isFinite() && sample.powerWatts > 0.0) {
                sample.powerWatts
            } else {
                PandolfCalculator.calculateMetabolicRateWatts(
                    bodyWeightKg = workout.bodyWeightKg,
                    packWeightKg = workout.packWeightKg,
                    speedMetersPerSec = sample.speedMetersPerSec.coerceAtLeast(0.0),
                    gradePercent = sample.gradePercent,
                    terrain = workout.terrain,
                    metCalibration = metCalibration,
                )
            }
            if (!watts.isFinite() || watts <= 0.0) {
                null
            } else {
                PowerRecord.Sample(
                    time = Instant.ofEpochMilli(sample.timestampEpochMillis),
                    power = Power.watts(watts.coerceIn(1.0, 2500.0)),
                )
            }
        }
    }

    private fun buildWorkoutNotes(workout: Workout, pausedDurationSec: Long = 0L): String {
        val parts = mutableListOf<String>()
        parts.add("Pack: ${String.format(Locale.US, "%.1f", workout.packWeightKg)} kg")
        parts.add("Terrain: ${workout.terrain.displayName}")
        if (pausedDurationSec >= 10L) {
            val activeMin = workout.durationSeconds / 60L
            val activeSec = workout.durationSeconds % 60L
            val pauseMin = pausedDurationSec / 60L
            val pauseSec = pausedDurationSec % 60L
            parts.add("Active: ${activeMin}m ${activeSec}s • Paused: ${pauseMin}m ${pauseSec}s")
        }
        val steps = workout.effectiveTotalSteps()
        if (steps > 0L) parts.add("Steps: $steps")
        val cadence = workout.effectiveAvgCadenceSpm()
        if (cadence > 0.0) parts.add("Cadence: ${cadence.roundToInt()} spm")
        parts.add("Recorded with Der Fuchs Gewaltmarsch")
        return parts.joinToString(" • ")
    }

    private fun <T> deduplicateMonotonic(items: List<T>, timestampOf: (T) -> Long): List<T> {
        val result = mutableListOf<T>()
        var lastTs = Long.MIN_VALUE
        for (item in items) {
            val ts = timestampOf(item)
            if (ts > lastTs) {
                lastTs = ts
                result.add(item)
            }
        }
        return result
    }

    private fun activeMetadata(clientRecordId: String): Metadata = Metadata.activelyRecorded(
        device = Device(type = Device.TYPE_PHONE),
        clientRecordId = clientRecordId,
    )

    private fun manualMetadata(clientRecordId: String): Metadata = Metadata.manualEntry(
        clientRecordId = clientRecordId,
    )

    private suspend fun <T : Record> readAllPages(
        client: HealthConnectClient,
        recordType: KClass<T>,
        timeRangeFilter: TimeRangeFilter,
    ): List<T> {
        val results = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = timeRangeFilter,
                    ascendingOrder = true,
                    pageSize = 1000,
                    pageToken = pageToken,
                ),
            )
            results.addAll(response.records)
            pageToken = response.pageToken
        } while (!pageToken.isNullOrEmpty())
        return results
    }
}
