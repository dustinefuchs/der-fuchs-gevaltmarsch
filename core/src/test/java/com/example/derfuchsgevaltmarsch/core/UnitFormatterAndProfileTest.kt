package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.calculations.UnitFormatter
import com.example.derfuchsgevaltmarsch.core.models.DistanceUnit
import com.example.derfuchsgevaltmarsch.core.models.ElevationUnit
import com.example.derfuchsgevaltmarsch.core.models.EnergyUnit
import com.example.derfuchsgevaltmarsch.core.models.FluidUnit
import com.example.derfuchsgevaltmarsch.core.models.PaceUnit
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfile
import com.example.derfuchsgevaltmarsch.core.models.UnitPreferences
import com.example.derfuchsgevaltmarsch.core.models.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitFormatterAndProfileTest {

    @Test
    fun distanceConversionsAndFormatting() {
        val oneMileMeters = 1609.344
        assertEquals("1.00 mi", UnitFormatter.formatDistance(oneMileMeters, DistanceUnit.MILES))
        assertEquals("1.61 km", UnitFormatter.formatDistance(oneMileMeters, DistanceUnit.KILOMETERS))
        assertEquals("1609 m", UnitFormatter.formatDistance(oneMileMeters, DistanceUnit.METERS))
        assertEquals("1760 yd", UnitFormatter.formatDistance(oneMileMeters, DistanceUnit.YARDS))
    }

    @Test
    fun paceConversionsRoundTrip() {
        val canonicalSecPerMile = 900.0 // 15:00/mi
        assertEquals("15:00/mi", UnitFormatter.formatPace(canonicalSecPerMile, PaceUnit.MIN_PER_MILE))
        val kmSec = UnitFormatter.convertPaceSec(canonicalSecPerMile, PaceUnit.MIN_PER_KM)
        assertEquals(559.23, kmSec, 0.5)
        assertEquals("9:19/km", UnitFormatter.formatPace(canonicalSecPerMile, PaceUnit.MIN_PER_KM))

        val roundTrip = UnitFormatter.paceSecToCanonicalSecPerMile(kmSec, PaceUnit.MIN_PER_KM)
        assertEquals(canonicalSecPerMile, roundTrip, 0.01)
    }

    @Test
    fun weightElevationEnergyFluidConversions() {
        assertEquals("20 kg", UnitFormatter.formatWeight(20.0, WeightUnit.KILOGRAMS))
        assertEquals("44 lb", UnitFormatter.formatWeight(20.0, WeightUnit.POUNDS))
        assertEquals(20.0, UnitFormatter.weightToKg(44.09245, WeightUnit.POUNDS), 0.05)

        assertEquals("100 m", UnitFormatter.formatElevation(100.0, ElevationUnit.METERS))
        assertEquals("328 ft", UnitFormatter.formatElevation(100.0, ElevationUnit.FEET))

        assertEquals("500 kcal", UnitFormatter.formatEnergy(500.0, EnergyUnit.KILOCALORIES))
        assertEquals("2092 kJ", UnitFormatter.formatEnergy(500.0, EnergyUnit.KILOJOULES))

        assertEquals("1000 ml", UnitFormatter.formatFluid(1000.0, FluidUnit.MILLILITERS))
        assertEquals("1.00 L", UnitFormatter.formatFluid(1000.0, FluidUnit.LITERS))
        assertEquals("33.8 fl oz", UnitFormatter.formatFluid(1000.0, FluidUnit.FLUID_OUNCES))
    }

    @Test
    fun profileStoreStateNormalizesFallbackIds() {
        val defaultState = ProfileStoreState.defaultState()
        assertEquals(3, defaultState.profiles.size)
        assertEquals(ProfileStoreState.PROFILE_ID_HYBRID, defaultState.defaultProfileId)

        val broken = ProfileStoreState(
            profiles = listOf(SettingsProfile(id = "custom_1", name = "Trail", units = UnitPreferences.Metric)),
            activeProfileId = "missing",
            defaultProfileId = "also_missing",
        ).normalized()
        assertEquals("custom_1", broken.defaultProfileId)
        assertEquals("custom_1", broken.activeProfileId)
    }

    @Test
    fun unitEnumCyclingCoversAllEntries() {
        var d = DistanceUnit.MILES
        repeat(DistanceUnit.entries.size) { d = d.next() }
        assertEquals(DistanceUnit.MILES, d)

        var f = FluidUnit.MILLILITERS
        repeat(FluidUnit.entries.size) { f = f.next() }
        assertEquals(FluidUnit.MILLILITERS, f)

        assertTrue(UnitPreferences.Imperial.summary().contains("fl oz"))
        assertTrue(UnitPreferences.Metric.summary().contains("km"))
    }

    @Test
    fun legacyJsonWithoutPackWeightPresetsNormalizesSafely() {
        val legacyJson = """
            {
              "profiles": [{"id": "metric", "name": "Metric (SI)", "units": {}, "isBuiltIn": true}],
              "activeProfileId": "metric",
              "defaultProfileId": "metric",
              "updatedAtEpochMillis": 100
            }
        """.trimIndent()
        val parsed = com.google.gson.Gson().fromJson(legacyJson, ProfileStoreState::class.java).normalized()
        assertEquals(ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG, parsed.packWeightPresetsKg)

        val partial = parsed.copy(packWeightPresetsKg = listOf(10.0, -5.0)).normalized()
        assertEquals(listOf(10.0, 14.0, 20.0, 25.0), partial.packWeightPresetsKg)
    }
}
