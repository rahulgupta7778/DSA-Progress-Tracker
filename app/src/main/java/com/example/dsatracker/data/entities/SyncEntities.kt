package com.example.dsatracker.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persistent local outbox table tracking unsynchronized per-user problem progress mutations.
 *
 * Uniquely indexed by (user_id, problem_id) to prevent duplicate queued operations for the same
 * problem while strictly isolating each user's pending work. Never stores passwords or tokens.
 */
@Entity(
    tableName = "sync_queue",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MasterProblemEntity::class,
            parentColumns = ["problem_id"],
            childColumns = ["problem_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["user_id", "problem_id"], unique = true),
        Index(value = ["problem_id"]),
        Index(value = ["user_id", "sync_status"]),
        Index(value = ["user_id", "next_retry_at"]),
    ],
)
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "queue_id")
    val queueId: Long = 0L,
    @ColumnInfo(name = "user_id")
    val userId: Long,
    @ColumnInfo(name = "problem_id")
    val problemId: Long,
    @ColumnInfo(name = "operation_type")
    val operationType: String = SyncOperationType.UPSERT_PROGRESS.storageValue,
    @ColumnInfo(name = "dirty_fields")
    val dirtyFields: String = SyncDirtyFields.ALL,
    @ColumnInfo(name = "local_updated_at")
    val localUpdatedAt: Long,
    @ColumnInfo(name = "sync_status")
    val syncStatus: String = SyncQueueStatus.PENDING.storageValue,
    @ColumnInfo(name = "retry_count")
    val retryCount: Int = 0,
    @ColumnInfo(name = "next_retry_at")
    val nextRetryAt: Long = 0L,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

object SyncDirtyFields {
    const val STATUS = "STATUS"
    const val REVISIT = "REVISIT"
    const val NOTES = "NOTES"
    const val ALL = "STATUS,REVISIT,NOTES"

    fun merge(existing: String?, added: String): String {
        val tokens = linkedSetOf<String>()
        existing.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { tokens.add(it) }
        added.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { tokens.add(it) }
        return if (tokens.isEmpty()) ALL else tokens.joinToString(",")
    }

    fun includesNotes(dirtyFields: String?): Boolean {
        val tokens = dirtyFields.orEmpty().split(',').map { it.trim() }
        return tokens.contains(NOTES) || tokens.contains("ALL")
    }
}

enum class SyncOperationType(val storageValue: String) {
    UPSERT_PROGRESS("UPSERT_PROGRESS"),
}

enum class SyncQueueStatus(val storageValue: String) {
    PENDING("PENDING"),
    IN_PROGRESS("IN_PROGRESS"),
    FAILED("FAILED"),
    AUTH_REQUIRED("AUTH_REQUIRED"),
}

/**
 * Per-user synchronization watermark and status metadata stored locally in Room.
 * Strictly isolated by user_id and never stores credentials or tokens.
 */
@Entity(
    tableName = "user_sync_state",
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class UserSyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "user_id")
    val userId: Long,
    @ColumnInfo(name = "last_pulled_at_iso")
    val lastPulledAtIso: String? = null,
    @ColumnInfo(name = "last_synced_at_millis")
    val lastSyncedAtMillis: Long? = null,
    @ColumnInfo(name = "last_sync_error")
    val lastSyncError: String? = null,
    @ColumnInfo(name = "auth_expired")
    val authExpired: Boolean = false,
)
