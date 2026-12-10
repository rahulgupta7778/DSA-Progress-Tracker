package com.example.dsatracker.data.repository

import com.example.dsatracker.data.dao.MasterProblemDao
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.database.RoadmapSeeder
import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.data.entities.SyncDirtyFields
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.sync.ReplacementGenerationStore
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.model.BadgeEvaluator
import com.example.dsatracker.domain.model.BadgeUnlockEvent
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class RoadmapRepositoryImpl(
    private val masterProblemDao: MasterProblemDao,
    private val roadmapSeeder: RoadmapSeeder,
) : RoadmapRepository {

    override fun observeTotalProblemCount(): Flow<Int> =
        masterProblemDao.observeTotalProblemCount()

    override suspend fun getTotalProblemCount(): Int =
        masterProblemDao.getTotalProblemCount()

    override fun observeMasterProblems(): Flow<List<MasterProblem>> =
        masterProblemDao.observeAllProblems().map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun getProblemById(problemId: Long): MasterProblem? =
        masterProblemDao.getProblemById(problemId)?.toDomain()

    override fun observeProblemById(problemId: Long): Flow<MasterProblem?> =
        masterProblemDao.observeProblemById(problemId).map { entity ->
            entity?.toDomain()
        }

    override fun observeDistinctTopics(): Flow<List<String>> =
        masterProblemDao.observeDistinctTopics()

    override fun observeProblemsByTopic(topic: String): Flow<List<MasterProblem>> =
        masterProblemDao.observeProblemsByTopic(topic).map { list ->
            list.map { it.toDomain() }
        }

    override fun observeProblemsByPhase(phase: String): Flow<List<MasterProblem>> =
        masterProblemDao.observeProblemsByPhase(phase).map { list ->
            list.map { it.toDomain() }
        }

    override fun observeProblemsByPhaseAndTopic(
        phase: String,
        topic: String,
    ): Flow<List<MasterProblem>> =
        masterProblemDao.observeProblemsByPhaseAndTopic(phase = phase, topic = topic).map { list ->
            list.map { it.toDomain() }
        }

    override fun searchProblems(query: String): Flow<List<MasterProblem>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return flowOf(emptyList())
        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return masterProblemDao.searchProblems("%$escaped%").map { list ->
            list.map { it.toDomain() }
        }
    }

    override suspend fun initializeRoadmapAssetIfNeeded() {
        roadmapSeeder.seedIfNeeded()
    }
}

class ProgressRepositoryImpl(
    private val masterProblemDao: MasterProblemDao,
    private val userProgressDao: UserProgressDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val syncDao: SyncDao? = null,
    private val transactionRunner: SyncTransactionRunner = SyncTransactionRunner.Direct,
    private val replacementGenerationStore: ReplacementGenerationStore? = null,
    private val onProgressMutated: ((Long) -> Unit)? = null,
) : ProgressRepository {

    override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> {
        return combine(
            masterProblemDao.observeTotalProblemCount(),
            userProgressDao.observeCountByStatusForUser(
                userId = userId,
                solvedStatus = ProblemStatus.DONE.storageValue,
            ),
        ) { totalCount, solvedCount ->
            val clampedSolved = solvedCount.coerceAtMost(totalCount)
            DashboardSummary(
                totalProblems = totalCount,
                solvedProblems = clampedSolved,
                remainingProblems = (totalCount - clampedSolved).coerceAtLeast(0),
                isRoadmapInitialized = totalCount > 0,
            )
        }
    }

    override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> {
        return combine(
            masterProblemDao.observeAllProblems(),
            userProgressDao.observeProgressForUser(userId),
        ) { masterEntities, progressEntities ->
            ProgressAnalyticsCalculator.compute(
                masterProblems = masterEntities.map { it.toDomain() },
                userProgress = progressEntities.map { it.toDomain() },
                expectedUserId = userId,
            )
        }
    }

    override fun observeProgressForUser(userId: Long): Flow<List<UserProgress>> {
        return userProgressDao.observeProgressForUser(userId).map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeProgressMapForUser(userId: Long): Flow<Map<Long, UserProgress>> {
        return userProgressDao.observeProgressForUser(userId).map { list ->
            list.associate { entity -> entity.problemId to entity.toDomain() }
        }
    }

    override fun observeProgressForProblem(
        userId: Long,
        problemId: Long,
    ): Flow<UserProgress?> {
        return userProgressDao.observeProgressForUserAndProblem(
            userId = userId,
            problemId = problemId,
        ).map { entity -> entity?.toDomain() }
    }

    private val _badgeUnlocks = MutableSharedFlow<BadgeUnlockEvent>(extraBufferCapacity = 8)
    override val badgeUnlocks: Flow<BadgeUnlockEvent> = _badgeUnlocks.asSharedFlow()

    override fun observeBadgeSummary(userId: Long): Flow<BadgeCollectionSummary> {
        return combine(
            masterProblemDao.observeAllProblems(),
            userProgressDao.observeProgressForUser(userId),
        ) { masterEntities, progressEntities ->
            BadgeEvaluator.evaluate(
                masterProblems = masterEntities.map { it.toDomain() },
                progressMap = progressEntities.associate { entity -> entity.problemId to entity.toDomain() },
            )
        }
    }

    override suspend fun updateProblemStatus(
        userId: Long,
        problemId: Long,
        status: ProblemStatus,
    ): Result<Unit> = runSafeDatabaseWrite {
        val now = clock()
        val generation = replacementGenerationStore?.getReconciledReplaceVersion(userId) ?: 0L
        val badgeUnlockEvent = if (status == ProblemStatus.DONE) {
            val masterProblems = masterProblemDao.getAllProblemsOnce().map { it.toDomain() }
            val progressBefore = userProgressDao.getNonDefaultProgressForUser(
                userId = userId,
                defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
            ).associate { entity -> entity.problemId to entity.toDomain() }
            BadgeEvaluator.detectNewlyUnlockedBadges(
                problemId = problemId,
                masterProblems = masterProblems,
                progressMapBefore = progressBefore,
                nextStatus = status,
            )
        } else {
            null
        }
        transactionRunner.runInTransaction {
            userProgressDao.upsertStatus(
                userId = userId,
                problemId = problemId,
                status = status.storageValue,
                updatedAt = now,
            )
            syncDao?.enqueueOrCoalesceProgressChange(
                userId = userId,
                problemId = problemId,
                dirtyField = SyncDirtyFields.STATUS,
                localUpdatedAt = now,
                nowMillis = now,
            )
        }
        replacementGenerationStore?.recordPendingMutationGeneration(userId, problemId, generation)
        onProgressMutated?.invoke(userId)
        if (badgeUnlockEvent != null) {
            _badgeUnlocks.tryEmit(badgeUnlockEvent)
        }
    }

    override suspend fun updateProblemRevisit(
        userId: Long,
        problemId: Long,
        revisit: RevisitStatus,
    ): Result<Unit> = runSafeDatabaseWrite {
        val now = clock()
        val generation = replacementGenerationStore?.getReconciledReplaceVersion(userId) ?: 0L
        transactionRunner.runInTransaction {
            userProgressDao.upsertRevisit(
                userId = userId,
                problemId = problemId,
                revisit = revisit.storageValue,
                updatedAt = now,
            )
            syncDao?.enqueueOrCoalesceProgressChange(
                userId = userId,
                problemId = problemId,
                dirtyField = SyncDirtyFields.REVISIT,
                localUpdatedAt = now,
                nowMillis = now,
            )
        }
        replacementGenerationStore?.recordPendingMutationGeneration(userId, problemId, generation)
        onProgressMutated?.invoke(userId)
    }

    override suspend fun updateProblemNotes(
        userId: Long,
        problemId: Long,
        notes: String,
    ): Result<Unit> = runSafeDatabaseWrite {
        val now = clock()
        val generation = replacementGenerationStore?.getReconciledReplaceVersion(userId) ?: 0L
        transactionRunner.runInTransaction {
            userProgressDao.upsertNotes(
                userId = userId,
                problemId = problemId,
                notes = notes,
                updatedAt = now,
            )
            syncDao?.enqueueOrCoalesceProgressChange(
                userId = userId,
                problemId = problemId,
                dirtyField = SyncDirtyFields.NOTES,
                localUpdatedAt = now,
                nowMillis = now,
            )
        }
        replacementGenerationStore?.recordPendingMutationGeneration(userId, problemId, generation)
        onProgressMutated?.invoke(userId)
    }

    override suspend fun ensureInitialProgressForUser(userId: Long) {
        runCatching {
            userProgressDao.initializeDefaultProgressForUser(
                userId = userId,
                defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                updatedAt = clock(),
            )
        }
    }

    private suspend inline fun runSafeDatabaseWrite(block: suspend () -> Unit): Result<Unit> {
        return try {
            block()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }
}

class PreferencesRepositoryImpl(
    private val preferencesDataStore: AppPreferencesDataStore,
) : PreferencesRepository {

    override val themePreference: Flow<ThemePreference> = preferencesDataStore.themePreference

    override val seededRoadmapVersion: Flow<Int> = preferencesDataStore.seededRoadmapVersion

    override val dismissedUpdateVersion: Flow<String?> = preferencesDataStore.dismissedUpdateVersion

    override suspend fun updateThemePreference(preference: ThemePreference) {
        preferencesDataStore.setThemePreference(preference)
    }

    override suspend fun setDismissedUpdateVersion(version: String?) {
        preferencesDataStore.setDismissedUpdateVersion(version)
    }
}

private fun MasterProblemEntity.toDomain(): MasterProblem = MasterProblem(
    problemId = problemId,
    orderIndex = orderIndex,
    serialNo = serialNo,
    subSerialNo = subSerialNo,
    phase = phase,
    topic = topic,
    subtopic = subtopic,
    problemName = problemName,
    problemUrl = problemUrl,
    platform = platform,
    difficulty = difficulty,
)

private fun UserProgressEntity.toDomain(): UserProgress = UserProgress(
    progressId = progressId,
    userId = userId,
    problemId = problemId,
    status = ProblemStatus.fromStorageValue(status),
    notes = notes,
    revisit = RevisitStatus.fromStorageValue(revisit),
    updatedAtMillis = updatedAt,
)
