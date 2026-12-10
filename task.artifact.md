# Task Checklist

- [x] Task 1: Multi-Module Gradle & Dependency Setup (`:core`, `:app`, `:wear`, `libs.versions.toml`, `settings.gradle.kts`)
- [x] Task 2: Core Domain Models & Calculations (`:core`: `Workout`, `RuckSample`, `MileSplit`, `UserSettings`, `PandolfCalculator`, `KeytelCalculator`, `PostWorkoutInsightsCalculator`, `SplitCalculator`)
- [x] Task 3: Exporters & Importers in `:core` (`GpxExporter`, `KmlExporter`, `CsvExporterImporter`) & Unit Tests
- [x] Task 4: Wear OS Tracking Service & UI (`:wear`: `RuckTrackingService`, `ExerciseClient`, `FusedLocationProviderClient`, Barometer, `WearApp` UI, Target Pace alerts, Data Layer sync)
- [x] Task 5: Phone Data Layer, Room Database & Health Connect (`:app`: `WorkoutDatabase`, `WorkoutDao`, `WearDataSyncListenerService`, `HealthConnectManager`)
- [x] Task 6: Phone App UI & MapLibre Integration (`:app`: `MainActivity`, `HistoryScreen`, `WorkoutDetailScreen` with MapLibre Satellite map + track, elevation profile, per-mile splits, sweat loss & recovery insights, `SettingsScreen`, export/import actions)
- [x] Task 7: Build Verification & Testing (`./gradlew assembleDebug test`)
