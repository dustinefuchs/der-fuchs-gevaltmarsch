package com.example.derfuchsgewaltmarsch.core.models

import com.example.derfuchsgewaltmarsch.core.platform.KeyValueStore
import platform.Foundation.NSUserDefaults

private class UserDefaultsKeyValueStore(
    private val defaults: NSUserDefaults,
) : KeyValueStore {
    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun putString(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }
}

/**
 * Apple (iOS / watchOS) persistence wrapper for [ProfileStoreRepository] backed by [NSUserDefaults].
 * Pass a shared App Group [suiteName] to share profiles directly between extensions/widgets.
 */
class AppleSettingsProfileStorage(
    suiteName: String? = null,
) : ProfileStoreRepository(
    store = UserDefaultsKeyValueStore(
        defaults = suiteName?.let { NSUserDefaults(suiteName = it) } ?: NSUserDefaults.standardUserDefaults,
    ),
)
