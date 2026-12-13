package com.example.derfuchsgevaltmarsch.core.calculations

import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * UI-friendly Health Connect sync status persisted in [Workout.extraMetrics] via
 * [MetricKeys.HEALTH_CONNECT_SYNC_STATE].
 */
enum class HealthConnectSyncBadgeState {
    NOT_SENT,
    SENT,
    SENT_MERGED,
    HELD_SHORT,
    HELD_CONFLICT,
}

/**
 * Describes pack weight and/or terrain conflicts across an overlapping group of workouts.
 */
data class WorkoutClusterConflict(
    val packWeightMismatch: Boolean = false,
    val terrainMismatch: Boolean = false,
    val distinctPackWeightsKg: List<Double> = emptyList(),
    val distinctTerrains: List<TerrainType> = emptyList(),
) {
    val hasConflict: Boolean
        get() = packWeightMismatch || terrainMismatch
}

/**
 * Optional user-resolved overrides when merging workouts that had mismatched pack weight or terrain.
 */
data class WorkoutMergeOverride(
    val packWeightKg: Double? = null,
    val terrain: TerrainType? = null,
)

/**
 * A connected component of local workouts whose time ranges overlap.
 * Non-overlapping workouts form single-element clusters.
 */
data class OverlapCluster(
    val workouts: List<Workout>,
    val startTimeEpochMillis: Long,
    val endTimeEpochMillis: Long,
    val primaryGpsWorkout: Workout,
    val primaryGpsSelectionReason: String,
    val conflict: WorkoutClusterConflict,
    val isUnusuallyShort: Boolean,
) {
    val isOverlappingGroup: Boolean
        get() = workouts.size >= 2

    val primaryId: String
        get() = primaryGpsWorkout.id

    val absorbedIds: List<String>
        get() = workouts.map { it.id }.filter { it != primaryId }

    /**
     * A cluster can be auto-exported to Health Connect without user confirmation only if
     * it is neither unusually short nor carrying unresolved pack-weight / terrain conflicts.
     */
    val requiresUserApprovalBeforeAutoSend: Boolean
        get() = isUnusuallyShort || conflict.hasConflict
}

/**
 * Result of combining two or more workouts into a single duplicate-free union [Workout].
 */
data class MergedWorkoutResult(
    val mergedWorkout: Workout,
    val primaryWorkoutId: String,
    val absorbedWorkoutIds: List<String>,
    val gpsSelectionReason: String,
    val hrDonorWorkoutId: String?,
    val stepDonorWorkoutId: String?,
    val hadConflict: Boolean,
)

/**
 * Display item for Workout History: either an unmerged standalone workout ([Single]) or a
 * stacked group of workouts that have been merged together ([MergedStack]).
 */
sealed interface HistoryDisplayItem {
    val stableKey: String
    val sortTimestampEpochMillis: Long

    data class Single(
        val workout: Workout,
    ) : HistoryDisplayItem {
        override val stableKey: String get() = workout.id
        override val sortTimestampEpochMillis: Long get() = workout.startTimeEpochMillis
    }

    data class MergedStack(
        val groupKey: String,
        val summaryWorkout: Workout,
        val memberWorkouts: List<Workout>,
        val memberRoleLabels: Map<String, String>,
        val syncBadgeState: HealthConnectSyncBadgeState,
        val isManualMergeGroup: Boolean,
    ) : HistoryDisplayItem {
        override val stableKey: String get() = "stack_$groupKey"
        override val sortTimestampEpochMillis: Long
            get() = memberWorkouts.maxOfOrNull { it.startTimeEpochMillis }
                ?: summaryWorkout.startTimeEpochMillis
    }
}

/**
 * Pure JVM overlap clustering, conflict detection, FOM-aware GPS selection, and union-merge
 * engine used both for automatic overlap deduplication on Health Connect export and for the
 * manual "Merge with another" History workflow.
 */
object WorkoutUnionMerger {
    const val MIN_AUTO_SEND_DURATION_SECONDS: Long = 120L
    const val MIN_AUTO_SEND_DISTANCE_METERS: Double = 100.0
    const val PACK_WEIGHT_CONFLICT_TOLERANCE_KG: Double = 0.25
    private const val HR_MATCH_WINDOW_MS: Long = 5_000L
    private const val STEP_MATCH_WINDOW_MS: Long = 5_000L

    fun resolveSyncBadgeState(workout: Workout): HealthConnectSyncBadgeState {
        val code = workout.extraMetric(MetricKeys.HEALTH_CONNECT_SYNC_STATE)
        return when (code?.roundToInt()) {
            1 -> HealthConnectSyncBadgeState.SENT
            2 -> HealthConnectSyncBadgeState.SENT_MERGED
            3 -> HealthConnectSyncBadgeState.HELD_SHORT
            4 -> HealthConnectSyncBadgeState.HELD_CONFLICT
            else -> {
                val syncedAt = workout.extraMetric(MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS)
                if (syncedAt != null && syncedAt > 0.0) {
                    HealthConnectSyncBadgeState.SENT
                } else {
                    HealthConnectSyncBadgeState.NOT_SENT
                }
            }
        }
    }

    fun markWorkoutSyncState(
        workout: Workout,
        state: HealthConnectSyncBadgeState,
        syncedAtMillis: Long? = null,
    ): Workout {
        val stateCode = when (state) {
            HealthConnectSyncBadgeState.NOT_SENT -> MetricKeys.HC_STATE_NOT_SENT
            HealthConnectSyncBadgeState.SENT -> MetricKeys.HC_STATE_SENT
            HealthConnectSyncBadgeState.SENT_MERGED -> MetricKeys.HC_STATE_SENT_MERGED
            HealthConnectSyncBadgeState.HELD_SHORT -> MetricKeys.HC_STATE_HELD_SHORT
            HealthConnectSyncBadgeState.HELD_CONFLICT -> MetricKeys.HC_STATE_HELD_CONFLICT
        }
        var updated = workout.normalized().withExtraMetric(MetricKeys.HEALTH_CONNECT_SYNC_STATE, stateCode)
        if (syncedAtMillis != null && syncedAtMillis > 0L &&
            (state == HealthConnectSyncBadgeState.SENT || state == HealthConnectSyncBadgeState.SENT_MERGED)
        ) {
            updated = updated.withExtraMetric(MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS, syncedAtMillis.toDouble())
        }
        return updated
    }

    fun isUnusuallyShort(workout: Workout): Boolean {
        val dur = workout.durationSeconds.coerceAtLeast(
            ((workout.endTimeEpochMillis - workout.startTimeEpochMillis) / 1000L).coerceAtLeast(0L),
        )
        return dur < MIN_AUTO_SEND_DURATION_SECONDS || workout.distanceMeters < MIN_AUTO_SEND_DISTANCE_METERS
    }

    fun isManualMergedWorkout(workout: Workout): Boolean {
        val flag = workout.extraMetric(MetricKeys.IS_MERGED_UNION)
        return (flag != null && flag >= 0.5) || workout.id.startsWith("merged_")
    }

    /**
     * Groups Workout History into unmerged [HistoryDisplayItem.Single] cards and stacked
     * [HistoryDisplayItem.MergedStack] cards so users can immediately distinguish merged groups
     * from unmerged recordings and tap a merged stack to expand every member workout.
     *
     * Two workouts join the same merged stack when:
     * 1. Both share the same [MetricKeys.MERGED_GROUP_KEY] (created via manual "Merge with Another",
     *    even if their timestamps do not overlap), OR
     * 2. One is a legacy manual union workout (`merged_...`) overlapping another workout in the
     *    same real/test partition, OR
     * 3. Both overlap in time AND both carry [HealthConnectSyncBadgeState.SENT_MERGED] (merged on
     *    Health Connect export).
     *
     * Any group with only 1 remaining workout (e.g., after deleting a sibling) flattens cleanly
     * back into a [HistoryDisplayItem.Single].
     */
    fun buildHistoryDisplayItems(
        workouts: List<Workout>,
        isTestWorkout: (String) -> Boolean = { it.startsWith("test-ruck-") },
    ): List<HistoryDisplayItem> {
        if (workouts.isEmpty()) return emptyList()
        val normalized = workouts.map { it.normalized() }
        val n = normalized.size
        val parent = IntArray(n) { it }

        fun find(x: Int): Int {
            var root = x
            while (parent[root] != root) root = parent[root]
            var curr = x
            while (parent[curr] != root) {
                val next = parent[curr]
                parent[curr] = root
                curr = next
            }
            return root
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[ra] = rb
        }

        // 1. Link explicit manual merge group keys (works even for non-overlapping multi-part rucks)
        val byManualKey = LinkedHashMap<Long, MutableList<Int>>()
        for (i in 0 until n) {
            val key = normalized[i].extraMetric(MetricKeys.MERGED_GROUP_KEY)?.takeIf { it > 0.0 }?.toLong()
            if (key != null) {
                byManualKey.getOrPut(key) { mutableListOf() }.add(i)
            }
        }
        for (indices in byManualKey.values) {
            for (k in 1 until indices.size) {
                union(indices[0], indices[k])
            }
        }

        // 2. Link Health Connect SENT_MERGED overlapping clusters & legacy manual merged_... overlaps
        val badgeStates = Array(n) { resolveSyncBadgeState(normalized[it]) }
        val isManual = BooleanArray(n) { isManualMergedWorkout(normalized[it]) }
        val isTest = BooleanArray(n) { isTestWorkout(normalized[it].id) }
        for (i in 0 until n) {
            for (j in (i + 1) until n) {
                if (isTest[i] != isTest[j]) continue
                if (!workoutsOverlap(normalized[i], normalized[j])) continue
                val bothHcMerged = badgeStates[i] == HealthConnectSyncBadgeState.SENT_MERGED &&
                    badgeStates[j] == HealthConnectSyncBadgeState.SENT_MERGED
                val eitherLegacyManual = isManual[i] || isManual[j]
                if (bothHcMerged || eitherLegacyManual) {
                    union(i, j)
                }
            }
        }

        val components = LinkedHashMap<Int, MutableList<Workout>>()
        for (i in 0 until n) {
            components.getOrPut(find(i)) { mutableListOf() }.add(normalized[i])
        }

        val items = mutableListOf<HistoryDisplayItem>()
        for (members in components.values) {
            if (members.size < 2) {
                items.add(HistoryDisplayItem.Single(members.first()))
                continue
            }

            val manualUnions = members.filter { isManualMergedWorkout(it) }
                .sortedByDescending { it.startTimeEpochMillis }
            val isManualGroup = manualUnions.isNotEmpty()
            val nonUnionMembers = members.filterNot { isManualMergedWorkout(it) }
            val gpsSelectionPool = nonUnionMembers.ifEmpty { members }
            val (primaryGps, _) = selectPrimaryGpsWorkout(gpsSelectionPool)

            val orderedMembers = if (isManualGroup) {
                val originalsSorted = nonUnionMembers.sortedWith(
                    compareByDescending<Workout> { it.id == primaryGps.id }
                        .thenByDescending { hasRealHr(it) }
                        .thenByDescending { it.startTimeEpochMillis }
                        .thenBy { it.id },
                )
                manualUnions + originalsSorted
            } else {
                members.sortedWith(
                    compareByDescending<Workout> { it.id == primaryGps.id }
                        .thenByDescending { hasRealHr(it) }
                        .thenByDescending { it.effectiveTotalSteps() }
                        .thenByDescending { it.startTimeEpochMillis }
                        .thenBy { it.id },
                )
            }

            val summaryWorkout = if (isManualGroup) {
                manualUnions.first()
            } else {
                buildLightweightStackSummary(primaryGps, members)
            }

            val roleLabels = LinkedHashMap<String, String>(orderedMembers.size)
            orderedMembers.forEachIndexed { idx, w ->
                roleLabels[w.id] = describeMemberRole(
                    workout = w,
                    isPrimaryGps = w.id == primaryGps.id && !isManualMergedWorkout(w),
                    index = idx,
                )
            }

            val groupSyncState = when {
                members.any { resolveSyncBadgeState(it) == HealthConnectSyncBadgeState.SENT_MERGED } ->
                    HealthConnectSyncBadgeState.SENT_MERGED
                members.any { resolveSyncBadgeState(it) == HealthConnectSyncBadgeState.SENT } ->
                    HealthConnectSyncBadgeState.SENT
                members.any { resolveSyncBadgeState(it) == HealthConnectSyncBadgeState.HELD_CONFLICT } ->
                    HealthConnectSyncBadgeState.HELD_CONFLICT
                members.any { resolveSyncBadgeState(it) == HealthConnectSyncBadgeState.HELD_SHORT } ->
                    HealthConnectSyncBadgeState.HELD_SHORT
                else -> HealthConnectSyncBadgeState.NOT_SENT
            }

            val stableGroupKey = orderedMembers.map { it.id }.sorted().joinToString("_")
            items.add(
                HistoryDisplayItem.MergedStack(
                    groupKey = stableGroupKey,
                    summaryWorkout = summaryWorkout,
                    memberWorkouts = orderedMembers,
                    memberRoleLabels = roleLabels,
                    syncBadgeState = groupSyncState,
                    isManualMergeGroup = isManualGroup,
                ),
            )
        }

        return items.sortedByDescending { it.sortTimestampEpochMillis }
    }

    private fun buildLightweightStackSummary(primaryGps: Workout, members: List<Workout>): Workout {
        val hrDonor = members
            .filter { hasRealHr(it) }
            .maxByOrNull { w -> w.samples.count { it.heartRate > 0 }.takeIf { it > 0 } ?: w.avgHeartRate }
        val stepDonor = members
            .filter { it.effectiveTotalSteps() > 0L || it.effectiveAvgCadenceSpm() > 0.0 }
            .maxByOrNull { it.effectiveTotalSteps() }
        val unionDurationSec = computeUnionDurationSeconds(members).takeIf { it > 0L }
            ?: primaryGps.durationSeconds
        val mergedAvgHr = if (primaryGps.avgHeartRate > 0) primaryGps.avgHeartRate else (hrDonor?.avgHeartRate ?: 0)
        val mergedMaxHr = max(primaryGps.maxHeartRate, hrDonor?.maxHeartRate ?: 0)
        val mergedVo2 = if (primaryGps.estimatedVo2Max > 0.0) {
            primaryGps.estimatedVo2Max
        } else {
            hrDonor?.estimatedVo2Max ?: 0.0
        }
        val mergedSteps = if (primaryGps.effectiveTotalSteps() > 0L) {
            primaryGps.effectiveTotalSteps()
        } else {
            stepDonor?.effectiveTotalSteps() ?: 0L
        }
        val mergedCadence = if (primaryGps.effectiveAvgCadenceSpm() > 0.0) {
            primaryGps.effectiveAvgCadenceSpm()
        } else {
            stepDonor?.effectiveAvgCadenceSpm() ?: 0.0
        }
        return primaryGps.copy(
            startTimeEpochMillis = members.minOf { it.startTimeEpochMillis },
            endTimeEpochMillis = members.maxOf { it.endTimeEpochMillis },
            durationSeconds = unionDurationSec,
            avgHeartRate = mergedAvgHr,
            maxHeartRate = mergedMaxHr,
            estimatedVo2Max = mergedVo2,
            totalSteps = mergedSteps,
            avgCadenceSpm = mergedCadence,
        )
    }

    private fun describeMemberRole(
        workout: Workout,
        isPrimaryGps: Boolean,
        index: Int,
    ): String {
        if (isManualMergedWorkout(workout)) {
            return "Combined Union"
        }
        val fom = workout.extraMetric(MetricKeys.GPS_AVG_FOM_METERS)?.takeIf { it > 0.0 && it < 500.0 }
        val hasHr = hasRealHr(workout)
        val hasSteps = workout.effectiveTotalSteps() > 0L
        if (isPrimaryGps) {
            val gpsTag = if (fom != null) {
                String.format(Locale.US, "Primary GPS • Avg FOM %.1f m", fom)
            } else {
                val gpsPts = GpsLocationFilter.filterValidSamples(workout.samples).size
                "Primary GPS ($gpsPts pts)"
            }
            return if (hasHr) "$gpsTag • ${workout.avgHeartRate} bpm" else gpsTag
        }
        val parts = buildList {
            when {
                hasHr && hasSteps -> add("HR + Steps Donor • ${workout.avgHeartRate} bpm")
                hasHr -> add("HR Donor • ${workout.avgHeartRate} bpm")
                hasSteps -> add("Steps + Cadence Donor")
                else -> add("Recording ${index + 1}")
            }
            if (fom != null) {
                add(String.format(Locale.US, "FOM %.1f m", fom))
            }
        }
        return parts.joinToString(" • ")
    }

    fun workoutsOverlap(a: Workout, b: Workout): Boolean {
        if (a.endTimeEpochMillis <= a.startTimeEpochMillis || b.endTimeEpochMillis <= b.startTimeEpochMillis) {
            return false
        }
        return a.startTimeEpochMillis < b.endTimeEpochMillis && b.startTimeEpochMillis < a.endTimeEpochMillis
    }

    fun detectConflict(workouts: List<Workout>): WorkoutClusterConflict {
        if (workouts.size <= 1) {
            return WorkoutClusterConflict(
                packWeightMismatch = false,
                terrainMismatch = false,
                distinctPackWeightsKg = workouts.map { it.packWeightKg },
                distinctTerrains = workouts.map { it.terrain }.distinct(),
            )
        }
        val weights = workouts.map { it.packWeightKg.coerceAtLeast(0.0) }
        val minW = weights.minOrNull() ?: 0.0
        val maxW = weights.maxOrNull() ?: 0.0
        val packMismatch = (maxW - minW) > PACK_WEIGHT_CONFLICT_TOLERANCE_KG

        val distinctWeights = weights
            .sorted()
            .fold(mutableListOf<Double>()) { acc, w ->
                if (acc.isEmpty() || abs(acc.last() - w) > 0.05) acc.add(w)
                acc
            }
        val distinctTerrains = workouts.map { it.terrain }.distinct()
        return WorkoutClusterConflict(
            packWeightMismatch = packMismatch,
            terrainMismatch = distinctTerrains.size > 1,
            distinctPackWeightsKg = distinctWeights,
            distinctTerrains = distinctTerrains,
        )
    }

    /**
     * Groups overlapping workouts into connected components sorted chronologically.
     */
    fun clusterOverlappingWorkouts(workouts: List<Workout>): List<OverlapCluster> {
        val valid = workouts
            .map { it.normalized() }
            .filter { it.endTimeEpochMillis > it.startTimeEpochMillis }
            .sortedWith(compareBy<Workout> { it.startTimeEpochMillis }.thenBy { it.id })
        if (valid.isEmpty()) return emptyList()

        val groups = mutableListOf<MutableList<Workout>>()
        var currentGroup = mutableListOf(valid.first())
        var currentMaxEnd = valid.first().endTimeEpochMillis

        for (i in 1 until valid.size) {
            val w = valid[i]
            if (w.startTimeEpochMillis < currentMaxEnd) {
                currentGroup.add(w)
                if (w.endTimeEpochMillis > currentMaxEnd) {
                    currentMaxEnd = w.endTimeEpochMillis
                }
            } else {
                groups.add(currentGroup)
                currentGroup = mutableListOf(w)
                currentMaxEnd = w.endTimeEpochMillis
            }
        }
        groups.add(currentGroup)

        return groups.map { group ->
            val (primary, reason) = selectPrimaryGpsWorkout(group)
            val clusterStart = group.minOf { it.startTimeEpochMillis }
            val clusterEnd = group.maxOf { it.endTimeEpochMillis }
            val conflict = detectConflict(group)
            val unionDurationSec = computeUnionDurationSeconds(group)
            val maxDist = group.maxOf { it.distanceMeters }
            val shortCluster = unionDurationSec < MIN_AUTO_SEND_DURATION_SECONDS ||
                maxDist < MIN_AUTO_SEND_DISTANCE_METERS

            OverlapCluster(
                workouts = group,
                startTimeEpochMillis = clusterStart,
                endTimeEpochMillis = clusterEnd,
                primaryGpsWorkout = primary,
                primaryGpsSelectionReason = reason,
                conflict = conflict,
                isUnusuallyShort = shortCluster,
            )
        }
    }

    /**
     * Finds the overlap cluster containing [targetWorkout] from [allWorkouts].
     */
    fun findClusterForWorkout(
        targetWorkout: Workout,
        allWorkouts: List<Workout>,
    ): OverlapCluster {
        val combined = (allWorkouts.filter { it.id != targetWorkout.id } + targetWorkout)
        val clusters = clusterOverlappingWorkouts(combined)
        return clusters.firstOrNull { c -> c.workouts.any { it.id == targetWorkout.id } }
            ?: OverlapCluster(
                workouts = listOf(targetWorkout.normalized()),
                startTimeEpochMillis = targetWorkout.startTimeEpochMillis,
                endTimeEpochMillis = targetWorkout.endTimeEpochMillis,
                primaryGpsWorkout = targetWorkout.normalized(),
                primaryGpsSelectionReason = "Single recording",
                conflict = WorkoutClusterConflict(),
                isUnusuallyShort = isUnusuallyShort(targetWorkout),
            )
    }

    /**
     * Selects the primary GPS backbone workout using the developer's priority rule:
     * 1. If Average GPS FOM (`MetricKeys.GPS_AVG_FOM_METERS`, lower is better) is recorded on
     *    all GPS-bearing candidates, choose the workout with the lowest (best) Average FOM.
     * 2. Otherwise, choose the workout with the most valid GPS samples.
     * 3. Tie-breakers: has real HR data, longer duration, higher distance, deterministic ID.
     */
    fun selectPrimaryGpsWorkout(workouts: List<Workout>): Pair<Workout, String> {
        require(workouts.isNotEmpty()) { "Cannot select primary GPS workout from empty list" }
        if (workouts.size == 1) return workouts.first() to "Single recording"

        data class Candidate(
            val workout: Workout,
            val validGpsCount: Int,
            val avgFomMeters: Double?,
            val hasHr: Boolean,
        )

        val candidates = workouts.map { w ->
            val validGpsCount = GpsLocationFilter.filterValidSamples(w.samples).size
            val fom = w.extraMetric(MetricKeys.GPS_AVG_FOM_METERS)
                ?.takeIf { it.isFinite() && it > 0.0 && it < 500.0 }
            val hasHr = w.avgHeartRate > 0 || w.samples.any { it.heartRate > 0 }
            Candidate(w, validGpsCount, fom, hasHr)
        }

        val gpsCandidates = candidates.filter { it.validGpsCount > 0 }
        val pool = if (gpsCandidates.isNotEmpty()) gpsCandidates else candidates

        // Rule 1: If all GPS-bearing candidates recorded Average FOM, prefer lowest FOM
        val allHaveFom = pool.size >= 2 && pool.all { it.avgFomMeters != null }
        if (allHaveFom) {
            val ranked = pool.sortedWith(
                compareBy<Candidate> { it.avgFomMeters!! }
                    .thenByDescending { it.validGpsCount }
                    .thenByDescending { it.hasHr }
                    .thenByDescending { it.workout.durationSeconds }
                    .thenBy { it.workout.id },
            )
            val best = ranked.first()
            val runnerUp = ranked[1]
            val reason = String.format(
                Locale.US,
                "Better Avg FOM (%.1f m vs %.1f m)",
                best.avgFomMeters!!,
                runnerUp.avgFomMeters!!,
            )
            return best.workout to reason
        }

        // Rule 2: Fall back to most valid GPS samples
        val ranked = pool.sortedWith(
            compareByDescending<Candidate> { it.validGpsCount }
                .thenByDescending { it.hasHr }
                .thenByDescending { it.workout.durationSeconds }
                .thenByDescending { it.workout.distanceMeters }
                .thenBy { it.workout.id },
        )
        val best = ranked.first()
        val runnerUp = ranked.getOrNull(1)
        val reason = if (runnerUp != null && best.validGpsCount != runnerUp.validGpsCount) {
            "Most valid GPS samples (${best.validGpsCount} vs ${runnerUp.validGpsCount})"
        } else {
            "Primary recording (${best.validGpsCount} GPS pts)"
        }
        return best.workout to reason
    }

    /**
     * Merges 2+ workouts (either overlapping simultaneous Phone+Watch recordings or manual
     * multi-part workouts) into a single duplicate-free union [Workout].
     *
     * - Overlapping periods use the primary GPS backbone so GPS jitter never zigzags and
     *   calories/distance/elevation never double-count.
     * - Non-overlapping head/tail (or disjoint second workout) samples and deltas stitch
     *   cleanly onto the timeline.
     * - Real Heart Rate samples from any workout in the group are unioned onto the timeline
     *   (strictly HR-gated — never fabricated).
     * - Hardware Steps/Cadence are taken from the best step-equipped device over the overlap
     *   plus any non-overlapping head/tail steps.
     */
    fun mergeWorkouts(
        workouts: List<Workout>,
        override: WorkoutMergeOverride? = null,
        outputId: String? = null,
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.STANDARD,
        userAgeYears: Int = Vo2MaxCalculator.DEFAULT_AGE_YEARS,
        restingHeartRateBpm: Int? = null,
    ): MergedWorkoutResult {
        require(workouts.isNotEmpty()) { "workouts must not be empty" }
        val normalized = workouts.map { it.normalized() }
        if (normalized.size == 1) {
            val single = normalized.first()
            val adjusted = applyOverridesIfNeeded(single, override, outputId, metCalibration)
            return MergedWorkoutResult(
                mergedWorkout = adjusted,
                primaryWorkoutId = single.id,
                absorbedWorkoutIds = emptyList(),
                gpsSelectionReason = "Single recording",
                hrDonorWorkoutId = if (hasRealHr(single)) single.id else null,
                stepDonorWorkoutId = if (single.effectiveTotalSteps() > 0L) single.id else null,
                hadConflict = false,
            )
        }

        val conflict = detectConflict(normalized)
        val (primary, gpsReason) = selectPrimaryGpsWorkout(normalized)
        val resolvedPackKg = (override?.packWeightKg ?: primary.packWeightKg).coerceAtLeast(0.0)
        val resolvedTerrain = override?.terrain ?: primary.terrain
        val resolvedBodyKg = primary.bodyWeightKg.takeIf { it > 0.0 }
            ?: normalized.firstOrNull { it.bodyWeightKg > 0.0 }?.bodyWeightKg
            ?: 75.0
        val packOrTerrainChangedFromPrimary =
            abs(resolvedPackKg - primary.packWeightKg) > 0.05 || resolvedTerrain != primary.terrain

        val unionStartMs = normalized.minOf { it.startTimeEpochMillis }
        val unionEndMs = normalized.maxOf { it.endTimeEpochMillis }
        val primaryStartMs = primary.startTimeEpochMillis
        val primaryEndMs = primary.endTimeEpochMillis

        // Build unified non-overlapping sample segments:
        // [head segments strictly before primaryStartMs] + [primary samples] + [tail segments strictly after primaryEndMs]
        data class StitchedSegment(
            val source: Workout,
            val samples: List<RuckSample>,
            val isPrimary: Boolean,
        )

        val segments = mutableListOf<StitchedSegment>()
        val secondaries = normalized.filter { it.id != primary.id }
            .sortedBy { it.startTimeEpochMillis }

        // Track already-covered intervals so multiple secondaries never duplicate head/tail regions
        val coveredIntervals = mutableListOf(
            TimeIntervalMillis(primaryStartMs, primaryEndMs),
        )

        // Primary segment
        val primarySamples = primary.samples.sortedBy { it.timestampEpochMillis }
        segments.add(StitchedSegment(primary, primarySamples, isPrimary = true))

        // Extract strictly non-overlapping slices from each secondary workout
        var extraNonOverlappingDurationSec = 0L
        var extraNonOverlappingDistMeters = 0.0
        var extraNonOverlappingElevGainMeters = 0.0
        var extraNonOverlappingPandolfKcal = 0.0
        var extraNonOverlappingSteps = 0L

        for (sec in secondaries) {
            val secInterval = TimeIntervalMillis(sec.startTimeEpochMillis, sec.endTimeEpochMillis)
            val uncovered = HealthConnectOverlapResolver.subtractIntervals(
                candidate = secInterval,
                occupied = coveredIntervals,
                minSliceMillis = 1_000L,
            )
            if (uncovered.isEmpty()) continue

            val secSorted = sec.samples.sortedBy { it.timestampEpochMillis }
            val secTotalSpanMs = (sec.endTimeEpochMillis - sec.startTimeEpochMillis).coerceAtLeast(1L)

            for (slice in uncovered) {
                coveredIntervals.add(slice)
                val sliceSamples = secSorted.filter {
                    it.timestampEpochMillis in slice.startEpochMillis..slice.endEpochMillis
                }
                if (sliceSamples.isNotEmpty()) {
                    segments.add(StitchedSegment(sec, sliceSamples, isPrimary = false))
                }

                val sliceDurSec = ((slice.endEpochMillis - slice.startEpochMillis) / 1000L).coerceAtLeast(0L)
                val sliceFraction = ((slice.endEpochMillis - slice.startEpochMillis).toDouble() / secTotalSpanMs.toDouble())
                    .coerceIn(0.0, 1.0)
                extraNonOverlappingDurationSec += sliceDurSec

                if (sliceSamples.size >= 2) {
                    val firstS = sliceSamples.first()
                    val lastS = sliceSamples.last()
                    val dDist = (lastS.distanceSoFarMeters - firstS.distanceSoFarMeters).coerceAtLeast(0.0)
                    val dElev = (lastS.elevationGainSoFarMeters - firstS.elevationGainSoFarMeters).coerceAtLeast(0.0)
                    val dKcal = (lastS.caloriesPandolfSoFar - firstS.caloriesPandolfSoFar).coerceAtLeast(0.0)
                    val dSteps = (lastS.stepsSoFar - firstS.stepsSoFar).coerceAtLeast(0L)
                    extraNonOverlappingDistMeters += if (dDist > 0.0) dDist else sec.distanceMeters * sliceFraction
                    extraNonOverlappingElevGainMeters += if (dElev > 0.0) dElev else sec.totalElevationGainMeters * sliceFraction
                    extraNonOverlappingPandolfKcal += if (dKcal > 0.0) dKcal else sec.caloriesPandolf * sliceFraction
                    extraNonOverlappingSteps += if (dSteps > 0L) dSteps else (sec.effectiveTotalSteps() * sliceFraction).toLong()
                } else {
                    extraNonOverlappingDistMeters += sec.distanceMeters * sliceFraction
                    extraNonOverlappingElevGainMeters += sec.totalElevationGainMeters * sliceFraction
                    extraNonOverlappingPandolfKcal += sec.caloriesPandolf * sliceFraction
                    extraNonOverlappingSteps += (sec.effectiveTotalSteps() * sliceFraction).toLong()
                }
            }
        }

        // Order segments chronologically by their first sample timestamp
        val orderedSegments = segments
            .filter { it.samples.isNotEmpty() }
            .sortedBy { it.samples.first().timestampEpochMillis }

        // Build union Heart Rate lookup (strictly HR-gated — only real HR > 0 readings)
        val hrCandidates = normalized
            .filter { hasRealHr(it) }
            .sortedWith(
                compareByDescending<Workout> { w -> w.samples.count { it.heartRate > 0 } }
                    .thenByDescending { it.avgHeartRate }
                    .thenBy { it.id },
            )
        val hrDonor = hrCandidates.firstOrNull()
        val unionHrPoints: List<Pair<Long, Int>> = buildUnionHeartRatePoints(hrCandidates)

        // Choose step/cadence donor when primary has no hardware steps but a secondary does
        val stepCandidates = normalized
            .filter { it.effectiveTotalSteps() > 0L || it.samples.any { s -> s.cadenceSpm > 0.0 } }
            .sortedWith(
                compareByDescending<Workout> { it.effectiveTotalSteps() }
                    .thenByDescending { w -> w.samples.count { it.cadenceSpm > 0.0 } }
                    .thenBy { it.id },
            )
        val primaryHasSteps = primary.effectiveTotalSteps() > 0L || primary.samples.any { it.cadenceSpm > 0.0 }
        val stepDonor = if (primaryHasSteps) primary else stepCandidates.firstOrNull()
        val donorStepSamples = if (stepDonor != null && stepDonor.id != primary.id) {
            stepDonor.samples.sortedBy { it.timestampEpochMillis }
        } else {
            emptyList()
        }

        // Reconstruct unified monotonic sample list with continuous cumulative metrics
        val mergedSamples = mutableListOf<RuckSample>()
        var runningDist = 0.0
        var runningElevGain = 0.0
        var runningPandolfKcal = 0.0
        var runningHrKcal = 0.0
        var runningSteps = 0L
        var lastEmittedTs = Long.MIN_VALUE

        for (seg in orderedSegments) {
            val baseDist = seg.samples.first().distanceSoFarMeters.coerceAtLeast(0.0)
            val baseElev = seg.samples.first().elevationGainSoFarMeters.coerceAtLeast(0.0)
            val basePandolf = seg.samples.first().caloriesPandolfSoFar.coerceAtLeast(0.0)
            val baseHrKcal = seg.samples.first().caloriesHeartRateSoFar.coerceAtLeast(0.0)
            val baseSteps = seg.samples.first().stepsSoFar.coerceAtLeast(0L)
            val segStartDist = runningDist
            val segStartElev = runningElevGain
            val segStartPandolf = runningPandolfKcal
            val segStartHrKcal = runningHrKcal
            val segStartSteps = runningSteps

            var segPrevTs: Long? = null
            var segRecalcPandolf = 0.0

            for (rawSample in seg.samples) {
                val ts = rawSample.timestampEpochMillis
                if (ts <= lastEmittedTs) continue

                val dtSec = segPrevTs?.let { ((ts - it) / 1000.0).coerceIn(0.0, 30.0) } ?: 0.0
                segPrevTs = ts

                val deltaDist = (rawSample.distanceSoFarMeters - baseDist).coerceAtLeast(0.0)
                val deltaElev = (rawSample.elevationGainSoFarMeters - baseElev).coerceAtLeast(0.0)
                val deltaSteps = (rawSample.stepsSoFar - baseSteps).coerceAtLeast(0L)

                val sampleWatts = if (packOrTerrainChangedFromPrimary || !seg.isPrimary || rawSample.powerWatts <= 0.0) {
                    PandolfCalculator.calculateMetabolicRateWatts(
                        bodyWeightKg = resolvedBodyKg,
                        packWeightKg = resolvedPackKg,
                        speedMetersPerSec = rawSample.speedMetersPerSec.coerceAtLeast(0.0),
                        gradePercent = rawSample.gradePercent,
                        terrain = resolvedTerrain,
                        metCalibration = metCalibration,
                    )
                } else {
                    rawSample.powerWatts
                }

                if (packOrTerrainChangedFromPrimary) {
                    segRecalcPandolf += (sampleWatts / 4184.0) * dtSec
                    runningPandolfKcal = segStartPandolf + segRecalcPandolf
                } else {
                    val deltaPandolf = (rawSample.caloriesPandolfSoFar - basePandolf).coerceAtLeast(0.0)
                    runningPandolfKcal = max(runningPandolfKcal, segStartPandolf + deltaPandolf)
                }

                runningDist = max(runningDist, segStartDist + deltaDist)
                runningElevGain = max(runningElevGain, segStartElev + deltaElev)

                // Stitch HR strictly from real HR readings
                val resolvedHr = if (rawSample.heartRate > 0) {
                    rawSample.heartRate
                } else {
                    findNearestHr(unionHrPoints, ts) ?: 0
                }
                val deltaHrKcal = (rawSample.caloriesHeartRateSoFar - baseHrKcal).coerceAtLeast(0.0)
                runningHrKcal = max(runningHrKcal, segStartHrKcal + deltaHrKcal)

                // Stitch Steps/Cadence from step donor if primary lacked hardware steps
                val resolvedStepsSoFar: Long
                val resolvedCadence: Double
                if (donorStepSamples.isNotEmpty() && seg.isPrimary) {
                    val nearestStepSample = findNearestSample(donorStepSamples, ts, STEP_MATCH_WINDOW_MS)
                    resolvedStepsSoFar = max(runningSteps, nearestStepSample?.stepsSoFar ?: runningSteps)
                    resolvedCadence = nearestStepSample?.cadenceSpm ?: rawSample.cadenceSpm
                } else {
                    resolvedStepsSoFar = max(runningSteps, segStartSteps + deltaSteps)
                    resolvedCadence = rawSample.cadenceSpm
                }
                runningSteps = resolvedStepsSoFar

                mergedSamples.add(
                    rawSample.copy(
                        heartRate = resolvedHr,
                        distanceSoFarMeters = runningDist,
                        elevationGainSoFarMeters = runningElevGain,
                        caloriesPandolfSoFar = runningPandolfKcal,
                        caloriesHeartRateSoFar = runningHrKcal,
                        stepsSoFar = runningSteps,
                        cadenceSpm = resolvedCadence,
                        powerWatts = sampleWatts,
                    ),
                )
                lastEmittedTs = ts
            }
        }

        // Compute clean unified scalar totals (zero double-counting!)
        val unionDurationSec = max(
            primary.durationSeconds + extraNonOverlappingDurationSec,
            computeUnionDurationSeconds(normalized).coerceAtMost(
                primary.durationSeconds + extraNonOverlappingDurationSec + 10L,
            ),
        ).coerceAtLeast(1L)

        val totalDistMeters = max(
            primary.distanceMeters + extraNonOverlappingDistMeters,
            runningDist,
        )
        val totalElevGainMeters = max(
            primary.totalElevationGainMeters + extraNonOverlappingElevGainMeters,
            runningElevGain,
        )
        val totalPandolfKcal = if (packOrTerrainChangedFromPrimary && runningPandolfKcal > 0.0) {
            runningPandolfKcal
        } else {
            max(primary.caloriesPandolf + extraNonOverlappingPandolfKcal, runningPandolfKcal)
        }

        // Strictly HR-gated HR summary
        val mergedHrValues = mergedSamples.map { it.heartRate }.filter { it > 0 }
        val finalAvgHr = when {
            mergedHrValues.isNotEmpty() -> mergedHrValues.average().roundToInt()
            hrDonor != null && hrDonor.avgHeartRate > 0 -> hrDonor.avgHeartRate
            else -> 0
        }
        val finalMaxHr = when {
            mergedHrValues.isNotEmpty() -> mergedHrValues.max()
            hrDonor != null && hrDonor.maxHeartRate > 0 -> hrDonor.maxHeartRate
            else -> 0
        }
        val finalHrCalories = when {
            finalAvgHr <= 0 -> 0.0
            hrDonor != null && hrDonor.caloriesHeartRate > 0.0 -> hrDonor.caloriesHeartRate
            else -> runningHrKcal
        }

        val finalSteps = when {
            primaryHasSteps -> max(primary.effectiveTotalSteps() + extraNonOverlappingSteps, runningSteps)
            stepDonor != null -> max(stepDonor.effectiveTotalSteps(), runningSteps)
            else -> runningSteps
        }
        val finalAvgCadence = if (finalSteps > 0L && unionDurationSec > 0L) {
            (finalSteps.toDouble() / (unionDurationSec.toDouble() / 60.0)).coerceIn(0.0, 240.0)
        } else {
            primary.effectiveAvgCadenceSpm()
        }
        val finalAvgStride = if (finalSteps > 0L && totalDistMeters > 0.0) {
            (totalDistMeters / finalSteps.toDouble()).coerceIn(0.2, 2.5)
        } else {
            primary.effectiveAvgStrideLengthMeters()
        }

        val avgPaceMile = if (totalDistMeters >= 10.0) {
            unionDurationSec.toDouble() / (totalDistMeters / SplitCalculator.METERS_PER_MILE)
        } else {
            primary.avgPaceSecPerMile
        }
        val avgPaceKm = if (totalDistMeters >= 10.0) {
            unionDurationSec.toDouble() / (totalDistMeters / SplitCalculator.METERS_PER_KM)
        } else {
            primary.avgPaceSecPerKm
        }

        val effectiveRhr = restingHeartRateBpm
            ?: primary.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()
            ?: hrDonor?.extraMetric(MetricKeys.RESTING_HR_BPM)?.roundToInt()

        val energySplit = PandolfCalculator.splitActiveAndTotalCalories(
            totalCaloriesKcal = totalPandolfKcal,
            bodyWeightKg = resolvedBodyKg,
            durationSeconds = unionDurationSec,
            metCalibration = metCalibration,
        )
        val powerValues = mergedSamples.map { it.powerWatts }.filter { it.isFinite() && it > 0.0 }

        val mergedExtra = buildMap {
            putAll(primary.extraMetrics)
            put(MetricKeys.ACTIVE_CALORIES_KCAL, energySplit.activeKcal)
            put(MetricKeys.TOTAL_CALORIES_KCAL, energySplit.totalKcal)
            if (powerValues.isNotEmpty()) {
                put(MetricKeys.AVG_POWER_WATTS, powerValues.average())
                put(MetricKeys.MAX_POWER_WATTS, powerValues.max())
            }
            effectiveRhr?.let { put(MetricKeys.RESTING_HR_BPM, it.toDouble()) }
            primary.extraMetric(MetricKeys.GPS_AVG_FOM_METERS)?.let {
                put(MetricKeys.GPS_AVG_FOM_METERS, it)
            }
        }

        val splits = if (mergedSamples.size >= 2) {
            SplitCalculator.computeSplits(mergedSamples)
        } else {
            primary.splits
        }

        val sweatLoss = PostWorkoutInsightsCalculator.estimateSweatLossMl(
            durationSeconds = unionDurationSec,
            totalCaloriesBurned = totalPandolfKcal,
            packWeightKg = resolvedPackKg,
        )
        val recoveryHours = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = unionDurationSec,
            bodyWeightKg = resolvedBodyKg,
            packWeightKg = resolvedPackKg,
            avgHeartRate = finalAvgHr,
            userAge = userAgeYears,
            restingHeartRate = effectiveRhr ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
        )

        val baseMerged = Workout(
            id = outputId ?: UUID.randomUUID().toString(),
            startTimeEpochMillis = unionStartMs,
            endTimeEpochMillis = unionEndMs,
            durationSeconds = unionDurationSec,
            distanceMeters = totalDistMeters,
            totalElevationGainMeters = totalElevGainMeters,
            caloriesPandolf = totalPandolfKcal,
            caloriesHeartRate = finalHrCalories,
            packWeightKg = resolvedPackKg,
            bodyWeightKg = resolvedBodyKg,
            avgPaceSecPerKm = avgPaceKm,
            avgPaceSecPerMile = avgPaceMile,
            avgHeartRate = finalAvgHr,
            maxHeartRate = finalMaxHr,
            sweatLossMl = sweatLoss,
            recoveryTimeHours = recoveryHours,
            estimatedVo2Max = 0.0,
            terrain = resolvedTerrain,
            samples = mergedSamples,
            splits = splits,
            totalSteps = finalSteps,
            avgCadenceSpm = finalAvgCadence,
            avgStrideLengthMeters = finalAvgStride,
            extraMetrics = mergedExtra,
        )

        val estimatedVo2 = if (finalAvgHr > 0) {
            Vo2MaxCalculator.estimateFromWorkout(
                workout = baseMerged,
                ageYears = userAgeYears,
                restingHeartRate = effectiveRhr ?: Vo2MaxCalculator.DEFAULT_RESTING_HR,
                metCalibration = metCalibration,
            )
        } else {
            0.0
        }

        val finalMerged = baseMerged.copy(estimatedVo2Max = estimatedVo2).normalized()

        return MergedWorkoutResult(
            mergedWorkout = finalMerged,
            primaryWorkoutId = primary.id,
            absorbedWorkoutIds = normalized.map { it.id }.filter { it != primary.id },
            gpsSelectionReason = gpsReason,
            hrDonorWorkoutId = hrDonor?.id,
            stepDonorWorkoutId = stepDonor?.id,
            hadConflict = conflict.hasConflict,
        )
    }

    private fun applyOverridesIfNeeded(
        workout: Workout,
        override: WorkoutMergeOverride?,
        outputId: String?,
        metCalibration: CorrectedMetCalibration,
    ): Workout {
        val nextPack = override?.packWeightKg ?: workout.packWeightKg
        val nextTerrain = override?.terrain ?: workout.terrain
        val changed = abs(nextPack - workout.packWeightKg) > 0.05 || nextTerrain != workout.terrain
        if (!changed && (outputId == null || outputId == workout.id)) return workout

        var updated = workout.copy(
            id = outputId ?: workout.id,
            packWeightKg = nextPack,
            terrain = nextTerrain,
        )
        if (changed && workout.samples.size >= 2) {
            val sorted = workout.samples.sortedBy { it.timestampEpochMillis }
            var runningKcal = 0.0
            var prevTs = sorted.first().timestampEpochMillis
            val recalcSamples = sorted.map { s ->
                val dt = ((s.timestampEpochMillis - prevTs) / 1000.0).coerceIn(0.0, 30.0)
                prevTs = s.timestampEpochMillis
                val w = PandolfCalculator.calculateMetabolicRateWatts(
                    bodyWeightKg = workout.bodyWeightKg,
                    packWeightKg = nextPack,
                    speedMetersPerSec = s.speedMetersPerSec.coerceAtLeast(0.0),
                    gradePercent = s.gradePercent,
                    terrain = nextTerrain,
                    metCalibration = metCalibration,
                )
                runningKcal += (w / 4184.0) * dt
                s.copy(caloriesPandolfSoFar = runningKcal, powerWatts = w)
            }
            val split = PandolfCalculator.splitActiveAndTotalCalories(
                totalCaloriesKcal = runningKcal,
                bodyWeightKg = workout.bodyWeightKg,
                durationSeconds = workout.durationSeconds,
                metCalibration = metCalibration,
            )
            updated = updated.copy(
                caloriesPandolf = runningKcal,
                samples = recalcSamples,
                extraMetrics = updated.extraMetrics + mapOf(
                    MetricKeys.ACTIVE_CALORIES_KCAL to split.activeKcal,
                    MetricKeys.TOTAL_CALORIES_KCAL to split.totalKcal,
                ),
            )
        }
        return updated.normalized()
    }

    private fun hasRealHr(workout: Workout): Boolean =
        workout.avgHeartRate > 0 || workout.samples.any { it.heartRate > 0 }

    private fun computeUnionDurationSeconds(workouts: List<Workout>): Long {
        val intervals = workouts
            .filter { it.endTimeEpochMillis > it.startTimeEpochMillis }
            .map { TimeIntervalMillis(it.startTimeEpochMillis, it.endTimeEpochMillis) }
        val merged = HealthConnectOverlapResolver.mergeIntervals(intervals)
        return (merged.sumOf { it.durationMillis } / 1000L).coerceAtLeast(0L)
    }

    private fun buildUnionHeartRatePoints(hrCandidates: List<Workout>): List<Pair<Long, Int>> {
        if (hrCandidates.isEmpty()) return emptyList()
        // Higher-priority HR donor wins within the same 1-second bucket
        val bySecond = LinkedHashMap<Long, Pair<Long, Int>>()
        for (donor in hrCandidates) {
            for (s in donor.samples) {
                if (s.heartRate > 0) {
                    val secBucket = s.timestampEpochMillis / 1000L
                    if (!bySecond.containsKey(secBucket)) {
                        bySecond[secBucket] = s.timestampEpochMillis to s.heartRate
                    }
                }
            }
        }
        return bySecond.values.sortedBy { it.first }
    }

    private fun findNearestHr(hrPoints: List<Pair<Long, Int>>, targetTs: Long): Int? {
        if (hrPoints.isEmpty()) return null
        var lo = 0
        var hi = hrPoints.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (hrPoints[mid].first < targetTs) lo = mid + 1 else hi = mid
        }
        var bestIdx = lo
        var bestDiff = abs(hrPoints[lo].first - targetTs)
        if (lo > 0) {
            val prevDiff = abs(hrPoints[lo - 1].first - targetTs)
            if (prevDiff < bestDiff) {
                bestDiff = prevDiff
                bestIdx = lo - 1
            }
        }
        return if (bestDiff <= HR_MATCH_WINDOW_MS) hrPoints[bestIdx].second else null
    }

    private fun findNearestSample(
        sortedSamples: List<RuckSample>,
        targetTs: Long,
        maxDiffMs: Long,
    ): RuckSample? {
        if (sortedSamples.isEmpty()) return null
        var lo = 0
        var hi = sortedSamples.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sortedSamples[mid].timestampEpochMillis < targetTs) lo = mid + 1 else hi = mid
        }
        var bestIdx = lo
        var bestDiff = abs(sortedSamples[lo].timestampEpochMillis - targetTs)
        if (lo > 0) {
            val prevDiff = abs(sortedSamples[lo - 1].timestampEpochMillis - targetTs)
            if (prevDiff < bestDiff) {
                bestDiff = prevDiff
                bestIdx = lo - 1
            }
        }
        return if (bestDiff <= maxDiffMs) sortedSamples[bestIdx] else null
    }
}
