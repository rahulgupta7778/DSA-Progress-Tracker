package com.example.dsatracker.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import kotlinx.coroutines.flow.Flow

/**
 * Every query is explicitly scoped by userId to prevent cross-profile data leakage.
 * Transactional field-specific upserts enforce one row per (user_id, problem_id)
 * without clobbering unrelated fields (notes, status, revisit).
 */
@Dao
interface UserProgressDao {

    @Query("SELECT * FROM user_progress WHERE user_id = :userId ORDER BY updated_at DESC")
    fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>>

    @Query("SELECT * FROM user_progress WHERE user_id = :userId AND problem_id = :problemId LIMIT 1")
    fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?>

    @Query("SELECT COUNT(*) FROM user_progress WHERE user_id = :userId AND status = :solvedStatus")
    fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int>

    @Query("SELECT * FROM user_progress WHERE user_id = :userId AND problem_id = :problemId LIMIT 1")
    suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity?

    @Query(
        """
        SELECT * FROM user_progress
        WHERE user_id = :userId
          AND (status != :defaultStatus OR revisit != :defaultRevisit OR TRIM(notes) != '')
        ORDER BY updated_at ASC
        """,
    )
    suspend fun getNonDefaultProgressForUser(
        userId: Long,
        defaultStatus: String,
        defaultRevisit: String,
    ): List<UserProgressEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProgressIgnore(progress: UserProgressEntity): Long

    /**
     * Atomically initializes default 'Not Attempted' progress rows for every authentic master problem
     * for [userId]. Uses INSERT OR IGNORE on the UNIQUE(user_id, problem_id) index so existing
     * progress, notes, and revisit values are never overwritten.
     */
    @Query(
        """
        INSERT OR IGNORE INTO user_progress (user_id, problem_id, status, notes, revisit, updated_at)
        SELECT :userId, problem_id, :defaultStatus, '', :defaultRevisit, :updatedAt
        FROM master_problems
        """,
    )
    suspend fun initializeDefaultProgressForUser(
        userId: Long,
        defaultStatus: String,
        defaultRevisit: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE user_progress
        SET status = :status, updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun updateStatusOnly(
        userId: Long,
        problemId: Long,
        status: String,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE user_progress
        SET revisit = :revisit, updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun updateRevisitOnly(
        userId: Long,
        problemId: Long,
        revisit: String,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE user_progress
        SET notes = :notes, updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun updateNotesOnly(
        userId: Long,
        problemId: Long,
        notes: String,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE user_progress
        SET status = :status, notes = :notes, revisit = :revisit, updated_at = :updatedAt
        WHERE user_id = :userId AND problem_id = :problemId
        """,
    )
    suspend fun updateProgressFields(
        userId: Long,
        problemId: Long,
        status: String,
        notes: String,
        revisit: String,
        updatedAt: Long,
    ): Int

    @Transaction
    suspend fun upsertStatus(
        userId: Long,
        problemId: Long,
        status: String,
        updatedAt: Long,
    ) {
        val updated = updateStatusOnly(
            userId = userId,
            problemId = problemId,
            status = status,
            updatedAt = updatedAt,
        )
        if (updated == 0) {
            val insertedId = insertProgressIgnore(
                UserProgressEntity(
                    userId = userId,
                    problemId = problemId,
                    status = status,
                    notes = "",
                    revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                    updatedAt = updatedAt,
                ),
            )
            if (insertedId == -1L) {
                updateStatusOnly(
                    userId = userId,
                    problemId = problemId,
                    status = status,
                    updatedAt = updatedAt,
                )
            }
        }
    }

    @Transaction
    suspend fun upsertRevisit(
        userId: Long,
        problemId: Long,
        revisit: String,
        updatedAt: Long,
    ) {
        val updated = updateRevisitOnly(
            userId = userId,
            problemId = problemId,
            revisit = revisit,
            updatedAt = updatedAt,
        )
        if (updated == 0) {
            val insertedId = insertProgressIgnore(
                UserProgressEntity(
                    userId = userId,
                    problemId = problemId,
                    status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    notes = "",
                    revisit = revisit,
                    updatedAt = updatedAt,
                ),
            )
            if (insertedId == -1L) {
                updateRevisitOnly(
                    userId = userId,
                    problemId = problemId,
                    revisit = revisit,
                    updatedAt = updatedAt,
                )
            }
        }
    }

    @Transaction
    suspend fun upsertNotes(
        userId: Long,
        problemId: Long,
        notes: String,
        updatedAt: Long,
    ) {
        val updated = updateNotesOnly(
            userId = userId,
            problemId = problemId,
            notes = notes,
            updatedAt = updatedAt,
        )
        if (updated == 0) {
            val insertedId = insertProgressIgnore(
                UserProgressEntity(
                    userId = userId,
                    problemId = problemId,
                    status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    notes = notes,
                    revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                    updatedAt = updatedAt,
                ),
            )
            if (insertedId == -1L) {
                updateNotesOnly(
                    userId = userId,
                    problemId = problemId,
                    notes = notes,
                    updatedAt = updatedAt,
                )
            }
        }
    }

    @Transaction
    suspend fun upsertProgress(progress: UserProgressEntity): Long {
        val updated = updateProgressFields(
            userId = progress.userId,
            problemId = progress.problemId,
            status = progress.status,
            notes = progress.notes,
            revisit = progress.revisit,
            updatedAt = progress.updatedAt,
        )
        if (updated > 0) {
            return getProgressForUserAndProblem(progress.userId, progress.problemId)?.progressId ?: 0L
        }
        return insertProgressIgnore(progress)
    }

    /**
     * Deletes ONLY progress rows belonging to [userId]. Never modifies master_problems or other users.
     */
    @Query("DELETE FROM user_progress WHERE user_id = :userId")
    suspend fun deleteAllProgressForUser(userId: Long): Int
}
