package com.example.dsatracker.domain.model

/**
 * User-visible synchronization state derived strictly from Room outbox state,
 * server confirmation metadata, auth session status, and live connectivity.
 */
enum class SyncStatus {
    LOCAL_ONLY,
    SYNCED,
    SYNCING,
    PENDING_CHANGES,
    OFFLINE,
    SYNC_FAILED,
}

enum class SyncTrigger {
    APP_START,
    APP_FOREGROUND,
    LOGIN,
    LOCAL_CHANGE,
    PROFILE_CHANGE,
    CONNECTIVITY_RESTORED,
    MANUAL,
    BACKGROUND_WORKER,
    REALTIME_EVENT,
}

data class SyncStatusSnapshot(
    val status: SyncStatus = SyncStatus.LOCAL_ONLY,
    val isCloudLinked: Boolean = false,
    val isCloudConfigured: Boolean = false,
    val isOnline: Boolean = true,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val lastSyncedAtMillis: Long? = null,
    val errorMessage: String? = null,
    val authExpired: Boolean = false,
    val supersededOfflineEditCount: Int = 0,
)

sealed interface SyncRunResult {
    data class Success(
        val uploadedCount: Int,
        val downloadedCount: Int,
        val conflictsResolvedCount: Int,
    ) : SyncRunResult

    data object SkippedLocalOnly : SyncRunResult
    data object SkippedOffline : SyncRunResult
    data object SkippedNotConfigured : SyncRunResult
    data class AuthRequired(val reason: String) : SyncRunResult
    data class AuthMismatch(val reason: String) : SyncRunResult
    data class AccessRevoked(val reason: String) : SyncRunResult
    data class TransientFailure(val message: String) : SyncRunResult
}
