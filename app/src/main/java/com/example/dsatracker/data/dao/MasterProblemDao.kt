package com.example.dsatracker.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.dsatracker.data.entities.MasterProblemEntity
import kotlinx.coroutines.flow.Flow

/**
 * Provides read-only access to the bundled master DSA roadmap.
 * Write access is strictly limited to internal asset seeding.
 */
@Dao
interface MasterProblemDao {

    @Query("SELECT COUNT(*) FROM master_problems")
    fun observeTotalProblemCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM master_problems")
    suspend fun getTotalProblemCount(): Int

    @Query("SELECT * FROM master_problems ORDER BY order_index ASC, serial_no ASC")
    fun observeAllProblems(): Flow<List<MasterProblemEntity>>

    @Query("SELECT * FROM master_problems ORDER BY order_index ASC, serial_no ASC")
    suspend fun getAllProblemsOnce(): List<MasterProblemEntity>

    @Query("SELECT * FROM master_problems WHERE problem_id = :problemId LIMIT 1")
    suspend fun getProblemById(problemId: Long): MasterProblemEntity?

    @Query("SELECT * FROM master_problems WHERE problem_id = :problemId LIMIT 1")
    fun observeProblemById(problemId: Long): Flow<MasterProblemEntity?>

    @Query("SELECT topic FROM master_problems GROUP BY topic ORDER BY MIN(order_index) ASC")
    fun observeDistinctTopics(): Flow<List<String>>

    @Query("SELECT * FROM master_problems WHERE topic = :topic ORDER BY order_index ASC, serial_no ASC")
    fun observeProblemsByTopic(topic: String): Flow<List<MasterProblemEntity>>

    @Query("SELECT * FROM master_problems WHERE phase = :phase ORDER BY order_index ASC, serial_no ASC")
    fun observeProblemsByPhase(phase: String): Flow<List<MasterProblemEntity>>

    @Query(
        "SELECT * FROM master_problems WHERE phase = :phase AND topic = :topic ORDER BY order_index ASC, serial_no ASC",
    )
    fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblemEntity>>

    @Query(
        """
        SELECT * FROM master_problems
        WHERE LOWER(CAST(serial_no AS TEXT)) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(sub_serial_no) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(problem_name) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(topic) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(subtopic) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(phase) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(platform) LIKE LOWER(:escapedPattern) ESCAPE '\'
           OR LOWER(difficulty) LIKE LOWER(:escapedPattern) ESCAPE '\'
        ORDER BY order_index ASC, serial_no ASC
        """,
    )
    fun searchProblems(escapedPattern: String): Flow<List<MasterProblemEntity>>

    /**
     * Inserts new master problems while ignoring conflicts so existing rows are never deleted.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMasterProblemsIgnoreConflicts(problems: List<MasterProblemEntity>): List<Long>

    /**
     * Updates existing master problem metadata in place without triggering ON DELETE CASCADE on user_progress.
     */
    @Update
    suspend fun updateMasterProblems(problems: List<MasterProblemEntity>)

    /**
     * Reserved strictly for versioned bundled asset seeding (RoadmapSeeder).
     * Performs non-destructive upsert (INSERT OR IGNORE + in-place UPDATE) so refreshing
     * master roadmap records never deletes or overwrites per-user progress rows.
     */
    @Transaction
    suspend fun upsertMasterProblemsFromSeed(problems: List<MasterProblemEntity>) {
        if (problems.isEmpty()) return
        val insertResults = insertMasterProblemsIgnoreConflicts(problems)
        val existingToUpdate = problems.filterIndexed { index, _ -> insertResults[index] == -1L }
        if (existingToUpdate.isNotEmpty()) {
            updateMasterProblems(existingToUpdate)
        }
    }
}
