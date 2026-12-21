# Apple App Store Publication Guide — Der Fuchs Gevaltmarsch (iPhone & Apple Watch)

This guide contains everything needed to prepare, configure, declare, and submit **Der Fuchs Gevaltmarsch** (iPhone + Apple Watch companion) to **App Store Connect**.

---

## 1. Pre-Submission Xcode Engineering Checklist (From Code Review)

Complete these items before archiving for TestFlight / App Store submission:

- [ ] **Apple Developer Program & Signing:** Enroll in the Apple Developer Program, select your `DEVELOPMENT_TEAM` in Xcode for `DerFuchsGevaltmarsch`, `DerFuchsWatch`, and `DerFuchsGevaltmarschTests`.
- [ ] **Change Bundle Identifiers away from `com.example.*`:**
  - iPhone: e.g., `com.<yourdomain>.derfuchsgevaltmarsch`
  - Apple Watch: `com.<yourdomain>.derfuchsgevaltmarsch.watchkitapp`
  - Update `WKCompanionAppBundleIdentifier` in `iosApp/DerFuchsWatch/Info.plist` to match the new iPhone Bundle ID!
- [ ] **Add `PrivacyInfo.xcprivacy` to BOTH `DerFuchsGevaltmarsch` and `DerFuchsWatch`** (copy-paste template in Section 2 below) and add both files to their respective Xcode targets' *Copy Bundle Resources* phase.
- [ ] **Add HealthKit Entitlement to `DerFuchsWatch`:** Create `iosApp/DerFuchsWatch/DerFuchsWatch.entitlements` (template in Section 3 below) and set `CODE_SIGN_ENTITLEMENTS` on the `DerFuchsWatch` target in Xcode (and enable the **HealthKit** capability for the Watch App ID in Apple Developer Portal).
- [ ] **Set `TARGETED_DEVICE_FAMILY`:** Change `TARGETED_DEVICE_FAMILY = "1"` (iPhone-only + Apple Watch) for v1.0, **or** add `UISupportedInterfaceOrientations~ipad` (all 4 orientations) + iPad layouts & iPad screenshots if supporting iPad.
- [ ] **Add Export Compliance Key:** Add `<key>ITSAppUsesNonExemptEncryption</key><false/>` to both `iosApp/DerFuchsGevaltmarsch/Info.plist` and `iosApp/DerFuchsWatch/Info.plist`.
- [ ] **Hide Debug GPS Simulator in Release:** Wrap the `Simulated Trail GPS (Demo Mode)` toggle in `ProfileSettingsView.swift` inside `#if DEBUG` before submission (keep *Reload Sample Rucks* optional if desired, or also gate for clean review).
- [ ] **Build Release `RuckCore.xcframework`:** Ensure Xcode Release archive builds the Release slice of `:core` (`assembleRuckCoreReleaseXCFramework` or verify `build_ruckcore_if_needed.sh` supports `CONFIGURATION=Release` so debug symbols/assertions aren't shipped in production).
- [ ] **Host Public Legal URLs:** Publish `docs/legal/PRIVACY_POLICY.md`, `docs/legal/TERMS_OF_USE.md`, and `docs/legal/SAFETY_DISCLAIMER.md` on a public HTTPS URL (required by App Store Connect for Privacy Policy URL and Support URL).

---

## 2. Required `PrivacyInfo.xcprivacy` Template (Add to iPhone & Apple Watch Targets)

Save this XML as `iosApp/DerFuchsGevaltmarsch/PrivacyInfo.xcprivacy` and `iosApp/DerFuchsWatch/PrivacyInfo.xcprivacy` (and ensure both are included in their target's Bundle Resources):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>NSPrivacyTracking</key>
	<false/>
	<key>NSPrivacyTrackingDomains</key>
	<array/>
	<key>NSPrivacyCollectedDataTypes</key>
	<array/>
	<key>NSPrivacyAccessedAPITypes</key>
	<array>
		<dict>
			<key>NSPrivacyAccessedAPIType</key>
			<string>NSPrivacyAccessedAPICategoryUserDefaults</string>
			<key>NSPrivacyAccessedAPITypeReasons</key>
			<array>
				<string>CA92.1</string>
			</array>
		</dict>
		<dict>
			<key>NSPrivacyAccessedAPIType</key>
			<string>NSPrivacyAccessedAPICategoryFileTimestamp</string>
			<key>NSPrivacyAccessedAPITypeReasons</key>
			<array>
				<string>C617.1</string>
			</array>
		</dict>
	</array>
</dict>
</plist>
```

---

## 3. Required `DerFuchsWatch.entitlements` Template

Save as `iosApp/DerFuchsWatch/DerFuchsWatch.entitlements` and bind via `CODE_SIGN_ENTITLEMENTS` in `DerFuchsWatch` Debug & Release build settings:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>com.apple.developer.healthkit</key>
	<true/>
</dict>
</plist>
```

---

## 4. App Store Connect Metadata (Copy-Paste Ready)

- **App Name (max 30 chars):** `Der Fuchs Gevaltmarsch` *(22 chars)*
- **Subtitle (max 30 chars):** `Ruck Power, Maps & Watch HUD` *(28 chars)*
- **Primary Category:** `Health & Fitness`
- **Secondary Category:** `Sports` (or `Navigation`)
- **Age Rating:** `4+` (No objectionable content, no gambling, no medical claims)
- **Promotional Text (max 170 chars):**
  `Purpose-built rucking tracker with live Pandolf load-carriage power, DEM terrain slope, full-screen compass maps, Red Night Vision, Apple Health & Apple Watch.`
- **Keywords (max 100 chars, comma-separated, no spaces):**
  `rucking,ruck,load carriage,hiking,pandolf,power meter,backpack,compass,watchos,trail,fitness,gps` *(95 chars)*
- **Support URL:** `[INSERT SUPPORT WEBSITE OR GITHUB ISSUES URL]`
- **Privacy Policy URL:** `[INSERT HOSTED PRIVACY_POLICY URL]`
- **License Agreement (EULA):** Either use Apple's Standard EULA or paste `docs/legal/TERMS_OF_USE.md` as your Custom EULA in App Store Connect.

### Description (max 4,000 chars)
```text
Der Fuchs Gevaltmarsch is a dedicated rucking and weighted load-carriage tracker built for iPhone and Apple Watch.

Standard running apps ignore pack weight and terrain resistance. Der Fuchs models real load-carriage biomechanics so your power, calories, pace, elevation, and long-term progression reflect the true physiological work of moving under load.

KEY FEATURES
• Pandolf Load-Carriage Physics & Live Power Meter: Real-time 5-zone Pandolf metabolic Power Meter in Horsepower (hp) or Watts (W), enhanced with open-source DTED/DEM terrain slope fusion and seamless barometer/GPS fallback.
• Built for Heavy Packs: Custom pack-weight presets, terrain resistance multipliers (paved road, dirt trail, gravel, snow, sand, swamp), Heavy Pack Safety Warning (> 1/3 body weight), and deliberate 1.5-second hold Pocket Lock.
• Full-Screen Map & Half-Compass Dome: Apple MapKit Satellite/Topographic views, thermal speed heatmap routes, heading-up compass sync (True/Magnetic North), dynamic scale bar, and double-tap camera follow lock.
• Dedicated Apple Watch Companion: Standalone GPS, barometer, pedometer, and optical heart rate (`HKWorkoutSession`) featuring a Screen 1 Glanceable Top-Arch Power HUD, double-tap elapsed time for a 10-second local clock peek, full Telemetry Data HUD with rotating perimeter North arrow, Live Map, and seamless WatchConnectivity sync.
• Red Night Vision Mode: Low-light crimson theme across iPhone and Apple Watch while keeping compass North bright green for instant orientation.
• Strict Heart Rate Integrity: Heart rate metrics appear only when real live Apple Watch heart rate is actively synced—never fabricated.
• Apple Health Integration: Overlap-free step syncing, complete workout + GPS route export, RMR-split active/basal calories, resting heart rate & body composition import, and automatic iPhone + Apple Watch overlap union deduplication.
• Progression & Offline Backups: 3×4 weekly/monthly/yearly/all-time progression matrix, compact post-workout Elevation, Cadence & Heart Rate charts with dual-scale sliding timeframe scrubber, and full GPX, KML, CSV, and JSON exports.
• Privacy-First: Zero accounts, zero ads, zero tracking SDKs—your workouts stay on your device.

SAFETY DISCLAIMER: Der Fuchs Gevaltmarsch is a general fitness telemetry tool, not a medical device or primary backcountry navigation instrument. Always consult a physician before heavy load-carriage training and carry independent navigation equipment outdoors.
```

---

## 5. App Privacy Nutrition Labels (App Store Connect)

1. **Do you or your third-party partners collect data from this app?** → **No, we do not collect data from this app.**
   - All workouts, routes, and biometrics remain strictly on-device (or in Apple Health when explicitly authorized by the user, which Apple excludes from "collected by developer" when not transmitted off-device).
   - Note: Confirm in Privacy Policy that Apple MapKit and optional AWS/Mapzen public elevation tile fetches communicate directly with those map/tile servers using tile coordinates.

---

## 6. Screenshot Specifications

| Device Size | Dimensions (Portrait) | Recommended Screens (4–6) |
|---|---|---|
| **iPhone 6.9" (or 6.7")** | `1320 × 2868 px` (or `1290 × 2796 px`) | 1) Home + Progression, 2) Active Ruck + 5-Zone Power Meter, 3) Full-Screen Map + Half-Compass Dome, 4) Workout Details + Dual-Scale Scrubber, 5) Red Night Vision |
| **Apple Watch Ultra 2 / Series 10** | `410 × 502 px` or `416 × 496 px` | 1) Screen 1 Top Half-Rounded-Rect Power HUD, 2) Screen 2 Full Telemetry HUD + Perimeter North Arrow, 3) Screen 3 Live Map, 4) Red Night Vision |

---

## 7. App Review Notes Template (Copy-Paste into App Store Connect)

```text
Thank you for reviewing Der Fuchs Gevaltmarsch (iPhone + Apple Watch).

1. No Login Required:
   The app works fully offline with no user account required. On first launch, please accept the Software License Agreement & Safety Disclaimer to enter the app.

2. Background Location & Workout Processing:
   - iPhone uses CoreLocation When-In-Use authorization with `allowsBackgroundLocationUpdates = true` (blue system location indicator) solely during user-initiated active ruck workouts so GPS distance, pace, elevation, and route tracks continue while the screen is locked or in Pocket Lock.
   - Apple Watch uses `HKWorkoutSession` + `HKLiveWorkoutBuilder` (`WKBackgroundModes = workout-processing`) and `location` background mode solely during user-initiated active ruck sessions for live optical heart rate, GPS, barometer, and pedometer telemetry.

3. HealthKit Usage:
   - Optional sync in the Profile tab (Apple Health card). Reads Resting Heart Rate, Height, Weight, Body Fat %, Lean Body Mass, and existing Step intervals (to avoid duplicate step counts). Writes completed ruck workouts, GPS routes, distance, active/basal calories, overlap-free steps, and (when real HR is recorded) heart rate and VO2 Max.
   - HealthKit data is never used for advertising, marketing, or sent to any external server.

4. Evaluating Workout Analytics Without Walking Outdoors:
   - Open the History tab (or Profile → Sample Data) to inspect pre-built sample workouts with multi-segment route maps, Elevation/Cadence/Heart Rate profile charts, dual-scale timeframe scrubber, and Progression analytics.
   - Active ruck recording can be started from the Ruck tab (Pack Weight > 1/3 body weight triggers our safety warning; tap Lower Weight or Start Anyway to test live HUD and Pocket Lock).

5. Apple Watch Companion:
   - Active rucks open on Tab 1 (Glanceable Power HUD with top arch power meter + Pause/Stop controls; double-tap the elapsed timer to preview local time for 10 seconds). Swipe to Tab 2 (Full Telemetry HUD) and Tab 3 (Live Map).
```
