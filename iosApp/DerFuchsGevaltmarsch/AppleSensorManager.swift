import Foundation
import CoreLocation
import CoreMotion

/// Native iOS sensor coordinator bridging Apple CoreLocation (GPS + CLHeading compass),
/// CoreMotion CMAltimeter (barometric pressure), and CMPedometer (hardware step counter)
/// directly into `RuckCore`'s shared telemetry filters.
final class AppleSensorManager: NSObject, ObservableObject {

    private let locationManager = CLLocationManager()
    private let altimeter = CMAltimeter()
    private let pedometer = CMPedometer()

    private var isTrackingActive = false
    private var hasPromptedMotionThisLaunch = false
    private var isMotionPromptInFlight = false

    @Published private(set) var authorizationStatus: CLAuthorizationStatus
    @Published private(set) var motionAuthorizationStatus: CMAuthorizationStatus
    @Published private(set) var isBarometerActive: Bool = false
    @Published private(set) var isPedometerActive: Bool = false
    @Published private(set) var isCompassAvailable: Bool = CLLocationManager.headingAvailable()
    @Published private(set) var lastLocationError: String? = nil

    var onLocationUpdate: ((CLLocation) -> Void)?
    var onHeadingUpdate: ((Double?, Double?) -> Void)? // (trueHeadingDeg, magneticHeadingDeg)
    var onBarometerPressureHpa: ((Float, Int64) -> Void)?
    var onPedometerSteps: ((Double, Int64) -> Void)?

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

    /// Runs an orderly, non-overlapping upfront permission flow once the app scene is active:
    /// 1) Request Location (`WhenInUse`) and start passive map/compass warm-up.
    /// 2) As soon as Location authorization is resolved, proactively request Motion & Fitness
    ///    (`NSMotionUsageDescription`, covering both Barometer and Pedometer) via a one-shot
    ///    `CMPedometer.queryPedometerData` call so prompts never stall until after a ruck ends.
    func requestPermissionsAndWarmUp() {
        let currentLocStatus = locationManager.authorizationStatus
        authorizationStatus = currentLocStatus
        motionAuthorizationStatus = CMPedometer.authorizationStatus()

        switch currentLocStatus {
        case .notDetermined:
            locationManager.requestWhenInUseAuthorization()
            // Motion permission will be requested immediately in locationManagerDidChangeAuthorization
            return
        case .authorizedWhenInUse, .authorizedAlways:
            startPassiveWarmUp()
        default:
            break
        }

        requestMotionPermissionIfNeeded()
    }

    private func requestMotionPermissionIfNeeded() {
        guard !hasPromptedMotionThisLaunch, !isMotionPromptInFlight else { return }
        let pedStatus = CMPedometer.authorizationStatus()
        let altStatus = CMAltimeter.authorizationStatus()
        motionAuthorizationStatus = pedStatus

        let pedNeedsPrompt = CMPedometer.isStepCountingAvailable() && pedStatus == .notDetermined
        let altNeedsPrompt = CMAltimeter.isRelativeAltitudeAvailable() && altStatus == .notDetermined

        if pedNeedsPrompt {
            hasPromptedMotionThisLaunch = true
            isMotionPromptInFlight = true
            let now = Date()
            // One-shot historical query immediately triggers iOS's Motion & Fitness TCC dialog
            // (covering both CMPedometer and CMAltimeter) instead of waiting for live step events.
            pedometer.queryPedometerData(from: now.addingTimeInterval(-60), to: now) { [weak self] _, _ in
                DispatchQueue.main.async {
                    guard let self else { return }
                    self.isMotionPromptInFlight = false
                    self.motionAuthorizationStatus = CMPedometer.authorizationStatus()
                    if self.isTrackingActive {
                        self.startBarometer()
                        self.startPedometer()
                    }
                }
            }
        } else if altNeedsPrompt {
            hasPromptedMotionThisLaunch = true
            isMotionPromptInFlight = true
            altimeter.startRelativeAltitudeUpdates(to: .main) { [weak self] _, _ in
                guard let self else { return }
                if !self.isTrackingActive {
                    self.altimeter.stopRelativeAltitudeUpdates()
                }
                self.isMotionPromptInFlight = false
                self.motionAuthorizationStatus = CMAltimeter.authorizationStatus()
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
                guard let self, self.isMotionPromptInFlight else { return }
                if !self.isTrackingActive {
                    self.altimeter.stopRelativeAltitudeUpdates()
                }
                self.isMotionPromptInFlight = false
                self.motionAuthorizationStatus = CMAltimeter.authorizationStatus()
            }
        }
    }

    private func startPassiveWarmUp() {
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() {
            locationManager.startUpdatingHeading()
        }
    }

    private func startLocationTrackingOnly() {
        locationManager.desiredAccuracy = kCLLocationAccuracyBest
        locationManager.pausesLocationUpdatesAutomatically = false
        // WhenInUse + UIBackgroundModes=location + blue status indicator provides uninterrupted
        // background tracking for foreground-started workouts without triggering a competing
        // Always-upgrade prompt during workout start.
        if hasBackgroundLocationCapability && hasLocationPermission {
            locationManager.allowsBackgroundLocationUpdates = true
            locationManager.showsBackgroundLocationIndicator = true
        }
        locationManager.startUpdatingLocation()

        if CLLocationManager.headingAvailable() {
            locationManager.startUpdatingHeading()
        }
    }

    /// Starts full foreground + background GPS, compass, hardware barometer, and hardware pedometer updates.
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
            requestMotionPermissionIfNeeded()
        } else {
            startBarometer()
            startPedometer()
        }
    }

    /// Stops high-frequency workout sensors while keeping passive map warm-up active if permitted.
    func stopTrackingSensors() {
        isTrackingActive = false
        if hasBackgroundLocationCapability {
            locationManager.allowsBackgroundLocationUpdates = false
            locationManager.showsBackgroundLocationIndicator = false
        }
        locationManager.pausesLocationUpdatesAutomatically = true

        // Only call stop on CoreMotion streams that were actually started — calling
        // CMPedometer.stopUpdates() unconditionally opens a locationd XPC connection that
        // triggers a spurious post-workout Motion & Fitness TCC prompt on devices/simulators
        // where step counting was never active.
        if isBarometerActive {
            altimeter.stopRelativeAltitudeUpdates()
            isBarometerActive = false
        }

        if isPedometerActive {
            pedometer.stopUpdates()
            isPedometerActive = false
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
            // CMAltitudeData.pressure is in kilopascals (kPa); convert to hectopascals (hPa)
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
}

// MARK: - CLLocationManagerDelegate

extension AppleSensorManager: CLLocationManagerDelegate {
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
                // Brief delay so the Location system alert finishes dismissing before any Motion prompt appears
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak self] in
                    self?.requestMotionPermissionIfNeeded()
                }
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard !locations.isEmpty else { return }
        DispatchQueue.main.async {
            self.lastLocationError = nil
            for location in locations {
                self.onLocationUpdate?(location)
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        if let clErr = error as? CLError, clErr.code == .locationUnknown {
            // Transient initial GPS acquisition miss; CoreLocation keeps retrying automatically.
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

    func locationManagerShouldDisplayHeadingCalibration(_ manager: CLLocationManager) -> Bool {
        true
    }
}
