package com.cloudgallery.app.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.domain.model.ThemeMode
import com.cloudgallery.app.domain.model.ThumbnailQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.cloudGalleryDataStore: DataStore<Preferences> by preferencesDataStore(name = "cloud_gallery_prefs")

data class UserPreferences(
    val unifiedGalleryEnabled: Boolean = false, // Mandatory default OFF
    val selectedAccountId: String? = null,
    val defaultAccountId: String? = null,
    val gridColumns: Int = 3,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val thumbnailQuality: ThumbnailQuality = ThumbnailQuality.BALANCED,
    val autoRefreshOnWifi: Boolean = true,
    val uploadWifiOnly: Boolean = false,
    val downloadWifiOnly: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val proUnlocked: Boolean = false,
    val smartBackupEnabled: Boolean = false,
    val smartBackupAccountId: String? = null
)

class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val UNIFIED_GALLERY = booleanPreferencesKey("unified_gallery_enabled")
        val SELECTED_ACCOUNT_ID = stringPreferencesKey("selected_account_id")
        val DEFAULT_ACCOUNT_ID = stringPreferencesKey("default_account_id")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THUMBNAIL_QUALITY = stringPreferencesKey("thumbnail_quality")
        val AUTO_REFRESH_WIFI = booleanPreferencesKey("auto_refresh_wifi")
        val UPLOAD_WIFI_ONLY = booleanPreferencesKey("upload_wifi_only")
        val DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val PRO_UNLOCKED = booleanPreferencesKey("pro_unlocked")
        val SMART_BACKUP_ENABLED = booleanPreferencesKey("smart_backup_enabled")
        val SMART_BACKUP_ACCOUNT_ID = stringPreferencesKey("smart_backup_account_id")
    }

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            unifiedGalleryEnabled = prefs[Keys.UNIFIED_GALLERY] ?: false,
            selectedAccountId = prefs[Keys.SELECTED_ACCOUNT_ID],
            defaultAccountId = prefs[Keys.DEFAULT_ACCOUNT_ID],
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 3).coerceIn(2, 5),
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.LIGHT,
            thumbnailQuality = prefs[Keys.THUMBNAIL_QUALITY]?.let { runCatching { ThumbnailQuality.valueOf(it) }.getOrNull() }
                ?: ThumbnailQuality.BALANCED,
            autoRefreshOnWifi = prefs[Keys.AUTO_REFRESH_WIFI] ?: true,
            uploadWifiOnly = prefs[Keys.UPLOAD_WIFI_ONLY] ?: false,
            downloadWifiOnly = prefs[Keys.DOWNLOAD_WIFI_ONLY] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
                ?: SortOrder.NEWEST,
            proUnlocked = prefs[Keys.PRO_UNLOCKED] ?: false,
            smartBackupEnabled = prefs[Keys.SMART_BACKUP_ENABLED] ?: false,
            smartBackupAccountId = prefs[Keys.SMART_BACKUP_ACCOUNT_ID]
        )
    }

    suspend fun setUnifiedGalleryEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.UNIFIED_GALLERY] = enabled }
    }

    suspend fun setSelectedAccountId(accountId: String?) {
        dataStore.edit {
            if (accountId == null) it.remove(Keys.SELECTED_ACCOUNT_ID)
            else it[Keys.SELECTED_ACCOUNT_ID] = accountId
        }
    }

    suspend fun setDefaultAccountId(accountId: String?) {
        dataStore.edit {
            if (accountId == null) it.remove(Keys.DEFAULT_ACCOUNT_ID)
            else it[Keys.DEFAULT_ACCOUNT_ID] = accountId
        }
    }

    suspend fun setGridColumns(columns: Int) {
        dataStore.edit { it[Keys.GRID_COLUMNS] = columns.coerceIn(2, 5) }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setThumbnailQuality(quality: ThumbnailQuality) {
        dataStore.edit { it[Keys.THUMBNAIL_QUALITY] = quality.name }
    }

    suspend fun setAutoRefreshOnWifi(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_REFRESH_WIFI] = enabled }
    }

    suspend fun setUploadWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.UPLOAD_WIFI_ONLY] = enabled }
    }

    suspend fun setDownloadWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.DOWNLOAD_WIFI_ONLY] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setSortOrder(order: SortOrder) {
        dataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setProUnlocked(unlocked: Boolean) {
        dataStore.edit { it[Keys.PRO_UNLOCKED] = unlocked }
    }

    suspend fun setSmartBackup(enabled: Boolean, accountId: String?) {
        dataStore.edit {
            it[Keys.SMART_BACKUP_ENABLED] = enabled
            if (accountId == null) it.remove(Keys.SMART_BACKUP_ACCOUNT_ID)
            else it[Keys.SMART_BACKUP_ACCOUNT_ID] = accountId
        }
    }
}
