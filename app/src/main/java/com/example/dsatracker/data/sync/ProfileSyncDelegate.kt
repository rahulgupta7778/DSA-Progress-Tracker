package com.example.dsatracker.data.sync

import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

sealed interface ProfileSyncOutcome {
    data object UpToDate : ProfileSyncOutcome
    data object Updated : ProfileSyncOutcome
    data class AuthExpired(val reason: String) : ProfileSyncOutcome
    data class AccessRevoked(val reason: String) : ProfileSyncOutcome
    data class TransientFailure(val message: String) : ProfileSyncOutcome
}

/**
 * Synchronizes user profile details (full name, username, date of birth, email) and verifies
 * the live Supabase Auth session between Room and Supabase across all logged-in devices.
 *
 * Security invariant: Passwords are never persisted or transmitted through Room or DataStore;
 * Supabase Auth remains the exclusive credential authority across devices.
 */
interface ProfileSyncDelegate {
    suspend fun syncProfileForUser(localUserId: Long): ProfileSyncOutcome
    suspend fun getLastObservedCloudReplaceVersion(localUserId: Long): Long? = null
}

class CloudProfileSyncDelegate(
    private val userDao: UserDao,
    private val preferencesDataStore: AppPreferencesDataStore,
    private val supabaseAuthGateway: SupabaseAuthGateway,
) : ProfileSyncDelegate {

    private val observedReplaceVersions = mutableMapOf<Long, Long>()

    override suspend fun getLastObservedCloudReplaceVersion(localUserId: Long): Long? =
        synchronized(observedReplaceVersions) { observedReplaceVersions[localUserId] }

    override suspend fun syncProfileForUser(localUserId: Long): ProfileSyncOutcome {
        if (!supabaseAuthGateway.isConfigured) {
            return ProfileSyncOutcome.UpToDate
        }

        val localUser = userDao.getUserById(localUserId) ?: return ProfileSyncOutcome.UpToDate
        val linkedCloudId = localUser.supabaseUserId?.takeIf { it.isNotBlank() }
            ?: return ProfileSyncOutcome.UpToDate

        // 1. Push any pending offline profile edits FIRST so local name/username changes are never lost.
        val pending = runCatching { preferencesDataStore.pendingProfileSync.first() }.getOrNull()
            ?.takeIf { it.userId == localUserId }

        if (pending != null) {
            var nameSynced = pending.fullName == null
            var usernameSynced = pending.username == null

            if (pending.fullName != null) {
                val pushName = supabaseAuthGateway.updateProfileName(
                    supabaseUserId = linkedCloudId,
                    fullName = pending.fullName,
                )
                pushName.fold(
                    onSuccess = { nameSynced = true },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        if (error is AccountException.AccessRevoked) {
                            return ProfileSyncOutcome.AccessRevoked(error.message)
                        }
                        if (error is AccountException.UnauthenticatedCloudSession) {
                            return ProfileSyncOutcome.AuthExpired(
                                error.message ?: "Your cloud session expired. Sign in again to synchronize.",
                            )
                        }
                        return ProfileSyncOutcome.TransientFailure(
                            error.message ?: "Unable to sync profile name right now.",
                        )
                    },
                )
            }

            if (pending.username != null) {
                val pushUsername = supabaseAuthGateway.updateProfileUsername(
                    supabaseUserId = linkedCloudId,
                    username = pending.username,
                )
                pushUsername.fold(
                    onSuccess = { usernameSynced = true },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        when (error) {
                            is AccountException.AccessRevoked -> {
                                return ProfileSyncOutcome.AccessRevoked(error.message)
                            }
                            is AccountException.UnauthenticatedCloudSession -> {
                                return ProfileSyncOutcome.AuthExpired(
                                    error.message ?: "Your cloud session expired. Sign in again to synchronize.",
                                )
                            }
                            is AccountException.DuplicateAccount -> {
                                // Authoritative cloud username wins if another account claimed the offline edit.
                                usernameSynced = true
                            }
                            else -> {
                                return ProfileSyncOutcome.TransientFailure(
                                    error.message ?: "Unable to sync username right now.",
                                )
                            }
                        }
                    },
                )
            }

            if (nameSynced && usernameSynced) {
                preferencesDataStore.clearPendingProfileSync(localUserId)
            }
        }

        // 2. Pull the latest authoritative profile & live Auth session metadata from Supabase.
        val liveResult = supabaseAuthGateway.fetchLiveCloudProfile()
        val remote = liveResult.getOrElse { error ->
            if (error is CancellationException) throw error
            return when (error) {
                is AccountException.AccessRevoked -> ProfileSyncOutcome.AccessRevoked(error.message)
                is AccountException.UnauthenticatedCloudSession -> ProfileSyncOutcome.AuthExpired(
                    error.message ?: "Your cloud session expired. Sign in again to synchronize.",
                )
                else -> ProfileSyncOutcome.TransientFailure(
                    error.message ?: "Unable to refresh cloud profile right now.",
                )
            }
        }

        // Strict user isolation: never apply another user's profile onto this local record.
        if (remote.supabaseUserId != linkedCloudId) {
            return ProfileSyncOutcome.AuthExpired(
                "Active cloud session does not match this account. Please sign in again.",
            )
        }

        synchronized(observedReplaceVersions) {
            observedReplaceVersions[localUserId] = remote.progressReplaceVersion.coerceAtLeast(0L)
        }

        val resolvedFullName = remote.fullName.ifBlank { remote.username }
        val resolvedEmail = remote.email.takeIf { it.isNotBlank() } ?: localUser.email
        val hasProfileDelta =
            localUser.fullName != resolvedFullName ||
                localUser.username != remote.username ||
                localUser.dateOfBirth != remote.dateOfBirthIso ||
                localUser.email != resolvedEmail

        if (!hasProfileDelta) {
            return ProfileSyncOutcome.UpToDate
        }

        userDao.updateCloudProfileFields(
            userId = localUser.userId,
            fullName = resolvedFullName,
            username = remote.username,
            dateOfBirth = remote.dateOfBirthIso,
            email = resolvedEmail,
        )
        return ProfileSyncOutcome.Updated
    }
}
