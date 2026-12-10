package com.example.derfuchsgevaltmarsch.wear.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.core.sync.WorkoutSyncProtocol
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Local durable workout outbox on the Wear OS watch.
 *
 * Every finished ruck is atomically written to internal storage BEFORE sync is attempted,
 * and remains stored on the watch until the phone sends an explicit confirmation ACK
 * (`/ruck_workout_ack/<workoutId>` or `/ruck_workout_ack_msg`).
 */
class WearWorkoutOutbox(private val storageDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, OUTBOX_DIR_NAME))

    init {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        updateCountFlow()
    }

    @Synchronized
    fun savePendingWorkout(workout: Workout): File {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        val safeName = sanitizeFilename(workout.id)
        val targetFile = File(storageDir, "$safeName.json")
        val tmpFile = File(storageDir, "$safeName.json.tmp")
        tmpFile.writeText(WorkoutSyncProtocol.encodeWorkoutJson(workout), Charsets.UTF_8)
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmpFile.delete()
        }
        updateCountFlow()
        return targetFile
    }

    @Synchronized
    fun listPendingWorkouts(): List<Workout> {
        if (!storageDir.exists()) return emptyList()
        val files = storageDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json") && !file.name.endsWith(".tmp")
        } ?: return emptyList()

        return files.mapNotNull { file ->
            try {
                WorkoutSyncProtocol.decodeWorkoutJson(file.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                null
            }
        }.sortedBy { it.startTimeEpochMillis }
    }

    @Synchronized
    fun pendingCount(): Int {
        if (!storageDir.exists()) return 0
        return storageDir.listFiles { file ->
            file.isFile && file.name.endsWith(".json") && !file.name.endsWith(".tmp")
        }?.size ?: 0
    }

    @Synchronized
    fun markConfirmedSynced(workoutId: String): Boolean {
        if (workoutId.isBlank() || !storageDir.exists()) return false
        val directFile = File(storageDir, "${sanitizeFilename(workoutId)}.json")
        var deleted = false
        if (directFile.exists() && directFile.delete()) {
            deleted = true
        } else {
            // Fallback scan in case filename sanitization differed
            val files = storageDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: emptyArray()
            for (f in files) {
                val parsed = runCatching {
                    WorkoutSyncProtocol.decodeWorkoutJson(f.readText(Charsets.UTF_8))
                }.getOrNull()
                if (parsed?.id == workoutId) {
                    if (f.delete()) deleted = true
                }
            }
        }
        updateCountFlow()
        return deleted
    }

    private fun updateCountFlow() {
        _pendingCount.value = pendingCount()
    }

    private fun sanitizeFilename(workoutId: String): String =
        workoutId.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    companion object {
        private const val TAG = "WearWorkoutOutbox"
        private const val OUTBOX_DIR_NAME = "pending_workouts"

        private val _pendingCount = MutableStateFlow(0)
        val pendingCountFlow: StateFlow<Int> = _pendingCount.asStateFlow()

        /**
         * Persists [workout] to the watch outbox immediately, then attempts to push it
         * (along with any earlier unconfirmed workouts) to the phone via GZIP-compressed Asset.
         */
        suspend fun enqueueAndSync(context: Context, workout: Workout) {
            withContext(Dispatchers.IO) {
                val outbox = WearWorkoutOutbox(context)
                outbox.savePendingWorkout(workout)
                syncAllPending(context)
            }
        }

        /**
         * Reconciles any phone confirmation ACKs sitting in Wearable Data Layer, then pushes
         * every still-unconfirmed workout in the local watch outbox as a GZIP-compressed Asset.
         */
        suspend fun syncAllPending(context: Context): Int = withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val outbox = WearWorkoutOutbox(appCtx)
            reconcileRemoteAcks(appCtx, outbox)

            val pending = outbox.listPendingWorkouts()
            var pushedCount = 0
            for (workout in pending) {
                try {
                    pushWorkoutAsset(appCtx, workout)
                    pushedCount++
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to push workout ${workout.id} to DataLayer (will retry): ${e.message}")
                }
            }
            pushedCount
        }

        /**
         * Removes a confirmed workout from the local outbox and deletes its corresponding
         * pending DataItem from Wearable Data Layer.
         */
        fun handleConfirmationAck(context: Context, workoutId: String) {
            val appCtx = context.applicationContext
            val outbox = WearWorkoutOutbox(appCtx)
            val removed = outbox.markConfirmedSynced(workoutId)
            Log.i(TAG, "Confirmed sync ACK received for workout=$workoutId (removedFromOutbox=$removed)")
            try {
                val workoutUri = Uri.Builder()
                    .scheme(PutDataRequest.WEAR_URI_SCHEME)
                    .path(WorkoutSyncProtocol.workoutDataPath(workoutId))
                    .build()
                Wearable.getDataClient(appCtx).deleteDataItems(workoutUri)
            } catch (_: Exception) {
            }
        }

        private fun reconcileRemoteAcks(context: Context, outbox: WearWorkoutOutbox) {
            try {
                val ackPrefixUri = Uri.Builder()
                    .scheme(PutDataRequest.WEAR_URI_SCHEME)
                    .path(WorkoutSyncProtocol.WORKOUT_ACK_PATH_PREFIX)
                    .build()
                val buffer = Tasks.await(
                    Wearable.getDataClient(context).getDataItems(ackPrefixUri, DataClient.FILTER_PREFIX),
                )
                try {
                    for (item in buffer) {
                        val path = item.uri.path ?: continue
                        val map = DataMapItem.fromDataItem(item).dataMap
                        val workoutId = map.getString(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ID)
                            ?: WorkoutSyncProtocol.extractWorkoutIdFromPath(
                                path,
                                WorkoutSyncProtocol.WORKOUT_ACK_PATH_PREFIX,
                            )
                            ?: continue
                        outbox.markConfirmedSynced(workoutId)
                    }
                } finally {
                    buffer.release()
                }
            } catch (e: Exception) {
                Log.d(TAG, "Skipping remote ACK reconciliation: ${e.message}")
            }
        }

        private fun pushWorkoutAsset(context: Context, workout: Workout) {
            val compressedBytes = WorkoutSyncProtocol.encodeWorkoutGzip(workout)
            val asset = Asset.createFromBytes(compressedBytes)
            val path = WorkoutSyncProtocol.workoutDataPath(workout.id)
            val putDataReq = PutDataMapRequest.create(path).apply {
                dataMap.putString(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ID, workout.id)
                dataMap.putAsset(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ASSET, asset)
                dataMap.putLong(WorkoutSyncProtocol.DATA_KEY_SYNC_TIMESTAMP, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()

            Tasks.await(Wearable.getDataClient(context).putDataItem(putDataReq))
            Log.i(TAG, "Queued GZIP Asset (${compressedBytes.size} bytes) for workout=${workout.id}")
        }
    }
}
