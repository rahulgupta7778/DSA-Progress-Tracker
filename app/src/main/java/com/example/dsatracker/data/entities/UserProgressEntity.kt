package com.example.dsatracker.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Per-user progress table strictly isolated by userId with foreign keys
 * to both users and master_problems.
 */
@Entity(
    tableName = "user_progress",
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
        Index(value = ["user_id"]),
        Index(value = ["problem_id"]),
        Index(value = ["user_id", "status"]),
        Index(value = ["user_id", "revisit"]),
    ],
)
data class UserProgressEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "progress_id")
    val progressId: Long = 0L,
    @ColumnInfo(name = "user_id")
    val userId: Long,
    @ColumnInfo(name = "problem_id")
    val problemId: Long,
    @ColumnInfo(name = "status")
    val status: String = "Not Attempted",
    @ColumnInfo(name = "notes")
    val notes: String = "",
    @ColumnInfo(name = "revisit")
    val revisit: String = "Not Attempted",
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
