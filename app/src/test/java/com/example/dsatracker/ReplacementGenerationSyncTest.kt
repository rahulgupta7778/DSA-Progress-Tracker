package com.example.dsatracker

import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.SyncDirtyFields
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.SyncQueueStatus
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.data.sync.InMemoryReplacementGenerationStore
import com.example.dsatracker.data.sync.ProfileSyncDelegate
import com.example.dsatracker.data.sync.ProfileSyncOutcome
import com.example.dsatracker.data.sync.ProgressConflictResolver
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplacementGenerationSyncTest {

    // Actual 19-digit BIGINT problem IDs from supabase/migrations/003_seed_master_problems.sql
    private val p1Id = 3317081461442990279L
    private val p2Id = 3417846789436537037L
    private val p3Id = 6902859461390751851L
    private val p4Id = 7368824557914973936L

    private val cloudUid = "uuid-replace-gen-user-1"

    @Test
    fun `offline old-generation mutations are quarantined and do NOT resurrect records deleted by Replace Restore`() = runTest {
        val harness = createHarness()

        // Both devices start at generation 0 with p1 and p2 solved in cloud & locally.
        harness.cloud.putRow(p1Id, ProblemStatus.DONE.storageValue, "Initial note p1", RevisitStatus.NO_REVISIT_REQUIRED.storageValue, 1_760_000_001_000L)
        harness.cloud.putRow(p2Id, ProblemStatus.DONE.storageValue, "Initial note p2", RevisitStatus.NO_REVISIT_REQUIRED.storageValue, 1_760_000_001_000L)
        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        assertEquals(0L, harness.genStore.getReconciledReplaceVersion(harness.localUserId))

        // Device goes offline at generation 0 and edits p2 (which will be removed by Replace Restore)
        // plus edits p3 (also absent from the Replace Restore backup).
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = harness.localUserId,
                problemId = p2Id,
                status = ProblemStatus.CODE_DONE.storageValue,
                notes = "Offline laptop/phone note on p2",
                revisit = RevisitStatus.REVISIT.storageValue,
                updatedAt = 1_760_000_010_000L,
            ),
        )
        harness.syncDao.enqueueOrCoalesceProgressChange(
            userId = harness.localUserId,
            problemId = p2Id,
            dirtyField = SyncDirtyFields.ALL,
            localUpdatedAt = 1_760_000_010_000L,
            nowMillis = 1_760_000_010_000L,
        )
        harness.genStore.recordPendingMutationGeneration(harness.localUserId, p2Id, 0L)

        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = harness.localUserId,
                problemId = p3Id,
                status = ProblemStatus.DONE.storageValue,
                notes = "Offline solve of p3 before replace",
                revisit = RevisitStatus.CAN_REVISIT.storageValue,
                updatedAt = 1_760_000_011_000L,
            ),
        )
        harness.syncDao.enqueueOrCoalesceProgressChange(
            userId = harness.localUserId,
            problemId = p3Id,
            dirtyField = SyncDirtyFields.ALL,
            localUpdatedAt = 1_760_000_011_000L,
            nowMillis = 1_760_000_011_000L,
        )
        harness.genStore.recordPendingMutationGeneration(harness.localUserId, p3Id, 0L)

        // Meanwhile, another device executes Replace Restore: keeps ONLY p1 & adds p4; p2 & p3 are removed.
        // Cloud atomically increments progress_replace_version from 0 -> 1.
        harness.cloud.replaceAll(
            newRows = listOf(
                CloudProgressUploadItem(p1Id, ProblemStatus.DONE.storageValue, "Restored note p1", RevisitStatus.NO_REVISIT_REQUIRED.storageValue),
                CloudProgressUploadItem(p4Id, ProblemStatus.TRIED.storageValue, "Restored note p4", RevisitStatus.REVISIT.storageValue),
            ),
            timestampMillis = 1_760_000_020_000L,
        )
        assertEquals(1L, harness.cloud.replaceVersion)

        // Device reconnects and synchronizes.
        val result = harness.engine.synchronizeUser(harness.localUserId)
        assertTrue(result is SyncRunResult.Success)

        // CRITICAL: Cloud MUST NOT have p2 or p3 resurrected!
        assertEquals(setOf(p1Id, p4Id), harness.cloud.rows.keys)
        assertNull(harness.cloud.rows[p2Id])
        assertNull(harness.cloud.rows[p3Id])

        // Local reconciled version advanced to 1, and local Room matches cloud (p2 & p3 reset to default).
        assertEquals(1L, harness.genStore.getReconciledReplaceVersion(harness.localUserId))
        assertEquals(ProblemStatus.DONE.storageValue, harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p1Id)?.status)
        assertEquals("Restored note p1", harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p1Id)?.notes)
        assertEquals(ProblemStatus.TRIED.storageValue, harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p4Id)?.status)
        assertEquals(ProblemStatus.NOT_ATTEMPTED.storageValue, harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p2Id)?.status)
        assertEquals("", harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p2Id)?.notes)
        assertEquals(ProblemStatus.NOT_ATTEMPTED.storageValue, harness.progressDao.getProgressForUserAndProblem(harness.localUserId, p3Id)?.status)

        // CRITICAL: Old offline edits were NOT silently deleted — they are preserved in quarantine for explicit recovery!
        val quarantined = harness.genStore.getQuarantinedEdits(harness.localUserId)
        assertEquals(2, quarantined.size)
        val qP2 = quarantined.first { it.problemId == p2Id }
        assertEquals("Offline laptop/phone note on p2", qP2.notes)
        assertEquals(0L, qP2.baseReplaceVersion)
        assertEquals(1L, qP2.supersededByReplaceVersion)
        val qP3 = quarantined.first { it.problemId == p3Id }
        assertEquals("Offline solve of p3 before replace", qP3.notes)
        assertEquals(0, harness.syncDao.getPendingCountForUser(harness.localUserId))
    }

    @Test
    fun `explicit reapply recovers quarantined offline edits into current generation and syncs cleanly while discard clears them`() = runTest {
        val harness = createHarness()

        // Seed generation 0 and create an offline edit on p1 (which also has a restored note in gen 1).
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = harness.localUserId,
                problemId = p1Id,
                status = ProblemStatus.DONE.storageValue,
                notes = "My offline insight for p1",
                revisit = RevisitStatus.REVISIT.storageValue,
                updatedAt = 1_760_000_005_000L,
            ),
        )
        harness.syncDao.enqueueOrCoalesceProgressChange(
            userId = harness.localUserId,
            problemId = p1Id,
            dirtyField = SyncDirtyFields.ALL,
            localUpdatedAt = 1_760_000_005_000L,
            nowMillis = 1_760_000_005_000L,
        )
        harness.genStore.recordPendingMutationGeneration(harness.localUserId, p1Id, 0L)

        // Replace Restore on another device advances generation to 1 with a different note on p1.
        harness.cloud.replaceAll(
            newRows = listOf(
                CloudProgressUploadItem(p1Id, ProblemStatus.TRIED.storageValue, "Backup note for p1", RevisitStatus.CAN_REVISIT.storageValue),
            ),
            timestampMillis = 1_760_000_010_000L,
        )

        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        assertEquals(1, harness.genStore.getQuarantinedEdits(harness.localUserId).size)
        assertEquals("Backup note for p1", harness.cloud.rows[p1Id]?.notes)

        // User explicitly chooses "Re-apply & Sync"
        val reapplied = harness.engine.reapplyQuarantinedOfflineEdits(harness.localUserId)
        assertEquals(1, reapplied)
        assertEquals(0, harness.genStore.getQuarantinedEdits(harness.localUserId).size)
        assertEquals(1L, harness.genStore.getPendingMutationGeneration(harness.localUserId, p1Id))

        // Sync now uploads the re-applied edit under generation 1, preserving BOTH notes losslessly!
        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        val finalCloud = harness.cloud.rows[p1Id]
        assertNotNull(finalCloud)
        assertEquals(ProblemStatus.DONE.storageValue, finalCloud!!.status)
        assertTrue(finalCloud.notes.contains("My offline insight for p1"))
        assertTrue(finalCloud.notes.contains("Backup note for p1"))
        assertTrue(finalCloud.notes.contains(ProgressConflictResolver.MERGED_NOTE_DIVIDER))
    }

    @Test
    fun `new edits created after replacement generation sync normally while explicit discard removes quarantined edits`() = runTest {
        val harness = createHarness()

        // Advance cloud to generation 1 and reconcile
        harness.cloud.replaceAll(
            newRows = listOf(
                CloudProgressUploadItem(p1Id, ProblemStatus.DONE.storageValue, "Gen1 p1", RevisitStatus.NO_REVISIT_REQUIRED.storageValue),
            ),
            timestampMillis = 1_760_000_010_000L,
        )
        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        assertEquals(1L, harness.genStore.getReconciledReplaceVersion(harness.localUserId))

        // Edit p2 under generation 1 -> must sync cleanly to cloud!
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = harness.localUserId,
                problemId = p2Id,
                status = ProblemStatus.LOGIC_DONE.storageValue,
                notes = "Post-replace edit",
                revisit = RevisitStatus.CAN_REVISIT.storageValue,
                updatedAt = 1_760_000_020_000L,
            ),
        )
        harness.syncDao.enqueueOrCoalesceProgressChange(
            userId = harness.localUserId,
            problemId = p2Id,
            dirtyField = SyncDirtyFields.ALL,
            localUpdatedAt = 1_760_000_020_000L,
            nowMillis = 1_760_000_020_000L,
        )
        harness.genStore.recordPendingMutationGeneration(harness.localUserId, p2Id, 1L)

        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        assertEquals(ProblemStatus.LOGIC_DONE.storageValue, harness.cloud.rows[p2Id]?.status)
        assertEquals("Post-replace edit", harness.cloud.rows[p2Id]?.notes)
        assertEquals(0, harness.genStore.getQuarantinedEdits(harness.localUserId).size)

        // Simulate a subsequent replacement to generation 2 with a stale edit, then explicit discard.
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = harness.localUserId,
                problemId = p3Id,
                status = ProblemStatus.TRIED.storageValue,
                notes = "Stale edit to discard",
                revisit = RevisitStatus.REVISIT.storageValue,
                updatedAt = 1_760_000_025_000L,
            ),
        )
        harness.syncDao.enqueueOrCoalesceProgressChange(
            userId = harness.localUserId,
            problemId = p3Id,
            dirtyField = SyncDirtyFields.ALL,
            localUpdatedAt = 1_760_000_025_000L,
            nowMillis = 1_760_000_025_000L,
        )
        harness.genStore.recordPendingMutationGeneration(harness.localUserId, p3Id, 1L)

        harness.cloud.replaceAll(newRows = emptyList(), timestampMillis = 1_760_000_030_000L)
        assertEquals(2L, harness.cloud.replaceVersion)
        assertTrue(harness.engine.synchronizeUser(harness.localUserId) is SyncRunResult.Success)
        assertEquals(1, harness.genStore.getQuarantinedEdits(harness.localUserId).size)

        harness.engine.discardQuarantinedOfflineEdits(harness.localUserId)
        assertEquals(0, harness.genStore.getQuarantinedEdits(harness.localUserId).size)
        assertTrue(harness.cloud.rows.isEmpty())
    }

    // -------------------------------------------------------------------------
    // Test Harness
    // -------------------------------------------------------------------------

    private data class Harness(
        val localUserId: Long,
        val userDao: FakeUserDao,
        val progressDao: FakeProgressDao,
        val syncDao: FakeSyncDao,
        val cloud: FakeCloudBackend,
        val genStore: InMemoryReplacementGenerationStore,
        val engine: ProgressSyncEngine,
    )

    private fun createHarness(): Harness {
        var currentMillis = 1_760_000_050_000L
        val user = UserEntity(
            userId = 1L,
            fullName = "Aarav",
            username = "aarav_dev",
            dateOfBirth = "2002-05-14",
            passwordHash = "",
            passwordSalt = "",
            supabaseUserId = cloudUid,
            email = "aarav@example.com",
            createdAt = 1_700_000_000_000L,
        )
        val userDao = FakeUserDao(listOf(user))
        val progressDao = FakeProgressDao()
        val syncDao = FakeSyncDao()
        val cloud = FakeCloudBackend(cloudUid)
        val genStore = InMemoryReplacementGenerationStore()

        val profileDelegate = object : ProfileSyncDelegate {
            override suspend fun syncProfileForUser(localUserId: Long): ProfileSyncOutcome =
                ProfileSyncOutcome.UpToDate

            override suspend fun getLastObservedCloudReplaceVersion(localUserId: Long): Long =
                cloud.replaceVersion
        }

        val engine = ProgressSyncEngine(
            userDao = userDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = cloud,
            transactionRunner = SyncTransactionRunner.Direct,
            profileSyncDelegate = profileDelegate,
            replacementGenerationStore = genStore,
            clock = { currentMillis += 1_000L; currentMillis },
        )
        return Harness(user.userId, userDao, progressDao, syncDao, cloud, genStore, engine)
    }

    private class FakeCloudBackend(private val activeUid: String) : CloudProgressGateway {
        override val isConfigured: Boolean = true
        val rows = linkedMapOf<Long, CloudProgressRecord>()
        var replaceVersion: Long = 0L

        fun putRow(problemId: Long, status: String, notes: String, revisit: String, updatedMillis: Long) {
            rows[problemId] = CloudProgressRecord(
                supabaseUserId = activeUid,
                problemId = problemId,
                status = status,
                notes = notes,
                revisit = revisit,
                updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(updatedMillis),
                updatedAtMillis = updatedMillis,
            )
        }

        fun replaceAll(newRows: List<CloudProgressUploadItem>, timestampMillis: Long) {
            rows.clear()
            newRows.forEach { putRow(it.problemId, it.status, it.notes, it.revisit, timestampMillis) }
            replaceVersion += 1L
        }

        override suspend fun getAuthenticatedSupabaseUserId(): String = activeUid

        override suspend fun fetchProgressForProblemIds(problemIds: List<Long>): Result<List<CloudProgressRecord>> =
            Result.success(problemIds.mapNotNull { rows[it] })

        override suspend fun upsertProgressBatch(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> {
            val now = 1_760_000_090_000L
            val saved = items.map { item ->
                val record = CloudProgressRecord(
                    supabaseUserId = activeUid,
                    problemId = item.problemId,
                    status = item.status,
                    notes = item.notes,
                    revisit = item.revisit,
                    updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(now),
                    updatedAtMillis = now,
                )
                rows[item.problemId] = record
                record
            }
            return Result.success(saved)
        }

        override suspend fun replaceProgressForAuthenticatedUser(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> {
            replaceAll(items, 1_760_000_095_000L)
            return Result.success(rows.values.toList())
        }

        override suspend fun fetchUserProgressPage(
            updatedAfterIso: String?,
            offset: Long,
            limit: Int,
        ): Result<List<CloudProgressRecord>> {
            val afterMillis = SyncTimestampCodec.parseIsoToEpochMillis(updatedAfterIso)
            val filtered = rows.values
                .filter { afterMillis == null || it.updatedAtMillis >= afterMillis }
                .sortedWith(compareBy<CloudProgressRecord> { it.updatedAtMillis }.thenBy { it.problemId })
            return Result.success(filtered.drop(offset.toInt()).take(limit))
        }

        override suspend fun fetchActiveCloudProblemIds(): Result<Set<Long>> =
            Result.success(rows.keys.toSet())

        override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> = emptyFlow()
    }

    private class FakeUserDao(initial: List<UserEntity>) : UserDao {
        private val state = MutableStateFlow(initial.associateBy { it.userId })
        override suspend fun insertUser(user: UserEntity): Long {
            state.value = state.value + (user.userId to user)
            return user.userId
        }
        override suspend fun getUserById(userId: Long): UserEntity? = state.value[userId]
        override fun observeUserById(userId: Long): Flow<UserEntity?> = state.map { it[userId] }
        override suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity? =
            state.value.values.firstOrNull { it.username.equals(username, ignoreCase = true) }
        override suspend fun findUserByUsernameIgnoreCaseAndDob(username: String, dateOfBirth: String): UserEntity? =
            state.value.values.firstOrNull { it.username.equals(username, ignoreCase = true) && it.dateOfBirth == dateOfBirth }
        override suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity? =
            state.value.values.firstOrNull { it.supabaseUserId == supabaseUserId }
        override suspend fun findUserByEmailIgnoreCase(email: String): UserEntity? =
            state.value.values.firstOrNull { it.email.equals(email, ignoreCase = true) }
        override suspend fun getLatestUser(): UserEntity? = state.value.values.maxByOrNull { it.userId }
        override suspend fun getUserCount(): Int = state.value.size
        override suspend fun getUnlinkedLocalUserCount(): Int = state.value.values.count { it.supabaseUserId.isNullOrBlank() }
        override fun observeAllUsers(): Flow<List<UserEntity>> = state.map { it.values.toList() }
        override suspend fun updateFullName(userId: Long, fullName: String): Int = 1
        override suspend fun updateUsername(userId: Long, username: String): Int = 1
        override suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int = 1
        override suspend fun linkUserToSupabase(userId: Long, supabaseUserId: String, email: String): Int = 1
        override suspend fun updateCloudProfileFields(userId: Long, fullName: String, username: String, dateOfBirth: String, email: String?): Int = 1
        override suspend fun deleteUserById(userId: Long): Int {
            val existed = state.value.containsKey(userId)
            state.value = state.value - userId
            return if (existed) 1 else 0
        }
    }

    private class FakeProgressDao : UserProgressDao {
        private val rows = MutableStateFlow<Map<Pair<Long, Long>, UserProgressEntity>>(emptyMap())

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>> =
            rows.map { it.values.filter { r -> r.userId == userId } }

        override fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?> =
            rows.map { it[userId to problemId] }

        override fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int> =
            rows.map { it.values.count { r -> r.userId == userId && r.status == solvedStatus } }

        override suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity? =
            rows.value[userId to problemId]

        override suspend fun getNonDefaultProgressForUser(
            userId: Long,
            defaultStatus: String,
            defaultRevisit: String,
        ): List<UserProgressEntity> = rows.value.values.filter {
            it.userId == userId && (it.status != defaultStatus || it.revisit != defaultRevisit || it.notes.trim().isNotEmpty())
        }

        override suspend fun insertProgressIgnore(progress: UserProgressEntity): Long {
            val key = progress.userId to progress.problemId
            if (rows.value.containsKey(key)) return -1L
            rows.value = rows.value + (key to progress)
            return 1L
        }

        override suspend fun initializeDefaultProgressForUser(userId: Long, defaultStatus: String, defaultRevisit: String, updatedAt: Long) = Unit

        override suspend fun updateStatusOnly(userId: Long, problemId: Long, status: String, updatedAt: Long): Int {
            val existing = rows.value[userId to problemId] ?: return 0
            rows.value = rows.value + ((userId to problemId) to existing.copy(status = status, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateRevisitOnly(userId: Long, problemId: Long, revisit: String, updatedAt: Long): Int {
            val existing = rows.value[userId to problemId] ?: return 0
            rows.value = rows.value + ((userId to problemId) to existing.copy(revisit = revisit, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateNotesOnly(userId: Long, problemId: Long, notes: String, updatedAt: Long): Int {
            val existing = rows.value[userId to problemId] ?: return 0
            rows.value = rows.value + ((userId to problemId) to existing.copy(notes = notes, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateProgressFields(userId: Long, problemId: Long, status: String, notes: String, revisit: String, updatedAt: Long): Int {
            val existing = rows.value[userId to problemId] ?: return 0
            rows.value = rows.value + ((userId to problemId) to existing.copy(status = status, notes = notes, revisit = revisit, updatedAt = updatedAt))
            return 1
        }

        override suspend fun deleteAllProgressForUser(userId: Long): Int {
            val before = rows.value.size
            rows.value = rows.value.filterKeys { it.first != userId }
            return before - rows.value.size
        }
    }

    private class FakeSyncDao : SyncDao {
        private val queue = MutableStateFlow<Map<Pair<Long, Long>, SyncQueueEntity>>(emptyMap())
        private val syncState = MutableStateFlow<Map<Long, UserSyncStateEntity>>(emptyMap())

        override suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity> =
            queue.value.values.filter { it.userId == userId }.sortedBy { it.localUpdatedAt }

        override suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity? =
            queue.value[userId to problemId]

        override suspend fun getEligibleQueueEntries(userId: Long, maxRetries: Int, nowMillis: Long, limit: Int): List<SyncQueueEntity> =
            queue.value.values.filter {
                it.userId == userId && it.retryCount < maxRetries && it.nextRetryAt <= nowMillis &&
                    it.syncStatus in setOf("PENDING", "FAILED", "IN_PROGRESS")
            }.sortedBy { it.localUpdatedAt }.take(limit)

        override fun observePendingCountForUser(userId: Long): Flow<Int> =
            queue.map { it.values.count { e -> e.userId == userId } }

        override suspend fun getPendingCountForUser(userId: Long): Int =
            queue.value.values.count { it.userId == userId }

        override fun observeFailedCountForUser(userId: Long): Flow<Int> =
            queue.map { it.values.count { e -> e.userId == userId && (e.syncStatus == "FAILED" || e.syncStatus == "AUTH_REQUIRED") } }

        override suspend fun getFailedCountForUser(userId: Long): Int =
            queue.value.values.count { it.userId == userId && (it.syncStatus == "FAILED" || it.syncStatus == "AUTH_REQUIRED") }

        override fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?> =
            queue.map { it.values.filter { e -> e.userId == userId }.maxByOrNull { e -> e.updatedAt } }

        override suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long {
            val key = entry.userId to entry.problemId
            if (queue.value.containsKey(key)) return -1L
            queue.value = queue.value + (key to entry)
            return 1L
        }

        override suspend fun resetQueueEntryForNewEdit(
            userId: Long,
            problemId: Long,
            operationType: String,
            dirtyFields: String,
            localUpdatedAt: Long,
            syncStatus: String,
            updatedAt: Long,
        ): Int {
            val existing = queue.value[userId to problemId] ?: return 0
            queue.value = queue.value + ((userId to problemId) to existing.copy(
                operationType = operationType,
                dirtyFields = dirtyFields,
                localUpdatedAt = localUpdatedAt,
                syncStatus = syncStatus,
                retryCount = 0,
                nextRetryAt = 0L,
                lastError = null,
                updatedAt = updatedAt,
            ))
            return 1
        }

        override suspend fun markEntriesStatus(userId: Long, problemIds: List<Long>, status: String, updatedAt: Long) {
            val updated = queue.value.toMutableMap()
            problemIds.forEach { pid ->
                val cur = updated[userId to pid]
                if (cur != null) updated[userId to pid] = cur.copy(syncStatus = status, updatedAt = updatedAt)
            }
            queue.value = updated
        }

        override suspend fun recordEntryFailure(userId: Long, problemId: Long, nextRetryAt: Long, lastError: String?, updatedAt: Long) {
            val cur = queue.value[userId to problemId] ?: return
            queue.value = queue.value + ((userId to problemId) to cur.copy(
                syncStatus = SyncQueueStatus.FAILED.storageValue,
                retryCount = cur.retryCount + 1,
                nextRetryAt = nextRetryAt,
                lastError = lastError,
                updatedAt = updatedAt,
            ))
        }

        override suspend fun markAllUserEntriesAuthRequired(userId: Long, lastError: String, updatedAt: Long) {
            val updated = queue.value.toMutableMap()
            updated.entries.forEach { (k, v) ->
                if (k.first == userId) {
                    updated[k] = v.copy(syncStatus = SyncQueueStatus.AUTH_REQUIRED.storageValue, lastError = lastError, updatedAt = updatedAt)
                }
            }
            queue.value = updated
        }

        override suspend fun resetRetryStateForUser(userId: Long, updatedAt: Long) {
            val updated = queue.value.toMutableMap()
            updated.entries.forEach { (k, v) ->
                if (k.first == userId) {
                    updated[k] = v.copy(syncStatus = SyncQueueStatus.PENDING.storageValue, retryCount = 0, nextRetryAt = 0L, lastError = null, updatedAt = updatedAt)
                }
            }
            queue.value = updated
        }

        override suspend fun deleteEntryIfUnchanged(userId: Long, problemId: Long, confirmedLocalUpdatedAt: Long): Int {
            val cur = queue.value[userId to problemId] ?: return 0
            if (cur.localUpdatedAt <= confirmedLocalUpdatedAt) {
                queue.value = queue.value - (userId to problemId)
                return 1
            }
            return 0
        }

        override suspend fun deleteAllQueueEntriesForUser(userId: Long): Int {
            val before = queue.value.size
            queue.value = queue.value.filterKeys { it.first != userId }
            return before - queue.value.size
        }

        override suspend fun deleteQueueEntriesForProblems(userId: Long, problemIds: List<Long>): Int {
            val ids = problemIds.toSet()
            val before = queue.value.size
            queue.value = queue.value.filterKeys { !(it.first == userId && it.second in ids) }
            return before - queue.value.size
        }

        override fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?> =
            syncState.map { it[userId] }

        override suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity? =
            syncState.value[userId]

        override suspend fun upsertSyncState(state: UserSyncStateEntity) {
            syncState.value = syncState.value + (state.userId to state)
        }

        override suspend fun deleteSyncStateForUser(userId: Long): Int {
            val existed = syncState.value.containsKey(userId)
            syncState.value = syncState.value - userId
            return if (existed) 1 else 0
        }
    }
}
