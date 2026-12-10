package com.example.derfuchsgevaltmarsch.wear.sync

import android.content.Context
import android.net.Uri
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgevaltmarsch.core.sync.WorkoutSyncProtocol
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

object WearProfileSyncClient {
    fun syncToPhone(context: Context, state: ProfileStoreState, storage: SettingsProfileStorage) {
        try {
            val putDataReq = PutDataMapRequest.create(SettingsProfileStorage.DATA_LAYER_PATH).apply {
                dataMap.putString(SettingsProfileStorage.DATA_KEY_PROFILES_JSON, storage.toJson(state))
                dataMap.putLong(SettingsProfileStorage.DATA_KEY_SYNC_TIMESTAMP, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()

            Wearable.getDataClient(context.applicationContext).putDataItem(putDataReq)
        } catch (_: Exception) {
        }
    }

    /**
     * Reconciles local watch profiles with the latest Wearable Data Layer snapshot on startup.
     * Applies any newer remote state from the phone, or pushes local changes if newer.
     */
    fun pullLatestFromPhone(
        context: Context,
        storage: SettingsProfileStorage,
        onStateUpdated: (ProfileStoreState) -> Unit = {},
    ) {
        try {
            val appCtx = context.applicationContext
            val uri = Uri.Builder()
                .scheme(PutDataRequest.WEAR_URI_SCHEME)
                .path(SettingsProfileStorage.DATA_LAYER_PATH)
                .build()
            Wearable.getDataClient(appCtx).getDataItems(uri).addOnSuccessListener { buffer ->
                try {
                    var newestRemoteJson: String? = null
                    var newestTimestamp = Long.MIN_VALUE
                    for (item in buffer) {
                        val map = DataMapItem.fromDataItem(item).dataMap
                        val json = map.getString(SettingsProfileStorage.DATA_KEY_PROFILES_JSON) ?: continue
                        val ts = map.getLong(SettingsProfileStorage.DATA_KEY_SYNC_TIMESTAMP, 0L)
                        if (ts >= newestTimestamp) {
                            newestTimestamp = ts
                            newestRemoteJson = json
                        }
                    }
                    val local = storage.loadState()
                    if (newestRemoteJson != null) {
                        val merged = storage.applySyncedJson(newestRemoteJson)
                        if (merged != null && merged.updatedAtEpochMillis > local.updatedAtEpochMillis) {
                            onStateUpdated(merged)
                        } else if (local.updatedAtEpochMillis > 0L) {
                            syncToPhone(appCtx, local, storage)
                        }
                    } else if (local.updatedAtEpochMillis > 0L) {
                        syncToPhone(appCtx, local, storage)
                    }
                } finally {
                    buffer.release()
                }
            }
        } catch (_: Exception) {
        }
    }
}

class WearProfileSyncListenerService : WearableListenerService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)

        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path ?: continue
            when {
                path == SettingsProfileStorage.DATA_LAYER_PATH -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val json = dataMap.getString(SettingsProfileStorage.DATA_KEY_PROFILES_JSON) ?: continue
                    SettingsProfileStorage(applicationContext).applySyncedJson(json)
                }
                WorkoutSyncProtocol.isWorkoutAckPath(path) -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val workoutId = dataMap.getString(WorkoutSyncProtocol.DATA_KEY_WORKOUT_ID)
                        ?: WorkoutSyncProtocol.extractWorkoutIdFromPath(
                            path,
                            WorkoutSyncProtocol.WORKOUT_ACK_PATH_PREFIX,
                        )
                        ?: continue
                    WearWorkoutOutbox.handleConfirmationAck(applicationContext, workoutId)
                }
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        when (messageEvent.path) {
            WorkoutSyncProtocol.WORKOUT_ACK_MESSAGE_PATH -> {
                val workoutId = String(messageEvent.data, Charsets.UTF_8).trim()
                if (workoutId.isNotEmpty()) {
                    WearWorkoutOutbox.handleConfirmationAck(applicationContext, workoutId)
                }
            }
            WorkoutSyncProtocol.WORKOUT_REQUEST_SYNC_MESSAGE_PATH -> {
                serviceScope.launch {
                    runCatching {
                        WearWorkoutOutbox.syncAllPending(applicationContext)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
