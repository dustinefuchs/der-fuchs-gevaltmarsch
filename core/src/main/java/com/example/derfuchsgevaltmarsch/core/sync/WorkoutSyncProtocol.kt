package com.example.derfuchsgevaltmarsch.core.sync

import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.google.gson.Gson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Shared Watch <-> Phone workout sync protocol constants and GZIP codec.
 *
 * Uses per-workout paths (`/ruck_workout_sync/<workoutId>`) with GZIP-compressed
 * Wearable Assets so large 1 Hz workouts never hit the ~100 KB DataMap string limit
 * and multiple unsynced workouts never overwrite each other.
 */
object WorkoutSyncProtocol {

    const val WORKOUT_SYNC_PATH_PREFIX = "/ruck_workout_sync"
    const val WORKOUT_ACK_PATH_PREFIX = "/ruck_workout_ack"
    const val WORKOUT_ACK_MESSAGE_PATH = "/ruck_workout_ack_msg"
    const val WORKOUT_REQUEST_SYNC_MESSAGE_PATH = "/ruck_request_sync"

    const val DATA_KEY_WORKOUT_ID = "workout_id"
    const val DATA_KEY_WORKOUT_ASSET = "workout_gzip_asset"
    const val DATA_KEY_WORKOUT_JSON_LEGACY = "workout_json"
    const val DATA_KEY_SYNC_TIMESTAMP = "sync_timestamp"
    const val DATA_KEY_ACK_TIMESTAMP = "ack_timestamp"

    private val gson = Gson()

    fun workoutDataPath(workoutId: String): String = "$WORKOUT_SYNC_PATH_PREFIX/$workoutId"

    fun workoutAckPath(workoutId: String): String = "$WORKOUT_ACK_PATH_PREFIX/$workoutId"

    fun isWorkoutSyncPath(path: String?): Boolean =
        path != null && (path == WORKOUT_SYNC_PATH_PREFIX || path.startsWith("$WORKOUT_SYNC_PATH_PREFIX/"))

    fun isWorkoutAckPath(path: String?): Boolean =
        path != null && path.startsWith("$WORKOUT_ACK_PATH_PREFIX/")

    fun extractWorkoutIdFromPath(path: String, prefix: String): String? {
        val slashPrefix = "$prefix/"
        if (!path.startsWith(slashPrefix)) return null
        return path.removePrefix(slashPrefix).takeIf { it.isNotBlank() }
    }

    fun encodeWorkoutGzip(workout: Workout): ByteArray {
        val jsonBytes = gson.toJson(workout).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(jsonBytes)
        }
        return out.toByteArray()
    }

    fun decodeWorkoutGzip(compressedBytes: ByteArray): Workout {
        val json = GZIPInputStream(ByteArrayInputStream(compressedBytes)).use { gzip ->
            gzip.bufferedReader(Charsets.UTF_8).readText()
        }
        return gson.fromJson(json, Workout::class.java).normalized()
    }

    fun encodeWorkoutJson(workout: Workout): String = gson.toJson(workout.normalized())

    fun decodeWorkoutJson(json: String): Workout = gson.fromJson(json, Workout::class.java).normalized()
}
