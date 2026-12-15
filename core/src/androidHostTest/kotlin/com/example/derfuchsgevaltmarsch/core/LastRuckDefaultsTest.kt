package com.example.derfuchsgevaltmarsch.core

import com.example.derfuchsgevaltmarsch.core.models.LastRuckDefaults
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class LastRuckDefaultsTest {

    private val gson = Gson()

    @Test
    fun lastRuckDefaults_persistsThroughProfileStoreJsonRoundTrip() {
        val state = ProfileStoreState.defaultState().copy(
            lastRuckDefaults = LastRuckDefaults(
                packWeightKg = 22.5,
                targetPaceSecPerMile = 840.0,
                terrain = TerrainType.LIGHT_BRUSH,
            ),
        )

        val json = gson.toJson(state)
        val restored = gson.fromJson(json, ProfileStoreState::class.java).normalized()

        assertEquals(22.5, restored.lastRuckDefaults.packWeightKg, 1e-6)
        assertEquals(840.0, restored.lastRuckDefaults.targetPaceSecPerMile, 1e-6)
        assertEquals(TerrainType.LIGHT_BRUSH, restored.lastRuckDefaults.terrain)
    }

    @Test
    fun legacyProfileStoreJsonWithoutLastRuckDefaults_normalizesSafely() {
        val legacyJson = """
            {
              "profiles": [],
              "activeProfileId": "imperial",
              "defaultProfileId": "imperial"
            }
        """.trimIndent()

        val restored = gson.fromJson(legacyJson, ProfileStoreState::class.java).normalized()
        assertEquals(LastRuckDefaults.DEFAULT_PACK_WEIGHT_KG, restored.lastRuckDefaults.packWeightKg, 1e-6)
        assertEquals(LastRuckDefaults.DEFAULT_TARGET_PACE_SEC_PER_MILE, restored.lastRuckDefaults.targetPaceSecPerMile, 1e-6)
        assertEquals(TerrainType.DEFAULT, restored.lastRuckDefaults.terrain)
    }

    @Test
    fun lastRuckDefaults_clampsOutOfBoundsValues() {
        val normalized = LastRuckDefaults(
            packWeightKg = -5.0,
            targetPaceSecPerMile = 99999.0,
            terrain = TerrainType.SAND,
        ).normalized()

        assertEquals(LastRuckDefaults.DEFAULT_PACK_WEIGHT_KG, normalized.packWeightKg, 1e-6)
        assertEquals(3600.0, normalized.targetPaceSecPerMile, 1e-6)
        assertEquals(TerrainType.SAND, normalized.terrain)
    }
}
