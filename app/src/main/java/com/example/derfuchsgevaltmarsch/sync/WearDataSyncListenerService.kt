package com.example.derfuchsgevaltmarsch.sync

import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgevaltmarsch.core.sync.WorkoutSyncProtocol
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WearDataSyncListenerService : WearableListenerService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)

        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path ?: continue

            when {
                WorkoutSyncProtocol.isWorkoutSyncPath(path) -> {
                    val frozenItem = event.dataItem.freeze()
                    serviceScope.launch {
                        runCatching {
                            WearWorkoutSyncManager.importFromDataItem(
                                context = applicationContext,
                                dataItem = frozenItem,
                                syncToHealthConnect = true,
                            )
                        }
                    }
                }
                path == SettingsProfileStorage.DATA_LAYER_PATH -> {
                    val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                    val profilesJson = dataMap.getString(SettingsProfileStorage.DATA_KEY_PROFILES_JSON) ?: continue
                    SettingsProfileStorage(applicationContext).applySyncedJson(profilesJson)
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
