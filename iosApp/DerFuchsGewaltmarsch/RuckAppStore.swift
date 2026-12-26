import Foundation
import Combine
import CoreLocation
import RuckCore

@MainActor
final class RuckAppStore: ObservableObject {

    private let profileStorage: AppleSettingsProfileStorage
    private let workoutStore: LocalWorkoutStore
    private let userDefaults: UserDefaults
    let sensorManager: AppleSensorManager
    let healthKitManager: HealthKitManager
    let watchBridge: AppleWatchConnectivityBridge

    private static let autoSyncHealthKitKey = "dfg_auto_sync_healthkit"

    // Shared KMP :core telemetry pipeline (identical physics & filtering to Android)
    private let gpsFilter = GpsLocationFilter(
        maxAccuracyMeters: GpsLocationFilter.companion.DEFAULT_MAX_ACCURACY_METERS,
        initialLockMaxAccuracyMeters: GpsLocationFilter.companion.INITIAL_LOCK_MAX_ACCURACY_METERS,
        initialFallbackAccuracyMeters: GpsLocationFilter.companion.INITIAL_FALLBACK_ACCURACY_METERS,
        initialFallbackDelayMillis: GpsLocationFilter.companion.INITIAL_FALLBACK_DELAY_MILLIS,
        maxSpeedMps: GpsLocationFilter.companion.DEFAULT_MAX_SPEED_MPS,
        requiredInitialFixes: GpsLocationFilter.companion.DEFAULT_REQUIRED_INITIAL_FIXES
    )
    private let elevationTracker = ElevationTracker()
    private let gradeEstimator = GradeEstimator(
        targetSpanMeters: GradeEstimator.companion.TARGET_SPAN_METERS,
        minValidSpanMeters: GradeEstimator.companion.MIN_VALID_SPAN_METERS,
        maxWindowAgeMs: GradeEstimator.companion.MAX_WINDOW_AGE_MS,
        gradeEmaTauSec: GradeEstimator.companion.GRADE_EMA_TAU_SEC,
        stationaryDecayTauSec: GradeEstimator.companion.STATIONARY_DECAY_TAU_SEC
    )
    private let stepCadenceTracker = StepCadenceTracker(
        cadenceWindowMillis: StepCadenceTracker.companion.DEFAULT_CADENCE_WINDOW_MS,
        staleCadenceTimeoutMillis: StepCadenceTracker.companion.DEFAULT_STALE_TIMEOUT_MS
    )
    private let autoPauseDetector = AutoPauseDetector(
        lowSpeedWindowMs: AutoPauseDetector.companion.DEFAULT_LOW_SPEED_WINDOW_MS,
        noLocationTimeoutMs: AutoPauseDetector.companion.DEFAULT_NO_LOCATION_TIMEOUT_MS,
        gpsStaleThresholdMs: AutoPauseDetector.companion.DEFAULT_GPS_STALE_THRESHOLD_MS,
        lowSpeedThresholdMps: AutoPauseDetector.companion.DEFAULT_LOW_SPEED_THRESHOLD_MPS,
        resumeWindowMs: AutoPauseDetector.companion.DEFAULT_RESUME_WINDOW_MS,
        resumeSpeedThresholdMps: AutoPauseDetector.companion.DEFAULT_RESUME_SPEED_THRESHOLD_MPS,
        strongResumeSpeedMps: AutoPauseDetector.companion.DEFAULT_STRONG_RESUME_SPEED_MPS,
        requiredStrongResumeTicks: AutoPauseDetector.companion.DEFAULT_REQUIRED_STRONG_RESUME_TICKS,
        minResumeWindowSamples: AutoPauseDetector.companion.DEFAULT_MIN_RESUME_WINDOW_SAMPLES
    )
    private let powerSmoother = LivePowerSmoother(tauSeconds: LivePowerSmoother.companion.DEFAULT_TAU_SECONDS)
    private let terrainSlopeFusion = TerrainSlopeFusion(
        demEmaTauSec: TerrainSlopeFusion.companion.DEM_EMA_TAU_SEC,
        stationaryDecayTauSec: TerrainSlopeFusion.companion.STATIONARY_DECAY_TAU_SEC,
        halfSpanMeters: TerrainDemSlopeEngine.shared.DEFAULT_HALF_SPAN_METERS
    )
    private let demTileCache = AppleTerrariumDemTileCache()
    private var timerCancellable: AnyCancellable?
    private var sensorChangeCancellable: AnyCancellable?
    private var watchChangeCancellable: AnyCancellable?
    private var lastWatchHeartRateReceivedMs: Int64 = 0

    // Fallback trail anchor before first real GPS lock (Colorado Springs / Ute Valley Park)
    private static let defaultOrigin = CLLocationCoordinate2D(latitude: 38.9182, longitude: -104.8442)
    /// Fallback local magnetic declination (+East) when hardware CLHeading hasn't reported both headings yet
    static let defaultMagneticDeclinationDeg: Double = 8.1

    @Published var profileState: ProfileStoreState
    @Published var selectedPackWeightKg: Double
    @Published var selectedTerrain: TerrainType

    // Live session telemetry state
    @Published var isTracking: Bool = false
    @Published var isPaused: Bool = false
    @Published var isAutoPaused: Bool = false
    @Published var isManuallyPaused: Bool = false
    @Published var isPocketLocked: Bool = false
    @Published var elapsedSeconds: Int64 = 0
    @Published var distanceMeters: Double = 0.0
    @Published var elevationGainMeters: Double = 0.0
    @Published var currentElevationMeters: Double = 0.0
    @Published var currentGradePercent: Double = 0.0
    @Published var currentSpeedMps: Double = 0.0
    @Published var caloriesPandolfKcal: Double = 0.0
    @Published var caloriesHeartRateKcal: Double = 0.0
    @Published var currentSmoothedWatts: Double = 0.0
    @Published var currentCadenceSpm: Double = 0.0
    @Published var totalSteps: Int64 = 0

    // Optional demo GPS simulator mode (OFF by default -> uses real CoreLocation GPS/CLHeading/Barometer/Pedometer)
    @Published var useSimulatedGps: Bool = false
    @Published var simulatedSpeedMps: Double = 1.45 // ~18:30 /mi brisk ruck
    @Published var simulatedGradePercent: Double = 2.5

    // Live hardware sensor & GPS status
    @Published var hasGpsLock: Bool = false
    @Published var gpsAccuracyMeters: Double? = nil
    @Published var hasHardwareCompassHeading: Bool = false
    @Published var activeMagneticDeclinationDeg: Double = defaultMagneticDeclinationDeg

    // Live map & compass state
    @Published var liveSamples: [RuckSample] = []
    @Published var currentCoordinate: CLLocationCoordinate2D = defaultOrigin
    @Published var liveTrueHeadingDegrees: Double = 0.0
    @Published var liveMagneticHeadingDegrees: Double = 0.0
    @Published var useTrueNorth: Bool = true
    @Published var slopeSource: SlopeSource = .barometer

    // Session accumulators
    private var trackingStartedAtMs: Int64 = 0
    private var lastValidGpsTimestampMs: Int64 = 0
    private var lastGpsCourseDegrees: Double? = nil
    private var currentFastSpeedMps: Double = 0.0
    private var pendingSegmentBreak: Bool = false
    private var loopAngleRadians: Double = 0.0
    private var powerWattsSum: Double = 0.0
    private var powerWattsCount: Int = 0
    private var maxPowerWatts: Double = 0.0
    private var hrSum: Int64 = 0
    private var hrCount: Int = 0
    private var maxHrRecorded: Int32 = 0

    // Strict HR gating: never display or save HR unless actively connected/synced
    @Published var isHeartRateSynced: Bool = false
    @Published var liveHeartRateBpm: Int32 = 138

    // Heavy pack (> 1/3 body weight) warning state
    @Published var pendingHeavyPackAssessment: PackWeightSafetyAssessment? = nil

    // Apple Health (HealthKit) sync & conflict rectification state
    @Published var isSyncingHealthKit: Bool = false
    @Published var healthKitStatusMessage: String? = nil
    @Published var autoSyncToHealthKit: Bool {
        didSet {
            userDefaults.set(autoSyncToHealthKit, forKey: Self.autoSyncHealthKitKey)
        }
    }
    @Published var pendingConflictCluster: OverlapCluster? = nil
    @Published var pendingShortCluster: OverlapCluster? = nil

    // Apple Watch live sync (WatchConnectivity) state
    @Published var isWatchHeartRateActive: Bool = false
    @Published var isWatchTrackingRemotely: Bool = false
    @Published var watchSyncStatusMessage: String? = nil

    // Persisted workout history (backed by LocalWorkoutStore on disk)
    @Published var workouts: [Workout] = []

    init(
        suiteName: String? = nil,
        workoutStore: LocalWorkoutStore = LocalWorkoutStore(),
        sensorManager: AppleSensorManager = AppleSensorManager(),
        healthKitManager: HealthKitManager = HealthKitManager(),
        watchBridge: AppleWatchConnectivityBridge = AppleWatchConnectivityBridge(),
        startSensorsOnInit: Bool = true
    ) {
        let defaults = suiteName.flatMap(UserDefaults.init(suiteName:)) ?? .standard
        self.userDefaults = defaults
        self.autoSyncToHealthKit = defaults.object(forKey: Self.autoSyncHealthKitKey) as? Bool ?? true
        let storage = AppleSettingsProfileStorage(suiteName: suiteName)
        self.profileStorage = storage
        self.workoutStore = workoutStore
        self.sensorManager = sensorManager
        self.healthKitManager = healthKitManager
        self.watchBridge = watchBridge

        let loaded = storage.loadInitialState()
        self.profileState = loaded
        self.selectedPackWeightKg = loaded.lastRuckDefaults.packWeightKg
        self.selectedTerrain = loaded.lastRuckDefaults.terrain

        let persisted = workoutStore.loadAll()
        if persisted.isEmpty {
            let seeded = TestRuckDataGenerator.shared.generateSampleWorkouts(
                nowEpochMillis: PlatformSupportKt.currentTimeMillis()
            )
            workoutStore.saveAll(seeded)
            self.workouts = seeded
        } else {
            self.workouts = persisted
        }

        wireSensorCallbacks()
        wireWatchConnectivityCallbacks()
        sensorChangeCancellable = sensorManager.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
        watchChangeCancellable = watchBridge.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
        watchBridge.activate()
        recomputePreviewPower()
    }

    /// Invoked when the app window becomes active so iOS permission alerts (Location -> Motion & Fitness)
    /// are always presented on an active scene instead of being dropped or delayed during init.
    func onSceneActive() {
        sensorManager.requestPermissionsAndWarmUp()
        watchBridge.refreshStatus()
        pushProfileStateToWatch()
        if watchBridge.isReachable {
            watchBridge.requestPeerSync()
        }
    }

    private func wireWatchConnectivityCallbacks() {
        watchBridge.onSessionActivated = { [weak self] in
            Task { @MainActor in
                self?.pushProfileStateToWatch()
                if self?.watchBridge.isReachable == true {
                    self?.watchBridge.requestPeerSync()
                }
            }
        }
        watchBridge.onReachabilityBecameAvailable = { [weak self] in
            Task { @MainActor in
                self?.pushProfileStateToWatch()
                self?.watchBridge.requestPeerSync()
            }
        }
        watchBridge.onProfileStateJsonReceived = { [weak self] json in
            Task { @MainActor in
                self?.applyIncomingProfileJsonFromWatch(json)
            }
        }
        watchBridge.onLiveTelemetryReceived = { [weak self] packet in
            Task { @MainActor in
                self?.handleIncomingWatchTelemetry(packet)
            }
        }
        watchBridge.onWorkoutReceived = { [weak self] workout in
            Task { @MainActor in
                self?.handleIncomingWatchWorkout(workout)
            }
        }
        watchBridge.onSyncRequested = { [weak self] in
            Task { @MainActor in
                self?.pushProfileStateToWatch()
            }
        }
    }

    /// Pushes the active KMP `ProfileStoreState` JSON (profiles, units, biometrics, night mode,
    /// map type, pack weight & terrain defaults) to the paired Apple Watch.
    func pushProfileStateToWatch() {
        let json = profileStorage.toJson(state: profileState)
        watchBridge.pushProfileStateJson(json, updatedAtEpochMillis: profileState.updatedAtEpochMillis)
    }

    /// Manually triggers a bidirectional sync with Apple Watch (pushes latest iPhone profile
    /// & requests any un-acknowledged Watch workouts).
    func requestWatchSync() {
        watchBridge.refreshStatus()
        pushProfileStateToWatch()
        watchBridge.requestPeerSync()
        if watchBridge.isReachable {
            watchSyncStatusMessage = "Synced profile & requested pending Watch rucks."
        } else if watchBridge.isCompanionPairedAndInstalled {
            watchSyncStatusMessage = "Queued profile sync for Apple Watch when reachable."
        } else if watchBridge.isPaired {
            watchSyncStatusMessage = "Apple Watch is paired, but Der Fuchs Watch app is not installed."
        } else {
            watchSyncStatusMessage = "No paired Apple Watch detected."
        }
    }

    /// Applies an incoming `ProfileStoreState` JSON from Apple Watch using `:core`'s timestamp-based
    /// `applySyncedJson` conflict resolution.
    func applyIncomingProfileJsonFromWatch(_ json: String) {
        guard let merged = profileStorage.applySyncedJson(json: json) else { return }
        profileState = merged
        if !isTracking {
            selectedPackWeightKg = merged.lastRuckDefaults.packWeightKg
            selectedTerrain = merged.lastRuckDefaults.terrain
        }
        recomputePreviewPower()
        watchSyncStatusMessage = "Updated settings from Apple Watch."
    }

    /// Handles live telemetry / genuine optical HR streamed from Apple Watch.
    /// Strictly HR-gated: never fabricates or preserves stale HR when Watch stops reporting.
    func handleIncomingWatchTelemetry(_ packet: WatchLiveTelemetryPacket) {
        let nowMs = PlatformSupportKt.currentTimeMillis()
        isWatchTrackingRemotely = packet.isWatchTracking
        if packet.hasFreshRealHeartRate(nowEpochMillis: nowMs) {
            liveHeartRateBpm = packet.heartRateBpm
            isHeartRateSynced = true
            isWatchHeartRateActive = true
            lastWatchHeartRateReceivedMs = nowMs
        } else if isWatchHeartRateActive {
            // Watch explicitly stopped HR or session ended -> clear Watch-driven HR
            isWatchHeartRateActive = false
            isHeartRateSynced = false
        }
    }

    /// Saves a completed Apple Watch ruck locally, acknowledges delivery to Watch, and auto-runs
    /// overlap-free HealthKit union sync if authorized.
    func handleIncomingWatchWorkout(_ workout: Workout) {
        let normalized = workout.normalized()
        workoutStore.save(normalized)
        if let idx = workouts.firstIndex(where: { $0.id == normalized.id }) {
            workouts[idx] = normalized
        } else {
            workouts.insert(normalized, at: 0)
            workouts.sort { $0.startTimeEpochMillis > $1.startTimeEpochMillis }
        }
        watchBridge.sendWorkoutAck(workoutId: normalized.id)

        let distStr = UnitFormatter.shared.formatDistance(meters: normalized.distanceMeters, unit: units.distanceUnit)
        watchSyncStatusMessage = "Synced Apple Watch ruck (\(distStr))."

        if autoSyncToHealthKit && healthKitManager.workoutWriteAuthorizationStatus == .sharingAuthorized {
            let receivedId = normalized.id
            Task { @MainActor [weak self] in
                await self?.syncWorkoutToAppleHealth(workoutId: receivedId, isAutomatic: true)
            }
        }
    }

    private func wireSensorCallbacks() {
        sensorManager.onLocationUpdate = { [weak self] location in
            Task { @MainActor in
                self?.handleRealLocation(location)
            }
        }
        sensorManager.onHeadingUpdate = { [weak self] trueDeg, magDeg in
            Task { @MainActor in
                self?.handleRealHeading(trueDegrees: trueDeg, magneticDegrees: magDeg)
            }
        }
        sensorManager.onBarometerPressureHpa = { [weak self] pressureHpa, nowMs in
            Task { @MainActor in
                self?.handleBarometerPressure(pressureHpa: pressureHpa, timestampMs: nowMs)
            }
        }
        sensorManager.onPedometerSteps = { [weak self] cumulativeSteps, nowMs in
            Task { @MainActor in
                self?.handlePedometerSteps(cumulativeSteps: cumulativeSteps, timestampMs: nowMs)
            }
        }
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

    var hasHardwareBarometer: Bool { sensorManager.isBarometerActive }
    var hasHardwarePedometer: Bool { sensorManager.isPedometerActive }

    var gpsStatusLabel: String {
        if useSimulatedGps {
            return "Sim Trail GPS"
        }
        if !sensorManager.hasLocationPermission {
            return "Location Permission Needed"
        }
        if hasGpsLock, let acc = gpsAccuracyMeters {
            return String(format: "GPS Lock (±%.0fm)", acc)
        }
        if let acc = gpsAccuracyMeters {
            return String(format: "Acquiring GPS (±%.0fm)…", acc)
        }
        return "Acquiring GPS…"
    }

    /// Heading aligned to the active North reference (True or Magnetic).
    var displayedCompassHeadingDegrees: Double {
        let raw: Double
        if useTrueNorth {
            raw = liveTrueHeadingDegrees
        } else if hasHardwareCompassHeading {
            raw = liveMagneticHeadingDegrees
        } else {
            raw = liveTrueHeadingDegrees - activeMagneticDeclinationDeg
        }
        let mod = raw.truncatingRemainder(dividingBy: 360.0)
        return mod < 0 ? mod + 360.0 : mod
    }

    var activeSpeedForDisplayMps: Double {
        if isTracking {
            return currentSpeedMps
        }
        return useSimulatedGps ? simulatedSpeedMps : currentSpeedMps
    }

    var currentPaceSecPerMile: Double {
        let spd = activeSpeedForDisplayMps
        return spd > 0.15 ? (1609.344 / spd) : 0.0
    }

    var currentPaceSecPerKm: Double {
        let spd = activeSpeedForDisplayMps
        return spd > 0.15 ? (1000.0 / spd) : 0.0
    }

    var averagePaceSecPerMile: Double {
        if distanceMeters > 15.0 && elapsedSeconds > 0 {
            return Double(elapsedSeconds) / (distanceMeters / 1609.344)
        }
        return currentPaceSecPerMile
    }

    var averagePaceSecPerKm: Double {
        if distanceMeters > 15.0 && elapsedSeconds > 0 {
            return Double(elapsedSeconds) / (distanceMeters / 1000.0)
        }
        return currentPaceSecPerKm
    }

    var currentMet: Double {
        PandolfCalculator.shared.wattsToMet(
            watts: currentSmoothedWatts,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            metCalibration: metCalibration
        )
    }

    var avgStrideLengthMeters: Double {
        if totalSteps > 0 {
            return distanceMeters / Double(totalSteps)
        }
        return stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters: distanceMeters)
    }

    /// Strictly HR-gated live VO2 Max estimate (0.0 unless real HR is actively synced).
    var estimatedLiveVo2Max: Double {
        guard isHeartRateSynced, hrCount > 0, elapsedSeconds >= 60, distanceMeters >= 50.0 else {
            return 0.0
        }
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let avgHr = Int32(hrSum / Int64(hrCount))
        let avgMet = PandolfCalculator.shared.calculateAverageMet(
            totalCaloriesKcal: caloriesPandolfKcal,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            durationSeconds: elapsedSeconds,
            metCalibration: metCalibration
        )
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS)
        let restingHr = activeProfile.restingHeartRateBpm?.int32Value ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR
        return Vo2MaxCalculator.shared.estimateVo2Max(
            avgMet: avgMet,
            avgHeartRate: avgHr,
            ageYears: ageYears,
            restingHeartRate: restingHr,
            durationSeconds: elapsedSeconds,
            distanceMeters: distanceMeters,
            metCalibration: metCalibration
        )
    }

    /// Strictly HR-gated Karvonen %HRR (or %HRmax fallback) live training zone label.
    var currentHeartRateZoneLabel: String {
        guard isHeartRateSynced, liveHeartRateBpm > 40 else { return "--" }
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS)
        return Vo2MaxCalculator.shared.heartRateZoneLabel(
            avgHeartRate: liveHeartRateBpm,
            ageYears: ageYears,
            restingHeartRate: activeProfile.restingHeartRateBpm
        )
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
        let previewSpeed = useSimulatedGps ? simulatedSpeedMps : max(1.35, currentSpeedMps)
        let previewGrade = useSimulatedGps ? simulatedGradePercent : currentGradePercent
        let watts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: previewSpeed,
            gradePercent: previewGrade,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        if !isTracking {
            currentSmoothedWatts = watts
        }
    }

    func setMapType(_ type: MapTypePreference) {
        profileState = profileStorage.updateMapType(mapType: type)
        pushProfileStateToWatch()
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

        let nowMs = PlatformSupportKt.currentTimeMillis()
        trackingStartedAtMs = nowMs
        lastValidGpsTimestampMs = 0
        pendingSegmentBreak = false

        elapsedSeconds = 0
        distanceMeters = 0.0
        elevationGainMeters = 0.0
        caloriesPandolfKcal = 0.0
        caloriesHeartRateKcal = 0.0
        currentSpeedMps = 0.0
        currentGradePercent = 0.0
        currentCadenceSpm = 0.0
        totalSteps = 0
        powerWattsSum = 0.0
        powerWattsCount = 0
        maxPowerWatts = 0.0
        hrSum = 0
        hrCount = 0
        maxHrRecorded = 0
        loopAngleRadians = 0.0

        // Reset shared :core telemetry engines
        gpsFilter.reset(nowMillis: KotlinLong(value: nowMs))
        gpsFilter.resetSessionFom()
        elevationTracker.reset()
        gradeEstimator.reset()
        terrainSlopeFusion.reset()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        powerSmoother.reset()
        lastGpsCourseDegrees = nil
        currentFastSpeedMps = 0.0
        slopeSource = sensorManager.isBarometerActive ? .barometer : .gps

        if useSimulatedGps {
            currentCoordinate = Self.defaultOrigin
            currentElevationMeters = 1912.0
            liveTrueHeadingDegrees = 28.0
            hasGpsLock = true
            gpsAccuracyMeters = 4.0
            liveSamples = [makeLiveSample(nowMs: nowMs, rawWatts: currentSmoothedWatts)]
        } else {
            liveSamples = []
            hasGpsLock = false
            sensorManager.startTrackingSensors()
        }

        isTracking = true
        isPaused = false
        isAutoPaused = false
        isManuallyPaused = false
        isPocketLocked = false
        startTickLoop()
    }

    func togglePause() {
        guard isTracking else { return }
        let nowMs = PlatformSupportKt.currentTimeMillis()
        if isPaused {
            // Manual resume clears both manual pause & auto-pause, starts a new track segment
            // with 0.0m straight-line bridge distance, and rebaselines elevation/steps cleanly.
            isPaused = false
            isManuallyPaused = false
            isAutoPaused = false
            pendingSegmentBreak = true
            autoPauseDetector.onManualResume()
            gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
            terrainSlopeFusion.reset()
            powerSmoother.reset()
            lastGpsCourseDegrees = nil
            currentFastSpeedMps = 0.0
            if !useSimulatedGps {
                hasGpsLock = false
                sensorManager.resumeTrackingSensors()
            }
        } else {
            // Manual pause always stays paused until explicitly resumed by the user and
            // immediately terminates GPS/sensor recording so zero pause data accumulates.
            isPaused = true
            isManuallyPaused = true
            isAutoPaused = false
            pendingSegmentBreak = true
            autoPauseDetector.reset()
            gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
            terrainSlopeFusion.reset()
            powerSmoother.reset()
            lastGpsCourseDegrees = nil
            currentFastSpeedMps = 0.0
            currentSpeedMps = 0.0
            currentGradePercent = 0.0
            currentCadenceSpm = 0.0
            currentSmoothedWatts = 0.0
            if !useSimulatedGps {
                sensorManager.pauseTrackingSensors()
            }
        }
    }

    func stopAndSaveRuck() {
        timerCancellable?.cancel()
        timerCancellable = nil
        sensorManager.stopTrackingSensors()
        guard isTracking else { return }

        let endMs = PlatformSupportKt.currentTimeMillis()
        let durationSec = max(1, elapsedSeconds)
        let startMs = trackingStartedAtMs > 0 ? trackingStartedAtMs : (endMs - durationSec * 1000)
        let avgPaceKm = distanceMeters > 10.0 ? (Double(durationSec) / (distanceMeters / 1000.0)) : 0.0
        let avgPaceMi = distanceMeters > 10.0 ? (Double(durationSec) / (distanceMeters / 1609.344)) : 0.0

        let splitUnitMeters = units.distanceUnit == .kilometers
            ? SplitCalculator.shared.METERS_PER_KM
            : SplitCalculator.shared.METERS_PER_MILE
        let splitUnitLabel = units.distanceUnit == .kilometers ? "km" : "mile"
        let splits = SplitCalculator.shared.computeSplits(
            samples: liveSamples,
            splitUnitMeters: splitUnitMeters,
            unitLabel: splitUnitLabel
        )

        let recordedAvgHr: Int32 = hrCount > 0 ? Int32(hrSum / Int64(hrCount)) : 0
        let recordedMaxHr: Int32 = hrCount > 0 ? maxHrRecorded : 0
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: endMs, defaultAge: 32)
        let restingHr = activeProfile.restingHeartRateBpm?.int32Value ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR

        let avgCadence = stepCadenceTracker.totalSteps > 0
            ? stepCadenceTracker.averageCadenceSpm(activeDurationSeconds: durationSec)
            : (durationSec > 0 ? currentCadenceSpm : 0.0)
        let finalSteps = stepCadenceTracker.totalSteps > 0 ? stepCadenceTracker.totalSteps : totalSteps
        let avgStride = finalSteps > 0
            ? (distanceMeters / Double(finalSteps))
            : stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters: distanceMeters)

        // Build extensible extraMetrics envelope matching Android PhoneRuckTrackingService
        // (RMR-split energy, power, resting HR snapshot, GPS average FOM)
        var extra: [String: KotlinDouble] = [:]
        if let avgFom = gpsFilter.averageAcceptedAccuracyMeters?.doubleValue, avgFom.isFinite {
            extra[MetricKeys.shared.GPS_AVG_FOM_METERS] = KotlinDouble(value: avgFom)
        }
        if powerWattsCount > 0 {
            let avgPower = powerWattsSum / Double(powerWattsCount)
            extra[MetricKeys.shared.AVG_POWER_WATTS] = KotlinDouble(value: avgPower)
        }
        if maxPowerWatts > 0 {
            extra[MetricKeys.shared.MAX_POWER_WATTS] = KotlinDouble(value: maxPowerWatts)
        }
        if let rhr = activeProfile.restingHeartRateBpm?.int32Value {
            extra[MetricKeys.shared.RESTING_HR_BPM] = KotlinDouble(value: Double(rhr))
        }
        if caloriesPandolfKcal > 0 {
            let energySplit = PandolfCalculator.shared.splitActiveAndTotalCalories(
                totalCaloriesKcal: caloriesPandolfKcal,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                durationSeconds: durationSec,
                metCalibration: metCalibration
            )
            extra[MetricKeys.shared.TOTAL_CALORIES_KCAL] = KotlinDouble(value: energySplit.totalKcal)
            extra[MetricKeys.shared.ACTIVE_CALORIES_KCAL] = KotlinDouble(value: energySplit.activeKcal)
        }

        var draft = Workout(
            id: PlatformSupportKt.randomUuidString(),
            startTimeEpochMillis: startMs,
            endTimeEpochMillis: endMs,
            durationSeconds: durationSec,
            distanceMeters: distanceMeters,
            totalElevationGainMeters: elevationGainMeters,
            caloriesPandolf: caloriesPandolfKcal,
            caloriesHeartRate: recordedAvgHr > 0 ? caloriesHeartRateKcal : 0.0,
            packWeightKg: selectedPackWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            avgPaceSecPerKm: avgPaceKm,
            avgPaceSecPerMile: avgPaceMi,
            avgHeartRate: recordedAvgHr,
            maxHeartRate: recordedMaxHr,
            sweatLossMl: PostWorkoutInsightsCalculator.shared.estimateSweatLossMl(
                durationSeconds: durationSec,
                totalCaloriesBurned: caloriesPandolfKcal,
                packWeightKg: selectedPackWeightKg
            ),
            recoveryTimeHours: PostWorkoutInsightsCalculator.shared.estimateRecoveryTimeHours(
                durationSeconds: durationSec,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                packWeightKg: selectedPackWeightKg,
                avgHeartRate: recordedAvgHr,
                userAge: ageYears,
                restingHeartRate: activeProfile.restingHeartRateBpm
            ),
            estimatedVo2Max: 0.0,
            terrain: selectedTerrain,
            samples: liveSamples,
            splits: splits,
            totalSteps: finalSteps,
            avgCadenceSpm: avgCadence,
            avgStrideLengthMeters: avgStride,
            extraMetrics: extra
        )

        // Strictly HR-gated VO2 Max calculation
        if recordedAvgHr > 0 {
            let vo2 = Vo2MaxCalculator.shared.estimateFromWorkout(
                workout: draft,
                ageYears: ageYears,
                restingHeartRate: restingHr,
                metCalibration: metCalibration
            )
            if vo2 > 0 {
                draft = draft.doCopy(
                    id: draft.id,
                    startTimeEpochMillis: draft.startTimeEpochMillis,
                    endTimeEpochMillis: draft.endTimeEpochMillis,
                    durationSeconds: draft.durationSeconds,
                    distanceMeters: draft.distanceMeters,
                    totalElevationGainMeters: draft.totalElevationGainMeters,
                    caloriesPandolf: draft.caloriesPandolf,
                    caloriesHeartRate: draft.caloriesHeartRate,
                    packWeightKg: draft.packWeightKg,
                    bodyWeightKg: draft.bodyWeightKg,
                    avgPaceSecPerKm: draft.avgPaceSecPerKm,
                    avgPaceSecPerMile: draft.avgPaceSecPerMile,
                    avgHeartRate: draft.avgHeartRate,
                    maxHeartRate: draft.maxHeartRate,
                    sweatLossMl: draft.sweatLossMl,
                    recoveryTimeHours: draft.recoveryTimeHours,
                    estimatedVo2Max: vo2,
                    terrain: draft.terrain,
                    samples: draft.samples,
                    splits: draft.splits,
                    totalSteps: draft.totalSteps,
                    avgCadenceSpm: draft.avgCadenceSpm,
                    avgStrideLengthMeters: draft.avgStrideLengthMeters,
                    extraMetrics: draft.extraMetrics
                )
            }
        }

        workoutStore.save(draft)
        workouts.insert(draft, at: 0)

        isTracking = false
        isPaused = false
        isAutoPaused = false
        isManuallyPaused = false
        isPocketLocked = false
        recomputePreviewPower()

        // Auto-export to Apple Health only if already authorized (never pops a surprise permission
        // sheet at the end of a ruck) and still respects short-ruck / conflict safety gates.
        if autoSyncToHealthKit && healthKitManager.workoutWriteAuthorizationStatus == .sharingAuthorized {
            let savedId = draft.id
            Task { @MainActor [weak self] in
                await self?.syncWorkoutToAppleHealth(workoutId: savedId, isAutomatic: true)
            }
        }
    }

    func deleteWorkout(id: String) {
        workoutStore.delete(id: id)
        workouts.removeAll { $0.id == id }
    }

    // MARK: - Apple Health (HealthKit) Biometrics Read & Overlap-Free Export

    func isTestWorkout(_ workout: Workout) -> Bool {
        TestRuckDataGenerator.shared.isTestWorkoutId(id: workout.id)
    }

    func syncBadgeState(for workout: Workout) -> HealthConnectSyncBadgeState {
        WorkoutUnionMerger.shared.resolveSyncBadgeState(workout: workout)
    }

    /// Pulls latest Resting HR, Body Mass, Height, Body Fat %, and Lean Mass from Apple Health
    /// into the active `SettingsProfile`, updating Corrected MET, VO2 Max, and recovery calculations.
    func syncBiometricsFromAppleHealth() async {
        guard !isSyncingHealthKit else { return }
        isSyncingHealthKit = true
        defer { isSyncingHealthKit = false }

        do {
            let snap = try await healthKitManager.fetchLatestBiometrics()
            guard snap.hasAnyValue else {
                healthKitStatusMessage = "Connected to Apple Health. No biometrics recorded yet."
                return
            }

            let p = activeProfile
            let updatedWeight = snap.bodyWeightKg ?? p.userBodyWeightKg
            let updatedHeight = snap.heightCm ?? p.userHeightCm
            let hasCompUpdate = snap.bodyFatPercent != nil || snap.muscleMassPercent != nil
            let updatedFat = snap.bodyFatPercent.map { KotlinDouble(value: $0) } ?? p.bodyFatPercent
            let updatedMuscle = snap.muscleMassPercent.map { KotlinDouble(value: $0) } ?? p.muscleMassPercent
            let hasRhrUpdate = snap.restingHeartRateBpm != nil
            let updatedRhr = snap.restingHeartRateBpm.map { KotlinInt(int: $0) } ?? p.restingHeartRateBpm
            let updatedRhrTs = snap.restingHeartRateTimestampMs.map { KotlinLong(value: $0) } ?? p.restingHeartRateUpdatedAtEpochMillis

            profileState = profileStorage.updateProfileBiometrics(
                profileId: p.id,
                bodyWeightKg: KotlinDouble(value: updatedWeight),
                heightCm: KotlinDouble(value: updatedHeight),
                updateBirthDate: false,
                birthDateIso: p.birthDateIso,
                gender: p.gender,
                useCorrectedMet: KotlinBoolean(bool: p.useCorrectedMet),
                updateBodyComposition: hasCompUpdate,
                bodyFatPercent: updatedFat,
                muscleMassPercent: updatedMuscle,
                updateRestingHeartRate: hasRhrUpdate,
                restingHeartRateBpm: updatedRhr,
                restingHeartRateUpdatedAtEpochMillis: updatedRhrTs
            )
            recomputePreviewPower()
            pushProfileStateToWatch()

            var parts: [String] = []
            if let w = snap.bodyWeightKg {
                parts.append(UnitFormatter.shared.formatWeight(kg: w, unit: units.weightUnit, decimals: 1))
            }
            if let rhr = snap.restingHeartRateBpm {
                parts.append("RHR \(rhr) bpm")
            }
            if let bf = snap.bodyFatPercent {
                parts.append(String(format: "BF %.1f%%", bf))
            }
            if let mm = snap.muscleMassPercent {
                parts.append(String(format: "Lean %.1f%%", mm))
            }
            healthKitStatusMessage = "Synced from Apple Health: " + parts.joined(separator: " • ")
        } catch {
            healthKitStatusMessage = error.localizedDescription
        }
    }

    /// Exports a single workout (or its entire overlapping local cluster merged into a duplicate-free union)
    /// to Apple Health, holding back unusually short rucks (< 120 s or < 100 m) and pack-weight/terrain
    /// conflicts unless explicitly approved/resolved by the user.
    func syncWorkoutToAppleHealth(
        workoutId: String,
        allowShortOverride: Bool = false,
        override: WorkoutMergeOverride? = nil,
        isAutomatic: Bool = false
    ) async {
        guard let target = workouts.first(where: { $0.id == workoutId }) else { return }
        if isTestWorkout(target) {
            if !isAutomatic {
                healthKitStatusMessage = "Sample test rucks are kept local and not sent to Apple Health."
            }
            return
        }

        let nonTestWorkouts = workouts.filter { !isTestWorkout($0) }
        let cluster = WorkoutUnionMerger.shared.findClusterForWorkout(
            targetWorkout: target,
            allWorkouts: nonTestWorkouts
        )
        let nowMs = PlatformSupportKt.currentTimeMillis()

        // Gate 1: Pack weight (> 0.25 kg diff) or Terrain conflict across overlapping workouts
        if cluster.conflict.hasConflict && override == nil {
            persistSyncState(for: cluster.workouts, state: .heldConflict, syncedAtMillis: nil)
            if !isAutomatic {
                pendingConflictCluster = cluster
            }
            healthKitStatusMessage = "Overlap conflict detected — review pack weight & terrain before syncing."
            return
        }

        // Gate 2: Unusually short ruck (< 2 min or < 100 m)
        if cluster.isUnusuallyShort && !allowShortOverride {
            persistSyncState(for: cluster.workouts, state: .heldShort, syncedAtMillis: nil)
            if !isAutomatic {
                pendingShortCluster = cluster
            }
            healthKitStatusMessage = "Short ruck held (< 2 min or < 100 m) — confirm to send to Apple Health."
            return
        }

        guard !isSyncingHealthKit else { return }
        isSyncingHealthKit = true
        defer { isSyncingHealthKit = false }

        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)
        let mergedResult = WorkoutUnionMerger.shared.mergeWorkouts(
            workouts: cluster.workouts,
            override: override,
            outputId: cluster.primaryId,
            metCalibration: metCalibration,
            userAgeYears: ageYears,
            restingHeartRateBpm: activeProfile.restingHeartRateBpm
        )

        do {
            _ = try await healthKitManager.exportWorkout(
                mergedResult.mergedWorkout,
                replacedWorkoutIds: mergedResult.absorbedWorkoutIds,
                metCalibration: metCalibration,
                restingHeartRateBpm: activeProfile.restingHeartRateBpm?.int32Value,
                userAgeYears: ageYears,
                isMergedUnion: cluster.isOverlappingGroup
            )
            let finalBadge: HealthConnectSyncBadgeState = cluster.isOverlappingGroup ? .sentMerged : .sent
            persistSyncState(for: cluster.workouts, state: finalBadge, syncedAtMillis: nowMs)
            pendingConflictCluster = nil
            pendingShortCluster = nil
            healthKitStatusMessage = cluster.isOverlappingGroup
                ? "Exported merged union (\(cluster.workouts.count) recordings) to Apple Health."
                : "Exported ruck to Apple Health."
        } catch {
            healthKitStatusMessage = error.localizedDescription
        }
    }

    /// Syncs all unsent non-test clusters to Apple Health while safely holding short or conflicting clusters.
    func syncAllUnsentWorkoutsToAppleHealth() async {
        guard !isSyncingHealthKit else { return }
        let nonTest = workouts.filter { !isTestWorkout($0) }
        guard !nonTest.isEmpty else {
            healthKitStatusMessage = "No recorded rucks ready to sync (sample rucks stay local)."
            return
        }

        isSyncingHealthKit = true
        defer { isSyncingHealthKit = false }

        do {
            try await healthKitManager.requestAuthorization()
        } catch {
            healthKitStatusMessage = error.localizedDescription
            return
        }

        let clusters = WorkoutUnionMerger.shared.clusterOverlappingWorkouts(workouts: nonTest)
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)

        var sentCount = 0
        var heldShortCount = 0
        var heldConflictCount = 0
        var lastError: String? = nil

        for cluster in clusters {
            let needsSend = cluster.workouts.contains { syncBadgeState(for: $0) == .notSent }
            guard needsSend else { continue }

            if cluster.conflict.hasConflict {
                persistSyncState(for: cluster.workouts, state: .heldConflict, syncedAtMillis: nil)
                heldConflictCount += 1
                continue
            }
            if cluster.isUnusuallyShort {
                persistSyncState(for: cluster.workouts, state: .heldShort, syncedAtMillis: nil)
                heldShortCount += 1
                continue
            }

            let mergedResult = WorkoutUnionMerger.shared.mergeWorkouts(
                workouts: cluster.workouts,
                override: nil,
                outputId: cluster.primaryId,
                metCalibration: metCalibration,
                userAgeYears: ageYears,
                restingHeartRateBpm: activeProfile.restingHeartRateBpm
            )
            do {
                _ = try await healthKitManager.exportWorkout(
                    mergedResult.mergedWorkout,
                    replacedWorkoutIds: mergedResult.absorbedWorkoutIds,
                    metCalibration: metCalibration,
                    restingHeartRateBpm: activeProfile.restingHeartRateBpm?.int32Value,
                    userAgeYears: ageYears,
                    isMergedUnion: cluster.isOverlappingGroup
                )
                let badge: HealthConnectSyncBadgeState = cluster.isOverlappingGroup ? .sentMerged : .sent
                persistSyncState(for: cluster.workouts, state: badge, syncedAtMillis: nowMs)
                sentCount += 1
            } catch {
                lastError = error.localizedDescription
            }
        }

        if let err = lastError, sentCount == 0 {
            healthKitStatusMessage = err
        } else {
            var summary: [String] = []
            if sentCount > 0 { summary.append("Synced \(sentCount)") }
            if heldShortCount > 0 { summary.append("\(heldShortCount) held short") }
            if heldConflictCount > 0 { summary.append("\(heldConflictCount) conflicts") }
            healthKitStatusMessage = summary.isEmpty
                ? "All recorded rucks are already up to date with Apple Health."
                : "Apple Health: " + summary.joined(separator: " • ")
        }
    }

    /// Manually merges two local workouts into a single stacked merged group (preserving originals
    /// alongside the combined union workout using `MetricKeys.MERGED_GROUP_KEY`, matching Android).
    func mergeWorkoutsManually(
        firstId: String,
        secondId: String,
        override: WorkoutMergeOverride? = nil
    ) {
        guard firstId != secondId,
              let first = workouts.first(where: { $0.id == firstId }),
              let second = workouts.first(where: { $0.id == secondId }) else { return }

        let nowMs = PlatformSupportKt.currentTimeMillis()
        let groupKey = Double(nowMs)
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)
        let outputId = "merged_\(PlatformSupportKt.randomUuidString())"

        let merged = WorkoutUnionMerger.shared.mergeWorkouts(
            workouts: [first, second],
            override: override,
            outputId: outputId,
            metCalibration: metCalibration,
            userAgeYears: ageYears,
            restingHeartRateBpm: activeProfile.restingHeartRateBpm
        )

        let unionWorkout = merged.mergedWorkout
            .withExtraMetric(key: MetricKeys.shared.IS_MERGED_UNION, value: 1.0)
            .withExtraMetric(key: MetricKeys.shared.MERGED_GROUP_KEY, value: groupKey)
        let taggedFirst = first.normalized()
            .withExtraMetric(key: MetricKeys.shared.MERGED_GROUP_KEY, value: groupKey)
        let taggedSecond = second.normalized()
            .withExtraMetric(key: MetricKeys.shared.MERGED_GROUP_KEY, value: groupKey)

        workoutStore.save(unionWorkout)
        workoutStore.save(taggedFirst)
        workoutStore.save(taggedSecond)

        workouts = workouts.map { existing in
            if existing.id == taggedFirst.id { return taggedFirst }
            if existing.id == taggedSecond.id { return taggedSecond }
            return existing
        }
        workouts.insert(unionWorkout, at: 0)
    }

    /// Updates `HEALTH_CONNECT_SYNC_STATE` & `HEALTH_CONNECT_SYNCED_AT_MS` on every workout in the
    /// cluster and persists them atomically to `LocalWorkoutStore`.
    func persistSyncState(
        for clusterWorkouts: [Workout],
        state: HealthConnectSyncBadgeState,
        syncedAtMillis: Int64?
    ) {
        let syncedKotlinLong = syncedAtMillis.map { KotlinLong(value: $0) }
        var updatedById: [String: Workout] = [:]
        for w in clusterWorkouts {
            let marked = WorkoutUnionMerger.shared.markWorkoutSyncState(
                workout: w,
                state: state,
                syncedAtMillis: syncedKotlinLong
            )
            workoutStore.save(marked)
            updatedById[marked.id] = marked
        }
        workouts = workouts.map { updatedById[$0.id] ?? $0 }
    }

    // MARK: - Real Hardware Sensor Handlers

    private func handleRealLocation(_ location: CLLocation) {
        guard !useSimulatedGps else { return }
        guard location.horizontalAccuracy >= 0 else { return }

        let nowMs = Int64(location.timestamp.timeIntervalSince1970 * 1000.0)
        gpsAccuracyMeters = location.horizontalAccuracy

        if !isTracking {
            // Passive warm-up: center map & heading on user's real/simulated position before starting
            if location.horizontalAccuracy <= 65.0 {
                currentCoordinate = location.coordinate
                hasGpsLock = true
                if location.verticalAccuracy >= 0 && location.verticalAccuracy <= 30.0 {
                    currentElevationMeters = location.altitude
                }
                if !hasHardwareCompassHeading && location.course >= 0 {
                    liveTrueHeadingDegrees = location.course
                }
            }
            return
        }

        // Clamp accuracyMeters >= 1.0 so exact 0.0m Simulator GPX coordinates are accepted cleanly
        let reportedSpeed: KotlinDouble? = location.speed >= 0 ? KotlinDouble(value: location.speed) : nil
        let clampedAccuracy = Float(max(1.0, location.horizontalAccuracy))
        let rawFix = RawGpsFix(
            latitude: location.coordinate.latitude,
            longitude: location.coordinate.longitude,
            accuracyMeters: clampedAccuracy,
            timestampMillis: nowMs,
            reportedSpeedMps: reportedSpeed,
            isDirectGnss: true
        )

        // Strict pause invariant: NEVER add distance, elevation, or track points while paused.
        if isPaused {
            if isAutoPaused && !isManuallyPaused {
                let pausedUpdate = gpsFilter.processPausedFix(fix: rawFix)
                if pausedUpdate.accepted {
                    hasGpsLock = true
                    lastValidGpsTimestampMs = nowMs
                    currentSpeedMps = pausedUpdate.smoothedSpeedMps
                    currentCoordinate = CLLocationCoordinate2D(
                        latitude: pausedUpdate.latitude,
                        longitude: pausedUpdate.longitude
                    )
                }
            }
            return
        }

        let filtered = gpsFilter.processFix(fix: rawFix)
        guard filtered.accepted else { return }

        hasGpsLock = true
        lastValidGpsTimestampMs = nowMs
        currentCoordinate = CLLocationCoordinate2D(latitude: filtered.latitude, longitude: filtered.longitude)
        currentSpeedMps = filtered.smoothedSpeedMps
        currentFastSpeedMps = filtered.fastSpeedMps
        distanceMeters += filtered.addedDistanceMeters
        if location.course >= 0 && (location.speed < 0 || location.speed >= 0.35) {
            lastGpsCourseDegrees = location.course
        }
        if profileState.isDemTerrainSlopeEnabled {
            demTileCache.prefetchAround(latitude: filtered.latitude, longitude: filtered.longitude)
        }

        // Feed GPS altitude into ElevationTracker (automatically ignored if hardware barometer is active)
        let vertAcc: KotlinFloat? = location.verticalAccuracy >= 0 ? KotlinFloat(value: Float(location.verticalAccuracy)) : nil
        elevationTracker.recordLocationAltitude(
            altitudeMeters: location.altitude,
            isDirectGnss: true,
            timestampMillis: nowMs,
            verticalAccuracyMeters: vertAcc,
            speedMps: filtered.smoothedSpeedMps
        )
        if elevationTracker.hasElevationFix {
            currentElevationMeters = elevationTracker.currentElevationMeters
            elevationGainMeters = elevationTracker.totalElevationGainMeters
        }

        // Update distance-windowed + EMA sensor grade fallback using pure relative elevation
        // so DEM-to-barometer MSL calibration never injects a step into GradeEstimator.
        if elevationTracker.hasElevationFix {
            _ = gradeEstimator.update(
                timestampMs: nowMs,
                totalDistanceMeters: distanceMeters,
                elevationMeters: elevationTracker.relativeElevationMeters,
                currentSpeedMps: filtered.smoothedSpeedMps
            )
        }

        // If hardware compass isn't available (e.g. Simulator GPX route), align heading to course
        if !hasHardwareCompassHeading && location.course >= 0 {
            liveTrueHeadingDegrees = location.course
        }
    }

    private func handleRealHeading(trueDegrees: Double?, magneticDegrees: Double?) {
        guard !useSimulatedGps else { return }
        if let t = trueDegrees {
            liveTrueHeadingDegrees = t
            hasHardwareCompassHeading = true
        }
        if let m = magneticDegrees {
            liveMagneticHeadingDegrees = m
            hasHardwareCompassHeading = true
        }
        if let t = trueDegrees, let m = magneticDegrees {
            var decl = t - m
            if decl > 180 { decl -= 360 }
            if decl < -180 { decl += 360 }
            activeMagneticDeclinationDeg = decl
        }
    }

    private func handleBarometerPressure(pressureHpa: Float, timestampMs: Int64) {
        guard isTracking, !isPaused, !useSimulatedGps else { return }
        elevationTracker.recordBarometerPressure(pressureHpa: pressureHpa, timestampMillis: timestampMs)
        if elevationTracker.hasElevationFix {
            currentElevationMeters = elevationTracker.currentElevationMeters
            elevationGainMeters = elevationTracker.totalElevationGainMeters
        }
    }

    private func handlePedometerSteps(cumulativeSteps: Double, timestampMs: Int64) {
        guard isTracking, !isPaused, !useSimulatedGps else { return }
        stepCadenceTracker.recordHardwareStepCounter(cumulativeSinceReboot: cumulativeSteps, timestampMillis: timestampMs)
        totalSteps = stepCadenceTracker.totalSteps
        currentCadenceSpm = stepCadenceTracker.currentCadenceSpm(nowMillis: timestampMs)
    }

    // MARK: - 1 Hz Telemetry Tick Loop

    private func startTickLoop() {
        timerCancellable?.cancel()
        timerCancellable = Timer.publish(every: 1.0, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                self?.onTick()
            }
    }

    private func onTick() {
        guard isTracking else { return }
        let nowMs = PlatformSupportKt.currentTimeMillis()

        // Drop Watch-streamed HR if no fresh heartbeat arrived within 15 seconds
        if isWatchHeartRateActive && (nowMs - lastWatchHeartRateReceivedMs) > 15_000 {
            isWatchHeartRateActive = false
            isHeartRateSynced = false
        }

        if useSimulatedGps {
            onSimulatedTick(nowMs: nowMs)
            return
        }

        // Real-hardware Auto-Pause / Auto-Resume evaluation (manual pause ALWAYS stays paused)
        if !isManuallyPaused {
            let eval = autoPauseDetector.evaluate(
                nowMillis: nowMs,
                hasValidGpsFix: hasGpsLock,
                lastValidGpsTimestampMs: lastValidGpsTimestampMs,
                currentSpeedMps: currentSpeedMps,
                trackingStartedAtMs: trackingStartedAtMs
            )
            if eval.action == .autoPause {
                isAutoPaused = true
                isPaused = true
                pendingSegmentBreak = true
                gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
                elevationTracker.markRebaselineOnNextReading()
                stepCadenceTracker.markRebaselineOnNextReading()
                gradeEstimator.reset()
                terrainSlopeFusion.reset()
                powerSmoother.reset()
                lastGpsCourseDegrees = nil
                currentFastSpeedMps = 0.0
                currentSpeedMps = 0.0
                currentGradePercent = 0.0
                currentCadenceSpm = 0.0
                currentSmoothedWatts = 0.0
            } else if eval.action == .autoResume {
                isAutoPaused = false
                isPaused = false
                pendingSegmentBreak = true
                hasGpsLock = false
                gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
                elevationTracker.markRebaselineOnNextReading()
                stepCadenceTracker.markRebaselineOnNextReading()
                gradeEstimator.reset()
                terrainSlopeFusion.reset()
                powerSmoother.reset()
                lastGpsCourseDegrees = nil
                currentFastSpeedMps = 0.0
            }
        }

        guard !isPaused else { return }

        elapsedSeconds += 1
        currentCadenceSpm = stepCadenceTracker.currentCadenceSpm(nowMillis: nowMs)
        totalSteps = stepCadenceTracker.totalSteps

        // Fuse zero-lag open-source DEM directional slope with barometric/GPS fallback
        let sensorGrade = gradeEstimator.currentGradePercent
        let fusedSlope = terrainSlopeFusion.update(
            timestampMs: nowMs,
            latitude: hasGpsLock ? currentCoordinate.latitude : 0.0,
            longitude: hasGpsLock ? currentCoordinate.longitude : 0.0,
            currentSpeedMps: currentFastSpeedMps,
            sensorGradePercent: sensorGrade,
            sensorHasReliableSpan: gradeEstimator.hasReliableSpan,
            hasBarometer: sensorManager.isBarometerActive,
            demEnabled: profileState.isDemTerrainSlopeEnabled,
            tileLookup: demTileCache,
            gpsBearingDegrees: lastGpsCourseDegrees.map { KotlinDouble(value: $0) },
            compassHeadingDegrees: hasHardwareCompassHeading ? KotlinDouble(value: liveTrueHeadingDegrees) : nil
        )
        currentGradePercent = fusedSlope.gradePercent
        slopeSource = fusedSlope.source
        if fusedSlope.source == .dem, let demElev = fusedSlope.demElevationMeters?.doubleValue {
            elevationTracker.calibrateBarometerToDem(
                demElevationMeters: demElev,
                timestampMillis: nowMs,
                allowInitialSnap: liveSamples.isEmpty
            )
            if elevationTracker.hasElevationFix {
                currentElevationMeters = elevationTracker.currentElevationMeters
            }
        }

        let rawWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: currentSpeedMps,
            gradePercent: currentGradePercent,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        let responsiveWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: currentFastSpeedMps,
            gradePercent: currentGradePercent,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        currentSmoothedWatts = powerSmoother.update(timestampMs: nowMs, rawPowerWatts: responsiveWatts)
        caloriesPandolfKcal += PandolfCalculator.shared.wattsToCalories(watts: rawWatts, durationSeconds: 1.0)
        powerWattsSum += rawWatts
        powerWattsCount += 1
        if rawWatts > maxPowerWatts { maxPowerWatts = rawWatts }

        // Strictly HR-gated Keytel energy & HR accumulators
        if isHeartRateSynced && liveHeartRateBpm > 40 {
            let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)
            caloriesHeartRateKcal += KeytelCalculator.shared.calculateSegmentCalories(
                heartRate: liveHeartRateBpm,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                ageYears: ageYears,
                gender: activeProfile.gender,
                durationSeconds: 1.0
            )
            hrSum += Int64(liveHeartRateBpm)
            hrCount += 1
            if liveHeartRateBpm > maxHrRecorded { maxHrRecorded = liveHeartRateBpm }
        }

        if hasGpsLock {
            liveSamples.append(makeLiveSample(nowMs: nowMs, rawWatts: rawWatts))
        }
    }

    private func onSimulatedTick(nowMs: Int64) {
        guard !isPaused else { return }
        elapsedSeconds += 1
        currentSpeedMps = simulatedSpeedMps
        currentGradePercent = simulatedGradePercent

        let stepMeters = simulatedSpeedMps
        distanceMeters += stepMeters
        if simulatedGradePercent > 0 {
            let climb = stepMeters * (simulatedGradePercent / 100.0)
            elevationGainMeters += climb
            currentElevationMeters += climb
        } else {
            currentElevationMeters += stepMeters * (simulatedGradePercent / 100.0)
        }

        // Advance along organic trail loop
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
        totalSteps = Int64(Double(elapsedSeconds) * (currentCadenceSpm / 60.0))

        let rawWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: selectedPackWeightKg,
            speedMetersPerSec: simulatedSpeedMps,
            gradePercent: simulatedGradePercent,
            terrain: selectedTerrain,
            metCalibration: metCalibration
        )
        currentSmoothedWatts = powerSmoother.update(timestampMs: nowMs, rawPowerWatts: rawWatts)
        caloriesPandolfKcal += PandolfCalculator.shared.wattsToCalories(watts: rawWatts, durationSeconds: 1.0)
        powerWattsSum += rawWatts
        powerWattsCount += 1
        if rawWatts > maxPowerWatts { maxPowerWatts = rawWatts }

        if isHeartRateSynced && liveHeartRateBpm > 40 {
            let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)
            caloriesHeartRateKcal += KeytelCalculator.shared.calculateSegmentCalories(
                heartRate: liveHeartRateBpm,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                ageYears: ageYears,
                gender: activeProfile.gender,
                durationSeconds: 1.0
            )
            hrSum += Int64(liveHeartRateBpm)
            hrCount += 1
            if liveHeartRateBpm > maxHrRecorded { maxHrRecorded = liveHeartRateBpm }
        }

        liveSamples.append(makeLiveSample(nowMs: nowMs, rawWatts: rawWatts))
    }

    private func makeLiveSample(nowMs: Int64, rawWatts: Double) -> RuckSample {
        let spd = currentSpeedMps
        let paceKm = spd > 0.1 ? (1000.0 / spd) : 0.0
        let paceMi = spd > 0.1 ? (1609.344 / spd) : 0.0
        var sampleExtra: [String: KotlinDouble] = [:]
        if pendingSegmentBreak && GpsLocationFilter.companion.isValidCoordinate(
            latitude: currentCoordinate.latitude,
            longitude: currentCoordinate.longitude
        ) {
            pendingSegmentBreak = false
            sampleExtra[MetricKeys.shared.SEGMENT_BREAK] = KotlinDouble(value: 1.0)
        }
        return RuckSample(
            timestampEpochMillis: nowMs,
            latitude: currentCoordinate.latitude,
            longitude: currentCoordinate.longitude,
            elevationMeters: currentElevationMeters,
            heartRate: isHeartRateSynced ? liveHeartRateBpm : 0,
            speedMetersPerSec: spd,
            paceSecPerKm: paceKm,
            paceSecPerMile: paceMi,
            gradePercent: currentGradePercent,
            distanceSoFarMeters: distanceMeters,
            elevationGainSoFarMeters: elevationGainMeters,
            caloriesPandolfSoFar: caloriesPandolfKcal,
            caloriesHeartRateSoFar: isHeartRateSynced ? caloriesHeartRateKcal : 0.0,
            stepsSoFar: totalSteps,
            cadenceSpm: currentCadenceSpm,
            powerWatts: rawWatts,
            extraMetrics: sampleExtra
        )
    }

    // MARK: - Profile & Settings Mutations (Persisted via KMP AppleSettingsProfileStorage)

    func persistLastRuckDefaults() {
        profileState = profileStorage.updateLastRuckDefaults(
            packWeightKg: selectedPackWeightKg,
            targetPaceSecPerMile: profileState.lastRuckDefaults.targetPaceSecPerMile,
            terrain: selectedTerrain
        )
        pushProfileStateToWatch()
    }

    func setNightMode(_ mode: NightModePreference) {
        profileState = profileStorage.updateNightMode(nightMode: mode)
        pushProfileStateToWatch()
    }

    func setAutoPauseEnabled(_ enabled: Bool) {
        profileState = profileStorage.updateAutoPauseEnabled(enabled: enabled)
        if !enabled {
            autoPauseDetector.reset()
            if isPaused && isAutoPaused {
                isAutoPaused = false
                isPaused = false
            }
        }
        pushProfileStateToWatch()
    }

    func setDemTerrainSlopeEnabled(_ enabled: Bool) {
        profileState = profileStorage.updateDemTerrainSlopeEnabled(enabled: enabled)
        if enabled {
            if hasGpsLock && !useSimulatedGps {
                demTileCache.prefetchAround(latitude: currentCoordinate.latitude, longitude: currentCoordinate.longitude)
            }
        } else if slopeSource == .dem {
            slopeSource = sensorManager.isBarometerActive ? .barometer : .gps
        }
        pushProfileStateToWatch()
    }

    func selectProfile(id: String) {
        profileState = profileStorage.selectProfile(profileId: id)
        recomputePreviewPower()
        pushProfileStateToWatch()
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
        pushProfileStateToWatch()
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
        pushProfileStateToWatch()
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
        pushProfileStateToWatch()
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
        pushProfileStateToWatch()
    }

    func updateProfileBiometrics(
        bodyWeightKg: Double? = nil,
        heightCm: Double? = nil,
        updateBirthDate: Bool = false,
        birthDateIso: String? = nil,
        gender: ProfileGender? = nil,
        useCorrectedMet: Bool? = nil,
        updateBodyComposition: Bool = false,
        bodyFatPercent: Double? = nil,
        muscleMassPercent: Double? = nil,
        updateRestingHeartRate: Bool = false,
        restingHeartRateBpm: Int32? = nil
    ) {
        let p = activeProfile
        let nowMs = PlatformSupportKt.currentTimeMillis()
        profileState = profileStorage.updateProfileBiometrics(
            profileId: p.id,
            bodyWeightKg: KotlinDouble(value: bodyWeightKg ?? p.userBodyWeightKg),
            heightCm: KotlinDouble(value: heightCm ?? p.userHeightCm),
            updateBirthDate: updateBirthDate,
            birthDateIso: updateBirthDate ? birthDateIso : p.birthDateIso,
            gender: gender ?? p.gender,
            useCorrectedMet: KotlinBoolean(bool: useCorrectedMet ?? p.useCorrectedMet),
            updateBodyComposition: updateBodyComposition,
            bodyFatPercent: updateBodyComposition ? bodyFatPercent.map { KotlinDouble(value: $0) } : p.bodyFatPercent,
            muscleMassPercent: updateBodyComposition ? muscleMassPercent.map { KotlinDouble(value: $0) } : p.muscleMassPercent,
            updateRestingHeartRate: updateRestingHeartRate,
            restingHeartRateBpm: updateRestingHeartRate ? restingHeartRateBpm.map { KotlinInt(int: $0) } : p.restingHeartRateBpm,
            restingHeartRateUpdatedAtEpochMillis: updateRestingHeartRate
                ? (restingHeartRateBpm != nil ? KotlinLong(value: nowMs) : nil)
                : p.restingHeartRateUpdatedAtEpochMillis
        )
        recomputePreviewPower()
        pushProfileStateToWatch()
    }

    func updateUnitPreferences(_ transform: @escaping (UnitPreferences) -> UnitPreferences) {
        profileState = profileStorage.updateProfileUnits(profileId: activeProfile.id, transform: transform)
        pushProfileStateToWatch()
    }

    func acceptLegalAgreement() {
        profileState = profileStorage.acceptLegalAgreement(version: LegalDocuments.shared.CURRENT_AGREEMENT_VERSION)
        pushProfileStateToWatch()
    }

    func exportFullBackupFile() -> URL? {
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let json = FullBackupExporterImporter.shared.exportToJson(
            workouts: workouts,
            profileState: profileState,
            userSettings: nil,
            bodyCompositionSamples: [],
            exportedAtEpochMillis: nowMs,
            prettyPrint: true
        )
        let fileName = FullBackupExporterImporter.shared.defaultBackupFileName(epochMillis: nowMs)
        return writeTemporaryExport(content: json, fileName: fileName)
    }

    func exportAllWorkoutsCsvFile() -> URL? {
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let csv = CsvExporterImporter.shared.exportAllWorkoutsToCsv(workouts: workouts)
        let fileName = CsvExporterImporter.shared.defaultAllWorkoutsCsvFileName(epochMillis: nowMs)
        return writeTemporaryExport(content: csv, fileName: fileName)
    }

    func importFullBackup(from url: URL) throws -> String {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        let json = try String(contentsOf: url, encoding: .utf8)
        let archive = FullBackupExporterImporter.shared.importFromJson(json: json)

        if let importedProfileState = archive.profileState {
            let stateJson = profileStorage.toJson(state: importedProfileState)
            if let applied = profileStorage.applySyncedJson(json: stateJson) {
                profileState = applied
                if !isTracking {
                    selectedPackWeightKg = applied.lastRuckDefaults.packWeightKg
                    selectedTerrain = applied.lastRuckDefaults.terrain
                }
            }
        }

        var existingById = Dictionary(uniqueKeysWithValues: workouts.map { ($0.id, $0) })
        var addedCount = 0
        for w in archive.workouts {
            let normalized = w.normalized()
            if existingById[normalized.id] == nil {
                addedCount += 1
            }
            existingById[normalized.id] = normalized
            workoutStore.save(normalized)
        }
        workouts = Array(existingById.values).sorted { $0.startTimeEpochMillis > $1.startTimeEpochMillis }
        recomputePreviewPower()
        pushProfileStateToWatch()
        return "Imported \(archive.workouts.count) rucks (\(addedCount) new) and profile settings."
    }

    private func writeTemporaryExport(content: String, fileName: String) -> URL? {
        guard let data = content.data(using: .utf8) else { return nil }
        let exportDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("DerFuchsExports", isDirectory: true)
        try? FileManager.default.createDirectory(at: exportDir, withIntermediateDirectories: true)
        let url = exportDir.appendingPathComponent(fileName)
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }

    func reloadSampleWorkouts() {
        let samples = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        workoutStore.saveAll(samples)
        workouts = workoutStore.loadAll()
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
