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

However, **before submitting builds to Google Play or Apple App Store**, **6 of the original 8 release blockers** and **4 high-priority security/compliance items** have now been resolved in code; **2 blockers (`B1`, `B6`) plus final release signing & legal URL hosting** remain for developer input.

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

### B2. ~~Missing Apple Privacy Manifest (`PrivacyInfo.xcprivacy`) on iPhone & Apple Watch~~ — RESOLVED
- **Locations:** `iosApp/DerFuchsGevaltmarsch/PrivacyInfo.xcprivacy`, `iosApp/DerFuchsWatch/PrivacyInfo.xcprivacy`, `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj`
- **Resolution:** Created and registered `PrivacyInfo.xcprivacy` in both targets' *Copy Bundle Resources* phases declaring `NSPrivacyTracking = false`, `NSPrivacyCollectedDataTypes = []`, `NSPrivacyAccessedAPICategoryUserDefaults` (`CA92.1`), and `NSPrivacyAccessedAPICategoryFileTimestamp` (`C617.1`).

### B3. ~~Missing HealthKit Entitlement on Apple Watch Target (`DerFuchsWatch`)~~ — RESOLVED
- **Locations:** `iosApp/DerFuchsWatch/DerFuchsWatch.entitlements`, `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj`
- **Resolution:** Added `DerFuchsWatch.entitlements` with `com.apple.developer.healthkit = true` and wired `CODE_SIGN_ENTITLEMENTS` into both Debug and Release configurations of `DerFuchsWatch`.

### B4. ~~9 Unused Health Connect `READ_*` Permissions in `app/src/main/AndroidManifest.xml`~~ — RESOLVED
- **Locations:** `app/src/main/AndroidManifest.xml`
- **Resolution:** Removed all 9 unused `READ_*` permissions (`READ_EXERCISE`, `READ_DISTANCE`, `READ_ELEVATION_GAINED`, `READ_ACTIVE_CALORIES_BURNED`, `READ_TOTAL_CALORIES_BURNED`, `READ_SPEED`, `READ_POWER`, `READ_VO2_MAX`, `READ_HEART_RATE`) so the manifest matches `HealthConnectManager` 1:1.

### B5. ~~Google Play Restricted Permissions: `ACCESS_BACKGROUND_LOCATION` & `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`~~ — RESOLVED
- **Locations:** `app/src/main/AndroidManifest.xml`, `MainActivity.kt`, `PhoneRuckTrackingService.kt`, `PhoneRecordRuckScreen.kt`
- **Resolution:** Removed both restricted permissions from `AndroidManifest.xml` and removed the `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent. Active phone tracking uses Play-compliant `ACCESS_FINE_LOCATION` + `FOREGROUND_SERVICE_LOCATION`, and the Lock-Screen readiness card guides users directly to App Details (`Battery → Unrestricted`).

### B6. Esri ArcGIS Online Map Tile Terms & Missing Attribution (Android Phone & Wear OS) — OPEN (Requires Provider Choice)
- **Locations:**
  - `app/src/main/java/com/example/derfuchsgevaltmarsch/ui/SatelliteMapView.kt` (lines 1011, 1017)
  - `wear/src/main/java/com/example/derfuchsgevaltmarsch/wear/presentation/LiveMapPane.kt` (lines 105, 107)
- **Why it blocks release:** Both files load raster map tiles directly from `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/...` and `World_Topo_Map/...` without an Esri API key, commercial license, or on-map Esri attribution. Esri's public REST endpoints are governed by Esri's Master Agreement and require an ArcGIS Location Platform account/license + visible attribution for published mobile apps.
- **Options:**
  1. Register an ArcGIS Location Platform commercial/developer API key and display required Esri attribution on-map, **or**
  2. Switch Android/Wear raster/vector tiles to a store-licensed tile provider (e.g., MapTiler, Stadia Maps, Thunderforest, or OpenStreetMap/OpenTopoMap tile service compliant with tile usage policies) with visible attribution. *(Note: iPhone and Apple Watch use native Apple `MapKit`, which is already licensed under the Apple Developer Program.)*
- **Note on DEM Tiles:** AWS/Mapzen Terrain Tiles (`s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png`) are hosted on the Registry of Open Data on AWS under permissive open-data terms — attribution for Mapzen/USGS/SRTM/GMTED/ETOPO1 is now included in the in-app Legal & Attributions screen.

### B7. ~~iOS `TARGETED_DEVICE_FAMILY` & Missing Export Compliance Key~~ — RESOLVED
- **Locations:** `iosApp/DerFuchsGevaltmarsch.xcodeproj/project.pbxproj`, `iosApp/DerFuchsGevaltmarsch/Info.plist`, `iosApp/DerFuchsWatch/Info.plist`
- **Resolution:** Set `TARGETED_DEVICE_FAMILY = 1` (iPhone-only + Apple Watch for v1.0) in both Debug and Release configurations, and added `<key>ITSAppUsesNonExemptEncryption</key><false/>` to both `Info.plist` files.

### B8. Android Release Signing, R8 Minification & ProGuard Rules — PARTIALLY RESOLVED (R8 Done; Release Keystore Open)
- **Locations:** `app/build.gradle.kts`, `wear/build.gradle.kts`, `app/proguard-rules.pro`, `wear/proguard-rules.pro`
- **Resolved:** Created `app/proguard-rules.pro` and `wear/proguard-rules.pro` with explicit `-keep` rules for Gson, Room, `kotlinx.serialization`, `:core` models, and MapLibre (plus release `Log.v`/`Log.d` stripping), and enabled `isMinifyEnabled = true` and `isShrinkResources = true` on both `:app` and `:wear` release builds.
- **Remaining:** Configure release signing keystore properties outside Git (never commit `.jks`/passwords) and enroll in Google Play App Signing.

---

## 3. High-Priority Security, Privacy & Code Quality Findings

| ID | Severity | Area | Finding & Recommendation |
|---|---|---|---|
| **H1** | ~~High~~ Resolved | Android Security | Narrowed `app/src/main/res/xml/file_paths.xml` to `cache-path` `exports/`, `external-files-path` `Download/DerFuchsGevaltmarsch/`, and `files-path` `DerFuchsGevaltmarsch/`, and moved temporary backup shares in `SettingsScreen.kt` to `cacheDir/exports/`. |
| **H2** | ~~High~~ Resolved | Android Privacy | Configured strict allow-list `backup_rules.xml` & `data_extraction_rules.xml`: cloud backup includes only `ruck_settings_profiles_prefs.xml` (excluding Room GPS/health databases), while Android 12+ local device-to-device transfer includes both prefs and `ruck_workout_database`. |
| **H3** | ~~High~~ Resolved | Health Connect | Updated `PermissionsRationaleActivity.kt` to match every active permission and link to full Legal & Privacy details. |
| **H4** | ~~Medium~~ Resolved | iOS App Review | Wrapped `Simulated Trail GPS (Debug Only)` in `ProfileSettingsView.swift` inside `#if DEBUG` so it is excluded from Release builds. |
| **H5** | Medium | iOS Permissions | Both `iosApp/DerFuchsGevaltmarsch/Info.plist` and `iosApp/DerFuchsWatch/Info.plist` declare `NSLocationAlwaysAndWhenInUseUsageDescription`, while `AppleSensorManager.swift` and `WatchSensorManager.swift` only request `requestWhenInUseAuthorization()` (with `allowsBackgroundLocationUpdates = true`). This works well for workout sessions — document it clearly in App Review Notes so reviewers know why `When In Use` + `location` background mode is used. |
| **H6** | Medium | Android Target SDK | `targetSdk = 35` meets Google Play's current 2025/2026 requirement; plan to bump `targetSdk = 36` on both `:app` and `:wear` before August 2026 (`compileSdk` on `:wear` is currently 35 vs. 36 on `:app`). |
| **H7** | Low | Maintainability | Large screen files (`SettingsScreen.kt` 2,109 lines, `WorkoutDetailScreen.kt` 2,064 lines, `PhoneRuckTrackingService.kt` 1,754 lines, `WearApp.kt` 1,747 lines, `RuckAppStore.swift` 1,731 lines) would benefit post-v1.0 from splitting into smaller feature files for faster Compose/SwiftUI previews and easier maintenance. |
| **H8** | ~~Low~~ Resolved | Release Polish | Stripped `Log.v` and `Log.d` via R8 `-assumenosideeffects` in both `app/proguard-rules.pro` and `wear/proguard-rules.pro`. |

---

## 4. What Was Addressed Immediately in This Pass

1. **Full Legal Documentation Suite (`docs/legal/`):** Authored publishable, web-ready `PRIVACY_POLICY.md`, `TERMS_OF_USE.md` (Software License Agreement / EULA), and `SAFETY_DISCLAIMER.md` (Health, Medical, Heavy Load-Carriage & Outdoor Navigation Disclaimer).
2. **Store Publication Kits (`docs/store/`):** Authored step-by-step `GOOGLE_PLAY_PUBLICATION_GUIDE.md` and `APPLE_APP_STORE_PUBLICATION_GUIDE.md` covering store listings, Data Safety / Privacy Nutrition Labels, Health Connect & HealthKit review notes, screenshots, and release checklists.
3. **In-App Legal Software Agreement, Privacy Policy, Disclaimers & Attributions:**
   - Shared canonical legal text & versioned acceptance state (`legalAgreementAcceptedVersion`, `legalAgreementAcceptedAtEpochMillis`) in `:core` (`LegalDocuments.kt`, `ProfileStoreState`, `ProfileStoreRepository`).
   - First-launch Legal Agreement & Safety Disclaimer acceptance flow + full on-demand **Legal, Privacy & Disclaimers** screens in both **Android (`:app`)** and **iOS (`iosApp`)** (accessible anytime from Settings and About, with full Red Night Vision support).
   - Updated Android `PermissionsRationaleActivity.kt` to accurately disclose every active Health Connect permission.
