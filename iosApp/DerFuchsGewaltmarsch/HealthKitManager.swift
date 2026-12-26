import Foundation
import HealthKit
import CoreLocation
import RuckCore

/// Biometrics snapshot pulled from Apple Health to keep the active `SettingsProfile`
/// synchronized for Pandolf Corrected MET, Karvonen HR zones, VO2 Max, and recovery estimates.
struct HealthKitBiometricsSnapshot: Equatable {
    let bodyWeightKg: Double?
    let heightCm: Double?
    let bodyFatPercent: Double?
    let muscleMassPercent: Double?
    let restingHeartRateBpm: Int32?
    let restingHeartRateTimestampMs: Int64?

    var hasAnyValue: Bool {
        bodyWeightKg != nil || heightCm != nil || bodyFatPercent != nil ||
            muscleMassPercent != nil || restingHeartRateBpm != nil
    }
}

/// Pure, unit-testable export payload prepared from a `RuckCore.Workout` before writing to HealthKit.
/// Mirrors Android's `HealthConnectManager` physics, RMR calorie split, overlap-free step buckets,
/// and strict Heart Rate / VO2 Max gating.
struct HealthKitExportPayload {
    let workoutId: String
    let externalUuid: String
    let startDate: Date
    let endDate: Date
    let distanceMeters: Double
    let elevationGainMeters: Double
    let totalCaloriesKcal: Double
    let activeCaloriesKcal: Double
    let basalCaloriesKcal: Double
    let stepBuckets: [StepBucket]
    let heartRateSamples: [(timestampMs: Int64, bpm: Int32)]
    let vo2MaxMlPerKgMin: Double?
    let routeLocations: [CLLocation]
    let packWeightKg: Double
    let terrain: TerrainType
    let isMergedUnion: Bool
    let averageMet: Double
    let averagePowerWatts: Double?
    let maxPowerWatts: Double?
    let averageCadenceSpm: Double
    let averageStrideLengthMeters: Double
    let sweatLossMl: Double
    let recoveryTimeHours: Double
    let gpsAvgFomMeters: Double?
    let restingHeartRateBpm: Int32?
}

enum HealthKitExportError: LocalizedError {
    case healthDataUnavailable
    case notAuthorized(String)
    case entitlementMissing
    case saveFailed(String)

    var errorDescription: String? {
        switch self {
        case .healthDataUnavailable:
            return "Apple Health is not available on this device."
        case .notAuthorized(let reason):
            return reason
        case .entitlementMissing:
            return "Apple Health requires the HealthKit capability in Xcode Signing & Capabilities."
        case .saveFailed(let reason):
            return "Apple Health export failed: \(reason)"
        }
    }
}

/// Native iOS Apple Health (HealthKit) manager providing:
/// - Biometrics read (Resting HR, Body Mass, Height, Body Fat %, Lean Body Mass)
/// - Existing step interval query + KMP `HealthConnectOverlapResolver` subtraction so steps never double-count
/// - Full ruck workout export (`HKWorkout` + `HKWorkoutRoute` + RMR-split active/basal calories + distance + overlap-free steps + strictly HR-gated Heart Rate & VO2 Max)
/// - Surgical deletion of previously exported individual workouts when an overlapping cluster merges into a union.
final class HealthKitManager: ObservableObject {

    private let healthStore: HKHealthStore?

    @Published private(set) var isAvailable: Bool
    @Published private(set) var hasRequestedAuthorization: Bool = false
    @Published private(set) var lastStatusMessage: String? = nil

    static let externalUuidPrefix = "dfg_workout_"

    init() {
        let available = HKHealthStore.isHealthDataAvailable()
        self.isAvailable = available
        self.healthStore = available ? HKHealthStore() : nil
    }

    // MARK: - Required HealthKit Data Types

    static var readTypes: Set<HKObjectType> {
        var types = Set<HKObjectType>()
        let quantityIds: [HKQuantityTypeIdentifier] = [
            .stepCount,
            .restingHeartRate,
            .bodyMass,
            .bodyFatPercentage,
            .leanBodyMass,
            .height,
            .heartRate,
            .vo2Max
        ]
        for id in quantityIds {
            if let q = HKObjectType.quantityType(forIdentifier: id) {
                types.insert(q)
            }
        }
        types.insert(HKObjectType.workoutType())
        return types
    }

    static var writeTypes: Set<HKSampleType> {
        var types = Set<HKSampleType>()
        types.insert(HKObjectType.workoutType())
        types.insert(HKSeriesType.workoutRoute())
        let quantityIds: [HKQuantityTypeIdentifier] = [
            .distanceWalkingRunning,
            .activeEnergyBurned,
            .basalEnergyBurned,
            .stepCount,
            .heartRate,
            .vo2Max
        ]
        for id in quantityIds {
            if let q = HKObjectType.quantityType(forIdentifier: id) {
                types.insert(q)
            }
        }
        return types
    }

    // MARK: - Authorization

    func requestAuthorization() async throws {
        guard let store = healthStore, isAvailable else {
            throw HealthKitExportError.healthDataUnavailable
        }
        do {
            try await store.requestAuthorization(toShare: Self.writeTypes, read: Self.readTypes)
            await MainActor.run {
                self.hasRequestedAuthorization = true
            }
        } catch {
            let nsErr = error as NSError
            if nsErr.domain == HKErrorDomain && nsErr.code == HKError.errorInvalidArgument.rawValue ||
                nsErr.localizedDescription.localizedCaseInsensitiveContains("entitlement") {
                throw HealthKitExportError.entitlementMissing
            }
            throw HealthKitExportError.notAuthorized(error.localizedDescription)
        }
    }

    /// Checks whether HealthKit write authorization is already determined or granted for workouts.
    var workoutWriteAuthorizationStatus: HKAuthorizationStatus {
        guard let store = healthStore else { return .notDetermined }
        return store.authorizationStatus(for: HKObjectType.workoutType())
    }

    // MARK: - Pure Payload Builder (Directly Unit-Testable)

    /// Prepares an overlap-free, strictly HR-gated HealthKit export payload using `:core`'s
    /// `PandolfCalculator.splitActiveAndTotalCalories`, `HealthConnectOverlapResolver`,
    /// `GpsLocationFilter`, and `Vo2MaxCalculator`.
    static func buildExportPayload(
        workout: Workout,
        occupiedStepIntervals: [TimeIntervalMillis],
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.companion.STANDARD,
        restingHeartRateBpm: Int32? = nil,
        userAgeYears: Int32 = Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS,
        isMergedUnion: Bool = false
    ) -> HealthKitExportPayload {
        let normalized = workout.normalized()
        let startMs = normalized.startTimeEpochMillis
        let endMs = max(startMs + 1_000, normalized.endTimeEpochMillis)
        let startDate = Date(timeIntervalSince1970: Double(startMs) / 1000.0)
        let endDate = Date(timeIntervalSince1970: Double(endMs) / 1000.0)
        let durationSec = max(1, normalized.durationSeconds)

        // 1. Cleanly RMR-split Total / Active / Basal calories (never double-counting BMR)
        let breakdown = PandolfCalculator.shared.splitActiveAndTotalCalories(
            totalCaloriesKcal: normalized.caloriesPandolf,
            bodyWeightKg: normalized.bodyWeightKg,
            durationSeconds: durationSec,
            metCalibration: metCalibration
        )
        let totalKcal: Double = {
            if let v = normalized.extraMetric(key: MetricKeys.shared.TOTAL_CALORIES_KCAL)?.doubleValue, v > 0 {
                return v
            }
            return breakdown.totalKcal
        }()
        let activeKcal: Double = {
            if let v = normalized.extraMetric(key: MetricKeys.shared.ACTIVE_CALORIES_KCAL)?.doubleValue, v > 0 {
                return v
            }
            return breakdown.activeKcal
        }()
        let clampedActiveKcal = min(max(0.0, activeKcal), max(0.0, totalKcal))
        let basalKcal = max(0.0, totalKcal - clampedActiveKcal)

        // 2. Overlap-free step buckets via shared KMP HealthConnectOverlapResolver
        let stepBuckets = HealthConnectOverlapResolver.shared.buildNonOverlappingStepBuckets(
            workoutStartMs: startMs,
            workoutEndMs: endMs,
            totalSteps: normalized.effectiveTotalSteps(),
            samples: normalized.samples,
            occupiedIntervals: occupiedStepIntervals
        )

        // 3. Strictly HR-gated Heart Rate samples & VO2 Max (never fabricated without real HR)
        let sortedSamples = normalized.samples.sorted { $0.timestampEpochMillis < $1.timestampEpochMillis }
        var hrPoints: [(timestampMs: Int64, bpm: Int32)] = []
        var lastHrTs: Int64 = Int64.min
        for sample in sortedSamples where sample.heartRate > 0 {
            let ts = sample.timestampEpochMillis
            guard ts > lastHrTs else { continue }
            lastHrTs = ts
            hrPoints.append((timestampMs: ts, bpm: min(max(sample.heartRate, 30), 250)))
        }
        if hrPoints.isEmpty && normalized.avgHeartRate > 0 {
            // Fallback single real-HR midpoint sample only if avgHeartRate was genuinely recorded
            let midTs = startMs + (endMs - startMs) / 2
            hrPoints.append((timestampMs: midTs, bpm: min(max(normalized.avgHeartRate, 30), 250)))
        }

        let hasRealHr = !hrPoints.isEmpty
        var vo2Max: Double? = nil
        if hasRealHr {
            let workoutRhr: Int32 = {
                if let r = normalized.extraMetric(key: MetricKeys.shared.RESTING_HR_BPM)?.doubleValue {
                    return Int32(r.rounded())
                }
                return restingHeartRateBpm ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR
            }()
            if normalized.estimatedVo2Max >= 20.0 && normalized.estimatedVo2Max <= 85.0 {
                vo2Max = normalized.estimatedVo2Max
            } else {
                let est = Vo2MaxCalculator.shared.estimateFromWorkout(
                    workout: normalized,
                    ageYears: userAgeYears,
                    restingHeartRate: workoutRhr,
                    metCalibration: metCalibration
                )
                if est >= 20.0 && est <= 85.0 {
                    vo2Max = est
                }
            }
        }

        // 4. Valid GPS route points filtered via shared KMP GpsLocationFilter
        let validGpsSamples = GpsLocationFilter.companion.filterValidSamples(samples: sortedSamples)
        var routeLocations: [CLLocation] = []
        routeLocations.reserveCapacity(validGpsSamples.count)
        var lastRouteTs: Int64 = Int64.min
        for sample in validGpsSamples {
            let ts = sample.timestampEpochMillis
            guard ts > lastRouteTs else { continue }
            lastRouteTs = ts
            let loc = CLLocation(
                coordinate: CLLocationCoordinate2D(latitude: sample.latitude, longitude: sample.longitude),
                altitude: sample.elevationMeters,
                horizontalAccuracy: 8.0,
                verticalAccuracy: 10.0,
                course: -1.0,
                speed: max(0.0, sample.speedMetersPerSec),
                timestamp: Date(timeIntervalSince1970: Double(ts) / 1000.0)
            )
            routeLocations.append(loc)
        }

        let avgMet = PandolfCalculator.shared.calculateAverageMet(
            totalCaloriesKcal: totalKcal,
            bodyWeightKg: normalized.bodyWeightKg,
            durationSeconds: durationSec,
            metCalibration: metCalibration
        )
        let avgPowerWatts = normalized.extraMetric(key: MetricKeys.shared.AVG_POWER_WATTS)?.doubleValue
        let maxPowerWatts = normalized.extraMetric(key: MetricKeys.shared.MAX_POWER_WATTS)?.doubleValue
        let gpsAvgFom = normalized.extraMetric(key: MetricKeys.shared.GPS_AVG_FOM_METERS)?.doubleValue
        let effectiveRhr: Int32? = {
            if let r = normalized.extraMetric(key: MetricKeys.shared.RESTING_HR_BPM)?.doubleValue {
                return Int32(r.rounded())
            }
            return restingHeartRateBpm
        }()

        return HealthKitExportPayload(
            workoutId: normalized.id,
            externalUuid: "\(Self.externalUuidPrefix)\(normalized.id)",
            startDate: startDate,
            endDate: endDate,
            distanceMeters: max(0.0, normalized.distanceMeters),
            elevationGainMeters: max(0.0, normalized.totalElevationGainMeters),
            totalCaloriesKcal: max(0.0, totalKcal),
            activeCaloriesKcal: clampedActiveKcal,
            basalCaloriesKcal: basalKcal,
            stepBuckets: stepBuckets,
            heartRateSamples: hrPoints,
            vo2MaxMlPerKgMin: vo2Max,
            routeLocations: routeLocations,
            packWeightKg: max(0.0, normalized.packWeightKg),
            terrain: normalized.terrain,
            isMergedUnion: isMergedUnion,
            averageMet: max(0.0, avgMet),
            averagePowerWatts: avgPowerWatts,
            maxPowerWatts: maxPowerWatts,
            averageCadenceSpm: max(0.0, normalized.effectiveAvgCadenceSpm()),
            averageStrideLengthMeters: max(0.0, normalized.effectiveAvgStrideLengthMeters()),
            sweatLossMl: max(0.0, normalized.sweatLossMl),
            recoveryTimeHours: max(0.0, normalized.recoveryTimeHours),
            gpsAvgFomMeters: gpsAvgFom,
            restingHeartRateBpm: effectiveRhr
        )
    }

    // MARK: - Biometrics Read

    /// Pulls latest Resting HR, Body Weight, Height, Body Fat %, and Lean Body Mass from Apple Health.
    func fetchLatestBiometrics() async throws -> HealthKitBiometricsSnapshot {
        guard let store = healthStore, isAvailable else {
            throw HealthKitExportError.healthDataUnavailable
        }
        try await requestAuthorization()

        let weightSample = await latestQuantitySample(store: store, identifier: .bodyMass)
        let heightSample = await latestQuantitySample(store: store, identifier: .height)
        let fatSample = await latestQuantitySample(store: store, identifier: .bodyFatPercentage)
        let leanSample = await latestQuantitySample(store: store, identifier: .leanBodyMass)
        let rhrSample = await latestQuantitySample(store: store, identifier: .restingHeartRate)

        let weightKg: Double? = {
            guard let v = weightSample?.quantity.doubleValue(for: .gramUnit(with: .kilo)),
                  v >= 25.0 && v <= 250.0 else { return nil }
            return v
        }()
        let heightCm: Double? = {
            guard let v = heightSample?.quantity.doubleValue(for: .meterUnit(with: .centi)),
                  v >= 100.0 && v <= 250.0 else { return nil }
            return v
        }()
        let bodyFatPct: Double? = {
            guard let raw = fatSample?.quantity.doubleValue(for: .percent()) else { return nil }
            let pct = raw * 100.0
            return (pct >= 3.0 && pct <= 65.0) ? pct : nil
        }()

        var musclePct: Double? = nil
        if let leanKg = leanSample?.quantity.doubleValue(for: .gramUnit(with: .kilo)),
           let refWeightKg = weightKg, refWeightKg > 25.0 {
            let pct = (leanKg / refWeightKg) * 100.0
            if pct >= 20.0 && pct <= 95.0 {
                musclePct = pct
            }
        }

        let rhrBpm: Int32? = {
            guard let raw = rhrSample?.quantity.doubleValue(for: HKUnit.count().unitDivided(by: .minute())) else {
                return nil
            }
            let bpm = Int32(raw.rounded())
            return (bpm >= 30 && bpm <= 120) ? bpm : nil
        }()
        let rhrTimestampMs = rhrSample.map { Int64($0.endDate.timeIntervalSince1970 * 1000.0) }

        return HealthKitBiometricsSnapshot(
            bodyWeightKg: weightKg,
            heightCm: heightCm,
            bodyFatPercent: bodyFatPct,
            muscleMassPercent: musclePct,
            restingHeartRateBpm: rhrBpm,
            restingHeartRateTimestampMs: rhrTimestampMs
        )
    }

    // MARK: - Overlap-Free Step Interval Query

    /// Reads all existing Apple Health `stepCount` sample intervals overlapping `[startDate, endDate]`
    /// so `HealthConnectOverlapResolver` can subtract occupied spans and guarantee zero double-counting.
    func fetchOccupiedStepIntervals(startDate: Date, endDate: Date) async -> [TimeIntervalMillis] {
        guard let store = healthStore,
              let stepType = HKObjectType.quantityType(forIdentifier: .stepCount) else {
            return []
        }
        let predicate = HKQuery.predicateForSamples(withStart: startDate, end: endDate, options: [])
        return await withCheckedContinuation { continuation in
            let query = HKSampleQuery(
                sampleType: stepType,
                predicate: predicate,
                limit: HKObjectQueryNoLimit,
                sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)]
            ) { _, samples, _ in
                guard let quantitySamples = samples as? [HKQuantitySample] else {
                    continuation.resume(returning: [])
                    return
                }
                let intervals: [TimeIntervalMillis] = quantitySamples.compactMap { sample in
                    let sMs = Int64(sample.startDate.timeIntervalSince1970 * 1000.0)
                    let eMs = Int64(sample.endDate.timeIntervalSince1970 * 1000.0)
                    guard eMs > sMs else { return nil }
                    return TimeIntervalMillis(startEpochMillis: sMs, endEpochMillis: eMs)
                }
                continuation.resume(returning: intervals)
            }
            store.execute(query)
        }
    }

    // MARK: - Full Workout Export (HKWorkout + Route + Telemetry)

    /// Exports a single or merged union `Workout` to Apple Health.
    /// - Queries existing HealthKit step intervals first and subtracts occupied windows.
    /// - Surgically deletes any previously exported own-origin duplicates for `replacedWorkoutIds`.
    /// - Writes `HKWorkout` (`.hiking`, outdoor) + `HKWorkoutRoute` + RMR-split calories + distance
    ///   + overlap-free step buckets + strictly HR-gated heart rate & VO2 Max.
    func exportWorkout(
        _ workout: Workout,
        replacedWorkoutIds: [String] = [],
        metCalibration: CorrectedMetCalibration = CorrectedMetCalibration.companion.STANDARD,
        restingHeartRateBpm: Int32? = nil,
        userAgeYears: Int32 = Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS,
        isMergedUnion: Bool = false
    ) async throws -> HealthKitExportPayload {
        guard let store = healthStore, isAvailable else {
            throw HealthKitExportError.healthDataUnavailable
        }
        try await requestAuthorization()

        let normalized = workout.normalized()
        let startDate = Date(timeIntervalSince1970: Double(normalized.startTimeEpochMillis) / 1000.0)
        let endDate = Date(timeIntervalSince1970: Double(max(normalized.startTimeEpochMillis + 1_000, normalized.endTimeEpochMillis)) / 1000.0)

        // Surgically remove any previously exported own-origin duplicates for absorbed/replaced IDs
        let idsToClean = Set(replacedWorkoutIds + [normalized.id])
        await deleteOwnExportedWorkouts(store: store, workoutIds: Array(idsToClean))

        // Query existing Apple Health step intervals BEFORE writing to prevent any step overlap
        let occupiedSteps = await fetchOccupiedStepIntervals(startDate: startDate, endDate: endDate)
        let payload = Self.buildExportPayload(
            workout: normalized,
            occupiedStepIntervals: occupiedSteps,
            metCalibration: metCalibration,
            restingHeartRateBpm: restingHeartRateBpm,
            userAgeYears: userAgeYears,
            isMergedUnion: isMergedUnion
        )

        let config = HKWorkoutConfiguration()
        config.activityType = .hiking
        config.locationType = .outdoor

        let builder = HKWorkoutBuilder(healthStore: store, configuration: config, device: .local())
        do {
            try await builder.beginCollection(at: payload.startDate)

            var samplesToAdd: [HKSample] = []

            // 1. Distance
            if payload.distanceMeters > 0,
               let distType = HKObjectType.quantityType(forIdentifier: .distanceWalkingRunning) {
                samplesToAdd.append(
                    HKQuantitySample(
                        type: distType,
                        quantity: HKQuantity(unit: .meter(), doubleValue: payload.distanceMeters),
                        start: payload.startDate,
                        end: payload.endDate
                    )
                )
            }

            // 2. RMR-Split Active & Basal Energy Burned (Pandolf physics, zero BMR double-count)
            if payload.activeCaloriesKcal > 0,
               let activeType = HKObjectType.quantityType(forIdentifier: .activeEnergyBurned) {
                samplesToAdd.append(
                    HKQuantitySample(
                        type: activeType,
                        quantity: HKQuantity(unit: .kilocalorie(), doubleValue: payload.activeCaloriesKcal),
                        start: payload.startDate,
                        end: payload.endDate
                    )
                )
            }
            if payload.basalCaloriesKcal > 0,
               let basalType = HKObjectType.quantityType(forIdentifier: .basalEnergyBurned) {
                samplesToAdd.append(
                    HKQuantitySample(
                        type: basalType,
                        quantity: HKQuantity(unit: .kilocalorie(), doubleValue: payload.basalCaloriesKcal),
                        start: payload.startDate,
                        end: payload.endDate
                    )
                )
            }

            // 3. Overlap-Free Step Buckets
            if let stepType = HKObjectType.quantityType(forIdentifier: .stepCount) {
                for bucket in payload.stepBuckets where bucket.stepCount > 0 {
                    let bStart = Date(timeIntervalSince1970: Double(bucket.startEpochMillis) / 1000.0)
                    let bEnd = Date(timeIntervalSince1970: Double(max(bucket.startEpochMillis + 1_000, bucket.endEpochMillis)) / 1000.0)
                    samplesToAdd.append(
                        HKQuantitySample(
                            type: stepType,
                            quantity: HKQuantity(unit: .count(), doubleValue: Double(bucket.stepCount)),
                            start: bStart,
                            end: bEnd
                        )
                    )
                }
            }

            // 4. Strictly HR-Gated Heart Rate Series
            if !payload.heartRateSamples.isEmpty,
               let hrType = HKObjectType.quantityType(forIdentifier: .heartRate) {
                let bpmUnit = HKUnit.count().unitDivided(by: .minute())
                for point in payload.heartRateSamples {
                    let t = Date(timeIntervalSince1970: Double(point.timestampMs) / 1000.0)
                    samplesToAdd.append(
                        HKQuantitySample(
                            type: hrType,
                            quantity: HKQuantity(unit: bpmUnit, doubleValue: Double(point.bpm)),
                            start: t,
                            end: t
                        )
                    )
                }
            }

            if !samplesToAdd.isEmpty {
                try await builder.addSamples(samplesToAdd)
            }

            var metadata: [String: Any] = [
                HKMetadataKeyIndoorWorkout: false,
                HKMetadataKeyExternalUUID: payload.externalUuid,
                HKMetadataKeySyncIdentifier: payload.externalUuid,
                HKMetadataKeySyncVersion: 1,
                "DFGPackWeightKg": payload.packWeightKg,
                "DFGTerrain": payload.terrain.displayName,
                "DFGIsMergedUnion": payload.isMergedUnion
            ]
            if payload.elevationGainMeters > 0 {
                metadata[HKMetadataKeyElevationAscended] = HKQuantity(
                    unit: .meter(),
                    doubleValue: payload.elevationGainMeters
                )
            }
            if payload.averageMet > 0 {
                let metUnit = HKUnit.kilocalorie()
                    .unitDivided(by: HKUnit.gramUnit(with: .kilo).unitMultiplied(by: .hour()))
                metadata[HKMetadataKeyAverageMETs] = HKQuantity(unit: metUnit, doubleValue: payload.averageMet)
            }
            if let avgPower = payload.averagePowerWatts, avgPower > 0 {
                metadata["DFGAvgPowerWatts"] = avgPower
            }
            if let maxPower = payload.maxPowerWatts, maxPower > 0 {
                metadata["DFGMaxPowerWatts"] = maxPower
            }
            if payload.averageCadenceSpm > 0 {
                metadata["DFGAvgCadenceSpm"] = payload.averageCadenceSpm
            }
            if payload.averageStrideLengthMeters > 0 {
                metadata["DFGAvgStrideMeters"] = payload.averageStrideLengthMeters
            }
            if payload.sweatLossMl > 0 {
                metadata["DFGSweatLossMl"] = payload.sweatLossMl
            }
            if payload.recoveryTimeHours > 0 {
                metadata["DFGRecoveryTimeHours"] = payload.recoveryTimeHours
            }
            if let fom = payload.gpsAvgFomMeters, fom > 0 {
                metadata["DFGGpsAvgFomMeters"] = fom
            }
            if let rhr = payload.restingHeartRateBpm {
                metadata["DFGRestingHeartRateBpm"] = Int(rhr)
            }
            try await builder.addMetadata(metadata)
            try await builder.endCollection(at: payload.endDate)

            guard let savedWorkout = try await builder.finishWorkout() else {
                throw HealthKitExportError.saveFailed("HealthKit did not return a saved workout.")
            }

            // 5. Attach GPS Route (HKWorkoutRoute) when >= 2 valid GPS points exist
            if payload.routeLocations.count >= 2 {
                let routeBuilder = HKWorkoutRouteBuilder(healthStore: store, device: .local())
                // Insert in chunks of 500 to keep memory bounded on long rucks
                let chunkSize = 500
                for startIdx in stride(from: 0, to: payload.routeLocations.count, by: chunkSize) {
                    let endIdx = min(startIdx + chunkSize, payload.routeLocations.count)
                    let slice = Array(payload.routeLocations[startIdx..<endIdx])
                    try await routeBuilder.insertRouteData(slice)
                }
                try await routeBuilder.finishRoute(with: savedWorkout, metadata: nil)
            }

            // 6. Strictly HR-Gated VO2 Max standalone sample
            if let vo2 = payload.vo2MaxMlPerKgMin,
               let vo2Type = HKObjectType.quantityType(forIdentifier: .vo2Max) {
                let vo2Unit = HKUnit.literUnit(with: .milli)
                    .unitDivided(by: HKUnit.gramUnit(with: .kilo).unitMultiplied(by: .minute()))
                let vo2Sample = HKQuantitySample(
                    type: vo2Type,
                    quantity: HKQuantity(unit: vo2Unit, doubleValue: vo2),
                    start: payload.endDate,
                    end: payload.endDate,
                    metadata: [
                        HKMetadataKeyExternalUUID: "dfg_vo2_\(payload.workoutId)",
                        HKMetadataKeyVO2MaxTestType: HKVO2MaxTestType.predictionNonExercise.rawValue
                    ]
                )
                try? await store.save(vo2Sample)
            }

            return payload
        } catch let err as HealthKitExportError {
            throw err
        } catch {
            let nsErr = error as NSError
            if nsErr.localizedDescription.localizedCaseInsensitiveContains("entitlement") {
                throw HealthKitExportError.entitlementMissing
            }
            throw HealthKitExportError.saveFailed(error.localizedDescription)
        }
    }

    // MARK: - Internal Query Helpers

    private func latestQuantitySample(
        store: HKHealthStore,
        identifier: HKQuantityTypeIdentifier
    ) async -> HKQuantitySample? {
        guard let type = HKObjectType.quantityType(forIdentifier: identifier) else { return nil }
        let sort = NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)
        return await withCheckedContinuation { continuation in
            let query = HKSampleQuery(
                sampleType: type,
                predicate: nil,
                limit: 1,
                sortDescriptors: [sort]
            ) { _, samples, _ in
                continuation.resume(returning: samples?.first as? HKQuantitySample)
            }
            store.execute(query)
        }
    }

    private func deleteOwnExportedWorkouts(store: HKHealthStore, workoutIds: [String]) async {
        guard !workoutIds.isEmpty else { return }
        let targetUuids = Set(workoutIds.map { "\(Self.externalUuidPrefix)\($0)" })
        let sourcePredicate = HKQuery.predicateForObjects(from: HKSource.default())

        let matchingWorkouts: [HKObject] = await withCheckedContinuation { continuation in
            let query = HKSampleQuery(
                sampleType: HKObjectType.workoutType(),
                predicate: sourcePredicate,
                limit: HKObjectQueryNoLimit,
                sortDescriptors: nil
            ) { _, samples, _ in
                let matched = (samples ?? []).filter { sample in
                    guard let extUuid = sample.metadata?[HKMetadataKeyExternalUUID] as? String else {
                        return false
                    }
                    return targetUuids.contains(extUuid)
                }
                continuation.resume(returning: matched)
            }
            store.execute(query)
        }

        if !matchingWorkouts.isEmpty {
            try? await store.delete(matchingWorkouts)
        }
    }
}
