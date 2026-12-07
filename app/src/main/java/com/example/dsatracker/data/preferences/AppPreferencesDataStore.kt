package com.example.dsatracker.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dsatracker.domain.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dsaTrackerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "dsa_tracker_preferences",
)

/**
 * Stores local app preferences including selected theme, active local user profile ID,
 * explicit sign-out flag, and last seeded roadmap asset version.
 */
class AppPreferencesDataStore(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.dsaTrackerDataStore)

    val themePreference: Flow<ThemePreference> = dataStore.data.map { prefs ->
        ThemePreference.fromStorageKey(prefs[KEY_THEME_PREFERENCE])
    }

    val activeUserId: Flow<Long?> = dataStore.data.map { prefs ->
        prefs[KEY_ACTIVE_USER_ID]
    }

    val isExplicitlySignedOut: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_EXPLICITLY_SIGNED_OUT] ?: false
    }

    val seededRoadmapVersion: Flow<Int> = dataStore.data.map { prefs ->
        prefs[KEY_SEEDED_ROADMAP_VERSION] ?: 0
    }

    val accessRevokedNotice: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_ACCESS_REVOKED_NOTICE]
    }

    val dismissedUpdateVersion: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_DISMISSED_UPDATE_VERSION]
    }

    suspend fun setThemePreference(preference: ThemePreference) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_PREFERENCE] = preference.storageKey
        }
    }

    suspend fun setActiveUserId(userId: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_USER_ID] = userId
            prefs[KEY_EXPLICITLY_SIGNED_OUT] = false
            prefs.remove(KEY_ACCESS_REVOKED_NOTICE)
        }
    }

    suspend fun clearActiveUserSession() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACTIVE_USER_ID)
            prefs[KEY_EXPLICITLY_SIGNED_OUT] = true
        }
    }

    suspend fun setAccessRevokedNotice(message: String?) {
        dataStore.edit { prefs ->
            if (message.isNullOrBlank()) {
                prefs.remove(KEY_ACCESS_REVOKED_NOTICE)
            } else {
                prefs[KEY_ACCESS_REVOKED_NOTICE] = message
            }
        }
    }

    suspend fun setDismissedUpdateVersion(version: String?) {
        dataStore.edit { prefs ->
            if (version.isNullOrBlank()) {
                prefs.remove(KEY_DISMISSED_UPDATE_VERSION)
            } else {
                prefs[KEY_DISMISSED_UPDATE_VERSION] = version.trim()
            }
        }
    }

    val pendingProfileSync: Flow<PendingProfileSync?> = dataStore.data.map { prefs ->
        val userId = prefs[KEY_PENDING_PROFILE_USER_ID] ?: return@map null
        val updatedAt = prefs[KEY_PENDING_PROFILE_UPDATED_AT] ?: 0L
        PendingProfileSync(
            userId = userId,
            fullName = prefs[KEY_PENDING_PROFILE_FULL_NAME],
            username = prefs[KEY_PENDING_PROFILE_USERNAME],
            updatedAtMillis = updatedAt,
        )
    }

    suspend fun setSeededRoadmapVersion(version: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_SEEDED_ROADMAP_VERSION] = version
        }
    }

    suspend fun markPendingProfileSync(
        userId: Long,
        fullName: String? = null,
        username: String? = null,
        updatedAtMillis: Long,
    ) {
        dataStore.edit { prefs ->
            val sameUser = prefs[KEY_PENDING_PROFILE_USER_ID] == userId
            prefs[KEY_PENDING_PROFILE_USER_ID] = userId
            if (!sameUser) {
                prefs.remove(KEY_PENDING_PROFILE_FULL_NAME)
                prefs.remove(KEY_PENDING_PROFILE_USERNAME)
            }
            if (fullName != null) {
                prefs[KEY_PENDING_PROFILE_FULL_NAME] = fullName
            }
            if (username != null) {
                prefs[KEY_PENDING_PROFILE_USERNAME] = username
            }
            prefs[KEY_PENDING_PROFILE_UPDATED_AT] = updatedAtMillis
        }
    }

    suspend fun clearPendingProfileSync(userId: Long? = null) {
        dataStore.edit { prefs ->
            val currentUser = prefs[KEY_PENDING_PROFILE_USER_ID]
            if (userId == null || currentUser == userId) {
                prefs.remove(KEY_PENDING_PROFILE_USER_ID)
                prefs.remove(KEY_PENDING_PROFILE_FULL_NAME)
                prefs.remove(KEY_PENDING_PROFILE_USERNAME)
                prefs.remove(KEY_PENDING_PROFILE_UPDATED_AT)
            }
        }
    }

    suspend fun getReconciledReplaceVersion(userId: Long): Long {
        val key = reconciledReplaceVersionKey(userId)
        return dataStore.data.map { prefs -> prefs[key] ?: 0L }.first()
    }

    suspend fun setReconciledReplaceVersion(userId: Long, version: Long) {
        val key = reconciledReplaceVersionKey(userId)
        dataStore.edit { prefs ->
            prefs[key] = version.coerceAtLeast(0L)
        }
    }

    suspend fun getPendingMutationGenerationsJson(userId: Long): String? {
        val key = pendingMutationGenerationsKey(userId)
        return dataStore.data.map { prefs -> prefs[key] }.first()
    }

    suspend fun updatePendingMutationGenerationsJson(
        userId: Long,
        transform: (String?) -> String?,
    ) {
        val key = pendingMutationGenerationsKey(userId)
        dataStore.edit { prefs ->
            val updated = transform(prefs[key])
            if (updated == null) {
                prefs.remove(key)
            } else {
                prefs[key] = updated
            }
        }
    }

    suspend fun clearPendingMutationGenerations(userId: Long) {
        val key = pendingMutationGenerationsKey(userId)
        dataStore.edit { prefs -> prefs.remove(key) }
    }

    fun observeQuarantinedOfflineEditsJson(userId: Long): Flow<String?> {
        val key = quarantinedOfflineEditsKey(userId)
        return dataStore.data.map { prefs -> prefs[key] }
    }

    suspend fun updateQuarantinedOfflineEditsJson(
        userId: Long,
        transform: (String?) -> String?,
    ) {
        val key = quarantinedOfflineEditsKey(userId)
        dataStore.edit { prefs ->
            val updated = transform(prefs[key])
            if (updated == null) {
                prefs.remove(key)
            } else {
                prefs[key] = updated
            }
        }
    }

    suspend fun clearQuarantinedOfflineEdits(userId: Long) {
        val key = quarantinedOfflineEditsKey(userId)
        dataStore.edit { prefs -> prefs.remove(key) }
    }

    suspend fun clearReplacementGenerationState(userId: Long) {
        dataStore.edit { prefs ->
            prefs.remove(reconciledReplaceVersionKey(userId))
            prefs.remove(pendingMutationGenerationsKey(userId))
            prefs.remove(quarantinedOfflineEditsKey(userId))
        }
    }

    private companion object {
        val KEY_THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val KEY_ACTIVE_USER_ID = longPreferencesKey("active_user_id")
        val KEY_EXPLICITLY_SIGNED_OUT = booleanPreferencesKey("explicitly_signed_out")
        val KEY_SEEDED_ROADMAP_VERSION = intPreferencesKey("seeded_roadmap_version")
        val KEY_PENDING_PROFILE_USER_ID = longPreferencesKey("pending_profile_user_id")
        val KEY_PENDING_PROFILE_FULL_NAME = stringPreferencesKey("pending_profile_full_name")
        val KEY_PENDING_PROFILE_USERNAME = stringPreferencesKey("pending_profile_username")
        val KEY_PENDING_PROFILE_UPDATED_AT = longPreferencesKey("pending_profile_updated_at")
        val KEY_ACCESS_REVOKED_NOTICE = stringPreferencesKey("access_revoked_notice")
        val KEY_DISMISSED_UPDATE_VERSION = stringPreferencesKey("dismissed_update_version")

        fun reconciledReplaceVersionKey(userId: Long) =
            longPreferencesKey("reconciled_replace_version_$userId")

        fun pendingMutationGenerationsKey(userId: Long) =
            stringPreferencesKey("pending_mutation_generations_$userId")

        fun quarantinedOfflineEditsKey(userId: Long) =
            stringPreferencesKey("quarantined_offline_edits_$userId")
    }
}

data class PendingProfileSync(
    val userId: Long,
    val fullName: String? = null,
    val username: String? = null,
    val updatedAtMillis: Long = 0L,
)
