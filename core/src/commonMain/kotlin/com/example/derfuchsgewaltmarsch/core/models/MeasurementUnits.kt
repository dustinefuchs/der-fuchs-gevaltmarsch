package com.example.derfuchsgewaltmarsch.core.models

import com.example.derfuchsgewaltmarsch.core.platform.currentTimeMillis
import com.example.derfuchsgewaltmarsch.core.platform.localDateComponents
import com.example.derfuchsgewaltmarsch.core.platform.padZero
import com.example.derfuchsgewaltmarsch.core.platform.randomUuidString
import kotlinx.serialization.Serializable

@Serializable
enum class DistanceUnit(val shortLabel: String, val displayName: String) {
    MILES("mi", "Miles"),
    KILOMETERS("km", "Kilometers"),
    METERS("m", "Meters"),
    YARDS("yd", "Yards");

    fun next(): DistanceUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class PaceUnit(val shortLabel: String, val displayName: String) {
    MIN_PER_MILE("/mi", "min/mi"),
    MIN_PER_KM("/km", "min/km");

    fun next(): PaceUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class WeightUnit(val shortLabel: String, val displayName: String) {
    KILOGRAMS("kg", "Kilograms"),
    POUNDS("lb", "Pounds");

    fun next(): WeightUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class ElevationUnit(val shortLabel: String, val displayName: String) {
    METERS("m", "Meters"),
    FEET("ft", "Feet");

    fun next(): ElevationUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class EnergyUnit(val shortLabel: String, val displayName: String) {
    KILOCALORIES("kcal", "kcal"),
    KILOJOULES("kJ", "kJ");

    fun next(): EnergyUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class FluidUnit(val shortLabel: String, val displayName: String) {
    MILLILITERS("ml", "Milliliters"),
    LITERS("L", "Liters"),
    FLUID_OUNCES("fl oz", "Fluid oz");

    fun next(): FluidUnit {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

@Serializable
enum class NightModePreference(val shortLabel: String, val displayName: String) {
    SYSTEM("System", "System Default"),
    LIGHT("Light", "Light Mode"),
    DARK("Dark", "Dark Mode"),
    RED_NIGHT_VISION("Red NV", "Red Night Vision");

    fun next(): NightModePreference {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    companion object {
        fun fromNameOrDefault(name: String?): NightModePreference {
            if (name.isNullOrBlank()) return SYSTEM
            return entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: SYSTEM
        }
    }
}

@Serializable
enum class MapTypePreference(val shortLabel: String, val displayName: String) {
    SATELLITE("Satellite", "Satellite Map"),
    TOPOGRAPHIC("Topo", "Topographic Map");

    fun next(): MapTypePreference {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }

    companion object {
        fun fromNameOrDefault(name: String?): MapTypePreference {
            if (name.isNullOrBlank()) return SATELLITE
            return entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: SATELLITE
        }
    }
}

@Serializable
data class UnitPreferences(
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val paceUnit: PaceUnit = PaceUnit.MIN_PER_MILE,
    val weightUnit: WeightUnit = WeightUnit.KILOGRAMS,
    val elevationUnit: ElevationUnit = ElevationUnit.METERS,
    val energyUnit: EnergyUnit = EnergyUnit.KILOCALORIES,
    val fluidUnit: FluidUnit = FluidUnit.MILLILITERS,
) {
    fun summary(): String =
        "${distanceUnit.shortLabel} • ${paceUnit.shortLabel} • ${weightUnit.shortLabel} • ${elevationUnit.shortLabel} • ${energyUnit.shortLabel} • ${fluidUnit.shortLabel}"

    companion object {
        val Imperial = UnitPreferences(
            distanceUnit = DistanceUnit.MILES,
            paceUnit = PaceUnit.MIN_PER_MILE,
            weightUnit = WeightUnit.POUNDS,
            elevationUnit = ElevationUnit.FEET,
            energyUnit = EnergyUnit.KILOCALORIES,
            fluidUnit = FluidUnit.FLUID_OUNCES,
        )

        val Metric = UnitPreferences(
            distanceUnit = DistanceUnit.KILOMETERS,
            paceUnit = PaceUnit.MIN_PER_KM,
            weightUnit = WeightUnit.KILOGRAMS,
            elevationUnit = ElevationUnit.METERS,
            energyUnit = EnergyUnit.KILOCALORIES,
            fluidUnit = FluidUnit.MILLILITERS,
        )

        val RuckHybrid = UnitPreferences(
            distanceUnit = DistanceUnit.MILES,
            paceUnit = PaceUnit.MIN_PER_MILE,
            weightUnit = WeightUnit.KILOGRAMS,
            elevationUnit = ElevationUnit.METERS,
            energyUnit = EnergyUnit.KILOCALORIES,
            fluidUnit = FluidUnit.MILLILITERS,
        )
    }
}

/**
 * Pure JVM helpers for validating, formatting, and computing exact age from an optional
 * canonical ISO-8601 birth date (`YYYY-MM-DD`).
 */
object BirthDateUtils {

    const val MIN_YEAR = 1900
    const val MIN_AGE_YEARS = 10
    const val MAX_AGE_YEARS = 115

    /**
     * Parses a strict `YYYY-MM-DD` date string into `(year, month 1..12, day 1..31)`.
     * Returns `null` if blank, malformed, or not a real calendar date (including leap years).
     */
    fun parseIsoDate(iso: String?): Triple<Int, Int, Int>? {
        if (iso.isNullOrBlank()) return null
        val trimmed = iso.trim()
        val parts = trimmed.split("-")
        if (parts.size != 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val day = parts[2].toIntOrNull() ?: return null
        if (year < MIN_YEAR || month !in 1..12) return null
        val maxDay = daysInMonth(year, month)
        if (day !in 1..maxDay) return null
        return Triple(year, month, day)
    }

    private val SHORT_MONTHS_US = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    fun formatIsoDate(year: Int, month: Int, day: Int): String =
        "${padZero(year, 4)}-${padZero(month, 2)}-${padZero(day, 2)}"

    fun normalizeIsoDate(iso: String?): String? {
        val (y, m, d) = parseIsoDate(iso) ?: return null
        return formatIsoDate(y, m, d)
    }

    /**
     * Computes completed whole years of age on [referenceEpochMillis], or `null` if [birthDateIso]
     * is unset, malformed, in the future, or outside realistic human bounds ([MIN_AGE_YEARS]..[MAX_AGE_YEARS]).
     */
    fun calculateAgeYears(
        birthDateIso: String?,
        referenceEpochMillis: Long = currentTimeMillis(),
    ): Int? {
        val (birthYear, birthMonth, birthDay) = parseIsoDate(birthDateIso) ?: return null
        val (refYear, refMonth, refDay) = localDateComponents(referenceEpochMillis)

        var age = refYear - birthYear
        if (refMonth < birthMonth || (refMonth == birthMonth && refDay < birthDay)) {
            age -= 1
        }
        return age.takeIf { it in MIN_AGE_YEARS..MAX_AGE_YEARS }
    }

    /**
     * Formats `YYYY-MM-DD` into a human-friendly display date (e.g. `Jun 15, 1988`), or `"Not set"`.
     */
    fun formatDisplayDate(birthDateIso: String?): String {
        val (year, month, day) = parseIsoDate(birthDateIso) ?: return "Not set"
        val monthName = SHORT_MONTHS_US.getOrNull(month - 1) ?: month.toString()
        return "$monthName $day, $year"
    }

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
        else -> 30
    }
}

/**
 * Optional gender selection stored per profile for physiological energy, VO2 max norms,
 * and Byrne / Müller / Mifflin-St Jeor Corrected MET calibration.
 */
@Serializable
enum class ProfileGender(val displayName: String, val shortLabel: String) {
    UNSPECIFIED("Not Set", "Not Set"),
    MALE("Male", "Male"),
    FEMALE("Female", "Female"),
    OTHER("Other", "Other"),
}

@Serializable
data class SettingsProfile(
    val id: String = randomUuidString(),
    val name: String,
    val units: UnitPreferences = UnitPreferences(),
    val userBodyWeightKg: Double = DEFAULT_USER_BODY_WEIGHT_KG,
    val userHeightCm: Double = DEFAULT_USER_HEIGHT_CM,
    val birthDateIso: String? = null,
    val gender: ProfileGender = ProfileGender.UNSPECIFIED,
    val useCorrectedMet: Boolean = false,
    val bodyFatPercent: Double? = null,
    val muscleMassPercent: Double? = null,
    val restingHeartRateBpm: Int? = null,
    val restingHeartRateUpdatedAtEpochMillis: Long? = null,
    val extraBiometrics: Map<String, Double> = emptyMap(),
    val isBuiltIn: Boolean = false,
) {
    /**
     * Returns the user's exact age in years derived from [birthDateIso] on [referenceEpochMillis],
     * or `null` if no valid birth date has been entered.
     */
    fun ageYearsOrNull(referenceEpochMillis: Long = currentTimeMillis()): Int? =
        BirthDateUtils.calculateAgeYears(birthDateIso, referenceEpochMillis)

    /**
     * Returns the user's birth-date-derived age, or [defaultAge] when Birth Date is left blank.
     */
    fun effectiveAgeYears(
        referenceEpochMillis: Long = currentTimeMillis(),
        defaultAge: Int = DEFAULT_AGE_YEARS,
    ): Int = ageYearsOrNull(referenceEpochMillis) ?: defaultAge

    /**
     * Returns the user's measured/synced resting heart rate when within valid physiological bounds,
     * or `null` if unset.
     */
    fun restingHeartRateBpmOrNull(): Int? =
        restingHeartRateBpm?.takeIf { it in MIN_RESTING_HEART_RATE_BPM..MAX_RESTING_HEART_RATE_BPM }

    /**
     * Returns the user's measured/synced resting heart rate or [defaultBpm] (60 bpm) when unset.
     */
    fun effectiveRestingHeartRateBpm(defaultBpm: Int = DEFAULT_RESTING_HEART_RATE_BPM): Int =
        restingHeartRateBpmOrNull() ?: defaultBpm

    /**
     * Returns the resolved [com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration]
     * for this profile (standard 3.5 mL/kg/min when [useCorrectedMet] is false, or individualized
     * RMR from gender, age, height, weight, and body composition when true).
     */
    fun correctedMetCalibration(
        referenceEpochMillis: Long = currentTimeMillis(),
        bodyWeightKgOverride: Double? = null,
        bodyFatPercentOverride: Double? = null,
        muscleMassPercentOverride: Double? = null,
    ): com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalibration =
        com.example.derfuchsgewaltmarsch.core.calculations.CorrectedMetCalculator.calibrateForProfile(
            profile = this,
            referenceEpochMillis = referenceEpochMillis,
            bodyWeightKgOverride = bodyWeightKgOverride,
            bodyFatPercentOverride = bodyFatPercentOverride,
            muscleMassPercentOverride = muscleMassPercentOverride,
        )

    fun normalized(): SettingsProfile {
        @Suppress("USELESS_ELVIS")
        val safeUnits = units ?: UnitPreferences()
        val safeWeight = if (userBodyWeightKg > 0.0) {
            userBodyWeightKg.coerceIn(MIN_USER_BODY_WEIGHT_KG, MAX_USER_BODY_WEIGHT_KG)
        } else {
            DEFAULT_USER_BODY_WEIGHT_KG
        }
        val safeHeight = if (userHeightCm > 0.0) {
            userHeightCm.coerceIn(MIN_USER_HEIGHT_CM, MAX_USER_HEIGHT_CM)
        } else {
            DEFAULT_USER_HEIGHT_CM
        }
        val safeBirthDate = BirthDateUtils.normalizeIsoDate(birthDateIso)
        // Guard against Gson leaving null enum when deserializing legacy profile JSON
        @Suppress("USELESS_ELVIS")
        val safeGender: ProfileGender = gender ?: ProfileGender.UNSPECIFIED
        val safeBodyFat = bodyFatPercent?.takeIf { it in 3.0..65.0 }
        val safeMusclePct = muscleMassPercent?.takeIf { it in 15.0..95.0 }
        val safeRhr = restingHeartRateBpm?.takeIf { it in MIN_RESTING_HEART_RATE_BPM..MAX_RESTING_HEART_RATE_BPM }
        val safeRhrTs = if (safeRhr != null) restingHeartRateUpdatedAtEpochMillis?.takeIf { it > 0L } else null
        val safeExtraBiometrics = MetricKeys.sanitize(extraBiometrics)
        return copy(
            units = safeUnits,
            userBodyWeightKg = safeWeight,
            userHeightCm = safeHeight,
            birthDateIso = safeBirthDate,
            gender = safeGender,
            bodyFatPercent = safeBodyFat,
            muscleMassPercent = safeMusclePct,
            restingHeartRateBpm = safeRhr,
            restingHeartRateUpdatedAtEpochMillis = safeRhrTs,
            extraBiometrics = safeExtraBiometrics,
        )
    }

    companion object {
        const val DEFAULT_USER_BODY_WEIGHT_KG = 80.0
        const val MIN_USER_BODY_WEIGHT_KG = 30.0
        const val MAX_USER_BODY_WEIGHT_KG = 250.0
        const val DEFAULT_USER_HEIGHT_CM = 178.0
        const val MIN_USER_HEIGHT_CM = 100.0
        const val MAX_USER_HEIGHT_CM = 240.0
        const val DEFAULT_AGE_YEARS = 30
        const val DEFAULT_RESTING_HEART_RATE_BPM = 60
        const val MIN_RESTING_HEART_RATE_BPM = 35
        const val MAX_RESTING_HEART_RATE_BPM = 110
    }
}

/**
 * Persisted settings from the user's most recent ruck session so subsequent rucks
 * automatically default to the last session's pack weight, target pace, and terrain
 * until changed.
 */
@Serializable
data class LastRuckDefaults(
    val packWeightKg: Double = DEFAULT_PACK_WEIGHT_KG,
    val targetPaceSecPerMile: Double = DEFAULT_TARGET_PACE_SEC_PER_MILE,
    val terrain: TerrainType = TerrainType.DEFAULT,
) {
    fun normalized(): LastRuckDefaults {
        val safeWeight = if (packWeightKg.isFinite() && packWeightKg > 0.0) {
            packWeightKg.coerceIn(1.0, 120.0)
        } else {
            DEFAULT_PACK_WEIGHT_KG
        }
        val safePace = if (targetPaceSecPerMile.isFinite() && targetPaceSecPerMile > 0.0) {
            targetPaceSecPerMile.coerceIn(240.0, 3600.0)
        } else {
            DEFAULT_TARGET_PACE_SEC_PER_MILE
        }
        @Suppress("USELESS_ELVIS")
        val safeTerrain: TerrainType = terrain ?: TerrainType.DEFAULT
        return copy(
            packWeightKg = safeWeight,
            targetPaceSecPerMile = safePace,
            terrain = safeTerrain,
        )
    }

    companion object {
        const val DEFAULT_PACK_WEIGHT_KG = 14.0
        const val DEFAULT_TARGET_PACE_SEC_PER_MILE = 900.0
    }
}

@Serializable
data class ProfileStoreState(
    val profiles: List<SettingsProfile>,
    val activeProfileId: String,
    val defaultProfileId: String,
    val packWeightPresetsKg: List<Double> = DEFAULT_PACK_WEIGHT_PRESETS_KG,
    val nightMode: NightModePreference = NightModePreference.SYSTEM,
    val mapType: MapTypePreference = MapTypePreference.SATELLITE,
    val lastRuckDefaults: LastRuckDefaults = LastRuckDefaults(),
    // Stored as opt-out booleans so legacy JSON without these keys defaults safely to false (features ON)
    val disablePaceDriftVibration: Boolean = false,
    val disableAutoPause: Boolean = false,
    // Stored as an opt-in boolean so fresh installs and legacy JSON default safely to false (Experimental DEM OFF)
    val enableDemTerrainSlope: Boolean = false,
    val legalAgreementAcceptedVersion: Int = 0,
    val legalAgreementAcceptedAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
) {
    val isPaceDriftVibrationEnabled: Boolean
        get() = !disablePaceDriftVibration

    val isAutoPauseEnabled: Boolean
        get() = !disableAutoPause

    val isDemTerrainSlopeEnabled: Boolean
        get() = enableDemTerrainSlope

    val hasAcceptedCurrentLegalAgreement: Boolean
        get() = legalAgreementAcceptedVersion >= LegalDocuments.CURRENT_AGREEMENT_VERSION

    val activeProfile: SettingsProfile
        get() = profiles.find { it.id == activeProfileId }
            ?: profiles.find { it.id == defaultProfileId }
            ?: profiles.first()

    val defaultProfile: SettingsProfile
        get() = profiles.find { it.id == defaultProfileId } ?: profiles.first()

    fun normalized(): ProfileStoreState {
        val safeProfiles = profiles.ifEmpty { builtInProfiles() }.map { it.normalized() }
        val safeDefaultId = if (safeProfiles.any { it.id == defaultProfileId }) {
            defaultProfileId
        } else {
            safeProfiles.first().id
        }
        val safeActiveId = if (safeProfiles.any { it.id == activeProfileId }) {
            activeProfileId
        } else {
            safeDefaultId
        }
        // Guard against Gson leaving null fields when deserializing older persisted JSON
        @Suppress("USELESS_ELVIS")
        val rawPresets: List<Double> = packWeightPresetsKg ?: DEFAULT_PACK_WEIGHT_PRESETS_KG
        val safePresets = List(PRESET_COUNT) { idx ->
            rawPresets.getOrNull(idx)?.takeIf { it > 0.0 } ?: DEFAULT_PACK_WEIGHT_PRESETS_KG[idx]
        }
        @Suppress("USELESS_ELVIS")
        val safeNightMode: NightModePreference = nightMode ?: NightModePreference.SYSTEM
        @Suppress("USELESS_ELVIS")
        val safeMapType: MapTypePreference = mapType ?: MapTypePreference.SATELLITE
        @Suppress("USELESS_ELVIS")
        val safeLastRuckDefaults: LastRuckDefaults = (lastRuckDefaults ?: LastRuckDefaults()).normalized()
        return copy(
            profiles = safeProfiles,
            activeProfileId = safeActiveId,
            defaultProfileId = safeDefaultId,
            packWeightPresetsKg = safePresets,
            nightMode = safeNightMode,
            mapType = safeMapType,
            lastRuckDefaults = safeLastRuckDefaults,
            legalAgreementAcceptedVersion = legalAgreementAcceptedVersion.coerceAtLeast(0),
            legalAgreementAcceptedAtEpochMillis = legalAgreementAcceptedAtEpochMillis.coerceAtLeast(0L),
        )
    }

    companion object {
        const val PROFILE_ID_IMPERIAL = "imperial"
        const val PROFILE_ID_METRIC = "metric"
        const val PROFILE_ID_HYBRID = "ruck_hybrid"
        const val PRESET_COUNT = 4
        val DEFAULT_PACK_WEIGHT_PRESETS_KG: List<Double> = listOf(9.0, 14.0, 20.0, 25.0)

        fun builtInProfiles(): List<SettingsProfile> = listOf(
            SettingsProfile(
                id = PROFILE_ID_IMPERIAL,
                name = "Imperial (US)",
                units = UnitPreferences.Imperial,
                isBuiltIn = true,
            ),
            SettingsProfile(
                id = PROFILE_ID_METRIC,
                name = "Metric (SI)",
                units = UnitPreferences.Metric,
                isBuiltIn = true,
            ),
            SettingsProfile(
                id = PROFILE_ID_HYBRID,
                name = "Ruck Hybrid",
                units = UnitPreferences.RuckHybrid,
                isBuiltIn = true,
            ),
        )

        fun defaultState(): ProfileStoreState = ProfileStoreState(
            profiles = builtInProfiles(),
            activeProfileId = PROFILE_ID_HYBRID,
            defaultProfileId = PROFILE_ID_HYBRID,
            packWeightPresetsKg = DEFAULT_PACK_WEIGHT_PRESETS_KG,
            updatedAtEpochMillis = 0L,
        )
    }
}
