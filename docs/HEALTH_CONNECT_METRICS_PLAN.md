# Health Connect & Extensible Metrics Architecture Plan

> **Purpose:** Durable in-project engineering guide for *Der Fuchs Gewaltmarsch* covering:
> 1. How the app stores and evolves metrics **without ever corrupting previous versions' data** (Room DB, JSON backups, CSV exports, and Wear OS sync).
> 2. Every Health Connect record type currently integrated (Phone & Wear OS).
> 3. A concrete, step-by-step integration blueprint for every remaining Health Connect metric if/when we choose to add it.

---

## 1. Zero-Corruption Forward-Compatible Schema Architecture

Adding new metrics later must **never** drop user workouts, crash on legacy JSON/Room rows, or corrupt older backups. Every future metric follows these six invariants:

### 1.1 Extensible Metric Envelopes (`MetricKeys` + `extraMetrics`)
- **Canonical Key Registry:** [`MetricKeys.kt`](../core/src/main/java/com/example/derfuchsgewaltmarsch/core/models/MetricKeys.kt) defines versioned, snake_case metric keys (both active and reserved for future metrics). Always declare new keys here before storing them.
- **Workout-level envelope:** `Workout.extraMetrics: Map<String, Double>` is persisted in Room column `extraMetricsJson` (`TEXT NOT NULL DEFAULT '{}'`) on `WorkoutEntity` (`WorkoutDatabase` version 5+, migrated via additive `MIGRATION_4_5`).
- **Sample-level envelope:** `RuckSample.extraMetrics: Map<String, Double>?` (nullable so 1 Hz sample JSON stays compact when unused).
- **Profile-level envelope:** `SettingsProfile.extraBiometrics: Map<String, Double>` (auto-synced Phone ↔ Wear OS via `ProfileSyncSender` / `WearProfileSyncListener`).
- **Why this prevents corruption:** Adding a new metric (e.g., `sleep_duration_min`, `hrv_rmssd_ms`, `hydration_ml`, `spo2_avg_pct`) requires **zero Room database schema bump** and **zero breaking JSON/Wear protocol changes** until/unless a metric becomes a heavily queried SQL column.

### 1.2 Safe Gson Deserialization Rule (`.normalized()`)
Because Gson populates missing fields on Kotlin `data class`es via `Unsafe` (which can leave non-null `Map`/`List`/enum fields as `null` when reading older JSON):
- Always read `extraMetrics` through `workout.extraMetric(key)` / `sample.extraMetric(key)` or call `.normalized()` right after deserialization (`Workout.normalized()`, `RuckSample.normalized()`, `SettingsProfile.normalized()`).
- Always give new fields sensible defaults (`0L`, `0.0`, `null`, `emptyMap()`).

### 1.3 Room Additive-Only Migrations (Never Destructive!)
- Never use `fallbackToDestructiveMigration()` on production `WorkoutDatabase`.
- Any future dedicated SQL column **must** be added via an explicit `Migration(N, N + 1)` using `ALTER TABLE ... ADD COLUMN ... NOT NULL DEFAULT ...`.
- Prefer storing experimental or secondary Health Connect metrics in `extraMetricsJson` first; promote to a dedicated Room column only if SQL `ORDER BY` / `WHERE` indexing is needed.

### 1.4 Append-Only CSV & Versioned JSON Backups
- **CSV (`CsvExporterImporter`):** Only **append** new columns to the right of existing headers; always check `cols.size` when parsing so older 14-column CSVs import identically alongside 17+ column CSVs.
- **Full JSON Backup (`FullBackupExporterImporter`):** `schemaVersion` is monotonically bumped (`v1` → `v2`), importer accepts `schemaVersion >= 1`, and passes restored records through `.normalized()`.

### 1.5 Wear OS Data Layer Compatibility
- `WorkoutSyncProtocol` GZIPs/un-GZIPs `Workout` JSON and runs `.normalized()` on decode. Older watch APKs talking to newer phone APKs (or vice versa) ignore unknown JSON fields safely.

### 1.6 Overlap-Free Health Connect Writes & Export-Time Union Deduplication
- Every Health Connect record written by *Der Fuchs Gewaltmarsch* uses a deterministic `clientRecordId` (`dfg_<type>_<workoutId>` or `dfg_<type>_<workoutId>_<index>`) so re-syncing updates in place instead of duplicating.
- **Simultaneous Phone + Watch Overlap Union (`WorkoutUnionMerger`):**
  1. Overlapping local rucks stay **separate** in local Room history, but on Health Connect export (`autoExportWorkoutWithOverlapGuard` & `syncWorkoutsToHealthConnect`), overlapping clusters are automatically combined into a single duplicate-free union session written under the primary GPS workout's `clientRecordId`.
  2. **GPS Backbone Priority:** Selects the recording with the lowest recorded Average GPS FOM (`MetricKeys.GPS_AVG_FOM_METERS`, lower = tighter horizontal accuracy) when all GPS candidates record FOM; otherwise falls back to the workout with the most valid GPS samples. Non-overlapping leading/trailing edges are stitched cleanly, real HR is unioned onto the primary timeline (strictly HR-gated), and the best step/cadence donor supplies non-doubled step totals.
  3. **Surgical Duplicate Cleanup:** When an overlapping group merges on export, `HealthConnectManager.deleteOwnWorkoutRecords` removes only *this app's* previously written Health Connect records for the absorbed secondary IDs so downstream aggregators (e.g., Samsung Health) never double-count calories or distance.
  4. **Approval Guardrails & Persisted Sync Badges:** Unusually short rucks (`< 120s` or `< 100 m`) and overlapping clusters with Pack Weight (`> 0.25 kg` diff) or Terrain conflicts are held back from automatic export until the user reviews/rectifies and explicitly approves. Sync badge state (`NOT_SENT`, `SENT`, `SENT_MERGED`, `HELD_SHORT`, `HELD_CONFLICT`) is persisted in `Workout.extraMetrics` via `MetricKeys.HEALTH_CONNECT_SYNC_STATE` (`hc_sync_state`) and `MetricKeys.HEALTH_CONNECT_SYNCED_AT_MS` (`hc_synced_at_ms`), while manually merged History stacks link via `MetricKeys.MERGED_GROUP_KEY` (`merged_group_key`) and `MetricKeys.IS_MERGED_UNION` (`is_merged_union`) — all with zero Room schema bump.
- **Samsung Health-Compatible Pause Segmentation (`MetricKeys.SEGMENT_BREAK` + `HealthConnectOverlapResolver`):**
  1. When a workout is paused (manual or auto) and resumed, the first valid post-resume sample carries `MetricKeys.SEGMENT_BREAK = 1.0`. `HealthConnectOverlapResolver.buildActiveSegments` splits the session on explicit segment breaks (and legacy `> 15s` sample gaps) and trims trailing dead pause time so `[sessionStartMs, sessionEndMs]` matches active execution.
  2. `ExerciseSessionRecord.segments` is intentionally left empty (never emitting `EXERCISE_SEGMENT_TYPE_PAUSE`, which causes Samsung Health's Health Connect importer to reject the workout); active vs. paused duration is recorded in session `notes`.
  3. Every interval record (`DistanceRecord`, `ElevationGainedRecord`, `TotalCaloriesBurnedRecord`, `ActiveCaloriesBurnedRecord`) is allocated across active segments via `HealthConnectOverlapResolver.allocateMetricAcrossActiveSegments`, and every series record (`SpeedRecord`, `PowerRecord`, `HeartRateRecord`) is split strictly into per-active-segment records (`dfg_<type>_<id>_segN` when `> 1` segment) with **zero** records spanning pause windows.
  4. On re-sync or merged-duplicate deletion, `HealthConnectManager.deleteOwnIntervalAndSeriesRecords` clears both the legacy base ID and `_seg0.._seg31` in one batch per record type so no orphaned segments remain.
- For **Steps** (`StepsRecord`) and **Cadence** (`StepsCadenceRecord`), `HealthConnectManager` **requires `READ_STEPS` alongside `WRITE_STEPS`**:
  1. Queries all existing `StepsRecord` / `StepsCadenceRecord` in `[workoutStart, workoutEnd]`.
  2. Separates this workout's own prior records (replaced cleanly on re-sync) from all other apps' records (Samsung Health, Wear OS pedometer, Google Fit, etc.) and other local workouts.
  3. Subtracts every occupied interval using [`HealthConnectOverlapResolver`](../core/src/commonMain/kotlin/com/example/derfuchsgewaltmarsch/core/calculations/HealthConnectOverlapResolver.kt) (splitting on explicit `MetricKeys.SEGMENT_BREAK` and pause gaps > 15s, then subtracting occupied spans).
  4. Writes **only** uncovered slices (`>= 5s` for steps; contiguous non-overlapping segments for cadence). If 100% of the workout window already has step/cadence coverage, **zero** overlapping records are written.

---

## 2. Currently Integrated Health Connect Metrics (Live)

| Direction | Health Connect Record | Permission | Data Source / Consumer | Notes |
|---|---|---|---|---|
| **Write** | `ExerciseSessionRecord` | `WRITE_EXERCISE_SESSION` | `Workout` | `EXERCISE_TYPE_WALKING` (paved) / `EXERCISE_TYPE_HIKING` (off-road), active-timestamp `ExerciseLap` splits, trailing pauses trimmed, `segments = emptyList()` for Samsung Health compatibility (active/paused time in `notes`) |
| **Write** | `ExerciseRoute` | `WRITE_EXERCISE_ROUTE` | `GpsLocationFilter.filterValidSamples(samples)` | Attached to `ExerciseSessionRecord`, monotonic active-only timestamps + altitude |
| **Write** | `DistanceRecord` | `WRITE_DISTANCE` | `Workout.distanceMeters` | Active-segment sliced (`dfg_dist_<id>` or `_segN`), zero spans during pauses |
| **Write** | `ElevationGainedRecord` | `WRITE_ELEVATION_GAINED` | `Workout.totalElevationGainMeters` | Active-segment sliced (`dfg_elev_<id>` or `_segN`), zero spans during pauses |
| **Write** | `TotalCaloriesBurnedRecord` | `WRITE_TOTAL_CALORIES_BURNED` | `PandolfCalculator.splitActiveAndTotalCalories` | Active-segment sliced full Pandolf total metabolic expenditure |
| **Write** | `ActiveCaloriesBurnedRecord` | `WRITE_ACTIVE_CALORIES_BURNED` | `PandolfCalculator.splitActiveAndTotalCalories` | Active-segment sliced net active kcal (`total - resting RMR`) so BMR is never double-counted |
| **Write** | `SpeedRecord` | `WRITE_SPEED` | `RuckSample.speedMetersPerSec` | Per-active-segment strictly monotonic velocity series |
| **Write** | `PowerRecord` | `WRITE_POWER` | `RuckSample.powerWatts` (Pandolf Watts) | Per-active-segment Pandolf Watts (fallback calculates for legacy workouts) |
| **Write** | `StepsRecord` | `WRITE_STEPS` + `READ_STEPS` | `StepCadenceTracker` (`TYPE_STEP_COUNTER`/`DETECTOR`) | **Overlap-free** active-segment slices via `HealthConnectOverlapResolver` |
| **Write** | `StepsCadenceRecord` | `WRITE_STEPS` + `READ_STEPS` | `StepCadenceTracker` rolling SPM | **Overlap-free** active-segment contiguous slices |
| **Write** | `HeartRateRecord` | `WRITE_HEART_RATE` | Watch optical / Phone BLE HR | **Strictly HR-gated**, split per active segment (never written without real HR) |
| **Write** | `Vo2MaxRecord` | `WRITE_VO2_MAX` | `Vo2MaxCalculator` (RHR-calibrated) | **Strictly HR-gated** (`MEASUREMENT_METHOD_HEART_RATE_RATIO`) |
| **Read/Write** | `HeightRecord`, `WeightRecord`, `BodyFatRecord`, `LeanBodyMassRecord` | `READ_*` / `WRITE_*` | `BodyCompositionSample` + `SettingsProfile` | Feeds Corrected MET (Müller/Mifflin) & 3×4 Progression Row 4 |
| **Read** | `RestingHeartRateRecord` | `READ_RESTING_HEART_RATE` | `SettingsProfile.restingHeartRateBpm` | Calibrates `Vo2MaxCalculator`, Karvonen `%HRR` zones, and `PostWorkoutInsightsCalculator` recovery time; synced Phone ↔ Watch |

---

## 3. Future Health Connect Metrics — Integration Roadmap

Every metric below is pre-assigned a reserved key in [`MetricKeys.kt`](../core/src/main/java/com/example/derfuchsgewaltmarsch/core/models/MetricKeys.kt) and can be rolled out incrementally without any destructive DB migration.

### Phase A — Recovery & Readiness Intelligence (Highest Impact for Rucking)

#### 1. Sleep (`SleepSessionRecord`)
- **Health Connect Permission:** `READ_SLEEP`
- **Reserved Keys:** `MetricKeys.SLEEP_DURATION_MIN`, `MetricKeys.SLEEP_DEEP_MIN`, `MetricKeys.SLEEP_REM_MIN`
- **Storage:** Store last-night sleep totals in `SettingsProfile.extraBiometrics` (for live readiness) and snapshot onto `Workout.extraMetrics` at workout start (so historical rucks preserve how well-rested you were).
- **Calculation Integration:**
  - `PostWorkoutInsightsCalculator`: Extend `estimateRecoveryTimeHours` with a sleep-debt multiplier (`+15–25%` recovery time when prior-night sleep `< 6h`; `-10%` when `>= 8h`).
  - Optional pre-ruck **Readiness Banner** on `PhoneHomeScreen` / `PhoneRecordRuckScreen`.
- **Verification:** Unit tests for sleep-stage summation (`STAGE_TYPE_DEEP`, `STAGE_TYPE_REM`, `STAGE_TYPE_LIGHT`, excluding `STAGE_TYPE_AWAKE`) + overnight window boundary (`[now - 24h, now]`).

#### 2. Heart Rate Variability (`HeartRateVariabilityRmssdRecord`)
- **Health Connect Permission:** `READ_HEART_RATE_VARIABILITY`
- **Reserved Keys:** `MetricKeys.HRV_RMSSD_MS`
- **Storage:** Rolling 7-day / 28-day HRV baseline in `BodyCompositionSample` or a dedicated lightweight `ReadinessSnapshotEntity` (additive Room migration) + snapshot `MetricKeys.HRV_RMSSD_MS` in `Workout.extraMetrics`.
- **Calculation Integration:**
  - Compare morning RMSSD vs. 28-day personal baseline z-score to detect autonomic fatigue/overreaching from heavy back-to-back rucks.
  - Pair with `RestingHeartRateRecord` (elevated RHR + depressed HRV = strong overtraining signal).
- **Strict Gating:** Only display Readiness / HRV insights when real HRV records exist in Health Connect.

#### 3. Hydration (`HydrationRecord`)
- **Health Connect Permission:** `READ_HYDRATION` & `WRITE_HYDRATION`
- **Reserved Keys:** `MetricKeys.HYDRATION_INTAKE_ML`
- **Storage:** Snapshot workout fluid intake in `Workout.extraMetrics[MetricKeys.HYDRATION_INTAKE_ML]`.
- **UX & Calculation Integration:**
  - We already compute `Workout.sweatLossMl` and rehydration guidance (`PostWorkoutInsightsCalculator` + `UnitFormatter.formatRehydrationGuidance`).
  - Add a one-tap **"Log Water Consumed"** action in `WorkoutDetailScreen` Post-Workout Insights (pre-filled with sweat-loss target) that writes a `HydrationRecord` (`dfg_hydro_<workoutId>`) to Health Connect.
  - Read same-day `HydrationRecord` totals to show net hydration balance (`Consumed vs. Sweat Loss`).

---

### Phase B — Advanced Body Composition & Metabolic Precision

#### 4. Basal Metabolic Rate (`BasalMetabolicRateRecord`)
- **Health Connect Permission:** `READ_BASAL_METABOLIC_RATE`
- **Reserved Key:** `MetricKeys.BMR_KCAL_PER_DAY`
- **Storage:** `SettingsProfile.extraBiometrics[MetricKeys.BMR_KCAL_PER_DAY]`.
- **Calculation Integration:**
  - In `CorrectedMetCalculator`, add a Tier-0 calibration priority: if a verified Health Connect `BasalMetabolicRateRecord` (e.g., from smart scale / DEXA / indirect calorimetry) is recent (`<= 90 days`), optionally allow using it directly to derive `rmrKcalPerKgPerHr`, falling back to Müller → Mifflin-St Jeor as today.

#### 5. Body Water & Bone Mass (`BodyWaterMassRecord`, `BoneMassRecord`)
- **Health Connect Permission:** `READ_BODY_WATER_MASS`, `READ_BONE_MASS`
- **Reserved Keys:** `MetricKeys.BODY_WATER_KG`, `MetricKeys.BONE_MASS_KG`
- **Storage:** Add nullable `extraMetricsJson` on `BodyCompositionEntity` (additive migration) or persist latest in `SettingsProfile.extraBiometrics`.
- **UX Integration:** Expand the Body Composition check-in summary card in `SettingsScreen` (strictly optional — only shown when present).

---

### Phase C — Tactical Load, Intensity & Field Telemetry

#### 6. Activity Intensity (`ActivityIntensityRecord`)
- **Health Connect Permission:** `WRITE_ACTIVITY_INTENSITY` (Health Connect 1.1.0+ / Android 15+ availability check via `HealthConnectFeatures`)
- **Reserved Key:** `MetricKeys.VIGOROUS_MINUTES`
- **Calculation Integration:**
  - Classify active ruck minutes into `ACTIVITY_INTENSITY_TYPE_MODERATE` (`3.0–5.9 MET` or `50–69% HRR`) vs. `ACTIVITY_INTENSITY_TYPE_VIGOROUS` (`>= 6.0 MET` or `>= 70% HRR`) using Pandolf MET + Karvonen HRR.
  - Check `HealthConnectFeatures` availability before requesting/writing so older Android devices never error.
  - Apply the same `HealthConnectOverlapResolver` pattern before writing to avoid overlapping intensity intervals.

#### 7. Floors Climbed (`FloorsClimbedRecord`)
- **Health Connect Permission:** `WRITE_FLOORS_CLIMBED` + `READ_FLOORS_CLIMBED`
- **Reserved Key:** `MetricKeys.FLOORS_CLIMBED`
- **Calculation Integration:**
  - Derive from barometric/fused `totalElevationGainMeters / 3.0` (`1 floor ≈ 3.0 m`).
  - Use `HealthConnectOverlapResolver` against existing `FloorsClimbedRecord` windows (exact same pattern as `StepsRecord`) before writing.

#### 8. Cross-App Training Load (`READ_EXERCISE`)
- **Health Connect Permission:** `READ_EXERCISE`
- **UX & Calculation Integration:**
  - Read non-ruck workouts (running, cycling, strength) from the last 7 days to compute an Acute:Chronic Workload Ratio (ACWR) and avoid under-estimating recovery time when a user did heavy squats or a 10K right before a ruck.
  - Never import third-party workouts into the Ruck History list unless explicitly requested; use them strictly for Recovery & Readiness load context.

---

### Phase D — Altitude, Environmental & Clinical Vitals (Optional / Niche)

#### 9. Oxygen Saturation (`OxygenSaturationRecord`)
- **Health Connect Permission:** `READ_OXYGEN_SATURATION`
- **Reserved Key:** `MetricKeys.SPO2_AVG_PCT`
- **Use Case:** High-altitude mountain rucks (`> 2,500 m`). Display acclimation alert if resting SpO2 dips `< 94%` alongside elevated RHR.

#### 10. Respiratory Rate (`RespiratoryRateRecord`)
- **Health Connect Permission:** `READ_RESPIRATORY_RATE`
- **Reserved Key:** `MetricKeys.RESPIRATORY_RATE_BPM`
- **Use Case:** Overnight illness/overreaching early warning (`> +2 breaths/min` above 14-day baseline).

#### 11. Skin Temperature (`SkinTemperatureRecord`)
- **Health Connect Permission:** `READ_SKIN_TEMPERATURE`
- **Reserved Key:** `MetricKeys.SKIN_TEMP_DELTA_C`
- **Use Case:** Heat-stress / illness recovery signal; can refine `PostWorkoutInsightsCalculator.estimateSweatLossMl` ambient/thermal strain estimates on hot marches.

#### 12. Structured Ruck Plans (`PlannedExerciseSessionRecord`)
- **Health Connect Permission:** `WRITE_PLANNED_EXERCISE` / `READ_PLANNED_EXERCISE`
- **Use Case:** Schedule progressive-overload ruck training blocks (target pack weight, target distance/pace, terrain) that appear in Android/Wear training calendars and link to completed `ExerciseSessionRecord`s via `plannedExerciseSessionId`.

---

## 4. Standard Checklist for Adding Any New Metric

When implementing any metric from Section 3:
1. **Core key & model:** Verify its constant in [`MetricKeys.kt`](../core/src/main/java/com/example/derfuchsgewaltmarsch/core/models/MetricKeys.kt); store in `extraMetrics` / `extraBiometrics` unless SQL querying requires an additive Room `Migration`.
2. **Manifest & Permissions:** Add permission to `app/src/main/AndroidManifest.xml` and `HealthConnectManager` (guarding newer Android 15+ features with `HealthConnectFeatures` checks).
3. **Overlap safety:** If writing time-interval records (`Steps`, `Floors`, `ActivityIntensity`, `Hydration`), always read existing intervals first and subtract occupied windows via `HealthConnectOverlapResolver`.
4. **Strict data gating:** Never fabricate or display biometric/HR-derived metrics if real sensor/Health Connect data is absent.
5. **Red Night Vision parity:** Verify every new badge, card, or chart color checks `LocalNightMode.current == NightModePreference.RED_NIGHT_VISION`.
6. **Docs & Tests:** Add JVM unit tests covering legacy data deserialization + edge cases, update `AboutScreen.kt` User Guide, and run `:core:testDebugUnitTest :app:testDebugUnitTest :wear:testDebugUnitTest :app:assembleDebug :wear:assembleDebug`.
