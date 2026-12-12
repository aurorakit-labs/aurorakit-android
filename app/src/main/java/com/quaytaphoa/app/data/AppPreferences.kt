package com.quaytaphoa.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "quaytaphoa_prefs")

/** Small UI/session preferences. Business data lives in Room. */
class AppPreferences(private val context: Context) {
    private object Keys {
        val CURRENT_SHOP = stringPreferencesKey("current_shop_id")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val ROLE = stringPreferencesKey("role") // owner | staff
        val HOST_SHOP = stringPreferencesKey("host_shop_id")
        val HOST_FINGERPRINT = stringPreferencesKey("host_fingerprint")
        val HOST_ADDRESS = stringPreferencesKey("host_address")
        val THEME_MODE = stringPreferencesKey("theme_mode") // system | light | dark
    }

    val currentShopId: Flow<String?> = context.dataStore.data.map { it[Keys.CURRENT_SHOP] }
    val role: Flow<String> = context.dataStore.data.map { it[Keys.ROLE] ?: "owner" }
    val themeMode: Flow<String> = context.dataStore.data.map { it[Keys.THEME_MODE] ?: "system" }
    val hostShopId: Flow<String?> = context.dataStore.data.map { it[Keys.HOST_SHOP] }
    val hostFingerprint: Flow<String?> = context.dataStore.data.map { it[Keys.HOST_FINGERPRINT] }

    suspend fun setCurrentShop(id: String?) = context.dataStore.edit {
        if (id == null) it.remove(Keys.CURRENT_SHOP) else it[Keys.CURRENT_SHOP] = id
    }

    suspend fun setRole(role: String) = context.dataStore.edit { it[Keys.ROLE] = role }
    suspend fun setThemeMode(mode: String) = context.dataStore.edit { it[Keys.THEME_MODE] = mode }

    suspend fun setHost(shopId: String?, fingerprint: String?, address: String?) = context.dataStore.edit {
        if (shopId == null) it.remove(Keys.HOST_SHOP) else it[Keys.HOST_SHOP] = shopId
        if (fingerprint == null) it.remove(Keys.HOST_FINGERPRINT) else it[Keys.HOST_FINGERPRINT] = fingerprint
        if (address == null) it.remove(Keys.HOST_ADDRESS) else it[Keys.HOST_ADDRESS] = address
    }

    suspend fun deviceId(): String {
        var id: String? = null
        context.dataStore.edit {
            id = it[Keys.DEVICE_ID] ?: UUID.randomUUID().toString().also { new -> it[Keys.DEVICE_ID] = new }
        }
        return id!!
    }

    suspend fun deviceName(): String {
        var name: String? = null
        context.dataStore.edit {
            name = it[Keys.DEVICE_NAME] ?: android.os.Build.MODEL.also { m -> it[Keys.DEVICE_NAME] = m }
        }
        return name!!
    }
}
