package com.example.derfuchsgevaltmarsch.sync

import android.content.Context
import android.net.Uri
import com.example.derfuchsgevaltmarsch.core.models.ProfileStoreState
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable

object ProfileSyncSender {
    fun syncToWear(context: Context, state: ProfileStoreState, storage: SettingsProfileStorage) {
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
     * Reconciles local profiles with the latest Wearable Data Layer snapshot on startup.
     * Applies any newer remote state from the watch, or pushes local changes if newer.
     */
    fun pullLatestFromWear(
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
                            syncToWear(appCtx, local, storage)
                        }
                    } else if (local.updatedAtEpochMillis > 0L) {
                        syncToWear(appCtx, local, storage)
                    }
                } finally {
                    buffer.release()
                }
            }
        } catch (_: Exception) {
        }
    }
}
