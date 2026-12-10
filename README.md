# Der Fuchs Gevaltmarsch

Purpose-built rucking tracker for **Android Phone + Wear OS**, structured as a cross-platform monorepo ready for an upcoming **iOS + watchOS** client under `ios/`.

## Repository Structure

```text
DerFuchsGevaltmarsch/
├── core/        # Shared domain models, Pandolf/Keytel/cMET/VO2 math, GPS & elevation filters,
│                # auto-pause detector, orbital globe projection, CSV/GPX/KML/JSON exporters
├── app/         # Android phone app (Jetpack Compose, MapLibre GPU speed heatmap, Room,
│                # Health Connect, external BLE HR monitor, OLED Pocket Lock)
├── wear/        # Wear OS companion app (on-watch GNSS + barometer + HR, perimeter compass,
│                # live map pane, ambient mode, phone outbox sync)
├── shared/      # Cross-platform design tokens & parity constants (Android + upcoming iOS/watchOS)
└── ios/         # (Planned) Native SwiftUI iPhone & Apple Watch apps sharing design tokens & backup format
```

## Key Features

- **Ruck-Specific Physiology:** Pandolf load-carriage energy expenditure (body + pack weight, terrain factor, grade), Keytel HR calories (strictly gated on real HR sensors), Corrected MET (`cMET`), VO2 Max estimation, sweat loss, and recovery time.
- **GPS & Elevation Filtering:** Consensus multi-constellation GNSS + Fused Location filter, barometer-fused elevation tracker, 10-second pre-start GPS warm-up (revolving Earth + geosynchronous satellite + fox animation), and synced 45-second auto-pause/auto-resume.
- **Maps & Visualizations:** MapLibre Satellite & Topographic maps with continuous GPU `line-gradient` speed heatmap, synchronized Fox scrubber across Route Map, Elevation Profile, and Heart Rate Profile, plus a rotating perimeter compass on the watch data screen.
- **Themes & Profiles:** Multi-profile biometric/unit storage, custom pack weight presets, and Dark, Light, and Tactical Red Night Vision modes synced between phone and watch.
- **Direct Exports & Portable Backups:** One-tap saving to `Downloads/DerFuchsGevaltmarsch/` for single-workout GPX/KML/CSV, Export All Workouts CSV, and portable full `.json` backup/restore archives.

## Build & Test (Android / Wear OS)

```bash
./gradlew :core:test :app:testDebugUnitTest :wear:testDebugUnitTest
./gradlew :app:assembleDebug :wear:assembleDebug
```

## Cross-Platform Parity (Android ↔ iOS/watchOS)

- Visual tokens (Dark, Light, Red Night Vision, 5-stop speed heatmap) and shared behavior constants live in `shared/design-tokens.json`.
- Full `.json` backups use a versioned portable schema so ruck history and profiles can be exported on Android and restored on iOS (and vice versa).
- Heart-rate metrics must remain strictly truthful (`0` / hidden whenever no real watch or external BLE HR monitor is connected).
