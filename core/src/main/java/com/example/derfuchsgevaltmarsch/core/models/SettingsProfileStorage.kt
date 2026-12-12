package com.example.derfuchsgevaltmarsch.core.models

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.google.gson.Gson
import java.util.UUID

/**
 * Shared local persistence for selectable unit profiles across both :app and :wear.
 *
 * When the app/watch starts, [loadInitialState] activates whichever profile is marked as default.
 * All mutations return the updated [ProfileStoreState] and persist it immediately.
 */
class SettingsProfileStorage(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun loadState(): ProfileStoreState {
        val json = prefs.getString(KEY_PROFILES_JSON, null) ?: return ProfileStoreState.defaultState()
        return try {
            val parsed = gson.fromJson(json, ProfileStoreState::class.java)
            parsed?.normalized() ?: ProfileStoreState.defaultState()
        } catch (_: Exception) {
            ProfileStoreState.defaultState()
        }
    }

    /**
     * Loads persisted profiles and activates [ProfileStoreState.defaultProfileId] for startup.
     */
    fun loadInitialState(): ProfileStoreState {
        val stored = loadState()
        val startupState = stored.copy(activeProfileId = stored.defaultProfileId).normalized()
        if (startupState.activeProfileId != stored.activeProfileId) {
            saveState(startupState)
        }
        return startupState
    }

    fun saveState(state: ProfileStoreState): ProfileStoreState {
        val normalized = state.normalized()
        prefs.edit { putString(KEY_PROFILES_JSON, gson.toJson(normalized)) }
        return normalized
    }

    fun selectProfile(profileId: String): ProfileStoreState {
        val current = loadState()
        if (current.profiles.none { it.id == profileId }) return current
        return saveState(
            current.copy(
                activeProfileId = profileId,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun setDefaultProfile(profileId: String): ProfileStoreState {
        val current = loadState()
        if (current.profiles.none { it.id == profileId }) return current
        return saveState(
            current.copy(
                activeProfileId = profileId,
                defaultProfileId = profileId,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateProfileUnits(
        profileId: String,
        transform: (UnitPreferences) -> UnitPreferences,
    ): ProfileStoreState {
        val current = loadState()
        val updatedList = current.profiles.map { profile ->
            if (profile.id == profileId) {
                profile.copy(units = transform(profile.units))
            } else {
                profile
            }
        }
        return saveState(
            current.copy(
                profiles = updatedList,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun renameProfile(profileId: String, newName: String): ProfileStoreState {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return loadState()
        val current = loadState()
        val updatedList = current.profiles.map { profile ->
            if (profile.id == profileId) profile.copy(name = trimmed) else profile
        }
        return saveState(
            current.copy(
                profiles = updatedList,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateProfileBiometrics(
        profileId: String,
        bodyWeightKg: Double? = null,
        heightCm: Double? = null,
        updateBirthDate: Boolean = false,
        birthDateIso: String? = null,
        gender: ProfileGender? = null,
        useCorrectedMet: Boolean? = null,
        updateBodyComposition: Boolean = false,
        bodyFatPercent: Double? = null,
        muscleMassPercent: Double? = null,
        updateRestingHeartRate: Boolean = false,
        restingHeartRateBpm: Int? = null,
        restingHeartRateUpdatedAtEpochMillis: Long? = null,
    ): ProfileStoreState {
        val current = loadState()
        val updatedList = current.profiles.map { profile ->
            if (profile.id == profileId) {
                profile.copy(
                    userBodyWeightKg = bodyWeightKg ?: profile.userBodyWeightKg,
                    userHeightCm = heightCm ?: profile.userHeightCm,
                    birthDateIso = if (updateBirthDate) {
                        BirthDateUtils.normalizeIsoDate(birthDateIso)
                    } else {
                        profile.birthDateIso
                    },
                    gender = gender ?: profile.gender,
                    useCorrectedMet = useCorrectedMet ?: profile.useCorrectedMet,
                    bodyFatPercent = if (updateBodyComposition) {
                        bodyFatPercent ?: profile.bodyFatPercent
                    } else {
                        profile.bodyFatPercent
                    },
                    muscleMassPercent = if (updateBodyComposition) {
                        muscleMassPercent ?: profile.muscleMassPercent
                    } else {
                        profile.muscleMassPercent
                    },
                    restingHeartRateBpm = if (updateRestingHeartRate) {
                        restingHeartRateBpm
                    } else {
                        profile.restingHeartRateBpm
                    },
                    restingHeartRateUpdatedAtEpochMillis = if (updateRestingHeartRate) {
                        if (restingHeartRateBpm != null) {
                            restingHeartRateUpdatedAtEpochMillis ?: System.currentTimeMillis()
                        } else {
                            null
                        }
                    } else {
                        profile.restingHeartRateUpdatedAtEpochMillis
                    },
                ).normalized()
            } else {
                profile
            }
        }
        return saveState(
            current.copy(
                profiles = updatedList,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun createProfile(
        name: String,
        units: UnitPreferences,
        setAsDefault: Boolean = false,
        userBodyWeightKg: Double = SettingsProfile.DEFAULT_USER_BODY_WEIGHT_KG,
        userHeightCm: Double = SettingsProfile.DEFAULT_USER_HEIGHT_CM,
        birthDateIso: String? = null,
        gender: ProfileGender = ProfileGender.UNSPECIFIED,
        useCorrectedMet: Boolean = false,
        bodyFatPercent: Double? = null,
        muscleMassPercent: Double? = null,
        restingHeartRateBpm: Int? = null,
        restingHeartRateUpdatedAtEpochMillis: Long? = null,
    ): ProfileStoreState {
        val current = loadState()
        val trimmed = name.trim().ifEmpty { "Custom ${current.profiles.size + 1}" }
        val newProfile = SettingsProfile(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            units = units,
            userBodyWeightKg = userBodyWeightKg,
            userHeightCm = userHeightCm,
            birthDateIso = BirthDateUtils.normalizeIsoDate(birthDateIso),
            gender = gender,
            useCorrectedMet = useCorrectedMet,
            bodyFatPercent = bodyFatPercent,
            muscleMassPercent = muscleMassPercent,
            restingHeartRateBpm = restingHeartRateBpm,
            restingHeartRateUpdatedAtEpochMillis = restingHeartRateUpdatedAtEpochMillis,
            isBuiltIn = false,
        ).normalized()
        val nextDefaultId = if (setAsDefault) newProfile.id else current.defaultProfileId
        return saveState(
            current.copy(
                profiles = current.profiles + newProfile,
                activeProfileId = newProfile.id,
                defaultProfileId = nextDefaultId,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun deleteProfile(profileId: String): ProfileStoreState {
        val current = loadState()
        val target = current.profiles.find { it.id == profileId } ?: return current
        if (target.isBuiltIn || current.profiles.size <= 1) return current
        val remaining = current.profiles.filterNot { it.id == profileId }
        val nextDefaultId = if (current.defaultProfileId == profileId) remaining.first().id else current.defaultProfileId
        val nextActiveId = if (current.activeProfileId == profileId) nextDefaultId else current.activeProfileId
        return saveState(
            current.copy(
                profiles = remaining,
                activeProfileId = nextActiveId,
                defaultProfileId = nextDefaultId,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updatePackWeightPreset(index: Int, weightKg: Double): ProfileStoreState {
        if (index !in 0 until ProfileStoreState.PRESET_COUNT || weightKg <= 0.0) return loadState()
        val current = loadState()
        val updated = current.packWeightPresetsKg.toMutableList()
        updated[index] = weightKg
        return saveState(
            current.copy(
                packWeightPresetsKg = updated,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun resetPackWeightPresets(): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                packWeightPresetsKg = ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateNightMode(nightMode: NightModePreference): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                nightMode = nightMode,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateMapType(mapType: MapTypePreference): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                mapType = mapType,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updatePaceDriftVibrationEnabled(enabled: Boolean): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                disablePaceDriftVibration = !enabled,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateAutoPauseEnabled(enabled: Boolean): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                disableAutoPause = !enabled,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun updateLastRuckDefaults(
        packWeightKg: Double,
        targetPaceSecPerMile: Double,
        terrain: TerrainType,
    ): ProfileStoreState {
        val current = loadState()
        val updatedDefaults = LastRuckDefaults(
            packWeightKg = packWeightKg,
            targetPaceSecPerMile = targetPaceSecPerMile,
            terrain = terrain,
        ).normalized()
        return saveState(
            current.copy(
                lastRuckDefaults = updatedDefaults,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun toJson(state: ProfileStoreState): String = gson.toJson(state.normalized())

    fun applySyncedJson(json: String): ProfileStoreState? {
        return try {
            val incoming = gson.fromJson(json, ProfileStoreState::class.java)?.normalized() ?: return null
            val local = loadState()
            if (incoming.updatedAtEpochMillis >= local.updatedAtEpochMillis) {
                saveState(incoming)
            } else {
                local
            }
        } catch (_: Exception) {
            null
        }
    }

    fun registerChangeListener(onChanged: (ProfileStoreState) -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_PROFILES_JSON) {
                onChanged(loadState())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val DATA_LAYER_PATH = "/ruck_settings_profiles_sync"
        const val DATA_KEY_PROFILES_JSON = "profiles_json"
        const val DATA_KEY_SYNC_TIMESTAMP = "sync_timestamp"
        private const val PREFS_NAME = "ruck_settings_profiles_prefs"
        private const val KEY_PROFILES_JSON = "profiles_state_json"
    }
}
