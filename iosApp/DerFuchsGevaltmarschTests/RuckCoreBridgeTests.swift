import XCTest
import RuckCore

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

        let reloaded = AppleSettingsProfileStorage(suiteName: suiteName).loadState()
        XCTAssertEqual(reloaded.nightMode, .redNightVision)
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
}
