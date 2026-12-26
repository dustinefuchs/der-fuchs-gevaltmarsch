# Cross-Platform Sync & Parity Playbook (Android, Wear OS, iOS, watchOS)

This guide explains how **Der Fuchs Gewaltmarsch** stays synchronized across **Android Phone (`:app`)**, **Wear OS (`:wear`)**, **iPhone (`iosApp/DerFuchsGewaltmarsch`)**, and **Apple Watch (`iosApp/DerFuchsWatch`)** from a single repository — without maintaining separate long-lived `android` and `ios` branches.

---

## 1. Repository & Branch Strategy (Single `main` Branch)

```text
DerFuchsGewaltmarsch/
├── core/        ← Kotlin Multiplatform shared engine (Android + iOS + watchOS → RuckCore.xcframework)
├── app/         ← Android Phone UI (Jetpack Compose, MapLibre, Health Connect, Foreground GPS Service)
├── wear/        ← Wear OS Watch UI (Wear Compose, Perimeter Compass, Wear Data Layer)
├── iosApp/      ← Xcode project (iPhone SwiftUI + Apple Watch SwiftUI + XCTests linked to RuckCore)
└── docs/        ← Architecture, Health Connect / HealthKit schema, and parity roadmap
```

### Why one `main` branch instead of separate `android` / `ios` branches?
- **No merge-conflict drift:** Editing a formula or data model in `:core` immediately updates Android, Wear OS, iPhone, and Apple Watch in the same commit.
- **No duplicate local clones on your Mac:** Open the repository root in **Android Studio** and open `iosApp/DerFuchsGewaltmarsch.xcodeproj` in **Xcode** on the **exact same folder**.
- **Short-lived feature branches only:** When building a larger feature (e.g., `feat/ios-live-map` or `feat/healthkit-sync`), branch from `main`, test locally, open a PR (so both `android-tests` and `ios-tests` run automatically in GitHub Actions), and merge back to `main`.

---

## 2. How Changes Flow Between Android & Apple

1. **Put all logic in `:core` (`core/src/commonMain`) first:**
   - Physics & biomechanics (`PandolfCalculator`, `KeytelCalculator`, `CorrectedMetCalculator`, `Vo2MaxCalculator`, `PostWorkoutInsightsCalculator`)
   - Safety & telemetry (`PackWeightSafety`, `AutoPauseDetector`, `GpsLocationFilter`, `ElevationTracker`, `GradeEstimator`, `LivePowerSmoother`, `StepCadenceTracker`, `SplitCalculator`)
   - History & merging (`WorkoutUnionMerger`, `HealthConnectOverlapResolver`)
   - Data & exports (`Workout`, `RuckSample`, `ProfileStoreRepository`, `FullBackupExporterImporter`, `GpxExporter`, `KmlExporter`, `CsvExporterImporter`, `WorkoutSyncProtocol`)
   - Keep `commonMain` free of `java.*`, `android.*`, or Gson. Add cross-platform unit tests in `core/src/commonTest`.
2. **Automatic Xcode rebuild when `:core` changes:**
   - `iosApp/scripts/build_ruckcore_if_needed.sh` runs during Xcode builds.
   - If you only edited SwiftUI files, it exits in `< 0.1s` (instant Simulator iterations).
   - If any file in `core/src/` or `core/build.gradle.kts` changed (or on a fresh clone), it automatically runs `./gradlew :core:assembleRuckCoreDebugXCFramework` to refresh `RuckCore.xcframework` for both iPhone and Apple Watch.
3. **Backward-compatible data everywhere:**
   - JSON backups (`FullBackupExporterImporter`) and GZIP workout sync payloads (`WorkoutSyncProtocol`) share the exact same schema and `MetricKeys` across Android and Apple — a backup exported from Android can be imported on iOS and vice versa.

---

## 3. Automated GitHub Actions CI (`.github/workflows/ci.yml` & `.github/workflows/ios-ci.yml`)

Pushes and pull requests to `main` run **two independent workflows** (both with `concurrency` auto-cancel and manual `workflow_dispatch` triggers so GitHub hosted macOS queue congestion never blocks Android/Wear status):

| Workflow & Job | Runner | Trigger | What It Verifies |
|---|---|---|---|
| `ci.yml` → `android-tests` | `ubuntu-latest` | Every push / PR to `main` | `:core:testAndroidHostTest`, `:app:testDebugUnitTest`, `:wear:testDebugUnitTest`, `:app:assembleDebug`, `:wear:assembleDebug` |
| `ios-ci.yml` → `ios-tests` | `macos-latest` | Changes in `core/**`, `iosApp/**`, Gradle files, or manual run | `:core:iosSimulatorArm64Test`, `:core:watchosSimulatorArm64Test` (or watchOS native compile), `:core:assembleRuckCoreDebugXCFramework`, iPhone `xcodebuild test` (`DerFuchsGewaltmarschTests`), Apple Watch `xcodebuild build` (`DerFuchsWatch`) |

---

## 4. Living Cross-Platform Feature Parity Checklist

Legend: **Shared** = identical KMP `:core` engine | **Done** = implemented in platform UI | **Next** = planned native UI work

| Capability | `:core` (KMP) | Android Phone (`:app`) | Wear OS (`:wear`) | iPhone (`iosApp`) | Apple Watch (`DerFuchsWatch`) |
|---|:---:|:---:|:---:|:---:|:---:|
| Pandolf Power & Calories, Corrected MET, VO2 Max | Shared | Done | Done | Done | Done |
| Heavy Pack Safety Warning (> 1/3 Body Weight) | Shared | Done | Done | Done | Done |
| Legal Software Agreement (EULA), Privacy Policy & Safety Disclaimer Gate/Viewer | Shared (`LegalDocuments` + `ProfileStoreState`) | Done (First-launch gate + Settings/About + Health Connect Rationale) | Synced via Phone | Done (First-launch gate + Profile Settings viewer) | Synced via Phone |
| Red Night Vision Theme + Bright-Green Compass `N` | Shared | Done | Done | Done | Done |
| Profiles, Units, Biometrics Persistence | Shared | Done (`SharedPreferences`) | Done (`DataLayer`) | Done (`NSUserDefaults`) | Done (`NSUserDefaults`) |
| Animated 5-Zone Pandolf Power Gauge (`hp` / `W`) + Experimental DTED/DEM Fast Slope | Shared (`TerrainDemSlopeEngine` + `TerrainSlopeFusion`) | Done (Terrarium DEM cache + tappable `DEM`/`BARO`/`GPS` Power Card switch + Settings toggle, Experimental & OFF by default) | Done (Screen 1 Top-Arc 5-Zone Power Meter; Barometer/GPS only — DEM mode not implemented on watches at this time) | Done (Terrarium DEM cache + tappable `DEM`/`BARO`/`GPS` Power Card switch + Settings toggle, Experimental & OFF by default) | Done (Screen 1 Top Half-Rounded-Rectangle 5-Zone Power Arch; Barometer/GPS only — DEM mode not implemented on watches at this time) |
| Watch Screen 1 Glanceable Power HUD, Single-Screen Pause/STOP & Double-Tap 10s Local Clock | Shared (`LivePowerSmoother`) | — | Done (Page 0 Glanceable Power HUD, Pause/STOP only on Page 0, 2× tap Ruck Time → 10s Local Time on Pages 0 & 1) | — | Done (Tab 0 Glanceable Power HUD, Pause/STOP only on Tab 0, 2× tap Ruck Time → 10s Local Time on Tabs 0 & 1) |
| Clean Pause Track Termination & Disjoint Multi-Segment Maps/Exports | Shared (`MetricKeys.SEGMENT_BREAK`) | Done (0 m bridge, segmented MapLibre + Samsung Health HC sync) | Done (0 m bridge, segmented Canvas) | Done (0 m bridge, segmented MapKit) | Done (0 m bridge, segmented MapKit) |
| Floating Bottom Actions + 1.5s Hold Pocket Lock | — | Done | Done | Done | — |
| Strict HR Gating (No Fabricated HR) | Shared | Done | Done | Done | Done |
| Stacked Merged History Cards (`⊕ N Merged`) | Shared | Done | — | Done | — |
| Progression Card (Weekly/Monthly/Yearly/All + 3×4 Metric Matrix) | Shared Formulas | Done | — | Done | — |
| Matching Fox App Icon, Map Location Marker & Fox+Gear Settings Header | — | Done | Done | Done | Done |
| GPX / KML / CSV / Full JSON Backup Export & Import | Shared | Done | — | Done (Share Sheet: GPX/KML/CSV + All-CSV & Full JSON Backup Export/Import) | — |
| Native Background GPS + Barometer + Pedometer | Filters Shared | Done (`ForegroundService`) | Done (`WearService`) | Done (`CoreLocation` + `CLHeading` + `CMAltimeter` + `CMPedometer`) | Done (`CoreLocation` + `CMAltimeter` + `CMPedometer` + `HKWorkoutSession`) |
| Live Map + Fox Marker + Double-Tap Lock + Half-Compass HUD | Projection Shared | Done (`MapLibre`) | Done (`MapLibre`) | Done (`MapKit` + Half-Compass Dome + Merged Scale/Heatmap Bar) | Done (`MapKit` + Perimeter North Arrow `N` + Full Android Data Fields + `SAT\|TOPO` + `TRUE\|MAG` + Crown Zoom + Bottom HUD) |
| Workout Details Route Map + Dual-Scale Sliding Time Scrubber | Math Shared | Done | — | Done (Route Map + Compact Elevation/Cadence/HR Swift Charts + Dual-Scale Scrubber) | — |
| OS Health Sync (Overlap-Free + Union Merge) | Merger Shared | Done (Health Connect) | Syncs via Phone | Done (`HealthKit` Read/Write + Overlap-Free Steps + Union Merge) | Live HR Done (`HKLiveWorkoutBuilder`) / Syncs via Phone |
| Phone ↔ Watch Live Sync | GZIP Codec Shared | Done (Wear Data Layer) | Done (Wear Data Layer) | Done (`WatchConnectivity` Live HR + Settings + GZIP Workouts) | Done (`WatchConnectivity` Live HR + Settings + GZIP Workouts) |
| Local Workout Database | Models Shared | Done (`Room`) | Done (`Room`/files) | Done (`LocalWorkoutStore` atomic JSON) | Done (`LocalWorkoutStore` atomic JSON) |

---

## 5. Local Verification Commands (Before Committing)

### Android & Wear OS
```bash
./gradlew :core:testAndroidHostTest :app:testDebugUnitTest :wear:testDebugUnitTest :app:assembleDebug :wear:assembleDebug
```

### KMP Apple Core + XCFramework (whenever `:core` changes)
```bash
./gradlew :core:iosSimulatorArm64Test
./gradlew :core:watchosSimulatorArm64Test
./gradlew :core:assembleRuckCoreDebugXCFramework
```

### Native Xcode iPhone Tests & Apple Watch Build
```bash
xcodebuild test \
  -project iosApp/DerFuchsGewaltmarsch.xcodeproj \
  -scheme DerFuchsGewaltmarsch \
  -destination 'platform=iOS Simulator,name=iPhone 18 Pro' \
  CODE_SIGNING_ALLOWED=NO

xcodebuild build \
  -project iosApp/DerFuchsGewaltmarsch.xcodeproj \
  -scheme DerFuchsWatch \
  -destination 'generic/platform=watchOS Simulator' \
  CODE_SIGNING_ALLOWED=NO
```
