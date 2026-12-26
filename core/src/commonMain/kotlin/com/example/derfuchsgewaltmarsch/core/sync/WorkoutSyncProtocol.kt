package com.example.derfuchsgewaltmarsch.core.sync

import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.platform.CoreJson
import com.example.derfuchsgewaltmarsch.core.platform.gzipCompress
import com.example.derfuchsgewaltmarsch.core.platform.gzipDecompress

/**
 * Shared Watch <-> Phone workout sync protocol constants and GZIP codec.
 *
 * Uses per-workout paths (`/ruck_workout_sync/<workoutId>`) with GZIP-compressed
 * payloads so large 1 Hz workouts stay compact on both Wear OS Data Layer and
 * Apple WatchConnectivity.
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
        val jsonBytes = encodeWorkoutJson(workout).encodeToByteArray()
        return gzipCompress(jsonBytes)
    }

    fun decodeWorkoutGzip(compressedBytes: ByteArray): Workout {
        val json = gzipDecompress(compressedBytes).decodeToString()
        return decodeWorkoutJson(json)
    }

    fun encodeWorkoutJson(workout: Workout): String =
        CoreJson.compact.encodeToString(Workout.serializer(), workout.normalized())

    fun decodeWorkoutJson(json: String): Workout =
        CoreJson.compact.decodeFromString(Workout.serializer(), json).normalized()
}
