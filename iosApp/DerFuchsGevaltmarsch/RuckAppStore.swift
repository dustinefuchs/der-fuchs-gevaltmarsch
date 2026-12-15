import Foundation
import Combine
import CoreLocation
import RuckCore

@MainActor
final class RuckAppStore: ObservableObject {

    private let profileStorage: AppleSettingsProfileStorage
    private let powerSmoother = LivePowerSmoother(tauSeconds: 4.0)
    private var timerCancellable: AnyCancellable?

    // Simulated Front Range trail loop anchor (Colorado Springs / Ute Valley Park)
    private static let defaultOrigin = CLLocationCoordinate2D(latitude: 38.9182, longitude: -104.8442)
    /// Approximate local magnetic declination (+East) for True <-> Magnetic North conversion
    static let defaultMagneticDeclinationDeg: Double = 8.1

    @Published var profileState: ProfileStoreState
    @Published var selectedPackWeightKg: Double
    @Published var selectedTerrain: TerrainType

    // Live session / simulator telemetry state
    @Published var isTracking: Bool = false
    @Published var isPaused: Bool = false
    @Published var isPocketLocked: Bool = false
    @Published var elapsedSeconds: Int64 = 0
    @Published var distanceMeters: Double = 0.0
    @Published var elevationGainMeters: Double = 0.0
    @Published var currentElevationMeters: Double = 1912.0
    @Published var caloriesPandolfKcal: Double = 0.0
    @Published var simulatedSpeedMps: Double = 1.45 // ~18:30 /mi brisk ruck
    @Published var simulatedGradePercent: Double = 2.5
    @Published var currentSmoothedWatts: Double = 0.0
    @Published var currentCadenceSpm: Double = 114.0

    // Live map & compass state
    @Published var liveSamples: [RuckSample] = []
    @Published var currentCoordinate: CLLocationCoordinate2D = defaultOrigin
    @Published var liveTrueHeadingDegrees: Double = 28.0
    @Published var useTrueNorth: Bool = true
    private var loopAngleRadians: Double = 0.0

    // Strict HR gating: never display HR unless actively connected/synced
    @Published var isHeartRateSynced: Bool = false
    @Published var liveHeartRateBpm: Int32 = 138

    // Heavy pack (> 1/3 body weight) warning state
    @Published var pendingHeavyPackAssessment: PackWeightSafetyAssessment? = nil

    // History workouts (seeded with shared KMP TestRuckDataGenerator + saved sessions)
    @Published var workouts: [Workout] = []

    init(suiteName: String? = nil) {
        let storage = AppleSettingsProfileStorage(suiteName: suiteName)
        self.profileStorage = storage
        let loaded = storage.loadInitialState()
        self.profileState = loaded
        self.selectedPackWeightKg = loaded.lastRuckDefaults.packWeightKg
        self.selectedTerrain = loaded.lastRuckDefaults.terrain
        self.workouts = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        recomputePreviewPower()
    }

    var activeProfile: SettingsProfile {
        profileState.activeProfile
    }

    var units: UnitPreferences {
        activeProfile.units
    }

    var mapType: MapTypePreference {
        profileState.mapType
    }

    var isImperialPowerDisplay: Bool {
        units.distanceUnit == .miles || units.weightUnit == .pounds
    }

    /// Heading aligned to the active North reference (True or Magnetic).
    var displayedCompassHeadingDegrees: Double {
        let raw = useTrueNorth
            ? liveTrueHeadingDegrees
            : (liveTrueHeadingDegrees - Self.defaultMagneticDeclinationDeg)
        let mod = raw.truncatingRemainder(dividingBy: 360.0)
        return mod < 0 ? mod + 360.0 : mod
    }

    var currentPaceSecPerMile: Double {
        simulatedSpeedMps > 0.15 ? (1609.344 / simulatedSpeedMps) : 0.0
    }

    var averagePaceSecPerMile: Double {
        if distanceMeters > 15.0 && elapsedSeconds > 0 {
            return Double(elapsedSeconds) / (distanceMeters / 1609.344)
        }
        return currentPaceSecPerMile
    }

    var metCalibration: CorrectedMetCalibration {
        activeProfile.correctedMetCalibration(
            referenceEpochMillis: PlatformSupportKt.currentTimeMillis(),
            bodyWeightKgOverride: nil,
            bodyFatPercentOverride: nil,
            muscleMassPercentOverride: nil
        )
    }

    var currentSafetyAssessment: PackWeightSafetyAssessment {
        PackWeightSafety.shared.assess(
            packWeightKg: selectedPackWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg
        )
    }

    var historyDisplayItems: [HistoryDisplayItem] {
        WorkoutUnionMerger.shared.buildHistoryDisplayItems(
            workouts: workouts,
            isTestWorkout: { id in
                KotlinBoolean(bool: TestRuckDataGenerator.shared.isTestWorkoutId(id: id))
            }
        )
    }

    func recomputePreviewPower() {
        let watts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: simulatedSpeedMps,
            gradePercent: simulatedGradePercent,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        if !isTracking {
            currentSmoothedWatts = watts
        }
    }

    func setMapType(_ type: MapTypePreference) {
        profileState = profileStorage.updateMapType(mapType: type)
    }

    func requestStartRuck() {
        let assessment = currentSafetyAssessment
        if assessment.exceedsOneThirdBodyWeight {
            pendingHeavyPackAssessment = assessment
        } else {
            startRuckConfirmed()
        }
    }

    func lowerPackWeightToRecommendedLimit() {
        let assessment = currentSafetyAssessment
        let safeKg = max(0.0, floor(assessment.maxRecommendedPackWeightKg * 2.0) / 2.0)
        selectedPackWeightKg = safeKg
        pendingHeavyPackAssessment = nil
        persistLastRuckDefaults()
        recomputePreviewPower()
    }

    func startRuckConfirmed() {
        pendingHeavyPackAssessment = nil
        persistLastRuckDefaults()
        elapsedSeconds = 0
        distanceMeters = 0.0
        elevationGainMeters = 0.0
        currentElevationMeters = 1912.0
        caloriesPandolfKcal = 0.0
        loopAngleRadians = 0.0
        currentCoordinate = Self.defaultOrigin
        liveTrueHeadingDegrees = 28.0
        liveSamples = [makeLiveSample(nowMs: PlatformSupportKt.currentTimeMillis(), rawWatts: currentSmoothedWatts)]
        powerSmoother.reset()
        isTracking = true
        isPaused = false
        isPocketLocked = false
        startTickLoop()
    }

    func togglePause() {
        guard isTracking else { return }
        isPaused.toggle()
    }

    func stopAndSaveRuck() {
        timerCancellable?.cancel()
        timerCancellable = nil
        guard isTracking else { return }

        let endMs = PlatformSupportKt.currentTimeMillis()
        let startMs = endMs - (elapsedSeconds * 1000)
        let avgPaceKm = distanceMeters > 10.0 ? (Double(elapsedSeconds) / (distanceMeters / 1000.0)) : 0.0
        let avgPaceMi = distanceMeters > 10.0 ? (Double(elapsedSeconds) / (distanceMeters / 1609.344)) : 0.0

        let saved = Workout(
            id: PlatformSupportKt.randomUuidString(),
            startTimeEpochMillis: startMs,
            endTimeEpochMillis: endMs,
            durationSeconds: max(1, elapsedSeconds),
            distanceMeters: distanceMeters,
            totalElevationGainMeters: elevationGainMeters,
            caloriesPandolf: caloriesPandolfKcal,
            caloriesHeartRate: 0.0,
            packWeightKg: selectedPackWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            avgPaceSecPerKm: avgPaceKm,
            avgPaceSecPerMile: avgPaceMi,
            avgHeartRate: isHeartRateSynced ? liveHeartRateBpm : 0,
            maxHeartRate: isHeartRateSynced ? (liveHeartRateBpm + 8) : 0,
            sweatLossMl: PostWorkoutInsightsCalculator.shared.estimateSweatLossMl(
                durationSeconds: max(1, elapsedSeconds),
                totalCaloriesBurned: caloriesPandolfKcal,
                packWeightKg: selectedPackWeightKg
            ),
            recoveryTimeHours: PostWorkoutInsightsCalculator.shared.estimateRecoveryTimeHours(
                durationSeconds: max(1, elapsedSeconds),
                bodyWeightKg: activeProfile.userBodyWeightKg,
                packWeightKg: selectedPackWeightKg,
                avgHeartRate: isHeartRateSynced ? liveHeartRateBpm : 0,
                userAge: activeProfile.effectiveAgeYears(
                    referenceEpochMillis: endMs,
                    defaultAge: 32
                ),
                restingHeartRate: activeProfile.restingHeartRateBpm
            ),
            estimatedVo2Max: 0.0,
            terrain: selectedTerrain,
            samples: liveSamples,
            splits: [],
            totalSteps: Int64(Double(elapsedSeconds) * (currentCadenceSpm / 60.0)),
            avgCadenceSpm: elapsedSeconds > 0 ? currentCadenceSpm : 0.0,
            avgStrideLengthMeters: simulatedSpeedMps > 0.1 ? (simulatedSpeedMps / (currentCadenceSpm / 60.0)) : 0.0,
            extraMetrics: [:]
        )

        workouts.insert(saved, at: 0)
        isTracking = false
        isPaused = false
        isPocketLocked = false
        recomputePreviewPower()
    }

    private func startTickLoop() {
        timerCancellable?.cancel()
        timerCancellable = Timer.publish(every: 1.0, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                self?.onTick()
            }
    }

    private func onTick() {
        guard isTracking, !isPaused else { return }
        elapsedSeconds += 1
        let stepMeters = simulatedSpeedMps
        distanceMeters += stepMeters
        if simulatedGradePercent > 0 {
            let climb = stepMeters * (simulatedGradePercent / 100.0)
            elevationGainMeters += climb
            currentElevationMeters += climb
        } else {
            currentElevationMeters += stepMeters * (simulatedGradePercent / 100.0)
        }

        // Advance along a gentle organic trail loop so the Fox visibly moves & turns on the map
        let headingRad = liveTrueHeadingDegrees * .pi / 180.0
        let dLat = (stepMeters * cos(headingRad)) / 111_320.0
        let cosLat = max(0.2, cos(currentCoordinate.latitude * .pi / 180.0))
        let dLon = (stepMeters * sin(headingRad)) / (111_320.0 * cosLat)
        currentCoordinate = CLLocationCoordinate2D(
            latitude: currentCoordinate.latitude + dLat,
            longitude: currentCoordinate.longitude + dLon
        )
        loopAngleRadians += 0.025
        let gentleTurnDeg = 1.6 + 1.2 * sin(loopAngleRadians)
        liveTrueHeadingDegrees = (liveTrueHeadingDegrees + gentleTurnDeg).truncatingRemainder(dividingBy: 360.0)
        currentCadenceSpm = min(145.0, max(78.0, 96.0 + simulatedSpeedMps * 12.5))

        let rawWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: simulatedSpeedMps,
            gradePercent: simulatedGradePercent,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        let nowMs = PlatformSupportKt.currentTimeMillis()
        currentSmoothedWatts = powerSmoother.update(timestampMs: nowMs, rawPowerWatts: rawWatts)
        caloriesPandolfKcal += PandolfCalculator.shared.wattsToCalories(watts: rawWatts, durationSeconds: 1.0)
        liveSamples.append(makeLiveSample(nowMs: nowMs, rawWatts: rawWatts))
    }

    private func makeLiveSample(nowMs: Int64, rawWatts: Double) -> RuckSample {
        let paceKm = simulatedSpeedMps > 0.1 ? (1000.0 / simulatedSpeedMps) : 0.0
        let paceMi = simulatedSpeedMps > 0.1 ? (1609.344 / simulatedSpeedMps) : 0.0
        return RuckSample(
            timestampEpochMillis: nowMs,
            latitude: currentCoordinate.latitude,
            longitude: currentCoordinate.longitude,
            elevationMeters: currentElevationMeters,
            heartRate: isHeartRateSynced ? liveHeartRateBpm : 0,
            speedMetersPerSec: simulatedSpeedMps,
            paceSecPerKm: paceKm,
            paceSecPerMile: paceMi,
            gradePercent: simulatedGradePercent,
            distanceSoFarMeters: distanceMeters,
            elevationGainSoFarMeters: elevationGainMeters,
            caloriesPandolfSoFar: caloriesPandolfKcal,
            caloriesHeartRateSoFar: 0.0,
            stepsSoFar: Int64(Double(elapsedSeconds) * (currentCadenceSpm / 60.0)),
            cadenceSpm: currentCadenceSpm,
            powerWatts: rawWatts,
            extraMetrics: [:]
        )
    }

    // MARK: - Profile & Settings Mutations (Persisted via KMP AppleSettingsProfileStorage)

    func persistLastRuckDefaults() {
        profileState = profileStorage.updateLastRuckDefaults(
            packWeightKg: selectedPackWeightKg,
            targetPaceSecPerMile: profileState.lastRuckDefaults.targetPaceSecPerMile,
            terrain: selectedTerrain
        )
    }

    func setNightMode(_ mode: NightModePreference) {
        profileState = profileStorage.updateNightMode(nightMode: mode)
    }

    func selectProfile(id: String) {
        profileState = profileStorage.selectProfile(profileId: id)
        recomputePreviewPower()
    }

    func updateBodyWeightKg(_ weightKg: Double) {
        let p = activeProfile
        profileState = profileStorage.updateProfileBiometrics(
            profileId: p.id,
            bodyWeightKg: KotlinDouble(value: weightKg),
            heightCm: KotlinDouble(value: p.userHeightCm),
            updateBirthDate: false,
            birthDateIso: p.birthDateIso,
            gender: p.gender,
            useCorrectedMet: KotlinBoolean(bool: p.useCorrectedMet),
            updateBodyComposition: false,
            bodyFatPercent: p.bodyFatPercent,
            muscleMassPercent: p.muscleMassPercent,
            updateRestingHeartRate: false,
            restingHeartRateBpm: p.restingHeartRateBpm,
            restingHeartRateUpdatedAtEpochMillis: p.restingHeartRateUpdatedAtEpochMillis
        )
        recomputePreviewPower()
    }

    func toggleCorrectedMet(_ enabled: Bool) {
        let p = activeProfile
        profileState = profileStorage.updateProfileBiometrics(
            profileId: p.id,
            bodyWeightKg: KotlinDouble(value: p.userBodyWeightKg),
            heightCm: KotlinDouble(value: p.userHeightCm),
            updateBirthDate: false,
            birthDateIso: p.birthDateIso,
            gender: p.gender,
            useCorrectedMet: KotlinBoolean(bool: enabled),
            updateBodyComposition: false,
            bodyFatPercent: p.bodyFatPercent,
            muscleMassPercent: p.muscleMassPercent,
            updateRestingHeartRate: false,
            restingHeartRateBpm: p.restingHeartRateBpm,
            restingHeartRateUpdatedAtEpochMillis: p.restingHeartRateUpdatedAtEpochMillis
        )
        recomputePreviewPower()
    }

    func setImperialPreset() {
        profileState = profileStorage.updateProfileUnits(profileId: activeProfile.id) { current in
            current.doCopy(
                distanceUnit: .miles,
                paceUnit: .minPerMile,
                weightUnit: .pounds,
                elevationUnit: .feet,
                energyUnit: .kilocalories,
                fluidUnit: .fluidOunces
            )
        }
    }

    func setMetricPreset() {
        profileState = profileStorage.updateProfileUnits(profileId: activeProfile.id) { current in
            current.doCopy(
                distanceUnit: .kilometers,
                paceUnit: .minPerKm,
                weightUnit: .kilograms,
                elevationUnit: .meters,
                energyUnit: .kilocalories,
                fluidUnit: .milliliters
            )
        }
    }

    func reloadSampleWorkouts() {
        workouts = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
    }

    // MARK: - Formatting Helpers

    func formatElapsed(_ seconds: Int64) -> String {
        let hrs = seconds / 3600
        let mins = (seconds % 3600) / 60
        let secs = seconds % 60
        if hrs > 0 {
            return String(format: "%d:%02d:%02d", hrs, mins, secs)
        }
        return String(format: "%02d:%02d", mins, secs)
    }

    func formatPower(_ watts: Double) -> String {
        if isImperialPowerDisplay {
            let hp = max(0.0, watts) / 745.7
            return String(format: "%.2f hp", hp)
        } else {
            return String(format: "%.0f W", max(0.0, watts))
        }
    }
}
