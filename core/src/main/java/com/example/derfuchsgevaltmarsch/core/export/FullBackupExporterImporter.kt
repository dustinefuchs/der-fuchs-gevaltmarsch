package com.example.derfuchsgevaltmarsch.core.export

import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample
import com.example.derfuchsgevaltmarsch.core.models.CalorieCalculationPreference
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import com.example.derfuchsgevaltmarsch.core.models.UserSettings
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Self-contained backup & device-transfer archive holding all workouts (with full GPS tracks,
 * elevation/HR samples, splits, terrain, and metrics), all user profiles/preferences, and settings.
 */
data class FullBackupArchive(
    val schemaVersion: Int = FullBackupExporterImporter.CURRENT_SCHEMA_VERSION,
    val appName: String = FullBackupExporterImporter.APP_NAME,
    val exportedAtEpochMillis: Long = System.currentTimeMillis(),
    val profileState: ProfileStoreState? = null,
    val userSettings: UserSettings? = null,
    val workouts: List<Workout> = emptyList(),
    val bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
)

/**
 * Exports and imports complete Der Fuchs Gevaltmarsch backups as portable JSON files so users
 * can archive all data or transfer workouts, profiles, and settings between devices.
 */
object FullBackupExporterImporter {

    const val CURRENT_SCHEMA_VERSION = 1
    const val APP_NAME = "Der Fuchs Gevaltmarsch"
    const val MIME_TYPE_JSON = "application/json"

    private val prettyGson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .serializeSpecialFloatingPointValues()
        .create()

    private val compactGson: Gson = GsonBuilder()
        .serializeSpecialFloatingPointValues()
        .create()

    fun defaultBackupFileName(epochMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "der_fuchs_backup_${formatter.format(Date(epochMillis))}.json"
    }

    /**
     * Serializes all workouts, profiles, and settings into a lossless JSON backup string.
     */
    fun exportToJson(
        workouts: List<Workout>,
        profileState: ProfileStoreState,
        userSettings: UserSettings? = null,
        bodyCompositionSamples: List<BodyCompositionSample> = emptyList(),
        exportedAtEpochMillis: Long = System.currentTimeMillis(),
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
        return if (prettyPrint) prettyGson.toJson(archive) else compactGson.toJson(archive)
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
            JsonParser.parseString(trimmed)
        } catch (e: JsonSyntaxException) {
            throw IllegalArgumentException("Invalid JSON backup file.", e)
        }

        if (!rootElement.isJsonObject) {
            throw IllegalArgumentException("Backup file must be a JSON object.")
        }
        val rootObj = rootElement.asJsonObject
        if (!rootObj.has("schemaVersion") || !rootObj.get("schemaVersion").isJsonPrimitive) {
            throw IllegalArgumentException("Missing backup schemaVersion field.")
        }

        val parsed = try {
            compactGson.fromJson(rootObj, FullBackupArchive::class.java)
        } catch (e: JsonSyntaxException) {
            throw IllegalArgumentException("Invalid JSON backup file.", e)
        } ?: throw IllegalArgumentException("Backup file could not be parsed.")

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
        val safeId = sample.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        @Suppress("USELESS_ELVIS")
        val safeSource = sample.source?.takeIf { it.isNotBlank() } ?: BodyCompositionSample.SOURCE_HEALTH_CONNECT
        return sample.copy(
            id = safeId,
            muscleMassPercent = sample.effectiveMuscleMassPercent(),
            source = safeSource,
        )
    }

    private fun normalizeWorkout(workout: Workout): Workout {
        @Suppress("USELESS_ELVIS")
        val safeId = workout.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        @Suppress("USELESS_ELVIS")
        val safeTerrain = workout.terrain ?: TerrainType.DEFAULT
        @Suppress("USELESS_ELVIS")
        val safeSamples = workout.samples ?: emptyList()
        @Suppress("USELESS_ELVIS")
        val safeSplits = workout.splits ?: emptyList()

        return workout.copy(
            id = safeId,
            terrain = safeTerrain,
            samples = safeSamples,
            splits = safeSplits,
        )
    }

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
