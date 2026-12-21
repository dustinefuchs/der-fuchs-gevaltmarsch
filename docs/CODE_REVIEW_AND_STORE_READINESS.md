# Full Code Review & Store-Readiness Audit — Der Fuchs Gevaltmarsch

**Audit Scope:** `:core` (KMP), `:app` (Android Phone), `:wear` (Wear OS), `iosApp/DerFuchsGevaltmarsch` (iPhone), and `iosApp/DerFuchsWatch` (Apple Watch).  
**Target Stores:** Google Play Store (Android + Wear OS) & Apple App Store (iOS + watchOS).

---

## 1. Executive Summary & Architectural Strengths

Overall, the core architecture is unusually strong and well-disciplined for a 4-platform fitness application:

- **Unified Physics & Telemetry in `:core`:** Pandolf load-carriage biomechanics, Keytel HR energy, Corrected MET (Müller / Mifflin-St Jeor), VO2 Max, `GpsLocationFilter`, `ElevationTracker`, `GradeEstimator`, `TerrainDemSlopeEngine`, `TerrainSlopeFusion`, `LivePowerSmoother`, `AutoPauseDetector`, `WorkoutUnionMerger`, and `HealthConnectOverlapResolver` are shared across all four targets with cross-platform unit tests.
- **Privacy-by-Design Architecture:** Zero user accounts, zero login walls, zero cloud tracking servers, zero ad SDKs, and zero third-party analytics SDKs. Workouts, biometrics, and GPS routes stay locally on-device (plus user-initiated Health Connect / Apple Health sync and user-initiated exports).
- **Strict Heart Rate Gating & Pause Integrity:** Real HR is never fabricated; pause windows terminate GPS/distance/elevation/step/calorie recording cleanly (`SEGMENT_BREAK`) and avoid Samsung Health `EXERCISE_SEGMENT_TYPE_PAUSE` incompatibilities.
- **Safe Schema Evolution:** Room database (`WorkoutDatabase`, v1→v5) uses additive-only `Migration`s with no destructive fallback; `extraMetrics` envelopes and `.normalized()` guards protect backward compatibility across backups and watch sync.
- **Safety & Ergonomics:** Built-in Heavy Pack Safety Warning (`> 1/3` body weight), 1.5 s hold anti-accidental-touch Pocket Lock, and full Red Night Vision support across phones and watches.

However, **before submitting builds to Google Play or Apple App Store**, there are **8 release blockers** and **8 high-priority security/compliance items** that must be resolved.

---

## 2. Release Blockers (Must Fix Before Store Submission)

### B1. Placeholder `com.example.*` Identifiers & Wear OS `applicationId` Mismatch (Google Play + Apple App Store)
- **Locations:**
  - `app/build.gradle.kts` (`applicationId = "com.example.derfuchsgevaltmarsch"`)
  - `wear/build.gradle.kts` (`applicationId = "com.example.derfuchsgevaltmarsch.wear"`)
  - `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj` (`com.example.derfuchsgevaltmarsch.ios`, `com.example.derfuchsgevaltmarsch.ios.watchkitapp`)
  - `iosApp/DerFuchsWatch/Info.plist` (`WKCompanionAppBundleIdentifier = com.example.derfuchsgevaltmarsch.ios`)
- **Why it blocks release:**
  1. Both Google Play Console and App Store Connect reject `com.example.*` package names / bundle IDs. You must choose a reverse-DNS domain you own (e.g., `com.<yourdomain>.derfuchsgevaltmarsch` or `io.github.<username>.derfuchsgevaltmarsch`).
  2. **Wear OS Multi-APK / Data Layer Requirement:** On Google Play, a companion Wear OS app listed under the same Play Store entry **and** communicating via the Wear OS Data Layer (`DataClient`/`MessageClient`) in production **must share the exact same `applicationId` and signing key as `:app`**, while using a **distinct `versionCode`** (e.g., Phone `10001`, Wear `20001`). Note: Kotlin `namespace` can stay distinct (`...wear`), only `applicationId` must match!

### B2. Missing Apple Privacy Manifest (`PrivacyInfo.xcprivacy`) on iPhone & Apple Watch (Apple App Store)
- **Locations:** `iosApp/DerFuchsGevaltmarsch/` and `iosApp/DerFuchsWatch/`
- **Why it blocks release:** Since May 2024, Apple rejects uploads (`ITMS-91053`) that use Required Reason APIs — specifically `UserDefaults` (used in `AppleSettingsProfileStorage`, `RuckAppStore`, and `WatchRuckStore`) — without a `PrivacyInfo.xcprivacy` file in each target bundle declaring:
  - `NSPrivacyTracking = false`
  - `NSPrivacyTrackingDomains = []`
  - `NSPrivacyCollectedDataTypes = []` (confirming no developer-collected data leaves the device)
  - `NSPrivacyAccessedAPITypes` → `NSPrivacyAccessedAPICategoryUserDefaults` with reason `CA92.1` (and `NSPrivacyAccessedAPICategoryFileTimestamp` with `C617.1` if file attributes are queried).

### B3. Missing HealthKit Entitlement on Apple Watch Target (`DerFuchsWatch`) (Apple App Store)
- **Locations:** `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj`, `iosApp/DerFuchsWatch/WatchSensorManager.swift`
- **Why it blocks release:** `WatchSensorManager.swift` creates `HKWorkoutSession` and `HKLiveWorkoutBuilder`, and `DerFuchsWatch/Info.plist` declares `NSHealthShareUsageDescription` / `NSHealthUpdateUsageDescription`, yet `project.pbxproj` only attaches `CODE_SIGN_ENTITLEMENTS` to the iPhone target (`DerFuchsGevaltmarsch.entitlements`). Add `iosApp/DerFuchsWatch/DerFuchsWatch.entitlements` with `com.apple.developer.healthkit = true` and link it in both Debug and Release configurations of `DerFuchsWatch`.

### B4. 9 Unused Health Connect `READ_*` Permissions in `app/src/main/AndroidManifest.xml` (Google Play)
- **Locations:** `app/src/main/AndroidManifest.xml` (lines 24–42) vs. `app/src/main/java/com/example/derfuchsgevaltmarsch/sync/HealthConnectManager.kt`
- **Why it blocks release:** Google Play's Health Connect approval process strictly enforces least-privilege access and audits every declared `android.permission.health.*` permission. The manifest declares **9 `READ_*` permissions that `HealthConnectManager` never requests or uses**:
  - `READ_EXERCISE`, `READ_DISTANCE`, `READ_ELEVATION_GAINED`, `READ_ACTIVE_CALORIES_BURNED`, `READ_TOTAL_CALORIES_BURNED`, `READ_SPEED`, `READ_POWER`, `READ_VO2_MAX`, `READ_HEART_RATE`.
- **Fix:** Remove those 9 unused `READ_*` lines from `app/src/main/AndroidManifest.xml` before submitting the Health Connect Access Request Form in Play Console. Keep only the permissions actually requested by `HealthConnectManager` (listed in `docs/store/GOOGLE_PLAY_PUBLICATION_GUIDE.md`).

### B5. Google Play Restricted Permissions: `ACCESS_BACKGROUND_LOCATION` & `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Google Play)
- **Locations:** `app/src/main/AndroidManifest.xml` (lines 8, 14) and `app/src/main/java/com/example/derfuchsgevaltmarsch/MainActivity.kt` (lines 175–201, 400–451)
- **Why it blocks release:**
  1. **`ACCESS_BACKGROUND_LOCATION`:** Active phone ruck tracking runs in a **Foreground Service** (`PhoneRuckTrackingService` with `android:foregroundServiceType="location"`). On Android 10+, a location foreground service started while the app is visible continues receiving GPS while the screen is off or locked using only `ACCESS_FINE_LOCATION` — it does **not** require `ACCESS_BACKGROUND_LOCATION`. Declaring `ACCESS_BACKGROUND_LOCATION` subjects the app to Google Play's strict Background Location review (prominent disclosure modal + YouTube video demo) and is commonly rejected for user-initiated workout trackers.
  2. **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`:** Google Play restricts this permission to a narrow whitelist of core system/messaging apps and regularly rejects fitness trackers that declare it.
- **Recommended Fix:** Remove both permissions from `AndroidManifest.xml`, remove the `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` direct dialog, and instead open `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` / App Details (`Battery → Unrestricted`) with clear user guidance (which requires no restricted permission).

### B6. Esri ArcGIS Online Map Tile Terms & Missing Attribution (Android Phone & Wear OS)
- **Locations:**
  - `app/src/main/java/com/example/derfuchsgevaltmarsch/ui/SatelliteMapView.kt` (lines 1011, 1017)
  - `wear/src/main/java/com/example/derfuchsgevaltmarsch/wear/presentation/LiveMapPane.kt` (lines 105, 107)
- **Why it blocks release:** Both files load raster map tiles directly from `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/...` and `World_Topo_Map/...` without an Esri API key, commercial license, or on-map Esri attribution. Esri's public REST endpoints are governed by Esri's Master Agreement and require an ArcGIS Location Platform account/license + visible attribution for published mobile apps.
- **Options:**
  1. Register an ArcGIS Location Platform commercial/developer API key and display required Esri attribution on-map, **or**
  2. Switch Android/Wear raster/vector tiles to a store-licensed tile provider (e.g., MapTiler, Stadia Maps, Thunderforest, or OpenStreetMap/OpenTopoMap tile service compliant with tile usage policies) with visible attribution. *(Note: iPhone and Apple Watch use native Apple `MapKit`, which is already licensed under the Apple Developer Program.)*
- **Note on DEM Tiles:** AWS/Mapzen Terrain Tiles (`s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png`) are hosted on the Registry of Open Data on AWS under permissive open-data terms — attribution for Mapzen/USGS/SRTM/GMTED/ETOPO1 is now included in the in-app Legal & Attributions screen.

### B7. iOS `TARGETED_DEVICE_FAMILY` & Missing Export Compliance Key (Apple App Store)
- **Locations:** `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj` (lines 494, 517), `iosApp/DerFuchsGevaltmarsch/Info.plist`, `iosApp/DerFuchsWatch/Info.plist`
- **Why it blocks release:**
  1. `TARGETED_DEVICE_FAMILY = "1,2"` declares both iPhone and iPad support, while `Info.plist` only permits `UIInterfaceOrientationPortrait`. App Store Connect rejects iPad-capable apps that neither support all 4 orientations (`UISupportedInterfaceOrientations~ipad`) nor set `UIRequiresFullScreen = true` (`ITMS-90474`). Either set `TARGETED_DEVICE_FAMILY = "1"` (iPhone-only + Apple Watch, recommended for v1.0) or add full iPad orientation/layout testing and iPad screenshots.
  2. Add `<key>ITSAppUsesNonExemptEncryption</key><false/>` to both iPhone and Apple Watch `Info.plist` files (standard HTTPS/TLS qualifies as exempt) to avoid manual export compliance holds on every TestFlight/App Store build.

### B8. Android Release Signing, R8 Minification & Missing `app/proguard-rules.pro` (Google Play)
- **Locations:** `app/build.gradle.kts`, `wear/build.gradle.kts`, `app/src/main/keepRules/rules.keep`
- **Why it blocks release:**
  - `app/build.gradle.kts` references `proguard-rules.pro`, which does not exist on disk (`app/src/main/keepRules/rules.keep` exists instead and contains only comments).
  - `isMinifyEnabled = false` on both `:app` and `:wear`. Enabling R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) is strongly recommended for release AABs, **but** requires explicit `-keep` rules for Gson-serialized models (`Workout`, `RuckSample`, `WorkoutSplit`, `ProfileStoreState`, `SettingsProfile`, `BodyCompositionSample`, `FullBackupArchive`) and Room entities, plus testing the minified release build end-to-end before upload.
  - Configure release signing (via local/CI keystore properties outside Git — never commit `.jks`/passwords) and enable Google Play App Signing.

---

## 3. High-Priority Security, Privacy & Code Quality Findings

| ID | Severity | Area | Finding & Recommendation |
|---|---|---|---|
| **H1** | High | Android Security | `app/src/main/res/xml/file_paths.xml` exposes `<files-path name="internal_files" path="." />` via `FileProvider`. Narrow to a dedicated subdirectory (e.g., `cache-path` `exports/` and `downloads/`) so arbitrary internal files can never be exposed by URI. |
| **H2** | High | Android Privacy | `android:allowBackup="true"` with empty template `backup_rules.xml` & `data_extraction_rules.xml` causes Room workouts/GPS routes and SharedPreferences to auto-backup to Google Drive. Either explicitly exclude sensitive health/location DBs from cloud backup (`<exclude domain="database" path="ruck_workout_database"/>`) or disclose Android Auto Backup in your Privacy Policy and Play Data Safety form. |
| **H3** | High | Health Connect | `PermissionsRationaleActivity.kt` previously omitted several active permissions (`RestingHeartRate`, `Steps` overlap check, `TotalCalories`, `Speed`, `Power`, `VO2 Max`, `ExerciseRoute`, `READ_HEALTH_DATA_HISTORY`). **Fixed in this commit** — updated to match every active permission and link to full Legal & Privacy details. |
| **H4** | Medium | iOS App Review | `ProfileSettingsView.swift` exposes `Simulated Trail GPS (Demo Mode)` in production builds. Wrap the simulated GPS toggle in `#if DEBUG` (or clearly separate optional Sample Dataset from live GPS simulation) so Apple reviewers don't flag Guideline 2.1/2.2. |
| **H5** | Medium | iOS Permissions | Both `iosApp/DerFuchsGevaltmarsch/Info.plist` and `iosApp/DerFuchsWatch/Info.plist` declare `NSLocationAlwaysAndWhenInUseUsageDescription`, while `AppleSensorManager.swift` and `WatchSensorManager.swift` only request `requestWhenInUseAuthorization()` (with `allowsBackgroundLocationUpdates = true`). This works well for workout sessions — document it clearly in App Review Notes so reviewers know why `When In Use` + `location` background mode is used. |
| **H6** | Medium | Android Target SDK | `targetSdk = 35` meets Google Play's current 2025/2026 requirement; plan to bump `targetSdk = 36` on both `:app` and `:wear` before August 2026 (`compileSdk` on `:wear` is currently 35 vs. 36 on `:app`). |
| **H7** | Low | Maintainability | Large screen files (`SettingsScreen.kt` 2,109 lines, `WorkoutDetailScreen.kt` 2,064 lines, `PhoneRuckTrackingService.kt` 1,754 lines, `WearApp.kt` 1,747 lines, `RuckAppStore.swift` 1,731 lines) would benefit post-v1.0 from splitting into smaller feature files for faster Compose/SwiftUI previews and easier maintenance. |
| **H8** | Low | Release Polish | Verify `Log.d`/`Log.i` calls in `TerrariumDemTileCache.kt` and `WearWorkoutOutbox.kt` do not log sensitive coordinates or biometric values (current logs only log tile Z/X/Y, byte counts, and UUIDs — safe, and strip `Log.d` via R8 `assumenosideeffects` in release builds). |

---

## 4. What Was Addressed Immediately in This Pass

1. **Full Legal Documentation Suite (`docs/legal/`):** Authored publishable, web-ready `PRIVACY_POLICY.md`, `TERMS_OF_USE.md` (Software License Agreement / EULA), and `SAFETY_DISCLAIMER.md` (Health, Medical, Heavy Load-Carriage & Outdoor Navigation Disclaimer).
2. **Store Publication Kits (`docs/store/`):** Authored step-by-step `GOOGLE_PLAY_PUBLICATION_GUIDE.md` and `APPLE_APP_STORE_PUBLICATION_GUIDE.md` covering store listings, Data Safety / Privacy Nutrition Labels, Health Connect & HealthKit review notes, screenshots, and release checklists.
3. **In-App Legal Software Agreement, Privacy Policy, Disclaimers & Attributions:**
   - Shared canonical legal text & versioned acceptance state (`legalAgreementAcceptedVersion`, `legalAgreementAcceptedAtEpochMillis`) in `:core` (`LegalDocuments.kt`, `ProfileStoreState`, `ProfileStoreRepository`).
   - First-launch Legal Agreement & Safety Disclaimer acceptance flow + full on-demand **Legal, Privacy & Disclaimers** screens in both **Android (`:app`)** and **iOS (`iosApp`)** (accessible anytime from Settings and About, with full Red Night Vision support).
   - Updated Android `PermissionsRationaleActivity.kt` to accurately disclose every active Health Connect permission.
