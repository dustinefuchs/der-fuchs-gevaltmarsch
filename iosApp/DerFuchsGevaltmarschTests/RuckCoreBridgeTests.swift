import XCTest
import RuckCore
@testable import DerFuchsGevaltmarsch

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
        let suiteName = "com.example.derfuchsgevaltmarsch.tests.\(UUID().uuidString)"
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
}
