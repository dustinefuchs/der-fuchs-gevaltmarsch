package com.example.derfuchsgewaltmarsch.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.sync.WorkoutSyncProtocol
import com.example.derfuchsgewaltmarsch.db.WorkoutDatabase
import com.example.derfuchsgewaltmarsch.db.toEntity
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WearSyncReport(
    val newlyImportedCount: Int = 0,
    val alreadyStoredCount: Int = 0,
    val connectedWatchNames: List<String> = emptyList(),
    val errorMessage: String? = null,
)

/**
 * Reliable Phone-side workout receiver, pull-on-launch reconciler, and confirmation ACK sender.
 *
 * - Supports both GZIP-compressed [Asset] payloads (`/ruck_workout_sync/<workoutId>`) and legacy
 *   JSON string payloads (`/ruck_workout_sync`).
 * - Deduplicates against Room [WorkoutDatabase] before saving.
 * - Immediately sends a durable DataItem ACK + instant MessageClient ACK back to the watch so
 *   the watch only deletes a workout from its local outbox AFTER phone storage is confirmed.
 */
object WearWorkoutSyncManager {

    private const val TAG = "WearWorkoutSyncManager"
    private val gson = Gson()

    suspend fun importFromDataItem(
        context: Context,
        dataItem: DataItem,
        syncToHealthConnect: Boolean = true,
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val dataMap = DataMapItem.fromDataItem(dataItem).dataMap

        val workout: Workout = try {
            val asset: Asset? = dataMap.getAsset(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ASSET)
            if (asset != null) {
                val fdResult = Tasks.await(Wearable.getDataClient(appCtx).getFdForAsset(asset))
                val bytes = fdResult.inputStream.use { it.readBytes() }
                fdResult.release()
                WorkoutSyncProtocol.decodeWorkoutGzip(bytes)
            } else {
                val legacyJson = dataMap.getString(WorkoutSyncProtocol.DATA_KEY_WORKOUT_JSON_LEGACY)
                    ?: return@withContext false
                WorkoutSyncProtocol.decodeWorkoutJson(legacyJson)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode workout DataItem ${dataItem.uri}: ${e.message}", e)
            return@withContext false
        }

        importWorkoutAndConfirm(
            context = appCtx,
            workout = workout,
            sourceUri = dataItem.uri,
            syncToHealthConnect = syncToHealthConnect,
        )
    }

    suspend fun importWorkoutAndConfirm(
        context: Context,
        workout: Workout,
        sourceUri: Uri? = null,
        syncToHealthConnect: Boolean = true,
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val db = WorkoutDatabase.getDatabase(appCtx)
        val existing = db.workoutDao().getWorkoutById(workout.id)
        val isNew = existing == null

        val samplesJson = gson.toJson(workout.samples)
        val splitsJson = gson.toJson(workout.splits)
        val entity = workout.toEntity(samplesJson, splitsJson)
        db.workoutDao().insertWorkout(entity)

        if (isNew && syncToHealthConnect && HealthConnectManager.isAvailable(appCtx)) {
            runCatching {
                val activeProfile = SettingsProfileStorage(appCtx).loadInitialState().activeProfile
                HealthConnectManager.autoExportWorkoutWithOverlapGuard(
                    context = appCtx,
                    targetWorkout = workout,
                    metCalibration = activeProfile.correctedMetCalibration(),
                    restingHeartRateBpm = activeProfile.restingHeartRateBpmOrNull(),
                    userAgeYears = activeProfile.ageYearsOrNull(workout.startTimeEpochMillis)
                        ?: com.example.derfuchsgewaltmarsch.core.calculations.Vo2MaxCalculator.DEFAULT_AGE_YEARS,
                )
            }
        }

        // Send durable + instant confirmation ACK back to the watch so it can safely clear its outbox
        sendConfirmationAckToWatch(appCtx, workout.id)

        // Clean up the consumed workout DataItem so Wearable storage doesn't grow unbounded
        if (sourceUri != null) {
            runCatching {
                Wearable.getDataClient(appCtx).deleteDataItems(sourceUri)
            }
        }

        isNew
    }

    /**
     * Pulls any pending workout DataItems from Wearable Data Layer and nudges all connected watch
     * nodes to flush their local outbox.
     */
    suspend fun pullPendingWorkoutsFromWear(
        context: Context,
        syncToHealthConnect: Boolean = true,
    ): WearSyncReport = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var newlyImported = 0
        var alreadyStored = 0
        val connectedNames = mutableListOf<String>()

        try {
            // 1. Pull any workout DataItems already queued in Wearable Data Layer
            val prefixUri = Uri.Builder()
                .scheme(PutDataRequest.WEAR_URI_SCHEME)
                .path(WorkoutSyncProtocol.WORKOUT_SYNC_PATH_PREFIX)
                .build()
            val buffer = Tasks.await(
                Wearable.getDataClient(appCtx).getDataItems(prefixUri, DataClient.FILTER_PREFIX),
            )
            try {
                for (item in buffer) {
                    val path = item.uri.path
                    if (!WorkoutSyncProtocol.isWorkoutSyncPath(path)) continue
                    val wasNew = importFromDataItem(
                        context = appCtx,
                        dataItem = item,
                        syncToHealthConnect = syncToHealthConnect,
                    )
                    if (wasNew) newlyImported++ else alreadyStored++
                }
            } finally {
                buffer.release()
            }

            // 2. Ask connected watch nodes to flush any workouts still in their local outbox
            val nodes = Tasks.await(Wearable.getNodeClient(appCtx).connectedNodes)
            for (node in nodes) {
                connectedNames.add(node.displayName.ifBlank { node.id })
                runCatching {
                    Tasks.await(
                        Wearable.getMessageClient(appCtx).sendMessage(
                            node.id,
                            WorkoutSyncProtocol.WORKOUT_REQUEST_SYNC_MESSAGE_PATH,
                            ByteArray(0),
                        ),
                    )
                }
            }

            WearSyncReport(
                newlyImportedCount = newlyImported,
                alreadyStoredCount = alreadyStored,
                connectedWatchNames = connectedNames,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Watch sync check failed: ${e.message}")
            WearSyncReport(
                newlyImportedCount = newlyImported,
                alreadyStoredCount = alreadyStored,
                connectedWatchNames = connectedNames,
                errorMessage = e.message,
            )
        }
    }

    private fun sendConfirmationAckToWatch(context: Context, workoutId: String) {
        // 1. Durable DataItem ACK (survives Bluetooth disconnects & watch reboots)
        runCatching {
            val ackReq = PutDataMapRequest.create(WorkoutSyncProtocol.workoutAckPath(workoutId)).apply {
                dataMap.putString(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ID, workoutId)
                dataMap.putLong(WorkoutSyncProtocol.DATA_KEY_ACK_TIMESTAMP, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Tasks.await(Wearable.getDataClient(context).putDataItem(ackReq))
        }.onFailure { e ->
            Log.w(TAG, "Failed to write DataItem ACK for $workoutId: ${e.message}")
        }

        // 2. Immediate MessageClient ACK to all currently connected watch nodes
        runCatching {
            val nodes = Tasks.await(Wearable.getNodeClient(context).connectedNodes)
            val payload = workoutId.toByteArray(Charsets.UTF_8)
            for (node in nodes) {
                runCatching {
                    Tasks.await(
                        Wearable.getMessageClient(context).sendMessage(
                            node.id,
                            WorkoutSyncProtocol.WORKOUT_ACK_MESSAGE_PATH,
                            payload,
                        ),
                    )
                }
            }
        }
    }
}
