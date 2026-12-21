# Privacy Policy — Der Fuchs Gevaltmarsch

**Effective Date:** `[INSERT EFFECTIVE DATE, e.g., January 1, 2026]`  
**Last Updated:** `[INSERT LAST UPDATED DATE]`  
**Developer / Publisher:** `[INSERT DEVELOPER OR COMPANY NAME]` ("we," "us," or "our")  
**Contact Email:** `[INSERT SUPPORT / PRIVACY EMAIL]`  
**Website:** `[INSERT WEBSITE OR GITHUB PAGES URL]`

> **Drafting Note for Publisher:** Replace all bracketed `[PLACEHOLDER]` fields with your legal name/entity, support email, website URL, and jurisdiction before hosting this document publicly for Google Play Console and App Store Connect. Consider having a qualified attorney review this policy prior to commercial publication.

---

## 1. Overview — Privacy-First, On-Device Design

**Der Fuchs Gevaltmarsch** (for Android, Wear OS, iOS, and watchOS) is engineered as an **offline-first, privacy-first rucking and load-carriage tracker**.

- **No User Accounts Required:** We do not require registration, passwords, email sign-up, or cloud profiles.
- **No Developer Cloud Servers:** We do not operate backend servers that collect, store, or process your workouts, GPS tracks, heart rate, or body composition.
- **No Advertising or Third-Party Tracking SDKs:** The App contains no ads, no third-party behavioral analytics, no cross-app tracking, and no data brokers.

---

## 2. Information Processed on Your Device

All fitness and biometric information you enter or record is stored **locally on your device** (in Room SQLite / SharedPreferences on Android & Wear OS, and local app storage / UserDefaults on iOS & watchOS):

1. **Profile & Biometrics (Optional / User-Entered or Synced):** Profile name, measurement units, pack weight presets, body weight, height, birth date/age, optional gender, body fat %, muscle/lean mass %, and resting heart rate. Used solely on-device to calculate Pandolf load-carriage energy, Corrected MET, heart rate zones, Keytel heart rate energy, and VO2 Max estimates.
2. **Location & GPS Route Data (Only During Active Rucks):** Precise GPS coordinates, speed, altitude, bearing, and GPS accuracy (FOM) collected **only while you actively start or warm up a ruck session**. Used to compute distance, pace, splits, speed heatmaps, elevation, and route maps.
3. **Motion, Barometer, Compass & Step Sensors:** Hardware barometer pressure, magnetometer/gyroscope heading, and hardware pedometer step counts used locally to calculate elevation gain, live terrain grade, compass direction, steps, cadence, and stride length.
4. **Heart Rate & Bluetooth Low Energy (BLE) Sensors:** Optical watch heart rate (Wear OS / Apple Watch) or optional paired BLE heart rate chest strap/armband readings. Heart rate data is strictly gated — never fabricated when no live HR source is connected.
5. **Local Watch ↔ Phone Sync:** Workouts, live heart rate, and profile preferences sync directly between your paired watch and phone via Google Play Services Wear OS Data Layer (Android) or Apple WatchConnectivity (iOS/watchOS).

---

## 3. Health Platform Integrations (Health Connect & Apple HealthKit)

Integration with **Android Health Connect** and **Apple Health (HealthKit)** is **100% optional** and controlled entirely by your system permissions.

### Android Health Connect
- **Data Read (with your permission):** Height, Weight, Body Fat %, Lean Body Mass, Resting Heart Rate, existing Step intervals (solely to prevent duplicate/overlapping step records), and Health Data History (for multi-month progression trends).
- **Data Written (with your permission):** Completed ruck Exercise Sessions (with GPS ExerciseRoute and ExerciseLaps), Distance, Elevation Gained, Active & Total Calories Burned, Speed, Pandolf Power, overlap-free Steps, optional Heart Rate & VO2 Max (strictly when real HR was recorded), and user-logged Body Measurements.
- **Google Health Connect Limited Use Disclosure:** Information received from Health Connect APIs will adhere to the **Health Connect Permissions Policy**, including the **Limited Use requirements**. Health Connect data is never used for advertising, marketing, credit/insurance underwriting, or sold/transferred to third parties.

### Apple Health (HealthKit)
- **Data Read & Written (with your permission):** Body measurements (height, weight, body fat %, lean body mass), resting heart rate, existing step intervals (for overlap-free step writes), workouts, routes, distance, active/basal energy, steps, heart rate, and VO2 Max.
- **Apple HealthKit Compliance:** Data accessed via HealthKit is used strictly to provide fitness tracking, load-carriage analytics, and workout synchronization inside the App. We **never** use HealthKit data for advertising, marketing, or use-based data mining, and we **never** sell or disclose HealthKit data to third parties.

---

## 4. Network Requests & Third-Party Tile Services

Although the App does not send your workout history or profile data to us, optional map and terrain features make direct HTTPS requests from your device to third-party public/licensed tile servers when you have an internet connection:

1. **Map Imagery & Topographic Tiles:**
   - **Android & Wear OS:** Requests map raster tiles for the visible map region (tile `z/x/y` coordinates and your device's standard IP address / HTTPS headers). See the in-app Legal & Attributions screen for the active tile provider.
   - **iOS & watchOS:** Uses native **Apple MapKit**, governed by Apple's Privacy Policy.
2. **Open-Source Elevation (DEM) Terrain Tiles (Optional — Can Be Disabled in Settings):**
   - When *DEM Terrain Slope* is enabled (default ON, toggleable in Settings), the App fetches public AWS/Mapzen Terrarium elevation tiles (`s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png`) for your current map tile region and caches them locally on-device. No personal identifiers, user IDs, or workout records are sent with these tile requests; however, standard web server logs may temporarily observe your device IP address and requested tile indices (`z/x/y`).

---

## 5. Exports, Sharing & Device Backups

- **User-Initiated Exports:** When you export a workout or backup (GPX, KML, CSV, or Full JSON Backup), the App creates the file locally and hands it to your operating system's Downloads folder or Share Sheet. Once shared with another app or cloud service, that destination's privacy policy governs the file.
- **Operating System Backups:** Depending on your device settings, Android Auto Backup (Google Drive) or Apple iCloud Backup may back up local app data. You can disable cloud backup for the App at any time in your phone's system settings.

---

## 6. Data Retention & Deletion

Because all data resides locally on your device, **you have complete control over retention and deletion**:

- Delete individual workouts or clear sample data directly inside the App.
- Revoke Health Connect, Apple Health, Location, Bluetooth, or Motion permissions at any time in your device's system settings.
- Clear app storage or uninstall **Der Fuchs Gevaltmarsch** to permanently erase all local App data from your device (note: workouts already synced to Health Connect or Apple Health must be managed inside those system health apps).

---

## 7. Children's Privacy

**Der Fuchs Gevaltmarsch** is intended for general adult fitness and outdoor endurance training and is **not directed to children under the age of 13** (or under 16 in the European Economic Area / UK). We do not knowingly collect personal data from children.

---

## 8. International Privacy Rights (GDPR / UK GDPR / CCPA / CPRA)

Because we do not collect, host, sell, or share your personal data on external servers, we hold no personal database about you. You can exercise access, portability (via GPX/KML/CSV/JSON export), and deletion directly on your device. If you contact us by email for support, we use your email solely to respond to your inquiry and delete it upon request.

---

## 9. Changes to This Privacy Policy

We may update this Privacy Policy as features evolve. Material changes will be reflected by an updated "Last Updated" date and, where applicable, an updated in-app notice.

---

## 10. Contact Us

For privacy questions, support, or data-handling inquiries, contact:  
**`[INSERT DEVELOPER OR COMPANY NAME]`**  
Email: **`[INSERT SUPPORT / PRIVACY EMAIL]`**  
Website: **`[INSERT WEBSITE OR GITHUB PAGES URL]`**
