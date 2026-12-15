package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseAction
import com.example.derfuchsgevaltmarsch.core.calculations.AutoPauseDetector
import com.example.derfuchsgevaltmarsch.core.calculations.CorrectedMetCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.HistoryDisplayItem
import com.example.derfuchsgevaltmarsch.core.calculations.PackWeightSafety
import com.example.derfuchsgevaltmarsch.core.calculations.PandolfCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.PostWorkoutInsightsCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.calculations.Vo2MaxCalculator
import com.example.derfuchsgevaltmarsch.core.calculations.WorkoutUnionMerger
import com.example.derfuchsgevaltmarsch.core.export.CsvExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.core.export.GpxExporter
import com.example.derfuchsgevaltmarsch.core.export.KmlExporter
import com.example.derfuchsgevaltmarsch.core.models.BirthDateUtils
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.FluidUnit
import com.example.derfuchsgevaltmarsch.core.models.MetricKeys
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.ProfileGender
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreRepository
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.platform.KeyValueStore
import com.example.derfuchsgevaltmarsch.core.platform.formatFixed
import com.example.derfuchsgevaltmarsch.core.platform.formatIntWithCommas
import com.example.derfuchsgevaltmarsch.core.platform.formatUtcIso8601
import com.example.derfuchsgevaltmarsch.core.sync.WorkoutSyncProtocol
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Cross-platform unit tests executing natively on Android JVM, iOS Simulator, and watchOS Simulator.
 */
class CoreMultiplatformTest {

    private class InMemoryKeyValueStore : KeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }
    }

    @Test
    fun formattersAndUtcIso8601WorkIdenticallyAcrossPlatforms() {
        assertEquals("3.14", formatFixed(3.14159, 2))
        assertEquals("-0.5", formatFixed(-0.49, 1))
        assertEquals("0.00", formatFixed(-0.0001, 2))
        assertEquals("12,345", formatIntWithCommas(12_345L))
        assertEquals("1,000,000", formatIntWithCommas(1_000_000L))
        assertEquals("2023-11-14T22:13:20Z", formatUtcIso8601(1_700_000_000_000L))
        assertEquals("15:00/mi", UnitFormatter.formatPace(900.0, PaceUnit.MIN_PER_MILE))
        assertEquals("2.00 mi", UnitFormatter.formatDistance(3218.688, DistanceUnit.MILES))
        assertEquals("1.25 L", UnitFormatter.formatFluid(1250.0, FluidUnit.LITERS))
        assertEquals("Jun 15, 1988", BirthDateUtils.formatDisplayDate("1988-06-15"))
    }

    @Test
    fun physicsAndSafetyCalculationsWorkNatively() {
        val watts = PandolfCalculator.calculateMetabolicRateWatts(
            bodyWeightKg = 80.0,
            packWeightKg = 20.0,
            speedMetersPerSec = 1.6,
            gradePercent = 3.0,
            terrainFactor = TerrainType.DIRT_ROAD.pandolfFactor,
        )
        assertTrue(watts > 500.0 && watts < 1200.0, "Expected realistic Pandolf watts, got $watts")

        val profile = SettingsProfile(
            id = "p-kmp",
            name = "Field",
            userBodyWeightKg = 84.0,
            userHeightCm = 182.0,
            birthDateIso = "1988-06-15",
            gender = ProfileGender.MALE,
            useCorrectedMet = true,
            restingHeartRateBpm = 52,
        )
        val cal = CorrectedMetCalculator.calibrateForProfile(profile, referenceEpochMillis = 1_760_000_000_000L)
        assertTrue(cal.isCorrected)
        assertTrue(cal.rmrVo2MlKgMin in 2.5..4.5)

        val safety = PackWeightSafety.assess(packWeightKg = 30.0, bodyWeightKg = 80.0)
        assertTrue(safety.exceedsOneThirdBodyWeight)

        val vo2 = Vo2MaxCalculator.estimateVo2Max(
            avgMet = 6.5,
            avgHeartRate = 148,
            durationSeconds = 3600L,
            distanceMeters = 6000.0,
            ageYears = 35,
            restingHeartRate = 52,
        )
        assertTrue(vo2 in 25.0..40.0, "Expected VO2 max in 25..40, got $vo2")

        val recovery = PostWorkoutInsightsCalculator.estimateRecoveryTimeHours(
            durationSeconds = 3600L,
            bodyWeightKg = 84.0,
            packWeightKg = 20.0,
            avgHeartRate = 148,
            userAge = 35,
            restingHeartRate = 52,
        )
        assertTrue(recovery in 4.0..72.0)
    }

    @Test
    fun testDataGeneratorAndExportersRoundTripOnAllPlatforms() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = 1_760_000_000_000L)
        assertEquals(TestRuckDataGenerator.SAMPLE_COUNT, workouts.size)

        val first = workouts.first()
        val gpx = GpxExporter.exportToGpx(first)
        assertTrue(gpx.contains("<gpx"))
        assertTrue(gpx.contains("<trkpt"))

        val kml = KmlExporter.exportToKml(first)
        assertTrue(kml.contains("<kml"))
        assertTrue(kml.contains("<LineString>"))

        val csv = CsvExporterImporter.exportToCsv(first, thinningIntervalSec = 10)
        val importedCsv = CsvExporterImporter.importFromCsv(csv)
        assertEquals(first.id, importedCsv.id)
        assertEquals(first.terrain, importedCsv.terrain)

        val store = ProfileStoreRepository(InMemoryKeyValueStore())
        val updatedState = store.updateNightMode(NightModePreference.RED_NIGHT_VISION)
        assertEquals(NightModePreference.RED_NIGHT_VISION, store.loadState().nightMode)

        val backupJson = FullBackupExporterImporter.exportToJson(
            workouts = workouts.take(3),
            profileState = updatedState,
            exportedAtEpochMillis = 1_760_000_000_000L,
        )
        val restored = FullBackupExporterImporter.importFromJson(backupJson)
        assertEquals(3, restored.workouts.size)
        assertEquals(NightModePreference.RED_NIGHT_VISION, restored.profileState?.nightMode)
        assertEquals(first.id, restored.workouts.first().id)
        assertTrue(abs(first.distanceMeters - restored.workouts.first().distanceMeters) < 1e-6)
    }

    @Test
    fun gzipSyncCodecAndUnionMergerWorkNativelyOnAppleAndAndroid() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = 1_760_000_000_000L)
        val sampleWorkout = workouts.first()

        val rawBytes = WorkoutSyncProtocol.encodeWorkoutJson(sampleWorkout).encodeToByteArray()
        val compressed = WorkoutSyncProtocol.encodeWorkoutGzip(sampleWorkout)
        assertTrue(compressed.size < rawBytes.size / 3, "Expected strong GZIP compression")

        val decoded = WorkoutSyncProtocol.decodeWorkoutGzip(compressed)
        assertEquals(sampleWorkout.id, decoded.id)
        assertEquals(sampleWorkout.samples.size, decoded.samples.size)
        assertEquals(sampleWorkout.terrain, decoded.terrain)

        // Verify overlap cluster detection & stacked merged history grouping work identically across platforms
        val clusters = WorkoutUnionMerger.clusterOverlappingWorkouts(workouts)
        assertTrue(clusters.isNotEmpty())
        val historyItems = WorkoutUnionMerger.buildHistoryDisplayItems(workouts)
        assertTrue(historyItems.isNotEmpty())
        assertTrue(
            historyItems.any { it is HistoryDisplayItem.Single || (it is HistoryDisplayItem.MergedStack && it.memberWorkouts.size >= 2) },
        )

        // Verify AutoPause + GPS filter initialize cleanly
        val detector = AutoPauseDetector()
        val eval = detector.evaluate(
            nowMillis = 1_000_000L,
            hasValidGpsFix = true,
            lastValidGpsTimestampMs = 1_000_000L,
            currentSpeedMps = 1.5,
            trackingStartedAtMs = 999_000L,
        )
        assertEquals(AutoPauseAction.NO_CHANGE, eval.action)
        assertFalse(eval.isAutoPaused)
        assertNotNull(GpsLocationFilter.filterValidSamples(sampleWorkout.samples))

        // Verify legacy JSON missing extraMetrics & new fields decodes cleanly via kotlinx.serialization
        val legacyJson = """
            {
              "id": "legacy-ios-check",
              "startTimeEpochMillis": 1700000000000,
              "endTimeEpochMillis": 1700003600000,
              "durationSeconds": 3600,
              "distanceMeters": 5000.0,
              "totalElevationGainMeters": 100.0,
              "caloriesPandolf": 600.0,
              "caloriesHeartRate": 0.0,
              "packWeightKg": 15.0,
              "bodyWeightKg": 80.0,
              "avgPaceSecPerKm": 720.0,
              "avgPaceSecPerMile": 1158.7,
              "avgHeartRate": 0,
              "maxHeartRate": 0,
              "unknownFutureField": "ignored"
            }
        """.trimIndent()
        val decodedLegacy = WorkoutSyncProtocol.decodeWorkoutJson(legacyJson)
        assertEquals("legacy-ios-check", decodedLegacy.id)
        assertEquals(TerrainType.DEFAULT, decodedLegacy.terrain)
        assertEquals(null, decodedLegacy.extraMetric(MetricKeys.RESTING_HR_BPM))
    }
}
