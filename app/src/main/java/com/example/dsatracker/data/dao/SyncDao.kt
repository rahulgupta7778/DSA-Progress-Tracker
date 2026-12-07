package com.example.dsatracker.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.dsatracker.data.entities.SyncOperationType
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.SyncQueueStatus
import com.example.dsatracker.data.entities.UserSyncStateEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for the persistent per-user synchronization outbox and sync watermarks.
 * Every query is strictly scoped by userId so pending changes never cross account boundaries.
 */
@Dao
interface SyncDao {

    @Query("SELECT * FROM sync_queue WHERE user_id = :userId ORDER BY local_updated_at ASC")
    suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE user_id = :userId AND problem_id = :problemId LIMIT 1")
    suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity?

    @Query(
        """
        SELECT * FROM sync_queue
        WHERE user_id = :userId
          AND retry_count < :maxRetries
          AND next_retry_at <= :nowMillis
          AND sync_status IN ('PENDING', 'FAILED', 'IN_PROGRESS')
        ORDER BY local_updated_at ASC
        LIMIT :limit
        """,
    )
    suspend fun getEligibleQueueEntries(
        userId: Long,
        maxRetries: Int,
        nowMillis: Long,
        limit: Int,
    ): List<SyncQueueEntity>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE user_id = :userId")
    fun observePendingCountForUser(userId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE user_id = :userId")
    suspend fun getPendingCountForUser(userId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM sync_queue
        WHERE user_id = :userId
          AND (sync_status = 'FAILED' OR sync_status = 'AUTH_REQUIRED')
        """,
    )
    fun observeFailedCountForUser(userId: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM sync_queue
        WHERE user_id = :userId
          AND (sync_status = 'FAILED' OR sync_status = 'AUTH_REQUIRED')
        """,
    )
    suspend fun getFailedCountForUser(userId: Long): Int

    @Query("SELECT * FROM sync_queue WHERE user_id = :userId ORDER BY updated_at DESC LIMIT 1")
    fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long

    @Query(
        """
        UPDATE sync_queue
        SET operation_type = :operationType,
            dirty_fields = :dirtyFields,
            local_updated_at = :localUpdatedAt,
            sync_status = :syncStatus,
            retry_count = 0,
            next_retry_at = 0,
            last_error = NULL,
            updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun resetQueueEntryForNewEdit(
        userId: Long,
        problemId: Long,
        operationType: String,
        dirtyFields: String,
        localUpdatedAt: Long,
        syncStatus: String,
        updatedAt: Long,
    ): Int

    /**
     * Deduplicating upsert into sync_queue on UNIQUE(user_id, problem_id).
     * Repeated local edits to the same problem coalesce into a single pending outbox record
     * while accumulating the touched field flags (STATUS / REVISIT / NOTES).
     */
    @Transaction
    suspend fun enqueueOrCoalesceProgressChange(
        userId: Long,
        problemId: Long,
        dirtyField: String = com.example.dsatracker.data.entities.SyncDirtyFields.ALL,
        localUpdatedAt: Long,
        nowMillis: Long,
    ) {
        val existing = getQueueEntry(userId = userId, problemId = problemId)
        val mergedDirty = com.example.dsatracker.data.entities.SyncDirtyFields.merge(
            existing = existing?.dirtyFields,
            added = dirtyField,
        )
        val updated = resetQueueEntryForNewEdit(
            userId = userId,
            problemId = problemId,
            operationType = SyncOperationType.UPSERT_PROGRESS.storageValue,
            dirtyFields = mergedDirty,
            localUpdatedAt = localUpdatedAt,
            syncStatus = SyncQueueStatus.PENDING.storageValue,
            updatedAt = nowMillis,
        )
        if (updated == 0) {
            val inserted = insertQueueIgnore(
                SyncQueueEntity(
                    userId = userId,
                    problemId = problemId,
                    operationType = SyncOperationType.UPSERT_PROGRESS.storageValue,
                    dirtyFields = mergedDirty,
                    localUpdatedAt = localUpdatedAt,
                    syncStatus = SyncQueueStatus.PENDING.storageValue,
                    retryCount = 0,
                    nextRetryAt = 0L,
                    lastError = null,
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                ),
            )
            if (inserted == -1L) {
                resetQueueEntryForNewEdit(
                    userId = userId,
                    problemId = problemId,
                    operationType = SyncOperationType.UPSERT_PROGRESS.storageValue,
                    dirtyFields = mergedDirty,
                    localUpdatedAt = localUpdatedAt,
                    syncStatus = SyncQueueStatus.PENDING.storageValue,
                    updatedAt = nowMillis,
                )
            }
        }
    }

    @Query(
        """
        UPDATE sync_queue
        SET sync_status = :status, updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id IN (:problemIds)
        """,
    )
    suspend fun markEntriesStatus(
        userId: Long,
        problemIds: List<Long>,
        status: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sync_queue
        SET sync_status = 'FAILED',
            retry_count = retry_count + 1,
            next_retry_at = :nextRetryAt,
            last_error = :lastError,
            updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun recordEntryFailure(
        userId: Long,
        problemId: Long,
        nextRetryAt: Long,
        lastError: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sync_queue
        SET sync_status = 'AUTH_REQUIRED',
            last_error = :lastError,
            updated_at = :updatedAt
        WHERE user_id = :userId
        """,
    )
    suspend fun markAllUserEntriesAuthRequired(
        userId: Long,
        lastError: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sync_queue
        SET sync_status = 'PENDING',
            retry_count = 0,
            next_retry_at = 0,
            last_error = NULL,
            updated_at = :updatedAt
        WHERE user_id = :userId
        """,
    )
    suspend fun resetRetryStateForUser(
        userId: Long,
        updatedAt: Long,
    )

    /**
     * Deletes a queue entry ONLY if its local_updated_at still matches the snapshot that was
     * confirmed by the server. If the user made a newer edit while upload was in flight,
     * the entry is preserved for the next sync pass.
     */
    @Query(
        """
        DELETE FROM sync_queue
        WHERE user_id = :userId
          AND problem_id = :problemId
          AND local_updated_at <= :confirmedLocalUpdatedAt
        """,
    )
    suspend fun deleteEntryIfUnchanged(
        userId: Long,
        problemId: Long,
        confirmedLocalUpdatedAt: Long,
    ): Int

    @Query("DELETE FROM sync_queue WHERE user_id = :userId")
    suspend fun deleteAllQueueEntriesForUser(userId: Long): Int

    @Query("DELETE FROM sync_queue WHERE user_id = :userId AND problem_id IN (:problemIds)")
    suspend fun deleteQueueEntriesForProblems(userId: Long, problemIds: List<Long>): Int

    @Query("SELECT * FROM user_sync_state WHERE user_id = :userId LIMIT 1")
    fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?>

    @Query("SELECT * FROM user_sync_state WHERE user_id = :userId LIMIT 1")
    suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: UserSyncStateEntity)

    @Query("DELETE FROM user_sync_state WHERE user_id = :userId")
    suspend fun deleteSyncStateForUser(userId: Long): Int
}
