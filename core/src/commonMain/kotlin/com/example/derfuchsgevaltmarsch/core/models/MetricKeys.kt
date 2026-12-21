package com.example.derfuchsgevaltmarsch.core.models

/**
 * Canonical, version-stable keys for the extensible [Workout.extraMetrics],
 * [RuckSample.extraMetrics], and [SettingsProfile.extraBiometrics] maps.
 *
 * Storing future Health Connect and sensor metrics under namespaced, immutable string keys
 * lets new app versions record and sync additional telemetry without destructive database
 * migrations or breaking deserialization of older workouts, backups, or Wear sync payloads.
 *
 * Rules for adding new keys:
 * 1. Never rename or change the unit of an existing key — encode the unit in the key suffix
 *    (e.g. `_bpm`, `_kcal`, `_watts`, `_ms`, `_pct`, `_ml`, `_hours`, `_kg`, `_count`).
 * 2. Keep all values finite (`Double.isFinite()`); omit absent/unmeasured metrics rather than
 *    writing sentinel zeros.
 * 3. Always document new keys in `docs/HEALTH_CONNECT_METRICS_PLAN.md`.
 */
@Suppress("unused")
object MetricKeys {
    // Active / Total Energy & Power (already populated from Pandolf / Corrected MET)
    const val ACTIVE_CALORIES_KCAL = "active_calories_kcal"
    const val TOTAL_CALORIES_KCAL = "total_calories_kcal"
    const val AVG_POWER_WATTS = "avg_power_watts"
    const val MAX_POWER_WATTS = "max_power_watts"

    // Vitals & Recovery Context (populated when available from Health Connect / sensors)
    const val RESTING_HR_BPM = "resting_hr_bpm"
    const val SLEEP_DURATION_HOURS = "sleep_duration_hours"
    const val HRV_RMSSD_MS = "hrv_rmssd_ms"
    const val SPO2_AVG_PCT = "spo2_avg_pct"
    const val RESPIRATORY_RATE_RPM = "respiratory_rate_rpm"
    const val SKIN_TEMP_DELTA_C = "skin_temp_delta_c"

    // Activity & Hydration Extensions
    const val FLOORS_CLIMBED = "floors_climbed"
    const val HYDRATION_INTAKE_ML = "hydration_intake_ml"
    const val MODERATE_INTENSITY_MIN = "moderate_intensity_min"
    const val VIGOROUS_INTENSITY_MIN = "vigorous_intensity_min"

    // Extended Smart-Scale Body Composition
    const val BODY_WATER_MASS_KG = "body_water_mass_kg"
    const val BONE_MASS_KG = "bone_mass_kg"
    const val BASAL_METABOLIC_RATE_KCAL_DAY = "bmr_kcal_per_day"

    // GPS Quality (Average Figure of Merit / horizontal accuracy in meters; lower is better)
    const val GPS_AVG_FOM_METERS = "gps_avg_fom_meters"

    // Health Connect Export State (stored locally in Workout.extraMetrics without DB migration)
    // 0 = Not sent, 1 = Sent (single), 2 = Sent (merged union), 3 = Held (short ruck), 4 = Held (conflict)
    const val HEALTH_CONNECT_SYNC_STATE = "hc_sync_state"
    const val HEALTH_CONNECT_SYNCED_AT_MS = "hc_synced_at_ms"

    const val HC_STATE_NOT_SENT = 0.0
    const val HC_STATE_SENT = 1.0
    const val HC_STATE_SENT_MERGED = 2.0
    const val HC_STATE_HELD_SHORT = 3.0
    const val HC_STATE_HELD_CONFLICT = 4.0

    // Local Merged Workout Group linking (stacks merged groups cleanly in Workout History)
    const val MERGED_GROUP_KEY = "merged_group_key"
    const val IS_MERGED_UNION = "is_merged_union"

    // Per-sample Track Segment Break flag (1.0 on the first valid sample recorded after resuming
    // from a manual or auto-pause so maps, GPX/KML, splits, and Health Connect never bridge a
    // straight line or active interval across a pause gap)
    const val SEGMENT_BREAK = "segment_break"

    /**
     * Returns a defensive, non-null map containing only blank-free keys and finite values.
     * Safe to call on legacy Gson-deserialized maps that may arrive as `null`.
     */
    fun sanitize(raw: Map<String, Double>?): Map<String, Double> {
        if (raw.isNullOrEmpty()) return emptyMap()
        val cleaned = LinkedHashMap<String, Double>(raw.size)
        for ((k, v) in raw) {
            @Suppress("USELESS_ELVIS")
            val safeKey: String = k ?: continue
            if (safeKey.isNotBlank() && v.isFinite()) {
                cleaned[safeKey] = v
            }
        }
        return cleaned
    }
}
