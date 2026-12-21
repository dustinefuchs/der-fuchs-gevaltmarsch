import Foundation
import Combine
import CoreLocation
import RuckCore

@MainActor
final class WatchRuckStore: ObservableObject {

    private let profileStorage = AppleSettingsProfileStorage(suiteName: nil)
    private let workoutStore = LocalWorkoutStore(directoryName: "DerFuchsWatchWorkouts")
    private let userDefaults = UserDefaults.standard
    private static let pendingAckWorkoutIdsKey = "dfg_watch_pending_ack_workout_ids"
    let sensorManager = WatchSensorManager()
    let watchBridge = AppleWatchConnectivityBridge()

    // Shared KMP :core telemetry pipeline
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
    private var timerCancellable: AnyCancellable?
    private var sensorChangeCancellable: AnyCancellable?
    private var watchChangeCancellable: AnyCancellable?
    private static let defaultOrigin = CLLocationCoordinate2D(latitude: 38.9182, longitude: -104.8442)

    @Published var profileState: ProfileStoreState
    @Published var packWeightKg: Double
    @Published var targetPaceSecPerMile: Double
    @Published var terrain: TerrainType
    @Published var headingDegrees: Double = 24.0
    @Published var liveMagneticHeadingDegrees: Double = 16.0
    @Published var activeMagneticDeclinationDeg: Double = 8.1
    @Published var useTrueNorth: Bool = true

    @Published var isTracking: Bool = false
    @Published var isPaused: Bool = false
    @Published var isAutoPaused: Bool = false
    @Published var isManuallyPaused: Bool = false
    @Published var elapsedSeconds: Int64 = 0
    @Published var distanceMeters: Double = 0.0
    @Published var elevationGainMeters: Double = 0.0
    @Published var currentElevationMeters: Double = 0.0
    @Published var currentSpeedMps: Double = 0.0
    @Published var currentGradePercent: Double = 0.0
    @Published var caloriesPandolfKcal: Double = 0.0
    @Published var caloriesHeartRateKcal: Double = 0.0
    @Published var liveWatts: Double = 0.0
    @Published var totalSteps: Int64 = 0
    @Published var currentCadenceSpm: Double = 0.0
    @Published var hasGpsLock: Bool = false
    @Published var gpsAccuracyMeters: Double? = nil
    @Published var hasHardwareCompassHeading: Bool = false
    @Published var locationUpdateSequence: Int = 0
    @Published var useSimulatedGps: Bool = false

    // Strict HR gating: stays false until genuine optical Watch HR (or explicit demo toggle) arrives
    @Published var isHeartRateSynced: Bool = false
    @Published var liveHeartRateBpm: Int32 = 0

    // Live GPS coordinates & speeds for Apple Watch Map page
    @Published var currentCoordinate: CLLocationCoordinate2D = defaultOrigin
    @Published var routeCoordinates: [CLLocationCoordinate2D] = []
    @Published var routeSpeedsMps: [Double] = []
    @Published var routeSegmentBreaks: [Bool] = []
    @Published var savedWatchWorkoutCount: Int = 0
    @Published var pendingSyncWorkoutCount: Int = 0
    @Published var lastCompletedWorkout: Workout? = nil

    @Published var pendingHeavyPackAssessment: PackWeightSafetyAssessment? = nil

    private var liveSamples: [RuckSample] = []
    private var trackingStartedAtMs: Int64 = 0
    private var lastValidGpsTimestampMs: Int64 = 0
    private var currentFastSpeedMps: Double = 0.0
    private var pendingSegmentBreak: Bool = false
    private var pendingRouteBreak: Bool = false
    private var powerWattsSum: Double = 0.0
    private var powerWattsCount: Int = 0
    private var maxPowerWatts: Double = 0.0
    private var hrSum: Int64 = 0
    private var hrCount: Int = 0
    private var maxHrRecorded: Int32 = 0
    private var pendingAckWorkoutIds: Set<String> = []

    init() {
        let loaded = profileStorage.loadInitialState()
        self.profileState = loaded
        self.packWeightKg = loaded.lastRuckDefaults.packWeightKg
        self.targetPaceSecPerMile = loaded.lastRuckDefaults.targetPaceSecPerMile
        self.terrain = loaded.lastRuckDefaults.terrain
        self.savedWatchWorkoutCount = workoutStore.loadAll().count
        let savedPending = userDefaults.stringArray(forKey: Self.pendingAckWorkoutIdsKey) ?? []
        self.pendingAckWorkoutIds = Set(savedPending)
        self.pendingSyncWorkoutCount = self.pendingAckWorkoutIds.count

        wireSensorCallbacks()
        wireWatchConnectivityCallbacks()
        sensorChangeCancellable = sensorManager.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
        watchChangeCancellable = watchBridge.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
        watchBridge.activate()
        recomputePower()
    }

    /// Invoked once the watchOS scene is active so Location -> Motion & Fitness -> HealthKit
    /// prompts are displayed reliably in sequence before the user starts a ruck.
    func onSceneActive() {
        sensorManager.requestPermissionsAndWarmUp()
        watchBridge.refreshStatus()
        syncWithPhoneNow()
    }

    private func wireWatchConnectivityCallbacks() {
        watchBridge.onSessionActivated = { [weak self] in
            Task { @MainActor in
                self?.syncWithPhoneNow()
            }
        }
        watchBridge.onReachabilityBecameAvailable = { [weak self] in
            Task { @MainActor in
                self?.syncWithPhoneNow()
            }
        }
        watchBridge.onProfileStateJsonReceived = { [weak self] json in
            Task { @MainActor in
                self?.applyIncomingProfileJsonFromPhone(json)
            }
        }
        watchBridge.onWorkoutAckReceived = { [weak self] workoutId in
            Task { @MainActor in
                self?.markWorkoutAcknowledgedByPhone(workoutId: workoutId)
            }
        }
        watchBridge.onSyncRequested = { [weak self] in
            Task { @MainActor in
                self?.syncWithPhoneNow()
            }
        }
    }

    func pushProfileStateToPhone() {
        let json = profileStorage.toJson(state: profileState)
        watchBridge.pushProfileStateJson(json, updatedAtEpochMillis: profileState.updatedAtEpochMillis)
    }

    func syncWithPhoneNow() {
        watchBridge.refreshStatus()
        pushProfileStateToPhone()
        flushPendingWorkoutsToPhone()
    }

    func persistDefaultsAndSync() {
        profileState = profileStorage.updateLastRuckDefaults(
            packWeightKg: packWeightKg,
            targetPaceSecPerMile: targetPaceSecPerMile,
            terrain: terrain
        )
        pushProfileStateToPhone()
    }

    private func applyIncomingProfileJsonFromPhone(_ json: String) {
        guard let merged = profileStorage.applySyncedJson(json: json) else { return }
        profileState = merged
        if !isTracking {
            packWeightKg = merged.lastRuckDefaults.packWeightKg
            targetPaceSecPerMile = merged.lastRuckDefaults.targetPaceSecPerMile
            terrain = merged.lastRuckDefaults.terrain
        }
        recomputePower()
    }

    private func markWorkoutAcknowledgedByPhone(workoutId: String) {
        watchBridge.cancelPendingWorkoutTransfer(workoutId: workoutId)
        pendingAckWorkoutIds.remove(workoutId)
        userDefaults.set(Array(pendingAckWorkoutIds), forKey: Self.pendingAckWorkoutIdsKey)
        pendingSyncWorkoutCount = pendingAckWorkoutIds.count
    }

    private func flushPendingWorkoutsToPhone() {
        guard !pendingAckWorkoutIds.isEmpty else { return }
        let localWorkouts = workoutStore.loadAll()
        let byId = Dictionary(uniqueKeysWithValues: localWorkouts.map { ($0.id, $0) })
        let sortedIds = pendingAckWorkoutIds.sorted { lhs, rhs in
            (byId[lhs]?.startTimeEpochMillis ?? 0) > (byId[rhs]?.startTimeEpochMillis ?? 0)
        }
        var remaining = pendingAckWorkoutIds
        for id in sortedIds {
            if let w = byId[id] {
                _ = watchBridge.transferWorkout(w)
            } else {
                remaining.remove(id)
            }
        }
        if remaining != pendingAckWorkoutIds {
            pendingAckWorkoutIds = remaining
            userDefaults.set(Array(pendingAckWorkoutIds), forKey: Self.pendingAckWorkoutIdsKey)
            pendingSyncWorkoutCount = pendingAckWorkoutIds.count
        }
    }

    private func pushLiveTelemetryToPhone(nowMs: Int64) {
        let activeHr: Int32 = (isHeartRateSynced && liveHeartRateBpm > 40) ? liveHeartRateBpm : 0
        let packet = WatchLiveTelemetryPacket(
            heartRateBpm: activeHr,
            isHeartRateSynced: activeHr > 0,
            isWatchTracking: isTracking,
            isWatchPaused: isPaused,
            elapsedSeconds: elapsedSeconds,
            distanceMeters: distanceMeters,
            timestampEpochMillis: nowMs
        )
        watchBridge.sendLiveTelemetry(packet)
    }

    var gpsStatusLabel: String {
        if useSimulatedGps {
            return "SIM GPS"
        }
        if !sensorManager.hasLocationPermission {
            return "ALLOW GPS"
        }
        if hasGpsLock, let acc = gpsAccuracyMeters {
            return String(format: "GPS ±%.0fm", acc)
        }
        return "GPS…"
    }

    private func wireSensorCallbacks() {
        sensorManager.onLocationUpdate = { [weak self] location in
            Task { @MainActor in
                self?.handleRealLocation(location)
            }
        }
        sensorManager.onHeadingUpdate = { [weak self] trueDeg, magDeg in
            Task { @MainActor in
                guard let self, !self.useSimulatedGps else { return }
                if let t = trueDeg {
                    self.headingDegrees = t
                    self.hasHardwareCompassHeading = true
                }
                if let m = magDeg {
                    self.liveMagneticHeadingDegrees = m
                    self.hasHardwareCompassHeading = true
                }
                if let t = trueDeg, let m = magDeg {
                    var decl = t - m
                    if decl > 180 { decl -= 360 }
                    if decl < -180 { decl += 360 }
                    self.activeMagneticDeclinationDeg = decl
                } else if let m = magDeg, trueDeg == nil {
                    self.headingDegrees = (m + self.activeMagneticDeclinationDeg).truncatingRemainder(dividingBy: 360.0)
                }
            }
        }
        sensorManager.onBarometerPressureHpa = { [weak self] hpa, nowMs in
            Task { @MainActor in
                guard let self, self.isTracking, !self.isPaused, !self.useSimulatedGps else { return }
                self.elevationTracker.recordBarometerPressure(pressureHpa: hpa, timestampMillis: nowMs)
                if self.elevationTracker.hasElevationFix {
                    self.currentElevationMeters = self.elevationTracker.currentElevationMeters
                    self.elevationGainMeters = self.elevationTracker.totalElevationGainMeters
                }
            }
        }
        sensorManager.onPedometerSteps = { [weak self] steps, nowMs in
            Task { @MainActor in
                guard let self, self.isTracking, !self.isPaused, !self.useSimulatedGps else { return }
                self.stepCadenceTracker.recordHardwareStepCounter(cumulativeSinceReboot: steps, timestampMillis: nowMs)
                self.totalSteps = self.stepCadenceTracker.totalSteps
                self.currentCadenceSpm = self.stepCadenceTracker.currentCadenceSpm(nowMillis: nowMs)
            }
        }
        sensorManager.onHeartRateUpdate = { [weak self] bpm in
            Task { @MainActor in
                guard let self, bpm > 40 else { return }
                self.liveHeartRateBpm = bpm
                self.isHeartRateSynced = true
                self.pushLiveTelemetryToPhone(nowMs: PlatformSupportKt.currentTimeMillis())
            }
        }
    }

    var activeProfile: SettingsProfile { profileState.activeProfile }
    var units: UnitPreferences { activeProfile.units }
    var mapType: MapTypePreference { profileState.mapType }
    var isRedNightVision: Bool { profileState.nightMode == .redNightVision }
    var isImperial: Bool { units.distanceUnit == .miles || units.weightUnit == .pounds }

    /// Displayed compass azimuth aligned to True or Magnetic North (matching WearCompassMath).
    var displayedCompassHeadingDegrees: Double {
        let raw: Double
        if useTrueNorth {
            raw = headingDegrees
        } else if hasHardwareCompassHeading {
            raw = liveMagneticHeadingDegrees
        } else {
            raw = headingDegrees - activeMagneticDeclinationDeg
        }
        let mod = raw.truncatingRemainder(dividingBy: 360.0)
        return mod < 0 ? mod + 360.0 : mod
    }

    var currentPaceSecPerMile: Double {
        currentSpeedMps > 0.15 ? (1609.344 / currentSpeedMps) : 0.0
    }

    var averagePaceSecPerMile: Double {
        if distanceMeters > 15.0 && elapsedSeconds > 0 {
            return Double(elapsedSeconds) / (distanceMeters / 1609.344)
        }
        return currentPaceSecPerMile
    }

    var currentMet: Double {
        PandolfCalculator.shared.wattsToMet(
            watts: liveWatts,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            metCalibration: metCalibration
        )
    }

    /// True when tracking actively and current pace drifts > 45s/mi off target pace (matches Android Wear).
    var isPaceOffTarget: Bool {
        guard isTracking, !isPaused, currentPaceSecPerMile > 1.0, targetPaceSecPerMile > 60.0 else {
            return false
        }
        return abs(currentPaceSecPerMile - targetPaceSecPerMile) > 45.0
    }

    /// Strictly HR-gated live VO2 Max estimate (returns 0.0 whenever real Watch HR is not active).
    var estimatedLiveVo2Max: Double {
        guard isHeartRateSynced, liveHeartRateBpm > 40 else { return 0.0 }
        let effectiveHr: Int32 = hrCount > 0 ? Int32(hrSum / Int64(hrCount)) : liveHeartRateBpm
        let avgMet: Double = {
            if elapsedSeconds >= 60 && caloriesPandolfKcal > 1.0 {
                return PandolfCalculator.shared.calculateAverageMet(
                    totalCaloriesKcal: caloriesPandolfKcal,
                    bodyWeightKg: activeProfile.userBodyWeightKg,
                    durationSeconds: elapsedSeconds,
                    metCalibration: metCalibration
                )
            }
            return currentMet
        }()
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let ageYears = activeProfile.effectiveAgeYears(
            referenceEpochMillis: nowMs,
            defaultAge: Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS
        )
        let restingHr = activeProfile.restingHeartRateBpm?.int32Value ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR
        return Vo2MaxCalculator.shared.estimateVo2Max(
            avgMet: avgMet,
            avgHeartRate: effectiveHr,
            ageYears: ageYears,
            restingHeartRate: restingHr,
            durationSeconds: max(60, elapsedSeconds),
            distanceMeters: max(60.0, distanceMeters),
            metCalibration: metCalibration
        )
    }

    func dismissSummary() {
        lastCompletedWorkout = nil
    }

    func setMapType(_ type: MapTypePreference) {
        profileState = profileStorage.updateMapType(mapType: type)
        pushProfileStateToPhone()
    }

    var metCalibration: CorrectedMetCalibration {
        activeProfile.correctedMetCalibration(
            referenceEpochMillis: PlatformSupportKt.currentTimeMillis(),
            bodyWeightKgOverride: nil,
            bodyFatPercentOverride: nil,
            muscleMassPercentOverride: nil
        )
    }

    var safetyAssessment: PackWeightSafetyAssessment {
        PackWeightSafety.shared.assess(
            packWeightKg: packWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg
        )
    }

    func recomputePower() {
        let spd = isTracking ? currentSpeedMps : 1.40
        let grd = isTracking ? currentGradePercent : 2.0
        liveWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: packWeightKg,
            speedMetersPerSec: spd,
            gradePercent: grd,
            terrain: terrain,
            metCalibration: metCalibration
        )
    }

    func toggleRedNightVision() {
        let next: NightModePreference = isRedNightVision ? .dark : .redNightVision
        profileState = profileStorage.updateNightMode(nightMode: next)
        pushProfileStateToPhone()
    }

    func toggleMapType() {
        profileState = profileStorage.updateMapType(mapType: mapType.next())
        pushProfileStateToPhone()
    }

    func requestStart() {
        let assessment = safetyAssessment
        if assessment.exceedsOneThirdBodyWeight {
            pendingHeavyPackAssessment = assessment
        } else {
            startConfirmed()
        }
    }

    func lowerToSafeWeight() {
        let safeKg = max(0.0, floor(safetyAssessment.maxRecommendedPackWeightKg * 2.0) / 2.0)
        packWeightKg = safeKg
        pendingHeavyPackAssessment = nil
        recomputePower()
    }

    func startConfirmed() {
        pendingHeavyPackAssessment = nil
        lastCompletedWorkout = nil
        profileState = profileStorage.updateLastRuckDefaults(
            packWeightKg: packWeightKg,
            targetPaceSecPerMile: targetPaceSecPerMile,
            terrain: terrain
        )

        let nowMs = PlatformSupportKt.currentTimeMillis()
        trackingStartedAtMs = nowMs
        lastValidGpsTimestampMs = 0
        pendingSegmentBreak = false
        pendingRouteBreak = false
        elapsedSeconds = 0
        distanceMeters = 0.0
        elevationGainMeters = 0.0
        caloriesPandolfKcal = 0.0
        caloriesHeartRateKcal = 0.0
        currentSpeedMps = 0.0
        currentGradePercent = 0.0
        totalSteps = 0
        currentCadenceSpm = 0.0
        powerWattsSum = 0.0
        powerWattsCount = 0
        maxPowerWatts = 0.0
        hrSum = 0
        hrCount = 0
        maxHrRecorded = 0
        liveSamples = []

        gpsFilter.reset(nowMillis: KotlinLong(value: nowMs))
        gpsFilter.resetSessionFom()
        elevationTracker.reset()
        gradeEstimator.reset()
        stepCadenceTracker.reset()
        autoPauseDetector.reset()
        powerSmoother.reset()
        currentFastSpeedMps = 0.0

        if useSimulatedGps {
            currentCoordinate = Self.defaultOrigin
            routeCoordinates = [Self.defaultOrigin]
            routeSpeedsMps = [1.40]
            routeSegmentBreaks = [false]
            currentElevationMeters = 1912.0
            hasGpsLock = true
        } else {
            routeCoordinates = []
            routeSpeedsMps = []
            routeSegmentBreaks = []
            hasGpsLock = false
            sensorManager.startTrackingSensors()
        }

        isTracking = true
        isPaused = false
        isAutoPaused = false
        isManuallyPaused = false
        recomputePower()

        timerCancellable?.cancel()
        timerCancellable = Timer.publish(every: 1.0, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                self?.onTick()
            }
    }

    func togglePause() {
        guard isTracking else { return }
        let nowMs = PlatformSupportKt.currentTimeMillis()
        if isPaused {
            isPaused = false
            isManuallyPaused = false
            isAutoPaused = false
            pendingSegmentBreak = true
            pendingRouteBreak = true
            autoPauseDetector.onManualResume()
            gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
            powerSmoother.reset()
            currentFastSpeedMps = 0.0
            if !useSimulatedGps {
                hasGpsLock = false
                sensorManager.resumeTrackingSensors()
            }
        } else {
            isPaused = true
            isManuallyPaused = true
            isAutoPaused = false
            pendingSegmentBreak = true
            pendingRouteBreak = true
            autoPauseDetector.reset()
            gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
            elevationTracker.markRebaselineOnNextReading()
            stepCadenceTracker.markRebaselineOnNextReading()
            gradeEstimator.reset()
            powerSmoother.reset()
            currentSpeedMps = 0.0
            currentFastSpeedMps = 0.0
            currentGradePercent = 0.0
            currentCadenceSpm = 0.0
            liveWatts = 0.0
            if !useSimulatedGps {
                sensorManager.pauseTrackingSensors()
            }
        }
    }

    func stop() {
        timerCancellable?.cancel()
        timerCancellable = nil
        sensorManager.stopTrackingSensors()

        if isTracking && elapsedSeconds > 0 {
            persistCompletedWatchWorkout()
        }

        isTracking = false
        isPaused = false
        isAutoPaused = false
        isManuallyPaused = false

        // Notify iPhone immediately that the Watch session ended so remote Watch HR clears cleanly
        watchBridge.sendLiveTelemetry(
            WatchLiveTelemetryPacket(
                heartRateBpm: 0,
                isHeartRateSynced: false,
                isWatchTracking: false,
                isWatchPaused: false,
                elapsedSeconds: 0,
                distanceMeters: 0.0,
                timestampEpochMillis: PlatformSupportKt.currentTimeMillis()
            )
        )
    }

    private func handleRealLocation(_ location: CLLocation) {
        guard !useSimulatedGps, location.horizontalAccuracy >= 0 else { return }
        let nowMs = Int64(location.timestamp.timeIntervalSince1970 * 1000.0)
        gpsAccuracyMeters = location.horizontalAccuracy

        if !isTracking {
            if location.horizontalAccuracy <= 65.0 {
                currentCoordinate = location.coordinate
                hasGpsLock = true
                if location.verticalAccuracy >= 0 && location.verticalAccuracy <= 30.0 {
                    currentElevationMeters = location.altitude
                }
                if !hasHardwareCompassHeading && location.course >= 0 {
                    headingDegrees = location.course
                }
                locationUpdateSequence += 1
            }
            return
        }

        // Clamp accuracyMeters >= 1.0 so exact 0.0m Simulator GPX coordinates are accepted cleanly
        let reportedSpeed: KotlinDouble? = location.speed >= 0 ? KotlinDouble(value: location.speed) : nil
        let clampedAccuracy = Float(max(1.0, location.horizontalAccuracy))
        let fix = RawGpsFix(
            latitude: location.coordinate.latitude,
            longitude: location.coordinate.longitude,
            accuracyMeters: clampedAccuracy,
            timestampMillis: nowMs,
            reportedSpeedMps: reportedSpeed,
            isDirectGnss: true
        )

        // Strict pause invariant: NEVER add distance, elevation, or route points while paused.
        if isPaused {
            if isAutoPaused && !isManuallyPaused {
                let pausedUpdate = gpsFilter.processPausedFix(fix: fix)
                if pausedUpdate.accepted {
                    hasGpsLock = true
                    lastValidGpsTimestampMs = nowMs
                    currentSpeedMps = pausedUpdate.smoothedSpeedMps
                    currentCoordinate = CLLocationCoordinate2D(
                        latitude: pausedUpdate.latitude,
                        longitude: pausedUpdate.longitude
                    )
                    locationUpdateSequence += 1
                }
            }
            return
        }

        let filtered = gpsFilter.processFix(fix: fix)
        guard filtered.accepted else { return }

        hasGpsLock = true
        lastValidGpsTimestampMs = nowMs
        let coord = CLLocationCoordinate2D(latitude: filtered.latitude, longitude: filtered.longitude)
        currentCoordinate = coord
        currentSpeedMps = filtered.smoothedSpeedMps
        currentFastSpeedMps = filtered.fastSpeedMps
        if !hasHardwareCompassHeading && location.course >= 0 {
            headingDegrees = location.course
        }
        locationUpdateSequence += 1

        distanceMeters += filtered.addedDistanceMeters
        let isBreak = pendingRouteBreak && !routeCoordinates.isEmpty
        pendingRouteBreak = false
        routeCoordinates.append(coord)
        routeSpeedsMps.append(filtered.smoothedSpeedMps)
        routeSegmentBreaks.append(isBreak)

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
            currentGradePercent = gradeEstimator.update(
                timestampMs: nowMs,
                totalDistanceMeters: distanceMeters,
                elevationMeters: elevationTracker.relativeElevationMeters,
                currentSpeedMps: filtered.smoothedSpeedMps
            )
        }
    }

    private func onTick() {
        guard isTracking else { return }
        let nowMs = PlatformSupportKt.currentTimeMillis()

        if useSimulatedGps {
            guard !isPaused else { return }
            elapsedSeconds += 1
            currentSpeedMps = 1.40
            currentGradePercent = 2.0
            let step = currentSpeedMps
            distanceMeters += step
            let rad = headingDegrees * .pi / 180.0
            let dLat = (step * cos(rad)) / 111_320.0
            let cosLat = max(0.2, cos(currentCoordinate.latitude * .pi / 180.0))
            let dLon = (step * sin(rad)) / (111_320.0 * cosLat)
            let nextCoord = CLLocationCoordinate2D(
                latitude: currentCoordinate.latitude + dLat,
                longitude: currentCoordinate.longitude + dLon
            )
            currentCoordinate = nextCoord
            let isBreak = pendingRouteBreak && !routeCoordinates.isEmpty
            pendingRouteBreak = false
            routeCoordinates.append(nextCoord)
            routeSpeedsMps.append(currentSpeedMps)
            routeSegmentBreaks.append(isBreak)
            locationUpdateSequence += 1
            headingDegrees = (headingDegrees + 1.5).truncatingRemainder(dividingBy: 360.0)
            currentCadenceSpm = 114.0
            totalSteps = Int64(Double(elapsedSeconds) * (currentCadenceSpm / 60.0))
        } else {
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
                    pendingRouteBreak = true
                    gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
                    elevationTracker.markRebaselineOnNextReading()
                    stepCadenceTracker.markRebaselineOnNextReading()
                    gradeEstimator.reset()
                    powerSmoother.reset()
                    currentSpeedMps = 0.0
                    currentFastSpeedMps = 0.0
                    currentGradePercent = 0.0
                    currentCadenceSpm = 0.0
                    liveWatts = 0.0
                } else if eval.action == .autoResume {
                    isAutoPaused = false
                    isPaused = false
                    pendingSegmentBreak = true
                    pendingRouteBreak = true
                    hasGpsLock = false
                    gpsFilter.markPauseBoundary(nowMillis: KotlinLong(value: nowMs))
                    elevationTracker.markRebaselineOnNextReading()
                    stepCadenceTracker.markRebaselineOnNextReading()
                    gradeEstimator.reset()
                    powerSmoother.reset()
                    currentFastSpeedMps = 0.0
                }
            }
            guard !isPaused else { return }
            elapsedSeconds += 1
            totalSteps = stepCadenceTracker.totalSteps
            currentCadenceSpm = stepCadenceTracker.currentCadenceSpm(nowMillis: nowMs)
        }

        let rawWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: packWeightKg,
            speedMetersPerSec: currentSpeedMps,
            gradePercent: currentGradePercent,
            terrain: terrain,
            metCalibration: metCalibration
        )
        let gaugeSpeed = useSimulatedGps ? currentSpeedMps : currentFastSpeedMps
        let responsiveWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: packWeightKg,
            speedMetersPerSec: gaugeSpeed,
            gradePercent: currentGradePercent,
            terrain: terrain,
            metCalibration: metCalibration
        )
        liveWatts = powerSmoother.update(timestampMs: nowMs, rawPowerWatts: responsiveWatts)
        caloriesPandolfKcal += PandolfCalculator.shared.wattsToCalories(watts: rawWatts, durationSeconds: 1.0)
        powerWattsSum += rawWatts
        powerWattsCount += 1
        if rawWatts > maxPowerWatts { maxPowerWatts = rawWatts }

        let activeHr: Int32 = (isHeartRateSynced && liveHeartRateBpm > 40) ? liveHeartRateBpm : 0
        if activeHr > 0 {
            let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: nowMs, defaultAge: 32)
            caloriesHeartRateKcal += KeytelCalculator.shared.calculateSegmentCalories(
                heartRate: activeHr,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                ageYears: ageYears,
                gender: activeProfile.gender,
                durationSeconds: 1.0
            )
            hrSum += Int64(activeHr)
            hrCount += 1
            if activeHr > maxHrRecorded { maxHrRecorded = activeHr }
        }

        if hasGpsLock {
            let paceKm = currentSpeedMps > 0.1 ? (1000.0 / currentSpeedMps) : 0.0
            let paceMi = currentSpeedMps > 0.1 ? (1609.344 / currentSpeedMps) : 0.0
            var sampleExtra: [String: KotlinDouble] = [:]
            if pendingSegmentBreak && GpsLocationFilter.companion.isValidCoordinate(
                latitude: currentCoordinate.latitude,
                longitude: currentCoordinate.longitude
            ) {
                pendingSegmentBreak = false
                sampleExtra[MetricKeys.shared.SEGMENT_BREAK] = KotlinDouble(value: 1.0)
            }
            liveSamples.append(
                RuckSample(
                    timestampEpochMillis: nowMs,
                    latitude: currentCoordinate.latitude,
                    longitude: currentCoordinate.longitude,
                    elevationMeters: currentElevationMeters,
                    heartRate: activeHr,
                    speedMetersPerSec: currentSpeedMps,
                    paceSecPerKm: paceKm,
                    paceSecPerMile: paceMi,
                    gradePercent: currentGradePercent,
                    distanceSoFarMeters: distanceMeters,
                    elevationGainSoFarMeters: elevationGainMeters,
                    caloriesPandolfSoFar: caloriesPandolfKcal,
                    caloriesHeartRateSoFar: activeHr > 0 ? caloriesHeartRateKcal : 0.0,
                    stepsSoFar: stepCadenceTracker.totalSteps,
                    cadenceSpm: stepCadenceTracker.currentCadenceSpm(nowMillis: nowMs),
                    powerWatts: rawWatts,
                    extraMetrics: sampleExtra
                )
            )
        }

        // Stream live HR & tracking heartbeat to iPhone when reachable
        pushLiveTelemetryToPhone(nowMs: nowMs)
    }

    private func persistCompletedWatchWorkout() {
        let endMs = PlatformSupportKt.currentTimeMillis()
        let dur = max(1, elapsedSeconds)
        let avgPaceKm = distanceMeters > 10.0 ? (Double(dur) / (distanceMeters / 1000.0)) : 0.0
        let avgPaceMi = distanceMeters > 10.0 ? (Double(dur) / (distanceMeters / 1609.344)) : 0.0
        let recordedAvgHr: Int32 = hrCount > 0 ? Int32(hrSum / Int64(hrCount)) : 0
        let recordedMaxHr: Int32 = hrCount > 0 ? maxHrRecorded : 0
        let ageYears = activeProfile.effectiveAgeYears(referenceEpochMillis: endMs, defaultAge: Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS)
        let restingHr = activeProfile.restingHeartRateBpm?.int32Value ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR

        let finalSteps = stepCadenceTracker.totalSteps > 0 ? stepCadenceTracker.totalSteps : totalSteps
        let avgCadence = stepCadenceTracker.totalSteps > 0
            ? stepCadenceTracker.averageCadenceSpm(activeDurationSeconds: dur)
            : (dur > 0 ? currentCadenceSpm : 0.0)
        let avgStride = finalSteps > 0
            ? (distanceMeters / Double(finalSteps))
            : stepCadenceTracker.averageStrideLengthMeters(totalDistanceMeters: distanceMeters)

        var extra: [String: KotlinDouble] = [:]
        if let avgFom = gpsFilter.averageAcceptedAccuracyMeters?.doubleValue, avgFom.isFinite {
            extra[MetricKeys.shared.GPS_AVG_FOM_METERS] = KotlinDouble(value: avgFom)
        }
        if powerWattsCount > 0 {
            extra[MetricKeys.shared.AVG_POWER_WATTS] = KotlinDouble(value: powerWattsSum / Double(powerWattsCount))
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
                durationSeconds: dur,
                metCalibration: metCalibration
            )
            extra[MetricKeys.shared.TOTAL_CALORIES_KCAL] = KotlinDouble(value: energySplit.totalKcal)
            extra[MetricKeys.shared.ACTIVE_CALORIES_KCAL] = KotlinDouble(value: energySplit.activeKcal)
        }

        var workout = Workout(
            id: PlatformSupportKt.randomUuidString(),
            startTimeEpochMillis: trackingStartedAtMs > 0 ? trackingStartedAtMs : (endMs - dur * 1000),
            endTimeEpochMillis: endMs,
            durationSeconds: dur,
            distanceMeters: distanceMeters,
            totalElevationGainMeters: elevationGainMeters,
            caloriesPandolf: caloriesPandolfKcal,
            caloriesHeartRate: recordedAvgHr > 0 ? caloriesHeartRateKcal : 0.0,
            packWeightKg: packWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg,
            avgPaceSecPerKm: avgPaceKm,
            avgPaceSecPerMile: avgPaceMi,
            avgHeartRate: recordedAvgHr,
            maxHeartRate: recordedMaxHr,
            sweatLossMl: PostWorkoutInsightsCalculator.shared.estimateSweatLossMl(
                durationSeconds: dur,
                totalCaloriesBurned: caloriesPandolfKcal,
                packWeightKg: packWeightKg
            ),
            recoveryTimeHours: PostWorkoutInsightsCalculator.shared.estimateRecoveryTimeHours(
                durationSeconds: dur,
                bodyWeightKg: activeProfile.userBodyWeightKg,
                packWeightKg: packWeightKg,
                avgHeartRate: recordedAvgHr,
                userAge: ageYears,
                restingHeartRate: activeProfile.restingHeartRateBpm
            ),
            estimatedVo2Max: 0.0,
            terrain: terrain,
            samples: liveSamples,
            splits: SplitCalculator.shared.computeSplits(
                samples: liveSamples,
                splitUnitMeters: units.distanceUnit == .kilometers ? SplitCalculator.shared.METERS_PER_KM : SplitCalculator.shared.METERS_PER_MILE,
                unitLabel: units.distanceUnit == .kilometers ? "km" : "mile"
            ),
            totalSteps: finalSteps,
            avgCadenceSpm: avgCadence,
            avgStrideLengthMeters: avgStride,
            extraMetrics: extra
        )

        // Strictly HR-gated VO2 Max calculation matching Android
        if recordedAvgHr > 0 {
            let vo2 = Vo2MaxCalculator.shared.estimateFromWorkout(
                workout: workout,
                ageYears: ageYears,
                restingHeartRate: restingHr,
                metCalibration: metCalibration
            )
            if vo2 > 0 {
                workout = workout.doCopy(
                    id: workout.id,
                    startTimeEpochMillis: workout.startTimeEpochMillis,
                    endTimeEpochMillis: workout.endTimeEpochMillis,
                    durationSeconds: workout.durationSeconds,
                    distanceMeters: workout.distanceMeters,
                    totalElevationGainMeters: workout.totalElevationGainMeters,
                    caloriesPandolf: workout.caloriesPandolf,
                    caloriesHeartRate: workout.caloriesHeartRate,
                    packWeightKg: workout.packWeightKg,
                    bodyWeightKg: workout.bodyWeightKg,
                    avgPaceSecPerKm: workout.avgPaceSecPerKm,
                    avgPaceSecPerMile: workout.avgPaceSecPerMile,
                    avgHeartRate: workout.avgHeartRate,
                    maxHeartRate: workout.maxHeartRate,
                    sweatLossMl: workout.sweatLossMl,
                    recoveryTimeHours: workout.recoveryTimeHours,
                    estimatedVo2Max: vo2,
                    terrain: workout.terrain,
                    samples: workout.samples,
                    splits: workout.splits,
                    totalSteps: workout.totalSteps,
                    avgCadenceSpm: workout.avgCadenceSpm,
                    avgStrideLengthMeters: workout.avgStrideLengthMeters,
                    extraMetrics: workout.extraMetrics
                )
            }
        }
        workoutStore.save(workout)
        savedWatchWorkoutCount = workoutStore.loadAll().count
        lastCompletedWorkout = workout

        // Queue completed Watch ruck for guaranteed GZIP transfer to iPhone (retried until ACK'd)
        pendingAckWorkoutIds.insert(workout.id)
        userDefaults.set(Array(pendingAckWorkoutIds), forKey: Self.pendingAckWorkoutIdsKey)
        pendingSyncWorkoutCount = pendingAckWorkoutIds.count
        _ = watchBridge.transferWorkout(workout)
    }

    func formatElapsed(_ seconds: Int64) -> String {
        let hours = seconds / 3600
        let mins = (seconds % 3600) / 60
        let secs = seconds % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, mins, secs)
        }
        return String(format: "%02d:%02d", mins, secs)
    }

    func formatPower(_ watts: Double) -> String {
        if isImperial {
            return String(format: "%.2f hp", max(0.0, watts) / 745.7)
        }
        return String(format: "%.0f W", max(0.0, watts))
    }

    func formatCompactPower(_ watts: Double) -> String {
        if isImperial {
            return String(format: "%.2fhp", max(0.0, watts) / 745.7)
        }
        return String(format: "%.0fW", max(0.0, watts))
    }
}
