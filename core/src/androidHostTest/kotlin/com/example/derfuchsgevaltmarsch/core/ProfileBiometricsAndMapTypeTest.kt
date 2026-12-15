package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.ElevationUnit
import com.example.derfuchsgevaltmarsch.core.models.MapTypePreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBiometricsAndMapTypeTest {

    @Test
    fun `formatHeight formats centimeters and feet-inches accurately`() {
        assertEquals("178 cm", UnitFormatter.formatHeight(178.0, ElevationUnit.METERS))
        assertEquals("5'10\"", UnitFormatter.formatHeight(177.8, ElevationUnit.FEET))
        assertEquals("6'0\"", UnitFormatter.formatHeight(182.88, ElevationUnit.FEET))
    }

    @Test
    fun `height conversions round-trip cleanly`() {
        val cm = UnitFormatter.feetInchesToCm(5, 11)
        assertEquals(180.34, cm, 0.05)

        val (ft, inches) = UnitFormatter.cmToFeetAndInches(cm)
        assertEquals(5, ft)
        assertEquals(11, inches)

        val totalInches = UnitFormatter.cmToTotalInches(cm)
        assertEquals(71.0, totalInches, 0.05)
        assertEquals(cm, UnitFormatter.inchesToCm(totalInches), 0.05)
    }

    @Test
    fun `MapTypePreference cycles and parses defensively`() {
        assertEquals(MapTypePreference.TOPOGRAPHIC, MapTypePreference.SATELLITE.next())
        assertEquals(MapTypePreference.SATELLITE, MapTypePreference.TOPOGRAPHIC.next())

        assertEquals(MapTypePreference.TOPOGRAPHIC, MapTypePreference.fromNameOrDefault("TOPOGRAPHIC"))
        assertEquals(MapTypePreference.SATELLITE, MapTypePreference.fromNameOrDefault("SATELLITE"))
        assertEquals(MapTypePreference.SATELLITE, MapTypePreference.fromNameOrDefault("UNKNOWN"))
        assertEquals(MapTypePreference.SATELLITE, MapTypePreference.fromNameOrDefault(null))
    }

    @Test
    fun `SettingsProfile normalized clamps out-of-range biometrics and restores defaults on invalid values`() {
        val zeroed = SettingsProfile(
            id = "test_zero",
            name = "Legacy",
            units = UnitPreferences(),
            userBodyWeightKg = 0.0,
            userHeightCm = 0.0,
        ).normalized()
        assertEquals(SettingsProfile.DEFAULT_USER_BODY_WEIGHT_KG, zeroed.userBodyWeightKg, 0.001)
        assertEquals(SettingsProfile.DEFAULT_USER_HEIGHT_CM, zeroed.userHeightCm, 0.001)

        val extreme = SettingsProfile(
            id = "test_extreme",
            name = "Extreme",
            units = UnitPreferences(),
            userBodyWeightKg = 500.0,
            userHeightCm = 400.0,
        ).normalized()
        assertEquals(SettingsProfile.MAX_USER_BODY_WEIGHT_KG, extreme.userBodyWeightKg, 0.001)
        assertEquals(SettingsProfile.MAX_USER_HEIGHT_CM, extreme.userHeightCm, 0.001)
    }

    @Test
    fun `legacy synced JSON without biometrics or mapType normalizes safely`() {
        val legacyJson = """
            {
              "profiles": [
                {
                  "id": "us_imperial",
                  "name": "US Imperial",
                  "units": {
                    "distanceUnit": "MILES",
                    "paceUnit": "MIN_PER_MILE",
                    "weightUnit": "POUNDS",
                    "elevationUnit": "FEET",
                    "energyUnit": "KCAL",
                    "fluidUnit": "FLUID_OUNCES"
                  },
                  "isBuiltIn": true
                }
              ],
              "activeProfileId": "us_imperial",
              "defaultProfileId": "us_imperial",
              "updatedAtEpochMillis": 123456789
            }
        """.trimIndent()

        val deserialized = Gson().fromJson(legacyJson, ProfileStoreState::class.java).normalized()
        assertEquals(MapTypePreference.SATELLITE, deserialized.mapType)
        assertEquals(SettingsProfile.DEFAULT_USER_BODY_WEIGHT_KG, deserialized.activeProfile.userBodyWeightKg, 0.001)
        assertEquals(SettingsProfile.DEFAULT_USER_HEIGHT_CM, deserialized.activeProfile.userHeightCm, 0.001)
    }

    @Test
    fun `custom profile with biometrics and topographic map serializes for Wear sync`() {
        val customProfile = SettingsProfile(
            id = "custom_fox",
            name = "Dustin Trail",
            units = UnitPreferences.Metric,
            userBodyWeightKg = 84.5,
            userHeightCm = 183.0,
            isBuiltIn = false,
        )
        val state = ProfileStoreState(
            profiles = ProfileStoreState.defaultState().profiles + customProfile,
            activeProfileId = customProfile.id,
            defaultProfileId = customProfile.id,
            mapType = MapTypePreference.TOPOGRAPHIC,
            updatedAtEpochMillis = 999999L,
        )

        val gson = Gson()
        val roundTripped = gson.fromJson(gson.toJson(state), ProfileStoreState::class.java).normalized()

        assertEquals(MapTypePreference.TOPOGRAPHIC, roundTripped.mapType)
        assertEquals("Dustin Trail", roundTripped.activeProfile.name)
        assertEquals(84.5, roundTripped.activeProfile.userBodyWeightKg, 0.001)
        assertEquals(183.0, roundTripped.activeProfile.userHeightCm, 0.001)
        assertTrue(roundTripped.profiles.any { it.id == "custom_fox" })
    }
}
