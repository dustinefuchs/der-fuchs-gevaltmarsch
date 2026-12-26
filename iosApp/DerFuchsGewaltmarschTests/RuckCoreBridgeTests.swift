import XCTest
import RuckCore
@testable import DerFuchsGewaltmarsch

final class RuckCoreBridgeTests: XCTestCase {

    func testPandolfAndPackSafetyBridgeCleanlyFromSwift() {
        let watts = PandolfCalculator.shared.calculateMetabolicRateWatts(
            bodyWeightKg: 82.0,
            packWeightKg: 18.0,
            speedMetersPerSec: 1.5,
            gradePercent: 3.0,
            terrain: .dirtRoad,
            metCalibration: CorrectedMetCalibration.companion.STANDARD
        )
        XCTAssertGreaterThan(watts, 400.0)
        XCTAssertLessThan(watts, 1200.0)

        let overLimit = PackWeightSafety.shared.assess(packWeightKg: 30.0, bodyWeightKg: 81.0)
        XCTAssertTrue(overLimit.exceedsOneThirdBodyWeight)

        let safeLoad = PackWeightSafety.shared.assess(packWeightKg: 20.0, bodyWeightKg: 81.0)
        XCTAssertFalse(safeLoad.exceedsOneThirdBodyWeight)
    }

    func testAppleSettingsProfileStorageRoundTripsInUserDefaults() {
        let suiteName = "com.example.derfuchsgewaltmarsch.tests.\(UUID().uuidString)"
        defer { UserDefaults.standard.removePersistentDomain(forName: suiteName) }

        let storage = AppleSettingsProfileStorage(suiteName: suiteName)
        let initial = storage.loadInitialState()
        XCTAssertFalse(initial.profiles.isEmpty)

        let updated = storage.updateNightMode(nightMode: .redNightVision)
        XCTAssertEqual(updated.nightMode, .redNightVision)

        let withTopo = storage.updateMapType(mapType: .topographic)
        XCTAssertEqual(withTopo.mapType, .topographic)

        let reloaded = AppleSettingsProfileStorage(suiteName: suiteName).loadState()
        XCTAssertEqual(reloaded.nightMode, .redNightVision)
        XCTAssertEqual(reloaded.mapType, .topographic)
    }

    func testSampleDataUnionMergerAndNativeAppleZlibGzipCodec() {
        let workouts = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        XCTAssertEqual(Int32(workouts.count), TestRuckDataGenerator.shared.SAMPLE_COUNT)

        let first = try! XCTUnwrap(workouts.first)
        let gzipped = WorkoutSyncProtocol.shared.encodeWorkoutGzip(workout: first)
        let decoded = WorkoutSyncProtocol.shared.decodeWorkoutGzip(compressedBytes: gzipped)
        XCTAssertEqual(decoded.id, first.id)
        XCTAssertEqual(decoded.samples.count, first.samples.count)

        let items = WorkoutUnionMerger.shared.buildHistoryDisplayItems(
            workouts: workouts,
            isTestWorkout: { id in
                KotlinBoolean(bool: TestRuckDataGenerator.shared.isTestWorkoutId(id: id))
            }
        )
        XCTAssertFalse(items.isEmpty)
    }

    func testRouteSegmentBuilderPreservesFullSpeedBoundsAcrossTimeframeSlice() throws {
        let workouts = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        let workout = try! XCTUnwrap(workouts.first)
        let samples = workout.samples
        XCTAssertGreaterThan(samples.count, 10)

        let fullResult = RouteSegmentBuilder.buildSegments(
            samples: samples,
            activeRange: 0...(samples.count - 1),
            isRedNightVision: false
        )
        XCTAssertFalse(fullResult.segments.isEmpty)
        XCTAssertTrue(fullResult.segments.allSatisfy { !$0.isDimmed })

        let midStart = samples.count / 4
        let midEnd = (samples.count * 3) / 4
        let slicedResult = RouteSegmentBuilder.buildSegments(
            samples: samples,
            activeRange: midStart...midEnd,
            isRedNightVision: false
        )

        // Full-workout speed bounds must remain locked even when cropped to a timeframe slice
        XCTAssertEqual(slicedResult.minSpeedMps, fullResult.minSpeedMps, accuracy: 1e-6)
        XCTAssertEqual(slicedResult.maxSpeedMps, fullResult.maxSpeedMps, accuracy: 1e-6)
        XCTAssertTrue(slicedResult.segments.contains { $0.isDimmed })
        XCTAssertTrue(slicedResult.segments.contains { !$0.isDimmed })

        let snapshot = try XCTUnwrap(RouteSegmentBuilder.boundingSnapshot(for: samples))
        XCTAssertGreaterThan(snapshot.distanceMeters, 100.0)
        XCTAssertEqual(snapshot.headingDegrees, 0.0, accuracy: 1e-6)
    }

    func testLocalWorkoutStorePersistsReloadsAndDeletesAtomically() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("DerFuchsStoreTest-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let store = LocalWorkoutStore(directoryName: "Workouts", baseDirectory: tempDir)
        XCTAssertTrue(store.loadAll().isEmpty)

        let generated = TestRuckDataGenerator.shared.generateSampleWorkouts(
            nowEpochMillis: PlatformSupportKt.currentTimeMillis()
        )
        let first = try XCTUnwrap(generated.first)
        XCTAssertTrue(store.save(first))

        let reloaded = store.loadAll()
        XCTAssertEqual(reloaded.count, 1)
        XCTAssertEqual(reloaded.first?.id, first.id)
        XCTAssertEqual(reloaded.first?.samples.count, first.samples.count)
        XCTAssertEqual(reloaded.first?.splits.count, first.splits.count)

        // Verify Data <-> KotlinByteArray round-trip with GZIP codec
        let gzipped = WorkoutSyncProtocol.shared.encodeWorkoutGzip(workout: first)
        let swiftData = Data(kotlinByteArray: gzipped)
        let backToKotlin = swiftData.toKotlinByteArray()
        let decoded = WorkoutSyncProtocol.shared.decodeWorkoutGzip(compressedBytes: backToKotlin)
        XCTAssertEqual(decoded.id, first.id)
        XCTAssertEqual(decoded.samples.count, first.samples.count)

        store.delete(id: first.id)
        XCTAssertTrue(store.loadAll().isEmpty)
    }

    func testHealthKitPayloadRespectsStrictHrGatingAndRmrCalorieSplit() {
        let startMs: Int64 = 1_700_000_000_000
        let durationSec: Int64 = 1_800 // 30 minutes
        let endMs = startMs + durationSec * 1_000

        let noHrSamples = [
            RuckSample(
                timestampEpochMillis: startMs,
                latitude: 38.9182,
                longitude: -104.8442,
                elevationMeters: 1900.0,
                heartRate: 0,
                speedMetersPerSec: 1.5,
                paceSecPerKm: 666.0,
                paceSecPerMile: 1072.0,
                gradePercent: 2.0,
                distanceSoFarMeters: 0.0,
                elevationGainSoFarMeters: 0.0,
                caloriesPandolfSoFar: 0.0,
                caloriesHeartRateSoFar: 0.0,
                stepsSoFar: 0,
                cadenceSpm: 112.0,
                powerWatts: 520.0,
                extraMetrics: [:]
            ),
            RuckSample(
                timestampEpochMillis: endMs,
                latitude: 38.9382,
                longitude: -104.8442,
                elevationMeters: 1960.0,
                heartRate: 0,
                speedMetersPerSec: 1.5,
                paceSecPerKm: 666.0,
                paceSecPerMile: 1072.0,
                gradePercent: 2.0,
                distanceSoFarMeters: 2700.0,
                elevationGainSoFarMeters: 60.0,
                caloriesPandolfSoFar: 320.0,
                caloriesHeartRateSoFar: 0.0,
                stepsSoFar: 3360,
                cadenceSpm: 112.0,
                powerWatts: 520.0,
                extraMetrics: [:]
            )
        ]

        let noHrWorkout = Workout(
            id: "hk-no-hr-test",
            startTimeEpochMillis: startMs,
            endTimeEpochMillis: endMs,
            durationSeconds: durationSec,
            distanceMeters: 2700.0,
            totalElevationGainMeters: 60.0,
            caloriesPandolf: 320.0,
            caloriesHeartRate: 0.0,
            packWeightKg: 15.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 666.0,
            avgPaceSecPerMile: 1072.0,
            avgHeartRate: 0,
            maxHeartRate: 0,
            sweatLossMl: 450.0,
            recoveryTimeHours: 14.0,
            estimatedVo2Max: 0.0,
            terrain: .dirtRoad,
            samples: noHrSamples,
            splits: [],
            totalSteps: 3360,
            avgCadenceSpm: 112.0,
            avgStrideLengthMeters: 0.80,
            extraMetrics: [:]
        )

        let noHrPayload = HealthKitManager.buildExportPayload(
            workout: noHrWorkout,
            occupiedStepIntervals: []
        )
        // Strict HR gating: zero HR samples and nil VO2 Max when no real HR was recorded
        XCTAssertTrue(noHrPayload.heartRateSamples.isEmpty)
        XCTAssertNil(noHrPayload.vo2MaxMlPerKgMin)
        XCTAssertEqual(noHrPayload.routeLocations.count, 2)
        // Clean RMR split: active + basal == total without double-counting BMR
        XCTAssertGreaterThan(noHrPayload.activeCaloriesKcal, 0.0)
        XCTAssertGreaterThan(noHrPayload.basalCaloriesKcal, 0.0)
        XCTAssertEqual(
            noHrPayload.activeCaloriesKcal + noHrPayload.basalCaloriesKcal,
            noHrPayload.totalCaloriesKcal,
            accuracy: 0.01
        )

        // Now verify real HR enables both HR samples and VO2 Max
        let hrSamples = noHrSamples.map { s in
            RuckSample(
                timestampEpochMillis: s.timestampEpochMillis,
                latitude: s.latitude,
                longitude: s.longitude,
                elevationMeters: s.elevationMeters,
                heartRate: 142,
                speedMetersPerSec: s.speedMetersPerSec,
                paceSecPerKm: s.paceSecPerKm,
                paceSecPerMile: s.paceSecPerMile,
                gradePercent: s.gradePercent,
                distanceSoFarMeters: s.distanceSoFarMeters,
                elevationGainSoFarMeters: s.elevationGainSoFarMeters,
                caloriesPandolfSoFar: s.caloriesPandolfSoFar,
                caloriesHeartRateSoFar: s.caloriesHeartRateSoFar,
                stepsSoFar: s.stepsSoFar,
                cadenceSpm: s.cadenceSpm,
                powerWatts: s.powerWatts,
                extraMetrics: [:]
            )
        }
        let hrWorkout = noHrWorkout.doCopy(
            id: "hk-with-hr-test",
            startTimeEpochMillis: noHrWorkout.startTimeEpochMillis,
            endTimeEpochMillis: noHrWorkout.endTimeEpochMillis,
            durationSeconds: noHrWorkout.durationSeconds,
            distanceMeters: noHrWorkout.distanceMeters,
            totalElevationGainMeters: noHrWorkout.totalElevationGainMeters,
            caloriesPandolf: noHrWorkout.caloriesPandolf,
            caloriesHeartRate: 305.0,
            packWeightKg: noHrWorkout.packWeightKg,
            bodyWeightKg: noHrWorkout.bodyWeightKg,
            avgPaceSecPerKm: noHrWorkout.avgPaceSecPerKm,
            avgPaceSecPerMile: noHrWorkout.avgPaceSecPerMile,
            avgHeartRate: 142,
            maxHeartRate: 158,
            sweatLossMl: noHrWorkout.sweatLossMl,
            recoveryTimeHours: noHrWorkout.recoveryTimeHours,
            estimatedVo2Max: 46.5,
            terrain: noHrWorkout.terrain,
            samples: hrSamples,
            splits: [],
            totalSteps: noHrWorkout.totalSteps,
            avgCadenceSpm: noHrWorkout.avgCadenceSpm,
            avgStrideLengthMeters: noHrWorkout.avgStrideLengthMeters,
            extraMetrics: [:]
        )

        let hrPayload = HealthKitManager.buildExportPayload(
            workout: hrWorkout,
            occupiedStepIntervals: []
        )
        XCTAssertEqual(hrPayload.heartRateSamples.count, 2)
        XCTAssertEqual(hrPayload.vo2MaxMlPerKgMin ?? 0.0, 46.5, accuracy: 0.01)
    }

    func testHealthKitPayloadSubtractsOccupiedStepIntervalsWithoutOverlap() {
        let startMs: Int64 = 1_700_001_000_000
        let tenMinMs: Int64 = 600_000
        let endMs = startMs + tenMinMs

        let workout = Workout(
            id: "hk-step-overlap-test",
            startTimeEpochMillis: startMs,
            endTimeEpochMillis: endMs,
            durationSeconds: 600,
            distanceMeters: 950.0,
            totalElevationGainMeters: 15.0,
            caloriesPandolf: 120.0,
            caloriesHeartRate: 0.0,
            packWeightKg: 12.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 631.0,
            avgPaceSecPerMile: 1016.0,
            avgHeartRate: 0,
            maxHeartRate: 0,
            sweatLossMl: 150.0,
            recoveryTimeHours: 6.0,
            estimatedVo2Max: 0.0,
            terrain: .dirtRoad,
            samples: [],
            splits: [],
            totalSteps: 1200,
            avgCadenceSpm: 120.0,
            avgStrideLengthMeters: 0.79,
            extraMetrics: [:]
        )

        // Middle 4 minutes [3m..7m] already recorded in Apple Health by Apple Watch / iPhone pedometer
        let occupiedStart = startMs + 180_000
        let occupiedEnd = startMs + 420_000
        let occupied = [TimeIntervalMillis(startEpochMillis: occupiedStart, endEpochMillis: occupiedEnd)]

        let payload = HealthKitManager.buildExportPayload(
            workout: workout,
            occupiedStepIntervals: occupied
        )

        XCTAssertFalse(payload.stepBuckets.isEmpty)
        for bucket in payload.stepBuckets {
            let overlapsOccupied = bucket.startEpochMillis < occupiedEnd && occupiedStart < bucket.endEpochMillis
            XCTAssertFalse(overlapsOccupied, "Exported step bucket must never overlap existing HealthKit step window")
        }
        let exportedSteps = payload.stepBuckets.reduce(Int64(0)) { $0 + $1.stepCount }
        XCTAssertGreaterThan(exportedSteps, 0)
        XCTAssertLessThan(exportedSteps, 1200)
    }

    func testSyncBadgeStatesAndManualMergeRoundTripInLocalWorkoutStore() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("DerFuchsHealthSyncTest-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let store = LocalWorkoutStore(directoryName: "Workouts", baseDirectory: tempDir)
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let baseA = Workout(
            id: "real-ruck-a",
            startTimeEpochMillis: nowMs - 1_800_000,
            endTimeEpochMillis: nowMs - 600_000,
            durationSeconds: 1200,
            distanceMeters: 1800.0,
            totalElevationGainMeters: 40.0,
            caloriesPandolf: 210.0,
            caloriesHeartRate: 0.0,
            packWeightKg: 15.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 666.0,
            avgPaceSecPerMile: 1072.0,
            avgHeartRate: 0,
            maxHeartRate: 0,
            sweatLossMl: 250.0,
            recoveryTimeHours: 10.0,
            estimatedVo2Max: 0.0,
            terrain: .dirtRoad,
            samples: [],
            splits: [],
            totalSteps: 2200,
            avgCadenceSpm: 110.0,
            avgStrideLengthMeters: 0.81,
            extraMetrics: [:]
        )

        let marked = WorkoutUnionMerger.shared.markWorkoutSyncState(
            workout: baseA,
            state: .sentMerged,
            syncedAtMillis: KotlinLong(value: nowMs)
        )
        XCTAssertTrue(store.save(marked))

        let loaded = try XCTUnwrap(store.loadAll().first)
        XCTAssertEqual(WorkoutUnionMerger.shared.resolveSyncBadgeState(workout: loaded), .sentMerged)
    }

    func testWatchConnectivityLiveTelemetryCodecAndStrictHrGating() throws {
        let nowMs: Int64 = 1_700_005_000_000
        let livePacket = WatchLiveTelemetryPacket(
            heartRateBpm: 146,
            isHeartRateSynced: true,
            isWatchTracking: true,
            isWatchPaused: false,
            elapsedSeconds: 420,
            distanceMeters: 640.5,
            timestampEpochMillis: nowMs
        )
        let encoded = WatchConnectivityCodec.encodeLiveTelemetry(livePacket)
        let decoded = try XCTUnwrap(WatchConnectivityCodec.decodeLiveTelemetry(encoded))
        XCTAssertEqual(decoded, livePacket)
        XCTAssertTrue(decoded.hasFreshRealHeartRate(nowEpochMillis: nowMs + 5_000))
        // Stale heartbeat (> 15 s old) must never be treated as active HR
        XCTAssertFalse(decoded.hasFreshRealHeartRate(nowEpochMillis: nowMs + 20_000))

        // Strict HR gating: unsynced or invalid HR (<= 40) decodes cleanly as 0 / false
        let invalidHrPacket = WatchLiveTelemetryPacket(
            heartRateBpm: 25,
            isHeartRateSynced: true,
            isWatchTracking: true,
            isWatchPaused: false,
            elapsedSeconds: 10,
            distanceMeters: 15.0,
            timestampEpochMillis: nowMs
        )
        let decodedInvalid = try XCTUnwrap(
            WatchConnectivityCodec.decodeLiveTelemetry(WatchConnectivityCodec.encodeLiveTelemetry(invalidHrPacket))
        )
        XCTAssertFalse(decodedInvalid.isHeartRateSynced)
        XCTAssertEqual(decodedInvalid.heartRateBpm, 0)
    }

    func testWatchConnectivityProfileContextAndGzipWorkoutTransferCodec() throws {
        let suiteA = "com.example.derfuchsgewaltmarsch.syncA.\(UUID().uuidString)"
        let suiteB = "com.example.derfuchsgewaltmarsch.syncB.\(UUID().uuidString)"
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteA)
            UserDefaults.standard.removePersistentDomain(forName: suiteB)
        }

        let phoneStorage = AppleSettingsProfileStorage(suiteName: suiteA)
        let watchStorage = AppleSettingsProfileStorage(suiteName: suiteB)
        _ = watchStorage.loadInitialState()

        let updatedPhone = phoneStorage.updateNightMode(nightMode: .redNightVision)
        let phoneJson = phoneStorage.toJson(state: updatedPhone)
        let contextDict = WatchConnectivityCodec.encodeProfileContext(
            json: phoneJson,
            updatedAtEpochMillis: updatedPhone.updatedAtEpochMillis
        )
        let decodedJson = try XCTUnwrap(WatchConnectivityCodec.decodeProfileJson(from: contextDict))
        let appliedOnWatch = try XCTUnwrap(watchStorage.applySyncedJson(json: decodedJson))
        XCTAssertEqual(appliedOnWatch.nightMode, .redNightVision)

        // Verify GZIP workout userInfo transfer & ACK codec round-trip
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let sample = try XCTUnwrap(
            TestRuckDataGenerator.shared.generateSampleWorkouts(nowEpochMillis: nowMs).first
        )
        let transfer = WatchConnectivityCodec.encodeWorkoutUserInfo(workout: sample, nowEpochMillis: nowMs)
        XCTAssertGreaterThan(transfer.gzipData.count, 0)
        let restored = try XCTUnwrap(WatchConnectivityCodec.decodeWorkoutFromUserInfo(transfer.dictionary))
        XCTAssertEqual(restored.id, sample.id)
        XCTAssertEqual(restored.samples.count, sample.samples.count)

        let ackDict = WatchConnectivityCodec.encodeWorkoutAck(workoutId: sample.id, nowEpochMillis: nowMs)
        XCTAssertEqual(WatchConnectivityCodec.decodeWorkoutAckId(from: ackDict), sample.id)
        XCTAssertTrue(WatchConnectivityCodec.isSyncRequest(WatchConnectivityCodec.encodeSyncRequest(nowEpochMillis: nowMs)))
    }

    func testWorkoutChartSmoothingContinuousSeriesAndMultiFormatExportFiles() throws {
        // Centered triangular smoothing should dampen isolated single-tick spikes cleanly
        let raw = [100.0, 100.0, 145.0, 100.0, 100.0]
        let smoothed = WorkoutChartSeriesBuilder.triangularSmooth(raw, radius: 2)
        XCTAssertEqual(smoothed.count, raw.count)
        XCTAssertLessThan(smoothed[2], 125.0)
        XCTAssertGreaterThan(smoothed[2], 105.0)

        // Dropout interpolation should bridge zero ticks cleanly without dropping to 0
        let withDropouts = [0.0, 120.0, 0.0, 0.0, 132.0, 0.0]
        let continuous = WorkoutChartSeriesBuilder.continuousPositiveSeries(from: withDropouts)
        XCTAssertEqual(continuous[0], 120.0, accuracy: 0.01)
        XCTAssertEqual(continuous[2], 124.0, accuracy: 0.01)
        XCTAssertEqual(continuous[3], 128.0, accuracy: 0.01)
        XCTAssertEqual(continuous[5], 132.0, accuracy: 0.01)

        // All 4 shareable export formats (GPX, KML, CSV, JSON) should produce non-empty files
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let sample = try XCTUnwrap(
            TestRuckDataGenerator.shared.generateSampleWorkouts(nowEpochMillis: nowMs).first
        )
        for format in WorkoutExportFormat.allCases {
            let url = try XCTUnwrap(
                WorkoutChartSeriesBuilder.writeExportFile(workout: sample, format: format),
                "Failed to write \(format.rawValue) export file"
            )
            defer { try? FileManager.default.removeItem(at: url) }
            XCTAssertEqual(url.pathExtension.lowercased(), format.fileExtension)
            let contents = try String(contentsOf: url, encoding: .utf8)
            XCTAssertFalse(contents.isEmpty)
        }
    }

    func testProgressionSeriesBuilderNormalizesMetricsAndEnforcesStrictHrGating() throws {
        let nowMs: Int64 = 1_750_000_000_000
        let dayMs: Int64 = 86_400_000

        let oldWorkout = Workout(
            id: "prog-old-40d",
            startTimeEpochMillis: nowMs - 40 * dayMs,
            endTimeEpochMillis: nowMs - 40 * dayMs + 3_600_000,
            durationSeconds: 3600,
            distanceMeters: 6000.0,
            totalElevationGainMeters: 120.0,
            caloriesPandolf: 600.0,
            caloriesHeartRate: 0.0,
            packWeightKg: 18.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 600.0,
            avgPaceSecPerMile: 965.0,
            avgHeartRate: 0,
            maxHeartRate: 0,
            sweatLossMl: 700.0,
            recoveryTimeHours: 18.0,
            estimatedVo2Max: 0.0,
            terrain: .dirtRoad,
            samples: [],
            splits: [],
            totalSteps: 6800,
            avgCadenceSpm: 113.0,
            avgStrideLengthMeters: 0.88,
            extraMetrics: [:]
        )

        let recentNoHr = Workout(
            id: "prog-recent-no-hr",
            startTimeEpochMillis: nowMs - 5 * dayMs,
            endTimeEpochMillis: nowMs - 5 * dayMs + 2_400_000,
            durationSeconds: 2400,
            distanceMeters: 4000.0,
            totalElevationGainMeters: 80.0,
            caloriesPandolf: 420.0,
            caloriesHeartRate: 0.0,
            packWeightKg: 15.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 600.0,
            avgPaceSecPerMile: 965.0,
            avgHeartRate: 0,
            maxHeartRate: 0,
            sweatLossMl: 500.0,
            recoveryTimeHours: 12.0,
            estimatedVo2Max: 0.0,
            terrain: .dirtRoad,
            samples: [],
            splits: [],
            totalSteps: 4500,
            avgCadenceSpm: 112.0,
            avgStrideLengthMeters: 0.88,
            extraMetrics: [:]
        )

        let recentWithHr = Workout(
            id: "prog-recent-with-hr",
            startTimeEpochMillis: nowMs - 1 * dayMs,
            endTimeEpochMillis: nowMs - 1 * dayMs + 3_000_000,
            durationSeconds: 3000,
            distanceMeters: 5000.0,
            totalElevationGainMeters: 150.0,
            caloriesPandolf: 560.0,
            caloriesHeartRate: 540.0,
            packWeightKg: 20.0,
            bodyWeightKg: 80.0,
            avgPaceSecPerKm: 600.0,
            avgPaceSecPerMile: 965.0,
            avgHeartRate: 144,
            maxHeartRate: 162,
            sweatLossMl: 650.0,
            recoveryTimeHours: 16.0,
            estimatedVo2Max: 47.2,
            terrain: .dirtRoad,
            samples: [],
            splits: [],
            totalSteps: 5700,
            avgCadenceSpm: 114.0,
            avgStrideLengthMeters: 0.87,
            extraMetrics: [:]
        )

        // Monthly (30d) filters out 40d-old workout
        let monthly = ProgressionSeriesBuilder.buildChartData(
            workouts: [oldWorkout, recentNoHr, recentWithHr],
            timeframe: .monthly,
            nowEpochMillis: nowMs
        )
        XCTAssertEqual(monthly.filteredWorkouts.count, 2)
        XCTAssertEqual(monthly.totalDistanceMeters, 9000.0, accuracy: 0.01)
        XCTAssertEqual(monthly.totalSteps, 10200)

        // Strict HR gating: avgHr and vo2Max series only include workouts with real HR (> 0)
        let hrSeries = try XCTUnwrap(monthly.series.first { $0.key == .avgHr })
        XCTAssertEqual(hrSeries.points.count, 1)
        XCTAssertEqual(hrSeries.points[0].rawValue, 144.0, accuracy: 0.01)

        let vo2Series = try XCTUnwrap(monthly.series.first { $0.key == .vo2Max })
        XCTAssertEqual(vo2Series.points.count, 1)
        XCTAssertEqual(vo2Series.points[0].rawValue, 47.2, accuracy: 0.01)

        // Normalized Y values stay strictly within 0..1 with peak at 1.0
        for s in monthly.series {
            for pt in s.points {
                XCTAssertGreaterThanOrEqual(pt.normalizedY, 0.0)
                XCTAssertLessThanOrEqual(pt.normalizedY, 1.0001)
            }
            if let maxY = s.points.map(\.normalizedY).max() {
                XCTAssertEqual(maxY, 1.0, accuracy: 0.001)
            }
        }

        // Strict HR gating when NO workouts have real HR: avgHr and vo2Max series are omitted
        let noHrOnly = ProgressionSeriesBuilder.buildChartData(
            workouts: [oldWorkout, recentNoHr],
            timeframe: .all,
            nowEpochMillis: nowMs
        )
        XCTAssertNil(noHrOnly.averageHeartRate)
        XCTAssertNil(noHrOnly.averageVo2Max)
        XCTAssertFalse(noHrOnly.series.contains { $0.key == .avgHr })
        XCTAssertFalse(noHrOnly.series.contains { $0.key == .vo2Max })

        // Anchor nearest lookup
        let firstIdx = ProgressionSeriesBuilder.findNearestRuckIndex(
            anchors: monthly.ruckAnchors,
            touchXFraction: 0.05
        )
        let lastIdx = ProgressionSeriesBuilder.findNearestRuckIndex(
            anchors: monthly.ruckAnchors,
            touchXFraction: 0.95
        )
        XCTAssertEqual(firstIdx, 0)
        XCTAssertEqual(lastIdx, 1)
    }

    func testHealthKitPayloadExposesFullParityMetricsAndFullBackupRoundTrip() throws {
        let nowMs = PlatformSupportKt.currentTimeMillis()
        let workouts = TestRuckDataGenerator.shared.generateSampleWorkouts(nowEpochMillis: nowMs)
        let base = try XCTUnwrap(workouts.first)
        let enriched = base
            .withExtraMetric(key: MetricKeys.shared.AVG_POWER_WATTS, value: 485.0)
            .withExtraMetric(key: MetricKeys.shared.MAX_POWER_WATTS, value: 640.0)
            .withExtraMetric(key: MetricKeys.shared.GPS_AVG_FOM_METERS, value: 4.2)
            .withExtraMetric(key: MetricKeys.shared.RESTING_HR_BPM, value: 54.0)

        let payload = HealthKitManager.buildExportPayload(
            workout: enriched,
            occupiedStepIntervals: []
        )
        XCTAssertGreaterThan(payload.averageMet, 1.0)
        XCTAssertEqual(payload.averagePowerWatts ?? 0.0, 485.0, accuracy: 0.01)
        XCTAssertEqual(payload.maxPowerWatts ?? 0.0, 640.0, accuracy: 0.01)
        XCTAssertEqual(payload.gpsAvgFomMeters ?? 0.0, 4.2, accuracy: 0.01)
        XCTAssertEqual(payload.restingHeartRateBpm, 54)
        XCTAssertGreaterThan(payload.sweatLossMl, 0.0)
        XCTAssertGreaterThan(payload.recoveryTimeHours, 0.0)

        // Full cross-platform JSON backup & all-workouts CSV round-trip
        let suiteName = "com.example.derfuchsgewaltmarsch.backup.\(UUID().uuidString)"
        defer { UserDefaults.standard.removePersistentDomain(forName: suiteName) }
        let profileState = AppleSettingsProfileStorage(suiteName: suiteName).loadInitialState()
        let backupJson = FullBackupExporterImporter.shared.exportToJson(
            workouts: [enriched],
            profileState: profileState,
            userSettings: nil,
            bodyCompositionSamples: [],
            exportedAtEpochMillis: nowMs,
            prettyPrint: true
        )
        let restored = FullBackupExporterImporter.shared.importFromJson(json: backupJson)
        XCTAssertEqual(restored.workouts.count, 1)
        XCTAssertEqual(restored.workouts.first?.id, enriched.id)
        XCTAssertEqual(
            restored.workouts.first?.extraMetric(key: MetricKeys.shared.RESTING_HR_BPM)?.doubleValue ?? 0.0,
            54.0,
            accuracy: 0.01
        )

        let allCsv = CsvExporterImporter.shared.exportAllWorkoutsToCsv(workouts: [enriched])
        XCTAssertTrue(allCsv.contains("workout_id"))
        XCTAssertTrue(allCsv.contains(enriched.id))
    }

    func testLegalDocumentsAndAcceptancePersistenceRoundTrip() {
        let suiteName = "com.example.derfuchsgewaltmarsch.legal.\(UUID().uuidString)"
        defer { UserDefaults.standard.removePersistentDomain(forName: suiteName) }

        XCTAssertEqual(LegalDocuments.shared.allDocuments.count, 4)
        XCTAssertGreaterThanOrEqual(LegalDocuments.shared.keyAcknowledgments.count, 4)
        XCTAssertFalse(LegalDocuments.shared.documentFor(id: .safetyDisclaimer).sections.isEmpty)
        XCTAssertFalse(LegalDocuments.shared.documentFor(id: .termsOfUse).sections.isEmpty)
        XCTAssertFalse(LegalDocuments.shared.documentFor(id: .privacyPolicy).sections.isEmpty)
        XCTAssertFalse(LegalDocuments.shared.documentFor(id: .thirdPartyAttributions).sections.isEmpty)

        let storage = AppleSettingsProfileStorage(suiteName: suiteName)
        let initial = storage.loadInitialState()
        XCTAssertFalse(initial.hasAcceptedCurrentLegalAgreement)

        let accepted = storage.acceptLegalAgreement(version: LegalDocuments.shared.CURRENT_AGREEMENT_VERSION)
        XCTAssertTrue(accepted.hasAcceptedCurrentLegalAgreement)
        XCTAssertEqual(accepted.legalAgreementAcceptedVersion, LegalDocuments.shared.CURRENT_AGREEMENT_VERSION)
        XCTAssertGreaterThan(accepted.legalAgreementAcceptedAtEpochMillis, 0)

        let reloaded = AppleSettingsProfileStorage(suiteName: suiteName).loadState()
        XCTAssertTrue(reloaded.hasAcceptedCurrentLegalAgreement)
    }
}
