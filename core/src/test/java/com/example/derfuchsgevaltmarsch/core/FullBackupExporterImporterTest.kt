package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.export.FullBackupExporterImporter
import com.example.derfuchsgevaltmarsch.core.models.CalorieCalculationPreference
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.UserSettings
import com.example.derfuchsgevaltmarsch.core.testdata.TestRuckDataGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FullBackupExporterImporterTest {

    @Test
    fun fullBackupRoundTripPreservesMixedHrWorkoutsProfilesAndSettings() {
        val workouts = TestRuckDataGenerator.generateSampleWorkouts(nowEpochMillis = 1_760_000_000_000L)
        val customProfile = SettingsProfile(
            id = "custom-fuchs",
            name = "Dustin Alpine",
            units = UnitPreferences.Imperial,
            userBodyWeightKg = 86.5,
            userHeightCm = 183.0,
            isBuiltIn = false,
        )
        val profileState = ProfileStoreState(
            profiles = ProfileStoreState.builtInProfiles() + customProfile,
            activeProfileId = customProfile.id,
            defaultProfileId = customProfile.id,
            packWeightPresetsKg = listOf(10.0, 16.0, 22.0, 30.0),
            nightMode = NightModePreference.RED_NIGHT_VISION,
            mapType = MapTypePreference.TOPOGRAPHIC,
            updatedAtEpochMillis = 1_760_000_123_000L,
        )
        val userSettings = UserSettings(
            bodyWeightKg = 86.5,
            packWeightPresetsKg = listOf(10.0, 16.0, 22.0, 30.0),
            targetPaceSecPerMile = 870.0,
            caloriePreference = CalorieCalculationPreference.PANDOLF,
            csvExportThinningIntervalSec = 5,
            healthConnectSyncEnabled = false,
        )

        val json = FullBackupExporterImporter.exportToJson(
            workouts = workouts,
            profileState = profileState,
            userSettings = userSettings,
            exportedAtEpochMillis = 1_760_000_555_000L,
        )

        assertTrue(json.contains("\"schemaVersion\": ${FullBackupExporterImporter.CURRENT_SCHEMA_VERSION}"))
        assertTrue(json.contains("Dustin Alpine"))

        val restored = FullBackupExporterImporter.importFromJson(json)
        assertEquals(FullBackupExporterImporter.CURRENT_SCHEMA_VERSION, restored.schemaVersion)
        assertEquals(1_760_000_555_000L, restored.exportedAtEpochMillis)
        assertEquals(workouts.size, restored.workouts.size)

        // Verify both HR and no-HR workouts survive losslessly
        val restoredWithHr = restored.workouts.filter { it.avgHeartRate > 0 }
        val restoredWithoutHr = restored.workouts.filter { it.avgHeartRate == 0 }
        assertEquals(TestRuckDataGenerator.SAMPLE_WITH_HR_COUNT, restoredWithHr.size)
        assertEquals(TestRuckDataGenerator.SAMPLE_WITHOUT_HR_COUNT, restoredWithoutHr.size)

        workouts.zip(restored.workouts).forEach { (orig, imported) ->
            assertEquals(orig.id, imported.id)
            assertEquals(orig.terrain, imported.terrain)
            assertEquals(orig.distanceMeters, imported.distanceMeters, 1e-6)
            assertEquals(orig.caloriesPandolf, imported.caloriesPandolf, 1e-6)
            assertEquals(orig.caloriesHeartRate, imported.caloriesHeartRate, 1e-6)
            assertEquals(orig.avgHeartRate, imported.avgHeartRate)
            assertEquals(orig.estimatedVo2Max, imported.estimatedVo2Max, 1e-6)
            assertEquals(orig.samples.size, imported.samples.size)
            assertEquals(orig.splits.size, imported.splits.size)
        }

        // Verify profiles & preferences survive losslessly
        val restoredProfiles = restored.profileState
        assertNotNull(restoredProfiles)
        assertEquals(4, restoredProfiles!!.profiles.size)
        assertEquals("Dustin Alpine", restoredProfiles.activeProfile.name)
        assertEquals(86.5, restoredProfiles.activeProfile.userBodyWeightKg, 0.01)
        assertEquals(183.0, restoredProfiles.activeProfile.userHeightCm, 0.01)
        assertEquals(listOf(10.0, 16.0, 22.0, 30.0), restoredProfiles.packWeightPresetsKg)
        assertEquals(NightModePreference.RED_NIGHT_VISION, restoredProfiles.nightMode)
        assertEquals(MapTypePreference.TOPOGRAPHIC, restoredProfiles.mapType)

        // Verify settings survive
        val restoredSettings = restored.userSettings
        assertNotNull(restoredSettings)
        assertEquals(870.0, restoredSettings!!.targetPaceSecPerMile, 0.01)
        assertEquals(CalorieCalculationPreference.PANDOLF, restoredSettings.caloriePreference)
        assertEquals(5, restoredSettings.csvExportThinningIntervalSec)
        assertEquals(false, restoredSettings.healthConnectSyncEnabled)
    }

    @Test
    fun importRejectsInvalidOrEmptyBackups() {
        val badInputs = listOf(
            "",
            "   ",
            "not valid json",
            """{"hello": "world"}""",
            """{"schemaVersion": 0, "workouts": []}""",
        )
        badInputs.forEach { bad ->
            try {
                FullBackupExporterImporter.importFromJson(bad)
                fail("Expected IllegalArgumentException for input: '$bad'")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
    }

    @Test
    fun defaultBackupFileNameMatchesExpectedPattern() {
        val fileName = FullBackupExporterImporter.defaultBackupFileName(1_760_000_000_000L)
        assertTrue(
            "Unexpected backup filename format: $fileName",
            Regex("""^der_fuchs_backup_\d{8}_\d{6}\.json$""").matches(fileName),
        )
    }
}
