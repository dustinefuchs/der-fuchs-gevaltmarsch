import Foundation
import Combine
import CoreLocation
import RuckCore

@MainActor
final class WatchRuckStore: ObservableObject {

    private let profileStorage = AppleSettingsProfileStorage(suiteName: nil)
    private var timerCancellable: AnyCancellable?
    private static let defaultOrigin = CLLocationCoordinate2D(latitude: 38.9182, longitude: -104.8442)

    @Published var profileState: ProfileStoreState
    @Published var packWeightKg: Double
    @Published var terrain: TerrainType
    @Published var headingDegrees: Double = 24.0

    @Published var isTracking: Bool = false
    @Published var isPaused: Bool = false
    @Published var elapsedSeconds: Int64 = 0
    @Published var distanceMeters: Double = 0.0
    @Published var liveWatts: Double = 0.0
    @Published var isHeartRateSynced: Bool = false
    @Published var liveHeartRateBpm: Int32 = 142

    // Live GPS coordinates for Apple Watch Map page
    @Published var currentCoordinate: CLLocationCoordinate2D = defaultOrigin
    @Published var routeCoordinates: [CLLocationCoordinate2D] = [defaultOrigin]

    @Published var pendingHeavyPackAssessment: PackWeightSafetyAssessment? = nil

    init() {
        let loaded = profileStorage.loadInitialState()
        self.profileState = loaded
        self.packWeightKg = loaded.lastRuckDefaults.packWeightKg
        self.terrain = loaded.lastRuckDefaults.terrain
        recomputePower()
    }

    var activeProfile: SettingsProfile { profileState.activeProfile }
    var units: UnitPreferences { activeProfile.units }
    var mapType: MapTypePreference { profileState.mapType }
    var isRedNightVision: Bool { profileState.nightMode == .redNightVision }
    var isImperial: Bool { units.distanceUnit == .miles || units.weightUnit == .pounds }

    var safetyAssessment: PackWeightSafetyAssessment {
        PackWeightSafety.shared.assess(
            packWeightKg: packWeightKg,
            bodyWeightKg: activeProfile.userBodyWeightKg
        )
    }

    func recomputePower() {
        let cal = activeProfile.correctedMetCalibration(
            referenceEpochMillis: PlatformSupportKt.currentTimeMillis(),
            bodyWeightKgOverride: nil,
            bodyFatPercentOverride: nil,
            muscleMassPercentOverride: nil
        )
        liveWatts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: activeProfile.userBodyWeightKg,
            packWeightKg: packWeightKg,
            speedMetersPerSec: 1.40,
            gradePercent: 2.0,
            terrain: terrain,
            metCalibration: cal
        )
    }

    func toggleRedNightVision() {
        let next: NightModePreference = isRedNightVision ? .dark : .redNightVision
        profileState = profileStorage.updateNightMode(nightMode: next)
    }

    func toggleMapType() {
        profileState = profileStorage.updateMapType(mapType: mapType.next())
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
        profileState = profileStorage.updateLastRuckDefaults(
            packWeightKg: packWeightKg,
            targetPaceSecPerMile: profileState.lastRuckDefaults.targetPaceSecPerMile,
            terrain: terrain
        )
        elapsedSeconds = 0
        distanceMeters = 0.0
        currentCoordinate = Self.defaultOrigin
        routeCoordinates = [Self.defaultOrigin]
        isTracking = true
        isPaused = false
        recomputePower()
        timerCancellable?.cancel()
        timerCancellable = Timer.publish(every: 1.0, on: .main, in: .common)
            .autoconnect()
            .sink { [weak self] _ in
                guard let self, self.isTracking, !self.isPaused else { return }
                self.elapsedSeconds += 1
                let step = 1.40
                self.distanceMeters += step
                let rad = self.headingDegrees * .pi / 180.0
                let dLat = (step * cos(rad)) / 111_320.0
                let cosLat = max(0.2, cos(self.currentCoordinate.latitude * .pi / 180.0))
                let dLon = (step * sin(rad)) / (111_320.0 * cosLat)
                let nextCoord = CLLocationCoordinate2D(
                    latitude: self.currentCoordinate.latitude + dLat,
                    longitude: self.currentCoordinate.longitude + dLon
                )
                self.currentCoordinate = nextCoord
                self.routeCoordinates.append(nextCoord)
                self.headingDegrees = (self.headingDegrees + 1.5).truncatingRemainder(dividingBy: 360.0)
            }
    }

    func togglePause() {
        guard isTracking else { return }
        isPaused.toggle()
    }

    func stop() {
        timerCancellable?.cancel()
        timerCancellable = nil
        isTracking = false
        isPaused = false
    }

    func formatElapsed(_ seconds: Int64) -> String {
        let mins = seconds / 60
        let secs = seconds % 60
        return String(format: "%02d:%02d", mins, secs)
    }

    func formatPower(_ watts: Double) -> String {
        if isImperial {
            return String(format: "%.2f hp", max(0.0, watts) / 745.7)
        }
        return String(format: "%.0f W", max(0.0, watts))
    }
}
