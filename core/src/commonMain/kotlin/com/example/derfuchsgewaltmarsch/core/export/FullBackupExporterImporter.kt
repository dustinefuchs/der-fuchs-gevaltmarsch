package com.example.derfuchsgewaltmarsch.core.export

import com.example.derfuchsgewaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgewaltmarsch.core.models.CalorieCalculationPreference
import com.example.derfuchsgewaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgewaltmarsch.core.models.UserSettings
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.platform.CoreJson
import com.example.derfuchsgewaltmarsch.core.platform.currentTimeMillis
import com.example.derfuchsgewaltmarsch.core.platform.formatLocalFileStamp
import com.example.derfuchsgewaltmarsch.core.platform.randomUuidString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Self-contained backup & device-transfer archive holding all workouts (with full GPS tracks,
 * elevation/HR samples, splits, terrain, and metrics), all user profiles/preferences, and settings.
 */
@Serializable
data class FullBackupArchive(
    val schemaVersion: Int = FullBackupExporterImporter.CURRENT_SCHEMA_VERSION,
    val appName: String = FullBackupExporterImporter.APP_NAME,
    val exportedAtEpochMillis: Long = currentTimeMillis(),
    val profileState: ProfileStoreState? = null,
    val userSettings: UserSettings? = null,
    val workouts: List<Workout> = emptyList(),
    val bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
)

/**
 * Exports and imports complete Der Fuchs Gewaltmarsch backups as portable JSON files so users
 * can archive all data or transfer workouts, profiles, and settings between devices
 * (Android <-> iOS compatible).
 */
object FullBackupExporterImporter {

    const val CURRENT_SCHEMA_VERSION = 2
    const val APP_NAME = "Der Fuchs Gewaltmarsch"
    const val MIME_TYPE_JSON = "application/json"

    fun defaultBackupFileName(epochMillis: Long = currentTimeMillis()): String =
        "der_fuchs_backup_${formatLocalFileStamp(epochMillis, includeSeconds = true)}.json"

    /**
     * Serializes all workouts, profiles, and settings into a lossless JSON backup string.
     */
    fun exportToJson(
        workouts: List<Workout>,
        profileState: ProfileStoreState,
        userSettings: UserSettings? = null,
        bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
        exportedAtEpochMillis: Long = currentTimeMillis(),
        prettyPrint: Boolean = true,
    ): String {
        val archive = FullBackupArchive(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appName = APP_NAME,
            exportedAtEpochMillis = exportedAtEpochMillis,
            profileState = profileState.normalized(),
            userSettings = userSettings,
            workouts = workouts.map { normalizeWorkout(it) },
            bodyCompositionSamples = bodyCompositionSamples.map { normalizeBodySample(it) },
        )
        return if (prettyPrint) {
            CoreJson.pretty.encodeToString(FullBackupArchive.serializer(), archive)
        } else {
            CoreJson.compact.encodeToString(FullBackupArchive.serializer(), archive)
        }
    }

    /**
     * Parses and validates a JSON backup archive produced by [exportToJson].
     *
     * @throws IllegalArgumentException if the input is blank, malformed JSON, or missing backup metadata.
     */
    fun importFromJson(json: String): FullBackupArchive {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Backup file is empty.")
        }

        val rootElement = try {
            CoreJson.compact.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON backup file.", e)
        }

        val rootObj = rootElement as? JsonObject
            ?: throw IllegalArgumentException("Backup file must be a JSON object.")

        val schemaElem = rootObj["schemaVersion"]
        if (schemaElem !is JsonPrimitive) {
            throw IllegalArgumentException("Missing backup schemaVersion field.")
        }

        val parsed = try {
            CoreJson.compact.decodeFromJsonElement(FullBackupArchive.serializer(), rootObj)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON backup file.", e)
        }

        if (parsed.schemaVersion <= 0) {
            throw IllegalArgumentException("Unsupported backup schemaVersion: ${parsed.schemaVersion}.")
        }

        @Suppress("USELESS_ELVIS")
        val rawWorkouts = parsed.workouts ?: emptyList()
        val normalizedWorkouts = rawWorkouts.map { normalizeWorkout(it) }
        @Suppress("USELESS_ELVIS")
        val rawBodySamples = parsed.bodyCompositionSamples ?: emptyList()
        val normalizedBodySamples = rawBodySamples.map { normalizeBodySample(it) }
        val normalizedProfileState = parsed.profileState?.normalized()
        val normalizedSettings = parsed.userSettings?.let { normalizeSettings(it) }

        return parsed.copy(
            profileState = normalizedProfileState,
            userSettings = normalizedSettings,
            workouts = normalizedWorkouts,
            bodyCompositionSamples = normalizedBodySamples,
        )
    }

    private fun normalizeBodySample(sample: BodyCompositionSample): BodyCompositionSample {
        @Suppress("USELESS_ELVIS")
        val safeId = sample.id?.takeIf { it.isNotBlank() } ?: randomUuidString()
        @Suppress("USELESS_ELVIS")
        val safeSource = sample.source?.takeIf { it.isNotBlank() } ?: BodyCompositionSample.SOURCE_HEALTH_CONNECT
        return sample.copy(
            id = safeId,
            muscleMassPercent = sample.effectiveMuscleMassPercent(),
            source = safeSource,
        )
    }

    private fun normalizeWorkout(workout: Workout): Workout = workout.normalized()

    private fun normalizeSettings(settings: UserSettings): UserSettings {
        @Suppress("USELESS_ELVIS")
        val safePresets = settings.packWeightPresetsKg?.takeIf { it.isNotEmpty() }
            ?: ProfileStoreState.DEFAULT_PACK_WEIGHT_PRESETS_KG
        @Suppress("USELESS_ELVIS")
        val safeCaloriePref = settings.caloriePreference ?: CalorieCalculationPreference.BOTH

        return settings.copy(
            packWeightPresetsKg = safePresets,
            caloriePreference = safeCaloriePref,
        )
    }
}
