package com.example.derfuchsgevaltmarsch.sync

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.feature.ExperimentalFeatureAvailabilityApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionMerger
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.TimestampedValue
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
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
    val hasHistoryAccess: Boolean = false,
) {
    val isConnected: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE && (canWriteWorkouts || canReadBodyStats)

    val isFullyConnected: Boolean
        get() = availability == HealthConnectAvailability.AVAILABLE && canWriteWorkouts && canReadBodyStats
}

data class HealthConnectBodySyncResult(
    val samples: List<BodyCompositionSample> = emptyList(),
    val latestHeightCm: Double? = null,
    val latestWeightKg: Double? = null,
    val latestBodyFatPercent: Double? = null,
    val latestMuscleMassPercent: Double? = null,
    val importedRecordCount: Int = 0,
    val used30DayFallback: Boolean = false,
    val errorMessage: String? = null,
)

data class HealthConnectWorkoutSyncResult(
    val syncedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val errorMessage: String? = null,
)

object HealthConnectManager {

    private const val HEALTH_CONNECT_PROVIDER_PACKAGE = "com.google.android.apps.healthdata"

    val WORKOUT_WRITE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ElevationGainedRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
    )

    val BODY_READ_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(HeightRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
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
    @OptIn(ExperimentalFeatureAvailabilityApi::class)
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
                granted.contains(HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class))
            val canReadBodyStats = BODY_READ_PERMISSIONS.any { it in granted }
            val canWriteBodyStats = BODY_WRITE_PERMISSIONS.any { it in granted }
            val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            HealthConnectConnectionState(
                availability = availability,
                grantedPermissions = granted,
                canWriteWorkouts = canWriteWorkouts,
                canReadBodyStats = canReadBodyStats,
                canWriteBodyStats = canWriteBodyStats,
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
     * so re-sending updates rather than duplicates records. Respects strict HR gating:
     * only writes [HeartRateRecord] if positive HR samples exist AND HR write permission is granted.
     */
    suspend fun writeWorkoutToHealthConnect(context: Context, workout: Workout): Boolean {
        if (!isAvailable(context)) return false
        if (workout.endTimeEpochMillis <= workout.startTimeEpochMillis) return false

        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val startTime = Instant.ofEpochMilli(workout.startTimeEpochMillis)
            val endTime = Instant.ofEpochMilli(workout.endTimeEpochMillis)
            val startZoneOffset = ZoneId.systemDefault().rules.getOffset(startTime)
            val endZoneOffset = ZoneId.systemDefault().rules.getOffset(endTime)

            val recordsToWrite = mutableListOf<Record>()

            if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted) {
                recordsToWrite.add(
                    ExerciseSessionRecord(
                        startTime = startTime,
                        startZoneOffset = startZoneOffset,
                        endTime = endTime,
                        endZoneOffset = endZoneOffset,
                        exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
                        title = "Ruck (${workout.packWeightKg.toInt()} kg • ${workout.terrain.displayName})",
                        notes = "Recorded with Der Fuchs Gevaltmarsch",
                        metadata = Metadata(
                            clientRecordId = "dfg_session_${workout.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_ACTIVELY_RECORDED,
                        ),
                    ),
                )
            }

            if (workout.distanceMeters > 0.0 &&
                HealthPermission.getWritePermission(DistanceRecord::class) in granted
            ) {
                recordsToWrite.add(
                    DistanceRecord(
                        startTime = startTime,
                        startZoneOffset = startZoneOffset,
                        endTime = endTime,
                        endZoneOffset = endZoneOffset,
                        distance = Length.meters(workout.distanceMeters),
                        metadata = Metadata(
                            clientRecordId = "dfg_dist_${workout.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_ACTIVELY_RECORDED,
                        ),
                    ),
                )
            }

            if (workout.totalElevationGainMeters > 0.0 &&
                HealthPermission.getWritePermission(ElevationGainedRecord::class) in granted
            ) {
                recordsToWrite.add(
                    ElevationGainedRecord(
                        startTime = startTime,
                        startZoneOffset = startZoneOffset,
                        endTime = endTime,
                        endZoneOffset = endZoneOffset,
                        elevation = Length.meters(workout.totalElevationGainMeters),
                        metadata = Metadata(
                            clientRecordId = "dfg_elev_${workout.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_ACTIVELY_RECORDED,
                        ),
                    ),
                )
            }

            if (workout.caloriesPandolf > 0.0 &&
                HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class) in granted
            ) {
                recordsToWrite.add(
                    ActiveCaloriesBurnedRecord(
                        startTime = startTime,
                        startZoneOffset = startZoneOffset,
                        endTime = endTime,
                        endZoneOffset = endZoneOffset,
                        energy = Energy.kilocalories(workout.caloriesPandolf),
                        metadata = Metadata(
                            clientRecordId = "dfg_kcal_${workout.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_ACTIVELY_RECORDED,
                        ),
                    ),
                )
            }

            val hrSamples = workout.samples.filter { it.heartRate > 0 }
            if (hrSamples.isNotEmpty() &&
                HealthPermission.getWritePermission(HeartRateRecord::class) in granted
            ) {
                val samplesList = hrSamples.map { sample ->
                    HeartRateRecord.Sample(
                        time = Instant.ofEpochMilli(sample.timestampEpochMillis),
                        beatsPerMinute = sample.heartRate.toLong().coerceIn(1L, 300L),
                    )
                }
                val hrStart = Instant.ofEpochMilli(hrSamples.first().timestampEpochMillis)
                val hrEnd = Instant.ofEpochMilli(hrSamples.last().timestampEpochMillis).let {
                    if (it.isAfter(hrStart)) it else hrStart.plusMillis(1000L)
                }
                recordsToWrite.add(
                    HeartRateRecord(
                        startTime = hrStart,
                        startZoneOffset = ZoneId.systemDefault().rules.getOffset(hrStart),
                        endTime = hrEnd,
                        endZoneOffset = ZoneId.systemDefault().rules.getOffset(hrEnd),
                        samples = samplesList,
                        metadata = Metadata(
                            clientRecordId = "dfg_hr_${workout.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_ACTIVELY_RECORDED,
                        ),
                    ),
                )
            }

            if (recordsToWrite.isEmpty()) return false
            client.insertRecords(recordsToWrite)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Batch-exports workouts to Health Connect.
     */
    suspend fun syncWorkoutsToHealthConnect(
        context: Context,
        workouts: List<Workout>,
    ): HealthConnectWorkoutSyncResult {
        if (!isAvailable(context)) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Health Connect is not available on this device.")
        }
        val state = getConnectionState(context)
        if (!state.canWriteWorkouts) {
            return HealthConnectWorkoutSyncResult(errorMessage = "Grant Health Connect workout write permissions first.")
        }

        var synced = 0
        var skipped = 0
        var failed = 0
        workouts.forEach { workout ->
            if (workout.endTimeEpochMillis <= workout.startTimeEpochMillis) {
                skipped++
            } else {
                val ok = writeWorkoutToHealthConnect(context, workout)
                if (ok) synced++ else failed++
            }
        }
        return HealthConnectWorkoutSyncResult(
            syncedCount = synced,
            skippedCount = skipped,
            failedCount = failed,
        )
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
                        metadata = Metadata(
                            clientRecordId = "dfg_height_${sample.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
                        ),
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
                        metadata = Metadata(
                            clientRecordId = "dfg_weight_${sample.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
                        ),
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
                        metadata = Metadata(
                            clientRecordId = "dfg_bf_${sample.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
                        ),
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
                        metadata = Metadata(
                            clientRecordId = "dfg_lean_${sample.id}",
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY,
                        ),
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
     * Reads Height, Weight, Body Fat %, and Lean Body Mass records from Health Connect and
     * merges them into unified [BodyCompositionSample] snapshots (including derived muscle mass %).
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
                    errorMessage = "Grant Health Connect Height, Weight, Body Fat, or Lean Body Mass read permissions first.",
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

            HealthConnectBodySyncResult(
                samples = mergedSamples,
                latestHeightCm = latestHeight,
                latestWeightKg = latestWeight,
                latestBodyFatPercent = latestBodyFat,
                latestMuscleMassPercent = latestMusclePct,
                importedRecordCount = heights.size + weights.size + bodyFats.size + leanMasses.size,
                used30DayFallback = !hasHistoryPermission && lookbackDays > 30L,
            )
        } catch (e: Exception) {
            HealthConnectBodySyncResult(
                errorMessage = "Health Connect sync failed: ${e.localizedMessage ?: e.javaClass.simpleName}",
            )
        }
    }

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
