import Foundation
import CoreLocation
import CoreMotion
import HealthKit

/// Native watchOS sensor coordinator bridging CoreLocation (GPS + Compass Heading),
/// CoreMotion (CMAltimeter barometer + CMPedometer steps), and HealthKit
/// (`HKWorkoutSession` + `HKLiveWorkoutBuilder` for uninterrupted background execution
/// and genuine optical Heart Rate telemetry).
final class WatchSensorManager: NSObject, ObservableObject {

    private let locationManager = CLLocationManager()
    private let altimeter = CMAltimeter()
    private let pedometer = CMPedometer()
    private let healthStore = HKHealthStore()

    private var workoutSession: HKWorkoutSession?
    private var workoutBuilder: HKLiveWorkoutBuilder?
    private var isTrackingActive = false
    private var hasReceivedLocationSinceStart = false
    private var locationRecoveryTimer: Timer?
    private var hasPromptedMotionThisLaunch = false
    private var isMotionPromptInFlight = false
    private var hasPromptedHealthKitThisLaunch = false
    private var isHealthKitAuthorized = false

    @Published private(set) var authorizationStatus: CLAuthorizationStatus
    @Published private(set) var motionAuthorizationStatus: CMAuthorizationStatus
    @Published private(set) var isBarometerActive: Bool = false
    @Published private(set) var isPedometerActive: Bool = false
    @Published private(set) var isWorkoutSessionRunning: Bool = false
    @Published private(set) var lastLocationError: String? = nil

    var onLocationUpdate: ((CLLocation) -> Void)?
    var onHeadingUpdate: ((Double?, Double?) -> Void)?
    var onBarometerPressureHpa: ((Float, Int64) -> Void)?
    var onPedometerSteps: ((Double, Int64) -> Void)?
    var onHeartRateUpdate: ((Int32) -> Void)?

    override init() {
        self.authorizationStatus = locationManager.authorizationStatus
        self.motionAuthorizationStatus = CMPedometer.authorizationStatus()
        super.init()
        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.activityType = .fitness
        locationManager.distanceFilter = kCLDistanceFilterNone
        locationManager.headingFilter = 1.0
    }

    var hasLocationPermission: Bool {
        authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways
    }

    var hasMotionPermission: Bool {
        motionAuthorizationStatus == .authorized
    }

    var hasBackgroundLocationCapability: Bool {
        guard let modes = Bundle.main.object(forInfoDictionaryKey: "UIBackgroundModes") as? [String] else {
            return false
        }
        return modes.contains("location")
    }

    /// Runs a clean, sequential 3-stage upfront permission pipeline once the Watch scene is active:
    /// 1) Location (`WhenInUse`) + passive GPS/heading warm-up
    /// 2) Motion & Fitness (Barometer + Pedometer) via one-shot `queryPedometerData`
    /// 3) HealthKit (optical HR + workout session)
    /// Requesting these cleanly one-by-one before the user taps Start avoids overlapping system
    /// permission sheets and guarantees GPS, Barometer, and Pedometer are ready from second 0.
    func requestPermissionsAndWarmUp() {
        let currentLocStatus = locationManager.authorizationStatus
        authorizationStatus = currentLocStatus
        motionAuthorizationStatus = CMPedometer.authorizationStatus()

        switch currentLocStatus {
        case .notDetermined:
            locationManager.requestWhenInUseAuthorization()
            // Stage 2 & 3 continue immediately inside locationManagerDidChangeAuthorization
            return
        case .authorizedWhenInUse, .authorizedAlways:
            startPassiveWarmUp()
        default:
            break
        }

        requestMotionThenHealthPermissionsIfNeeded()
    }

    private func requestMotionThenHealthPermissionsIfNeeded() {
        let pedStatus = CMPedometer.authorizationStatus()
        let altStatus = CMAltimeter.authorizationStatus()
        motionAuthorizationStatus = pedStatus

        let pedNeedsPrompt = CMPedometer.isStepCountingAvailable() && pedStatus == .notDetermined
        let altNeedsPrompt = CMAltimeter.isRelativeAltitudeAvailable() && altStatus == .notDetermined

        if !hasPromptedMotionThisLaunch && !isMotionPromptInFlight && (pedNeedsPrompt || altNeedsPrompt) {
            hasPromptedMotionThisLaunch = true
            isMotionPromptInFlight = true
            if pedNeedsPrompt {
                let now = Date()
                pedometer.queryPedometerData(from: now.addingTimeInterval(-60), to: now) { [weak self] _, _ in
                    DispatchQueue.main.async {
                        guard let self else { return }
                        self.isMotionPromptInFlight = false
                        self.motionAuthorizationStatus = CMPedometer.authorizationStatus()
                        if self.isTrackingActive {
                            self.startBarometer()
                            self.startPedometer()
                        }
                        self.requestHealthKitAuthorizationIfNeeded()
                    }
                }
            } else {
                altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] _, _ in
                    guard let self else { return }
                    if !self.isTrackingActive {
                        self.altimeter.stopRelativeAltitudeUpdates()
                    }
                    self.isMotionPromptInFlight = false
                    self.motionAuthorizationStatus = CMAltimeter.authorizationStatus()
                    self.requestHealthKitAuthorizationIfNeeded()
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
                    guard let self, self.isMotionPromptInFlight else { return }
                    if !self.isTrackingActive {
                        self.altimeter.stopRelativeAltitudeUpdates()
                    }
                    self.isMotionPromptInFlight = false
                    self.motionAuthorizationStatus = CMAltimeter.authorizationStatus()
                    self.requestHealthKitAuthorizationIfNeeded()
                }
            }
            return
        }

        requestHealthKitAuthorizationIfNeeded()
    }

    private func requestHealthKitAuthorizationIfNeeded() {
        guard !hasPromptedHealthKitThisLaunch, HKHealthStore.isHealthDataAvailable() else { return }
        hasPromptedHealthKitThisLaunch = true
        let typesToShare: Set<HKSampleType> = [HKObjectType.workoutType()]
        var typesToRead: Set<HKObjectType> = []
        if let hrType = HKObjectType.quantityType(forIdentifier: .heartRate) {
            typesToRead.insert(hrType)
        }
        healthStore.requestAuthorization(toShare: typesToShare, read: typesToRead) { [weak self] granted, _ in
            DispatchQueue.main.async {
                guard let self else { return }
                self.isHealthKitAuthorized = granted
                if granted && self.isTrackingActive && self.workoutSession == nil {
                    self.beginWorkoutSession()
                }
            }
        }
    }

    private func restartLocationStream() {
        locationManager.stopUpdatingLocation()
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() {
            locationManager.startUpdatingHeading()
        }
    }

    private func scheduleLocationRecoveryIfNeeded() {
        guard hasLocationPermission, !hasReceivedLocationSinceStart else {
            locationRecoveryTimer?.invalidate()
            locationRecoveryTimer = nil
            return
        }
        guard locationRecoveryTimer == nil else { return }
        // On watchOS Simulator, if the Watch app launches before "Features -> Location -> City Run"
        // is started, locationd emits CLError.locationUnknown and can stall until startUpdatingLocation
        // is bounced. Retry gently every 4s until the first valid fix arrives.
        locationRecoveryTimer = Timer.scheduledTimer(withTimeInterval: 4.0, repeats: true) { [weak self] timer in
            guard let self else {
                timer.invalidate()
                return
            }
            if self.hasReceivedLocationSinceStart || !self.hasLocationPermission {
                timer.invalidate()
                self.locationRecoveryTimer = nil
                return
            }
            self.restartLocationStream()
        }
    }

    private func startPassiveWarmUp() {
        if !hasReceivedLocationSinceStart {
            restartLocationStream()
            scheduleLocationRecoveryIfNeeded()
        } else {
            locationManager.desiredAccuracy = kCLLocationAccuracyBest
            locationManager.startUpdatingLocation()
            if CLLocationManager.headingAvailable() {
                locationManager.startUpdatingHeading()
            }
        }
    }

    private func startLocationTrackingOnly() {
        hasReceivedLocationSinceStart = false
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        if hasBackgroundLocationCapability && hasLocationPermission {
            locationManager.allowsBackgroundLocationUpdates = true
        }
        restartLocationStream()
        scheduleLocationRecoveryIfNeeded()
    }

    func startTrackingSensors() {
        isTrackingActive = true
        authorizationStatus = locationManager.authorizationStatus
        motionAuthorizationStatus = CMPedometer.authorizationStatus()

        if authorizationStatus == .notDetermined {
            locationManager.requestWhenInUseAuthorization()
        } else if hasLocationPermission {
            startLocationTrackingOnly()
        }

        if motionAuthorizationStatus == .notDetermined && !isMotionPromptInFlight {
            requestMotionThenHealthPermissionsIfNeeded()
        } else {
            startBarometer()
            startPedometer()
            startHealthKitWorkoutSessionIfAvailable()
        }
    }

    func pauseTrackingSensors() {
        workoutSession?.pause()
        locationRecoveryTimer?.invalidate()
        locationRecoveryTimer = nil
        locationManager.stopUpdatingLocation()
        if isBarometerActive {
            altimeter.stopRelativeAltitudeUpdates()
            isBarometerActive = false
        }
        if isPedometerActive {
            pedometer.stopUpdates()
            isPedometerActive = false
        }
    }

    func resumeTrackingSensors() {
        workoutSession?.resume()
        guard isTrackingActive else { return }
        if hasLocationPermission {
            startLocationTrackingOnly()
        }
        startBarometer()
        startPedometer()
    }

    func stopTrackingSensors() {
        isTrackingActive = false
        if hasBackgroundLocationCapability {
            locationManager.allowsBackgroundLocationUpdates = false
        }
        // Only stop CoreMotion streams that were actually started; unconditional stopUpdates()
        // opens a locationd XPC connection and triggers a spurious post-workout Motion TCC prompt.
        if isBarometerActive {
            altimeter.stopRelativeAltitudeUpdates()
            isBarometerActive = false
        }
        if isPedometerActive {
            pedometer.stopUpdates()
            isPedometerActive = false
        }
        endHealthKitWorkoutSession()
        if hasLocationPermission {
            startPassiveWarmUp()
        }
    }

    private func startBarometer() {
        guard !isBarometerActive else { return }
        let status = CMAltimeter.authorizationStatus()
        guard CMAltimeter.isRelativeAltitudeAvailable(),
              status != .denied, status != .restricted else {
            isBarometerActive = false
            return
        }
        isBarometerActive = true
        altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] data, error in
            guard let self, self.isTrackingActive else { return }
            if error != nil {
                self.motionAuthorizationStatus = CMAltimeter.authorizationStatus()
                if self.motionAuthorizationStatus == .denied || self.motionAuthorizationStatus == .restricted {
                    self.isBarometerActive = false
                }
                return
            }
            guard let data else { return }
            let hpa = Float(data.pressure.doubleValue * 10.0)
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000.0)
            self.onBarometerPressureHpa?(hpa, nowMs)
        }
    }

    private func startPedometer() {
        guard !isPedometerActive else { return }
        let status = CMPedometer.authorizationStatus()
        guard CMPedometer.isStepCountingAvailable(),
              status != .denied, status != .restricted else {
            isPedometerActive = false
            return
        }
        isPedometerActive = true
        pedometer.startUpdates(from: Date()) { [weak self] data, error in
            guard let self, self.isTrackingActive else { return }
            if error != nil {
                DispatchQueue.main.async {
                    self.motionAuthorizationStatus = CMPedometer.authorizationStatus()
                    if self.motionAuthorizationStatus == .denied || self.motionAuthorizationStatus == .restricted {
                        self.isPedometerActive = false
                    }
                }
                return
            }
            guard let data else { return }
            let steps = data.numberOfSteps.doubleValue
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000.0)
            DispatchQueue.main.async {
                self.onPedometerSteps?(steps, nowMs)
            }
        }
    }

    private func startHealthKitWorkoutSessionIfAvailable() {
        guard HKHealthStore.isHealthDataAvailable(), workoutSession == nil else { return }
        if isHealthKitAuthorized {
            beginWorkoutSession()
            return
        }
        if !hasPromptedHealthKitThisLaunch {
            requestHealthKitAuthorizationIfNeeded()
        }
    }

    private func beginWorkoutSession() {
        guard workoutSession == nil else { return }
        let config = HKWorkoutConfiguration()
        config.activityType = .hiking
        config.locationType = .outdoor

        do {
            let session = try HKWorkoutSession(healthStore: healthStore, configuration: config)
            let builder = session.associatedWorkoutBuilder()
            builder.dataSource = HKLiveWorkoutDataSource(healthStore: healthStore, workoutConfiguration: config)
            session.delegate = self
            builder.delegate = self

            self.workoutSession = session
            self.workoutBuilder = builder

            let startDate = Date()
            session.startActivity(with: startDate)
            builder.beginCollection(withStart: startDate) { [weak self] success, _ in
                DispatchQueue.main.async {
                    self?.isWorkoutSessionRunning = success
                }
            }
        } catch {
            // Gracefully continue with CoreLocation + CoreMotion when unsigned or on Simulator
            isWorkoutSessionRunning = false
        }
    }

    private func endHealthKitWorkoutSession() {
        guard let session = workoutSession, let builder = workoutBuilder else {
            isWorkoutSessionRunning = false
            return
        }
        session.end()
        builder.endCollection(withEnd: Date()) { [weak self] _, _ in
            builder.discardWorkout() // LocalWorkoutStore + upcoming unified HealthKit exporter own saving
            DispatchQueue.main.async {
                self?.workoutSession = nil
                self?.workoutBuilder = nil
                self?.isWorkoutSessionRunning = false
            }
        }
    }
}

// MARK: - CLLocationManagerDelegate

extension WatchSensorManager: CLLocationManagerDelegate {
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.authorizationStatus = manager.authorizationStatus
            if self.hasLocationPermission {
                self.lastLocationError = nil
                if self.isTrackingActive {
                    self.startLocationTrackingOnly()
                } else {
                    self.startPassiveWarmUp()
                }
            }
            if manager.authorizationStatus != .notDetermined {
                // Brief delay so the Location alert finishes dismissing cleanly before Motion/HealthKit prompts
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak self] in
                    self?.requestMotionThenHealthPermissionsIfNeeded()
                }
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard !locations.isEmpty else { return }
        DispatchQueue.main.async {
            self.hasReceivedLocationSinceStart = true
            self.locationRecoveryTimer?.invalidate()
            self.locationRecoveryTimer = nil
            self.lastLocationError = nil
            for location in locations {
                self.onLocationUpdate?(location)
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        if let clErr = error as? CLError, clErr.code == .locationUnknown {
            DispatchQueue.main.async {
                self.hasReceivedLocationSinceStart = false
                self.scheduleLocationRecoveryIfNeeded()
            }
            return
        }
        DispatchQueue.main.async {
            self.lastLocationError = error.localizedDescription
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        guard newHeading.headingAccuracy >= 0 else { return }
        let trueDeg: Double? = newHeading.trueHeading >= 0 ? newHeading.trueHeading : nil
        let magDeg: Double? = newHeading.magneticHeading >= 0 ? newHeading.magneticHeading : nil
        DispatchQueue.main.async {
            self.onHeadingUpdate?(trueDeg, magDeg)
        }
    }
}

// MARK: - HKWorkoutSessionDelegate & HKLiveWorkoutBuilderDelegate

extension WatchSensorManager: HKWorkoutSessionDelegate, HKLiveWorkoutBuilderDelegate {
    func workoutSession(
        _ workoutSession: HKWorkoutSession,
        didChangeTo toState: HKWorkoutSessionState,
        from fromState: HKWorkoutSessionState,
        date: Date
    ) {
        DispatchQueue.main.async {
            self.isWorkoutSessionRunning = (toState == .running)
        }
    }

    func workoutSession(_ workoutSession: HKWorkoutSession, didFailWithError error: Error) {
        DispatchQueue.main.async {
            self.isWorkoutSessionRunning = false
        }
    }

    func workoutBuilderDidCollectEvent(_ workoutBuilder: HKLiveWorkoutBuilder) {}

    func workoutBuilder(_ workoutBuilder: HKLiveWorkoutBuilder, didCollectDataOf collectedTypes: Set<HKSampleType>) {
        guard let hrType = HKObjectType.quantityType(forIdentifier: .heartRate),
              collectedTypes.contains(hrType),
              let stats = workoutBuilder.statistics(for: hrType),
              let quantity = stats.mostRecentQuantity() else {
            return
        }
        let bpmUnit = HKUnit.count().unitDivided(by: .minute())
        let bpm = Int32(quantity.doubleValue(for: bpmUnit).rounded())
        if bpm > 40 {
            DispatchQueue.main.async {
                self.onHeartRateUpdate?(bpm)
            }
        }
    }
}
