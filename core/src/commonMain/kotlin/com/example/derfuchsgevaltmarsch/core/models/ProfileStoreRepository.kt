package com.example.derfuchsgevaltmarsch.core.models

import com.example.derfuchsgevaltmarsch.core.platform.CoreJson
import com.example.derfuchsgevaltmarsch.core.platform.KeyValueStore
import com.example.derfuchsgevaltmarsch.core.platform.currentTimeMillis
import com.example.derfuchsgevaltmarsch.core.platform.randomUuidString

/**
 * Cross-platform profile & preferences repository shared across Android, Wear OS, iOS, and watchOS.
 *
 * Backed by [KeyValueStore] (`SharedPreferences` on Android, `NSUserDefaults` on Apple platforms).
 * When the app/watch starts, [loadInitialState] activates whichever profile is marked as default.
 */
open class ProfileStoreRepository(
    private val store: KeyValueStore,
) {
    fun loadState(): ProfileStoreState {
        val json = store.getString(KEY_PROFILES_JSON) ?: return ProfileStoreState.defaultState()
        return try {
            CoreJson.compact.decodeFromString(ProfileStoreState.serializer(), json).normalized()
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
        store.putString(KEY_PROFILES_JSON, toJson(normalized))
        return normalized
    }

    fun selectProfile(profileId: String): ProfileStoreState {
        val current = loadState()
        if (current.profiles.none { it.id == profileId }) return current
        return saveState(
            current.copy(
                activeProfileId = profileId,
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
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
                            restingHeartRateUpdatedAtEpochMillis ?: currentTimeMillis()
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
                updatedAtEpochMillis = currentTimeMillis(),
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
            id = "custom_${randomUuidString().take(8)}",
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
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun resetPackWeightPresets(): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                packWeightPresetsKg = ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG,
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun updateNightMode(nightMode: NightModePreference): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                nightMode = nightMode,
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun updateMapType(mapType: MapTypePreference): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                mapType = mapType,
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun updatePaceDriftVibrationEnabled(enabled: Boolean): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                disablePaceDriftVibration = !enabled,
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun updateAutoPauseEnabled(enabled: Boolean): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                disableAutoPause = !enabled,
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun updateDemTerrainSlopeEnabled(enabled: Boolean): ProfileStoreState {
        val current = loadState()
        return saveState(
            current.copy(
                disableDemTerrainSlope = !enabled,
                updatedAtEpochMillis = currentTimeMillis(),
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
                updatedAtEpochMillis = currentTimeMillis(),
            ),
        )
    }

    fun acceptLegalAgreement(
        version: Int = LegalDocuments.CURRENT_AGREEMENT_VERSION,
    ): ProfileStoreState {
        val current = loadState()
        val now = currentTimeMillis()
        val nextVersion = maxOf(current.legalAgreementAcceptedVersion, version.coerceAtLeast(1))
        val acceptedAt = if (nextVersion > current.legalAgreementAcceptedVersion || current.legalAgreementAcceptedAtEpochMillis <= 0L) {
            now
        } else {
            current.legalAgreementAcceptedAtEpochMillis
        }
        return saveState(
            current.copy(
                legalAgreementAcceptedVersion = nextVersion,
                legalAgreementAcceptedAtEpochMillis = acceptedAt,
                updatedAtEpochMillis = now,
            ),
        )
    }

    fun toJson(state: ProfileStoreState): String =
        CoreJson.compact.encodeToString(ProfileStoreState.serializer(), state.normalized())

    fun applySyncedJson(json: String): ProfileStoreState? {
        return try {
            val incoming = CoreJson.compact
                .decodeFromString(ProfileStoreState.serializer(), json)
                .normalized()
            val local = loadState()
            val mergedLegalVersion = maxOf(
                local.legalAgreementAcceptedVersion,
                incoming.legalAgreementAcceptedVersion,
            )
            val mergedLegalAcceptedAt = when {
                incoming.legalAgreementAcceptedVersion > local.legalAgreementAcceptedVersion ->
                    incoming.legalAgreementAcceptedAtEpochMillis
                local.legalAgreementAcceptedVersion > incoming.legalAgreementAcceptedVersion ->
                    local.legalAgreementAcceptedAtEpochMillis
                else -> maxOf(
                    local.legalAgreementAcceptedAtEpochMillis,
                    incoming.legalAgreementAcceptedAtEpochMillis,
                )
            }
            if (incoming.updatedAtEpochMillis >= local.updatedAtEpochMillis) {
                saveState(
                    incoming.copy(
                        legalAgreementAcceptedVersion = mergedLegalVersion,
                        legalAgreementAcceptedAtEpochMillis = mergedLegalAcceptedAt,
                    ),
                )
            } else if (mergedLegalVersion > local.legalAgreementAcceptedVersion) {
                saveState(
                    local.copy(
                        legalAgreementAcceptedVersion = mergedLegalVersion,
                        legalAgreementAcceptedAtEpochMillis = mergedLegalAcceptedAt,
                    ),
                )
            } else {
                local
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val KEY_PROFILES_JSON = "profiles_state_json"
    }
}
