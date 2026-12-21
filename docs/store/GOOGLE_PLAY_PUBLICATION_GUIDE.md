# Google Play Store Publication Guide — Der Fuchs Gevaltmarsch (Android & Wear OS)

This guide contains everything needed to prepare, configure, declare, and submit **Der Fuchs Gevaltmarsch** (Android Phone + Wear OS companion) to the **Google Play Console**.

---

## 1. Pre-Submission Engineering Checklist (From Code Review)

Complete these items before generating your signed release `.aab` bundles:

- [ ] **Change `applicationId` away from `com.example.*`:** Choose a real reverse-DNS ID you own (e.g., `com.<yourdomain>.derfuchsgevaltmarsch`) in **both** `app/build.gradle.kts` and `wear/build.gradle.kts`.
- [ ] **Match `:wear` `applicationId` to `:app`:** For Google Play Wear OS companion distribution and production Wear OS Data Layer sync, `:wear` **must** use the **identical `applicationId`** as `:app` and be signed with the **same upload key**, while using a **unique `versionCode`** (e.g., Phone `10001`, Wear `20001`).
- [x] **Remove 9 unused Health Connect `READ_*` permissions** from `app/src/main/AndroidManifest.xml` (`READ_EXERCISE`, `READ_DISTANCE`, `READ_ELEVATION_GAINED`, `READ_ACTIVE_CALORIES_BURNED`, `READ_TOTAL_CALORIES_BURNED`, `READ_SPEED`, `READ_POWER`, `READ_VO2_MAX`, `READ_HEART_RATE`).
- [x] **Remove restricted permissions not required for foreground workout tracking:** Removed `ACCESS_BACKGROUND_LOCATION` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` from `app/src/main/AndroidManifest.xml` and directed users to App Details (`Battery → Unrestricted`) instead.
- [ ] **Resolve map tile licensing:** Replace unauthenticated `server.arcgisonline.com` tile URLs in `SatelliteMapView.kt` and `LiveMapPane.kt` with a licensed tile key + on-map attribution (ArcGIS Location Platform, MapTiler, Stadia, or OpenTopoMap/OSM compliant tile provider).
- [x] **Configure R8 Minification & ProGuard Rules:** Created `app/proguard-rules.pro` & `wear/proguard-rules.pro` with `-keep` rules for Gson/Room/KMP/MapLibre and enabled `isMinifyEnabled = true` and `isShrinkResources = true` on `:app` and `:wear`.
- [ ] **Configure Release Signing & Play App Signing:** Set up a local/CI upload keystore outside Git, test signed release `.aab` builds on physical devices, and enroll in **Google Play App Signing**.
- [x] **Narrow `FileProvider` & Auto-Backup:** Restricted `app/src/main/res/xml/file_paths.xml` to export subdirectories and configured strict allow-list `backup_rules.xml` / `data_extraction_rules.xml` (excluding Room GPS/health DBs from cloud backup).
- [ ] **Host Legal URLs publicly:** Publish `docs/legal/PRIVACY_POLICY.md`, `docs/legal/TERMS_OF_USE.md`, and `docs/legal/SAFETY_DISCLAIMER.md` on a public HTTPS URL (e.g., GitHub Pages).

---

## 2. Store Listing Copy (Copy-Paste Ready)

- **App Name (max 30 chars):** `Der Fuchs Gevaltmarsch` *(22 chars)*
- **Short Description (max 80 chars):** `Load-carriage rucking tracker with Pandolf power, live maps, Wear OS & Health.` *(78 chars)*
- **Category:** `Health & Fitness`
- **Tags:** `Fitness`, `Hiking`, `Walking`, `Running`, `GPS`, `Wear OS`
- **Pricing / Ads:** Free (or Paid) • **Contains Ads:** `No` • **In-App Purchases:** `No`

### Full Description (max 4,000 chars)
```text
Der Fuchs Gevaltmarsch is a purpose-built rucking and weighted load-carriage tracker for Android phones and Wear OS watches.

Standard running apps ignore pack weight and terrain drag. Der Fuchs models real load-carriage biomechanics so your power, calories, pace, elevation, and progression reflect the true work of moving under load.

KEY FEATURES
• Pandolf Load-Carriage Physics & Live Power Meter: Real-time 5-zone Pandolf metabolic Power Meter in Horsepower (hp) or Watts (W), powered by open-source DTED/DEM terrain slope fusion with seamless barometer/GPS fallback.
• Built for Heavy Packs & Field Ergonomics: Quick pack-weight presets, terrain resistance factors (paved road, dirt trail, gravel, snow, sand, swamp), Heavy Pack Safety Warning (> 1/3 body weight), and 1.5-second hold Pocket Lock with manual high-brightness override.
• Full-Screen Live Maps & Half-Compass HUD: Satellite & Topographic maps, thermal speed heatmap routes, heading-up compass sync (True/Magnetic North), dynamic scale bar, and double-tap camera follow lock.
• Wear OS Companion App: Standalone GPS + optical heart rate + barometer tracking on your wrist with a Screen 1 Glanceable Top-Arc Power HUD, double-tap elapsed time for a 10-second local clock peek, full Telemetry Data HUD + rotating Perimeter Compass, Live Map, and automatic Wear Data Layer sync.
• Red Night Vision Mode: Low-light tactical crimson palette across phone and watch (while keeping North bright green for instant orientation).
• Strict Heart Rate Integrity: Connects optional Bluetooth Low Energy (BLE) HR chest straps/armbands or Wear OS optical HR—never fabricates heart rate data when unpaired.
• Bidirectional Health Connect Sync: Exports complete ruck sessions with GPS routes, laps, distance, elevation, Pandolf power, RMR-split calories, and overlap-free steps—plus automatic phone+watch overlap union deduplication and body composition / resting HR import.
• Interactive Progression & Offline Backups: 3×4 weekly/monthly/yearly/all-time progression matrix, compact post-workout elevation/cadence/HR charts with dual-scale sliding timeframe scrubber, and full GPX, KML, CSV, and JSON backup exports.
• Privacy-First & Offline-Ready: No account required, no ads, no analytics trackers, and all workouts stay locally on your device.

SAFETY NOTICE: Der Fuchs Gevaltmarsch is a general fitness telemetry tool—not a medical device or primary life-safety navigation instrument. Always consult a physician before heavy load-carriage training and carry independent navigation gear outdoors.
```

---

## 3. Required Graphics & Screenshots

| Asset | Specification | Notes |
|---|---|---|
| **App Icon** | `512 × 512 px`, 32-bit PNG (no alpha), ≤ 1 MB | Export Fox launcher icon |
| **Feature Graphic** | `1024 × 500 px`, PNG/JPEG | Show Fox emblem + Live Power Meter + Map HUD |
| **Phone Screenshots** | 4–8 screenshots, `1080 × 1920 px` or `1080 × 2400 px` (16:9 or 9:16) | Home + Progression, Active Ruck + Power Meter, Full-Screen Map + Half-Compass, Workout Details + Scrubber, Red Night Vision |
| **Wear OS Screenshots** | **Mandatory** for Wear OS track: 2–6 circular screenshots (`384 × 384 px` min, 1:1, black circular bezel, no watch hardware frame) | Screen 1 Top-Arc Power HUD, Screen 2 Perimeter Compass HUD, Screen 3 Live Map, Red Night Vision |

---

## 4. Google Play Data Safety Form Answers

| Play Console Question | Recommended Answer |
|---|---|
| **Does your app collect or share any of the required user data types?** | **No** *(all workout, GPS, biometric, and Health Connect data is stored and processed solely on-device; no data is transmitted to developer servers).* Note: Disclose in Privacy Policy that map & optional DEM tile servers receive standard HTTPS tile coordinate requests (`z/x/y`) and IP address, and Android Auto Backup if enabled. |
| **Does your app provide an account creation feature?** | **No** (no accounts / no login; Account Deletion URL not required). |
| **Is all data encrypted in transit?** | **Yes** (all optional tile downloads use HTTPS/TLS). |
| **Can users request data deletion?** | Users can delete all data anytime locally inside the app or by uninstalling. |

---

## 5. Health Apps Declaration & Health Connect Approval Matrix

In **Play Console → App content → Health apps**, check:
- **Activity and fitness** (rucking workouts, steps, pace, distance, elevation, power, calories, heart rate, VO2 Max, body measurements).
- Confirm the app is **NOT** a medical device.

In **Health Connect Access Request Form**, declare **only** the permissions remaining in `AndroidManifest.xml` after removing the 9 unused `READ_*` permissions:

| Health Connect Permission | Direction | User-Facing Purpose / Justification |
|---|---|---|
| `WRITE_EXERCISE` & `WRITE_EXERCISE_ROUTE` | Write | Saves completed ruck sessions with active laps and GPS route tracks to Health Connect. |
| `WRITE_DISTANCE`, `WRITE_ELEVATION_GAINED`, `WRITE_SPEED`, `WRITE_POWER` | Write | Records ruck distance, elevation climb, speed samples, and Pandolf load-carriage metabolic power. |
| `WRITE_ACTIVE_CALORIES_BURNED`, `WRITE_TOTAL_CALORIES_BURNED` | Write | Records RMR-split active and total Pandolf/Keytel calorie expenditure. |
| `READ_STEPS` & `WRITE_STEPS` | Read + Write | `READ_STEPS` checks existing step intervals so written ruck steps never double-count or overlap with watch/system pedometers. |
| `WRITE_HEART_RATE`, `WRITE_VO2_MAX` | Write | Saves real optical watch or BLE chest-strap heart rate and estimated VO2 Max (strictly gated; never written without real HR). |
| `READ_RESTING_HEART_RATE` | Read | Imports Resting HR for Karvonen `%HRR` zones, VO2 Max estimation, and recovery time insights. |
| `READ_HEIGHT`, `WRITE_HEIGHT`, `READ_WEIGHT`, `WRITE_WEIGHT`, `READ_BODY_FAT`, `WRITE_BODY_FAT`, `READ_LEAN_BODY_MASS`, `WRITE_LEAN_BODY_MASS` | Read + Write | Syncs body biometrics for accurate Pandolf / Müller Corrected MET equations and plots body composition on the Progression chart. |
| `READ_HEALTH_DATA_HISTORY` | Read | Allows users to view multi-month / 1-year body composition and resting HR history on the Yearly / All-Time Progression graph. |

**Important:** Ensure `PermissionsRationaleActivity` accurately lists every permission above (already updated in this pass) and link your public Privacy Policy URL in Play Console.

---

## 6. Foreground Service Declaration (`FOREGROUND_SERVICE_LOCATION` & Wear `FOREGROUND_SERVICE_HEALTH`)

In **Play Console → App content → Foreground service permissions**:
- **Phone (`location`):** User explicitly taps *Start Phone Ruck* to begin recording an outdoor GPS workout. A persistent ongoing notification displays live distance, pace, and elapsed time until the user taps *Stop & Save*. Attach a short 20–30 second screen recording showing start → lock screen / notification → stop.
- **Wear OS (`location|health`):** User explicitly taps *Start* on the watch to record GPS + optical heart rate + pedometer telemetry with an active Wear OS `OngoingActivity` chip until stopped.

---

## 7. Google Play Testing & Rollout Track Checklist

1. Create **Internal Testing** release first with both Phone `.aab` and Wear OS `.aab` (matching `applicationId`, distinct `versionCode`).
2. Test installing from Play Internal Testing on both a physical Android phone and Wear OS watch — verify Wear Data Layer sync works with the Play App Signing certificate!
3. If using a new Personal Play Developer account (created after Nov 2023), complete Google Play's **12-tester / 14-day Closed Testing** requirement before applying for Production access.
4. Submit **Wear OS** opt-in review (`Release → Setup → Advanced settings → Form factors → Wear OS`).
