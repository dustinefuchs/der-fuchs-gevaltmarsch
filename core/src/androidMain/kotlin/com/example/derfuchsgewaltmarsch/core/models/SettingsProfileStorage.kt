package com.example.derfuchsgewaltmarsch.core.models

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.derfuchsgewaltmarsch.core.platform.KeyValueStore

private class SharedPrefsKeyValueStore(
    private val prefs: SharedPreferences,
) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit { putString(key, value) }
    }
}

/**
 * Shared local persistence for selectable unit profiles across both :app and :wear.
 *
 * Delegates all mutation, normalization, and serialization logic to the cross-platform
 * [ProfileStoreRepository] in `commonMain`.
 */
class SettingsProfileStorage private constructor(
    private val prefs: SharedPreferences,
) : ProfileStoreRepository(SharedPrefsKeyValueStore(prefs)) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun registerChangeListener(onChanged: (ProfileStoreState) -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_PROFILES_JSON) {
                onChanged(loadState())
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val DATA_LAYER_PATH = "/ruck_settings_profiles_sync"
        const val DATA_KEY_PROFILES_JSON = "profiles_json"
        const val DATA_KEY_SYNC_TIMESTAMP = "sync_timestamp"
        private const val PREFS_NAME = "ruck_settings_profiles_prefs"
    }
}
