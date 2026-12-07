package com.example.dsatracker.data.sync

import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.SyncDirtyFields
import com.example.dsatracker.data.entities.SyncQueueStatus
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Abstracts Room `withTransaction` so [ProgressSyncEngine] runs transactionally on Android
 * and deterministically inside fast JVM unit and multi-device simulation tests.
 */
interface SyncTransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T

    companion object {
        val Direct: SyncTransactionRunner = object : SyncTransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
        }
    }
}

/**
 * Core two-way offline-first synchronization engine between Room and Supabase PostgreSQL.
 *
 * Responsibilities:
 * - Strict user isolation: verifies the active Supabase Auth session UID matches the local user's
 *   linked `supabaseUserId` before any read or write.
 * - Upload phase: conflict-checks batched outbox entries against cloud, resolves conflicts
 *   deterministically without losing notes, performs idempotent upserts on (user_id, problem_id),
 *   and removes queue entries only after confirmed server success with a race-condition guard.
 * - Download phase: pulls paginated changes scoped strictly to the authenticated user, preserving
 *   unsynchronized local edits and applying newer cloud rows transactionally into Room.
 * - Bounded retry with exponential backoff so transient failures never enter infinite retry loops.
 */
class ProgressSyncEngine(
    private val userDao: UserDao,
    private val userProgressDao: UserProgressDao,
    private val syncDao: SyncDao,
    private val cloudGateway: CloudProgressGateway,
    private val transactionRunner: SyncTransactionRunner,
    private val profileSyncDelegate: ProfileSyncDelegate? = null,
    private val replacementGenerationStore: ReplacementGenerationStore = InMemoryReplacementGenerationStore(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val syncMutex = Mutex()

    suspend fun synchronizeUser(
        localUserId: Long,
        forceRetry: Boolean = false,
        fullPull: Boolean = false,
    ): SyncRunResult = syncMutex.withLock {
        if (!cloudGateway.isConfigured) {
            return@withLock SyncRunResult.SkippedNotConfigured
        }

        val localUser = userDao.getUserById(localUserId)
            ?: return@withLock SyncRunResult.SkippedLocalOnly
        val linkedCloudId = localUser.supabaseUserId?.takeIf { it.isNotBlank() }
            ?: return@withLock SyncRunResult.SkippedLocalOnly

        val activeAuthUid = cloudGateway.getAuthenticatedSupabaseUserId()
        if (activeAuthUid.isNullOrBlank()) {
            handleAuthExpired(
                userId = localUser.userId,
                reason = "Your cloud session expired. Sign in again to synchronize.",
            )
            return@withLock SyncRunResult.AuthRequired(
                "Your cloud session expired. Sign in again to synchronize.",
            )
        }

        // Security guard: NEVER upload or download under a mismatched Supabase Auth session.
        if (activeAuthUid != linkedCloudId) {
            val reason = "Active cloud session does not match this account. Please sign in again."
            handleAuthExpired(userId = localUser.userId, reason = reason)
            return@withLock SyncRunResult.AuthMismatch(reason)
        }

        val now = clock()
        var currentSyncState = syncDao.getSyncStateForUser(localUser.userId)
            ?: UserSyncStateEntity(userId = localUser.userId)

        // If previously marked auth-expired or user explicitly tapped Sync Now, re-arm queued items.
        if (forceRetry || currentSyncState.authExpired) {
            syncDao.resetRetryStateForUser(userId = localUser.userId, updatedAt = now)
        }

        // First-time cloud sync for an existing local profile: enqueue ONLY non-default local rows
        // (never upload untouched 'Not Attempted' rows for all 502 problems).
        if (currentSyncState.lastSyncedAtMillis == null) {
            enqueueInitialNonDefaultLocalProgress(userId = localUser.userId, nowMillis = now)
        }

        var uploadedCount = 0
        var downloadedCount = 0
        var conflictsResolved = 0

        // ---------------- PHASE 0: PROFILE & LIVE AUTH SESSION SYNC ----------------
        if (profileSyncDelegate != null) {
            when (val profileOutcome = profileSyncDelegate.syncProfileForUser(localUser.userId)) {
                ProfileSyncOutcome.UpToDate -> Unit
                ProfileSyncOutcome.Updated -> downloadedCount++
                is ProfileSyncOutcome.AccessRevoked -> {
                    return@withLock SyncRunResult.AccessRevoked(profileOutcome.reason)
                }
                is ProfileSyncOutcome.AuthExpired -> {
                    handleAuthExpired(localUser.userId, profileOutcome.reason)
                    return@withLock SyncRunResult.AuthRequired(profileOutcome.reason)
                }
                is ProfileSyncOutcome.TransientFailure -> {
                    // Continue attempting progress sync; pending profile edits remain persisted for retry.
                }
            }
        }

        // ---------------- PHASE 0.5: REPLACEMENT-GENERATION CHECK & TARGETED DELETION RECONCILIATION ----------------
        val cloudReplaceVersion = profileSyncDelegate?.getLastObservedCloudReplaceVersion(localUser.userId)
        val localReplaceVersion = replacementGenerationStore.getReconciledReplaceVersion(localUser.userId)
        val hasNewerReplacementGeneration = cloudReplaceVersion != null && cloudReplaceVersion > localReplaceVersion
        if (hasNewerReplacementGeneration) {
            val reconcileError = reconcileReplacementGeneration(
                user = localUser,
                expectedCloudUid = linkedCloudId,
                cloudReplaceVersion = cloudReplaceVersion!!,
            )
            if (reconcileError != null) {
                return@withLock reconcileError
            }
        }

        // ---------------- PHASE 1: UPLOAD PENDING LOCAL CHANGES ----------------
        val uploadOutcome = uploadPendingQueue(
            user = localUser,
            expectedCloudUid = linkedCloudId,
        )
        when (uploadOutcome) {
            is UploadBatchOutcome.Completed -> {
                uploadedCount += uploadOutcome.uploadedCount
                conflictsResolved += uploadOutcome.conflictsResolved
            }

            is UploadBatchOutcome.AccessRevoked -> {
                return@withLock SyncRunResult.AccessRevoked(uploadOutcome.message)
            }

            is UploadBatchOutcome.AuthExpired -> {
                handleAuthExpired(localUser.userId, uploadOutcome.message)
                return@withLock SyncRunResult.AuthRequired(uploadOutcome.message)
            }

            is UploadBatchOutcome.Failed -> {
                persistSyncError(
                    existing = currentSyncState,
                    errorMessage = uploadOutcome.message,
                    authExpired = false,
                )
                return@withLock SyncRunResult.TransientFailure(uploadOutcome.message)
            }
        }

        // ---------------- PHASE 2: PAGINATED DOWNLOAD FROM CLOUD ----------------
        val downloadOutcome = downloadRemoteChanges(
            user = localUser,
            expectedCloudUid = linkedCloudId,
            currentState = currentSyncState,
            fullPull = fullPull || hasNewerReplacementGeneration || currentSyncState.lastPulledAtIso.isNullOrBlank(),
        )
        when (downloadOutcome) {
            is DownloadOutcome.Completed -> {
                downloadedCount += downloadOutcome.downloadedCount
                conflictsResolved += downloadOutcome.conflictsResolved
                currentSyncState = currentSyncState.copy(
                    lastPulledAtIso = downloadOutcome.nextWatermarkIso ?: currentSyncState.lastPulledAtIso,
                )
                if (hasNewerReplacementGeneration && cloudReplaceVersion != null) {
                    replacementGenerationStore.setReconciledReplaceVersion(
                        userId = localUser.userId,
                        version = cloudReplaceVersion,
                    )
                }
            }

            is DownloadOutcome.AccessRevoked -> {
                return@withLock SyncRunResult.AccessRevoked(downloadOutcome.message)
            }

            is DownloadOutcome.AuthExpired -> {
                handleAuthExpired(localUser.userId, downloadOutcome.message)
                return@withLock SyncRunResult.AuthRequired(downloadOutcome.message)
            }

            is DownloadOutcome.Failed -> {
                persistSyncError(
                    existing = currentSyncState,
                    errorMessage = downloadOutcome.message,
                    authExpired = false,
                )
                return@withLock SyncRunResult.TransientFailure(downloadOutcome.message)
            }
        }

        // ---------------- PHASE 3: SECOND UPLOAD PASS IF DOWNLOAD PRODUCED MERGED NOTES ----------------
        if (downloadOutcome.queuedMergedUploads) {
            val followUpUpload = uploadPendingQueue(
                user = localUser,
                expectedCloudUid = linkedCloudId,
            )
            when (followUpUpload) {
                is UploadBatchOutcome.Completed -> {
                    uploadedCount += followUpUpload.uploadedCount
                    conflictsResolved += followUpUpload.conflictsResolved
                }

                is UploadBatchOutcome.AccessRevoked -> {
                    return@withLock SyncRunResult.AccessRevoked(followUpUpload.message)
                }

                is UploadBatchOutcome.AuthExpired -> {
                    handleAuthExpired(localUser.userId, followUpUpload.message)
                    return@withLock SyncRunResult.AuthRequired(followUpUpload.message)
                }

                is UploadBatchOutcome.Failed -> {
                    persistSyncError(
                        existing = currentSyncState,
                        errorMessage = followUpUpload.message,
                        authExpired = false,
                    )
                    return@withLock SyncRunResult.TransientFailure(followUpUpload.message)
                }
            }
        }

        // Confirm whether any pending/failed entries remain (e.g., new local edit during sync or retry-exhausted item)
        val remainingFailed = syncDao.getFailedCountForUser(localUser.userId)
        val completionTime = clock()
        syncDao.upsertSyncState(
            currentSyncState.copy(
                lastSyncedAtMillis = if (remainingFailed == 0) completionTime else currentSyncState.lastSyncedAtMillis,
                lastSyncError = if (remainingFailed == 0) null else currentSyncState.lastSyncError,
                authExpired = false,
            ),
        )

        SyncRunResult.Success(
            uploadedCount = uploadedCount,
            downloadedCount = downloadedCount,
            conflictsResolvedCount = conflictsResolved,
        )
    }

    private suspend fun enqueueInitialNonDefaultLocalProgress(
        userId: Long,
        nowMillis: Long,
    ) {
        val nonDefaultRows = userProgressDao.getNonDefaultProgressForUser(
            userId = userId,
            defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
            defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
        )
        if (nonDefaultRows.isEmpty()) return

        val currentGeneration = replacementGenerationStore.getReconciledReplaceVersion(userId)
        transactionRunner.runInTransaction {
            nonDefaultRows.forEach { row ->
                val existingEntry = syncDao.getQueueEntry(userId = userId, problemId = row.problemId)
                if (existingEntry == null) {
                    syncDao.enqueueOrCoalesceProgressChange(
                        userId = userId,
                        problemId = row.problemId,
                        dirtyField = SyncDirtyFields.ALL,
                        localUpdatedAt = row.updatedAt,
                        nowMillis = nowMillis,
                    )
                    replacementGenerationStore.recordPendingMutationGeneration(
                        userId = userId,
                        problemId = row.problemId,
                        baseReplaceVersion = currentGeneration,
                    )
                }
            }
        }
    }

    /**
     * Handles a newer cloud `profiles.progress_replace_version` without resurrecting replaced
     * records and without silently discarding the user's offline work:
     * 1. Moves any older-generation pending mutations (`baseReplaceVersion < cloudReplaceVersion`)
     *    out of the automatic upload queue into preserved [QuarantinedOfflineEdit] snapshots.
     * 2. Fetches ONLY active cloud `problem_id`s (targeted projection, not a full-table download).
     * 3. Resets local non-default rows absent from cloud to untouched defaults unless a newer
     *    current-generation local edit exists for that problem.
     */
    private suspend fun reconcileReplacementGeneration(
        user: UserEntity,
        expectedCloudUid: String,
        cloudReplaceVersion: Long,
    ): SyncRunResult? {
        val activeIdsResult = cloudGateway.fetchActiveCloudProblemIds()
            ?: fetchActiveCloudIdsFallback(expectedCloudUid)

        val activeCloudIds = activeIdsResult.getOrElse { error ->
            if (error is CancellationException) throw error
            return when {
                error is AccountException.AccessRevoked -> SyncRunResult.AccessRevoked(error.message)
                isAuthError(error) -> {
                    val msg = error.message ?: "Your cloud session expired. Sign in again to synchronize."
                    handleAuthExpired(user.userId, msg)
                    SyncRunResult.AuthRequired(msg)
                }
                else -> SyncRunResult.TransientFailure(sanitizeErrorMessage(error))
            }
        }

        val pendingEntries = syncDao.getQueueForUser(user.userId)
        val quarantined = mutableListOf<QuarantinedOfflineEdit>()
        val staleProblemIds = mutableListOf<Long>()
        val currentGenerationPendingIds = mutableSetOf<Long>()

        for (entry in pendingEntries) {
            val baseGen = replacementGenerationStore.getPendingMutationGeneration(
                userId = user.userId,
                problemId = entry.problemId,
            ) ?: 0L
            if (baseGen < cloudReplaceVersion) {
                val localRow = userProgressDao.getProgressForUserAndProblem(user.userId, entry.problemId)
                if (localRow != null) {
                    quarantined.add(
                        QuarantinedOfflineEdit(
                            problemId = entry.problemId,
                            status = localRow.status,
                            notes = localRow.notes,
                            revisit = localRow.revisit,
                            dirtyFields = entry.dirtyFields,
                            localUpdatedAtMillis = entry.localUpdatedAt,
                            baseReplaceVersion = baseGen,
                            supersededByReplaceVersion = cloudReplaceVersion,
                        ),
                    )
                }
                staleProblemIds.add(entry.problemId)
            } else {
                currentGenerationPendingIds.add(entry.problemId)
            }
        }

        if (quarantined.isNotEmpty()) {
            replacementGenerationStore.upsertQuarantinedEdits(user.userId, quarantined)
        }

        val now = clock()
        transactionRunner.runInTransaction {
            if (staleProblemIds.isNotEmpty()) {
                syncDao.deleteQueueEntriesForProblems(user.userId, staleProblemIds)
            }

            val staleIdSet = staleProblemIds.toSet()
            val nonDefaultLocal = userProgressDao.getNonDefaultProgressForUser(
                userId = user.userId,
                defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
            )
            for (row in nonDefaultLocal) {
                val shouldReset =
                    (row.problemId !in activeCloudIds || row.problemId in staleIdSet) &&
                        row.problemId !in currentGenerationPendingIds
                if (shouldReset) {
                    userProgressDao.upsertProgress(
                        UserProgressEntity(
                            userId = user.userId,
                            problemId = row.problemId,
                            status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                            notes = "",
                            revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                            updatedAt = 0L,
                        ),
                    )
                }
            }
        }

        staleProblemIds.forEach { problemId ->
            replacementGenerationStore.clearPendingMutationGeneration(user.userId, problemId)
        }
        return null
    }

    private suspend fun fetchActiveCloudIdsFallback(expectedCloudUid: String): Result<Set<Long>> {
        val ids = linkedSetOf<Long>()
        var offset = 0L
        while (true) {
            val page = cloudGateway.fetchUserProgressPage(
                updatedAfterIso = null,
                offset = offset,
                limit = DOWNLOAD_PAGE_SIZE,
            ).getOrElse { return Result.failure(it) }
            if (page.isEmpty()) break
            page.filter { it.supabaseUserId == expectedCloudUid }.mapTo(ids) { it.problemId }
            if (page.size < DOWNLOAD_PAGE_SIZE) break
            offset += page.size
        }
        return Result.success(ids)
    }

    /**
     * Explicit user recovery action: re-applies preserved superseded offline edits into the
     * current replacement generation (merging notes losslessly against current local rows)
     * and enqueues them for normal synchronization.
     */
    suspend fun reapplyQuarantinedOfflineEdits(localUserId: Long): Int = syncMutex.withLock {
        val quarantined = replacementGenerationStore.getQuarantinedEdits(localUserId)
        if (quarantined.isEmpty()) return@withLock 0

        val currentGeneration = replacementGenerationStore.getReconciledReplaceVersion(localUserId)
        val now = clock()
        transactionRunner.runInTransaction {
            for (edit in quarantined) {
                val currentLocal = userProgressDao.getProgressForUserAndProblem(localUserId, edit.problemId)
                val mergedNotes = if (currentLocal != null && currentLocal.notes.isNotBlank()) {
                    ProgressConflictResolver.mergeNotesLosslessly(
                        localNotes = edit.notes,
                        cloudNotes = currentLocal.notes,
                        localWinsPrimary = true,
                        localTouchedNotes = SyncDirtyFields.includesNotes(edit.dirtyFields),
                    )
                } else {
                    edit.notes
                }

                userProgressDao.upsertProgress(
                    UserProgressEntity(
                        userId = localUserId,
                        problemId = edit.problemId,
                        status = edit.status,
                        notes = mergedNotes,
                        revisit = edit.revisit,
                        updatedAt = now,
                    ),
                )
                syncDao.enqueueOrCoalesceProgressChange(
                    userId = localUserId,
                    problemId = edit.problemId,
                    dirtyField = edit.dirtyFields,
                    localUpdatedAt = now,
                    nowMillis = now,
                )
                replacementGenerationStore.recordPendingMutationGeneration(
                    userId = localUserId,
                    problemId = edit.problemId,
                    baseReplaceVersion = currentGeneration,
                )
            }
        }
        replacementGenerationStore.clearQuarantinedEdits(localUserId)
        quarantined.size
    }

    /**
     * Explicit user recovery action: discards preserved superseded offline edits after confirmation.
     */
    suspend fun discardQuarantinedOfflineEdits(localUserId: Long) = syncMutex.withLock {
        replacementGenerationStore.clearQuarantinedEdits(localUserId)
    }

    private suspend fun uploadPendingQueue(
        user: UserEntity,
        expectedCloudUid: String,
    ): UploadBatchOutcome {
        var uploadedTotal = 0
        var conflictsTotal = 0
        var safetyPasses = 0

        while (safetyPasses < MAX_UPLOAD_PASSES_PER_SYNC) {
            safetyPasses++
            val now = clock()
            val batch = syncDao.getEligibleQueueEntries(
                userId = user.userId,
                maxRetries = MAX_RETRY_COUNT,
                nowMillis = now,
                limit = UPLOAD_BATCH_SIZE,
            )
            if (batch.isEmpty()) break

            val batchProblemIds = batch.map { it.problemId }
            syncDao.markEntriesStatus(
                userId = user.userId,
                problemIds = batchProblemIds,
                status = SyncQueueStatus.IN_PROGRESS.storageValue,
                updatedAt = now,
            )

            // Fetch remote snapshots for ONLY the queued problem IDs to run deterministic conflict resolution.
            val remoteLookup = cloudGateway.fetchProgressForProblemIds(batchProblemIds)
            val remoteByProblemId = remoteLookup.getOrElse { error ->
                return handleBatchError(
                    userId = user.userId,
                    entries = batch,
                    error = error,
                )
            }
                .filter { it.supabaseUserId == expectedCloudUid }
                .associateBy { it.problemId }

            val toUpload = mutableListOf<PendingUploadCandidate>()
            val cloudWinningResolutions = mutableListOf<Pair<Long, ResolvedCloudOverwrite>>()

            for (entry in batch) {
                val localRow = userProgressDao.getProgressForUserAndProblem(user.userId, entry.problemId)
                if (localRow == null) {
                    // Local row no longer exists; clean up orphaned queue item.
                    syncDao.deleteEntryIfUnchanged(
                        userId = user.userId,
                        problemId = entry.problemId,
                        confirmedLocalUpdatedAt = entry.localUpdatedAt,
                    )
                    continue
                }

                val remoteRow = remoteByProblemId[entry.problemId]
                val resolution = ProgressConflictResolver.resolve(
                    local = localRow,
                    cloud = remoteRow,
                    hasPendingLocalChange = true,
                    localDirtyFields = entry.dirtyFields,
                    pendingLocalUpdatedAtMillis = entry.localUpdatedAt,
                )
                if (resolution.wasConflict) {
                    conflictsTotal++
                }

                if (resolution.requiresUpload) {
                    toUpload.add(
                        PendingUploadCandidate(
                            problemId = entry.problemId,
                            expectedQueueLocalUpdatedAt = entry.localUpdatedAt,
                            payload = CloudProgressUploadItem(
                                problemId = entry.problemId,
                                status = resolution.status,
                                notes = resolution.notes,
                                revisit = resolution.revisit,
                            ),
                        ),
                    )
                } else {
                    cloudWinningResolutions.add(
                        entry.problemId to ResolvedCloudOverwrite(
                            expectedQueueLocalUpdatedAt = entry.localUpdatedAt,
                            status = resolution.status,
                            notes = resolution.notes,
                            revisit = resolution.revisit,
                            updatedAtMillis = resolution.resolvedUpdatedAtMillis,
                            requiresLocalUpdate = resolution.requiresLocalUpdate,
                        ),
                    )
                }
            }

            // Apply cloud-wins resolutions transactionally with race guard.
            if (cloudWinningResolutions.isNotEmpty()) {
                transactionRunner.runInTransaction {
                    for ((problemId, resolved) in cloudWinningResolutions) {
                        val deleted = syncDao.deleteEntryIfUnchanged(
                            userId = user.userId,
                            problemId = problemId,
                            confirmedLocalUpdatedAt = resolved.expectedQueueLocalUpdatedAt,
                        )
                        if (deleted > 0 && resolved.requiresLocalUpdate) {
                            userProgressDao.upsertProgress(
                                UserProgressEntity(
                                    userId = user.userId,
                                    problemId = problemId,
                                    status = resolved.status,
                                    notes = resolved.notes,
                                    revisit = resolved.revisit,
                                    updatedAt = resolved.updatedAtMillis,
                                ),
                            )
                        }
                    }
                }
            }

            if (toUpload.isNotEmpty()) {
                val uploadResult = cloudGateway.upsertProgressBatch(toUpload.map { it.payload })
                val confirmedRows = uploadResult.getOrElse { error ->
                    val failedEntries = batch.filter { entry ->
                        toUpload.any { it.problemId == entry.problemId }
                    }
                    return handleBatchError(
                        userId = user.userId,
                        entries = failedEntries,
                        error = error,
                    )
                }
                val confirmedByProblemId = confirmedRows
                    .filter { it.supabaseUserId == expectedCloudUid }
                    .associateBy { it.problemId }

                transactionRunner.runInTransaction {
                    for (candidate in toUpload) {
                        val serverConfirmed = confirmedByProblemId[candidate.problemId]
                        if (serverConfirmed != null) {
                            val deleted = syncDao.deleteEntryIfUnchanged(
                                userId = user.userId,
                                problemId = candidate.problemId,
                                confirmedLocalUpdatedAt = candidate.expectedQueueLocalUpdatedAt,
                            )
                            if (deleted > 0) {
                                replacementGenerationStore.clearPendingMutationGeneration(
                                    userId = user.userId,
                                    problemId = candidate.problemId,
                                )
                                // Persist server-authoritative timestamp & resolved/merged payload locally.
                                userProgressDao.upsertProgress(
                                    UserProgressEntity(
                                        userId = user.userId,
                                        problemId = candidate.problemId,
                                        status = serverConfirmed.status,
                                        notes = serverConfirmed.notes,
                                        revisit = serverConfirmed.revisit,
                                        updatedAt = serverConfirmed.updatedAtMillis,
                                    ),
                                )
                            }
                            uploadedTotal++
                        } else {
                            // Server did not confirm this row; preserve it for retry instead of silently dropping.
                            val existingEntry = syncDao.getQueueEntry(user.userId, candidate.problemId)
                            val retryNum = (existingEntry?.retryCount ?: 0) + 1
                            syncDao.recordEntryFailure(
                                userId = user.userId,
                                problemId = candidate.problemId,
                                nextRetryAt = clock() + computeBackoffMillis(retryNum),
                                lastError = "Server did not confirm progress update.",
                                updatedAt = clock(),
                            )
                        }
                    }
                }
            }

            if (batch.size < UPLOAD_BATCH_SIZE) break
        }

        return UploadBatchOutcome.Completed(
            uploadedCount = uploadedTotal,
            conflictsResolved = conflictsTotal,
        )
    }

    private suspend fun downloadRemoteChanges(
        user: UserEntity,
        expectedCloudUid: String,
        currentState: UserSyncStateEntity,
        fullPull: Boolean,
    ): DownloadOutcome {
        val queryWatermarkIso = if (fullPull) {
            null
        } else {
            computeOverlapWatermarkIso(currentState.lastPulledAtIso)
        }

        var offset = 0L
        var downloadedCount = 0
        var conflictsCount = 0
        var queuedMergedUploads = false
        var maxWatermarkMillis = SyncTimestampCodec.parseIsoToEpochMillis(currentState.lastPulledAtIso) ?: 0L
        var maxWatermarkIso = currentState.lastPulledAtIso

        while (true) {
            val pageResult = cloudGateway.fetchUserProgressPage(
                updatedAfterIso = queryWatermarkIso,
                offset = offset,
                limit = DOWNLOAD_PAGE_SIZE,
            )
            val page = pageResult.getOrElse { error ->
                return when {
                    error is AccountException.AccessRevoked -> DownloadOutcome.AccessRevoked(error.message)
                    isAuthError(error) -> DownloadOutcome.AuthExpired(
                        error.message ?: "Your cloud session expired. Sign in again to synchronize.",
                    )
                    else -> DownloadOutcome.Failed(sanitizeErrorMessage(error))
                }
            }

            if (page.isEmpty()) break

            // Strictly ignore any row that does not belong to the linked Supabase user.
            val userScopedRows = page.filter { it.supabaseUserId == expectedCloudUid }

            transactionRunner.runInTransaction {
                for (remote in userScopedRows) {
                    if (remote.updatedAtMillis >= maxWatermarkMillis) {
                        maxWatermarkMillis = remote.updatedAtMillis
                        maxWatermarkIso = remote.updatedAtIso
                    }

                    val localRow = userProgressDao.getProgressForUserAndProblem(user.userId, remote.problemId)
                    val pendingEntry = syncDao.getQueueEntry(user.userId, remote.problemId)

                    val resolution = ProgressConflictResolver.resolve(
                        local = localRow,
                        cloud = remote,
                        hasPendingLocalChange = pendingEntry != null,
                        localDirtyFields = pendingEntry?.dirtyFields,
                        pendingLocalUpdatedAtMillis = pendingEntry?.localUpdatedAt,
                    )
                    if (resolution.wasConflict) {
                        conflictsCount++
                    }

                    if (resolution.requiresLocalUpdate) {
                        userProgressDao.upsertProgress(
                            UserProgressEntity(
                                userId = user.userId,
                                problemId = remote.problemId,
                                status = resolution.status,
                                notes = resolution.notes,
                                revisit = resolution.revisit,
                                updatedAt = resolution.resolvedUpdatedAtMillis,
                            ),
                        )
                        downloadedCount++
                    }

                    if (pendingEntry != null) {
                        if (!resolution.requiresUpload) {
                            syncDao.deleteEntryIfUnchanged(
                                userId = user.userId,
                                problemId = remote.problemId,
                                confirmedLocalUpdatedAt = pendingEntry.localUpdatedAt,
                            )
                        } else if (resolution.winner == ConflictWinner.MERGED) {
                            val now = clock()
                            syncDao.enqueueOrCoalesceProgressChange(
                                userId = user.userId,
                                problemId = remote.problemId,
                                dirtyField = SyncDirtyFields.ALL,
                                localUpdatedAt = resolution.resolvedUpdatedAtMillis,
                                nowMillis = now,
                            )
                            queuedMergedUploads = true
                        }
                    }
                }
            }

            if (page.size < DOWNLOAD_PAGE_SIZE) break
            offset += page.size
        }

        return DownloadOutcome.Completed(
            downloadedCount = downloadedCount,
            conflictsResolved = conflictsCount,
            nextWatermarkIso = maxWatermarkIso,
            queuedMergedUploads = queuedMergedUploads,
        )
    }

    private suspend fun handleBatchError(
        userId: Long,
        entries: List<com.example.dsatracker.data.entities.SyncQueueEntity>,
        error: Throwable,
    ): UploadBatchOutcome {
        if (error is CancellationException) throw error
        if (error is AccountException.AccessRevoked) {
            return UploadBatchOutcome.AccessRevoked(error.message)
        }
        if (isAuthError(error)) {
            return UploadBatchOutcome.AuthExpired(
                error.message ?: "Your cloud session expired. Sign in again to synchronize.",
            )
        }
        val safeMessage = sanitizeErrorMessage(error)
        val now = clock()
        transactionRunner.runInTransaction {
            entries.forEach { entry ->
                val nextRetry = entry.retryCount + 1
                syncDao.recordEntryFailure(
                    userId = userId,
                    problemId = entry.problemId,
                    nextRetryAt = now + computeBackoffMillis(nextRetry),
                    lastError = safeMessage,
                    updatedAt = now,
                )
            }
        }
        return UploadBatchOutcome.Failed(safeMessage)
    }

    private suspend fun handleAuthExpired(userId: Long, reason: String) {
        val now = clock()
        transactionRunner.runInTransaction {
            syncDao.markAllUserEntriesAuthRequired(
                userId = userId,
                lastError = reason,
                updatedAt = now,
            )
            val existing = syncDao.getSyncStateForUser(userId) ?: UserSyncStateEntity(userId = userId)
            syncDao.upsertSyncState(
                existing.copy(
                    lastSyncError = reason,
                    authExpired = true,
                ),
            )
        }
    }

    private suspend fun persistSyncError(
        existing: UserSyncStateEntity,
        errorMessage: String,
        authExpired: Boolean,
    ) {
        syncDao.upsertSyncState(
            existing.copy(
                lastSyncError = errorMessage,
                authExpired = authExpired,
            ),
        )
    }

    private fun computeOverlapWatermarkIso(lastPulledIso: String?): String? {
        val parsed = SyncTimestampCodec.parseIsoToEpochMillis(lastPulledIso) ?: return null
        val adjusted = (parsed - WATERMARK_OVERLAP_MILLIS).coerceAtLeast(0L)
        return SyncTimestampCodec.epochMillisToUtcIso(adjusted)
    }

    private fun isAuthError(error: Throwable): Boolean =
        error is AccountException.UnauthenticatedCloudSession

    private fun sanitizeErrorMessage(error: Throwable): String {
        return when (error) {
            is AccountException.NetworkError ->
                error.message?.takeIf { it.isNotBlank() }
                    ?: "Network unavailable. Pending changes will sync automatically when online."
            is AccountException.UnauthenticatedCloudSession ->
                "Your cloud session expired. Sign in again to synchronize."
            is AccountException.SupabaseNotConfigured ->
                "Cloud sync is not configured."
            is AccountException.StorageFailure ->
                error.message?.takeIf { it.isNotBlank() }
                    ?: "Cloud synchronization failed. Pending changes were kept safely on this device."
            else -> "Unable to synchronize right now. Pending changes were kept safely on this device."
        }
    }

    private data class PendingUploadCandidate(
        val problemId: Long,
        val expectedQueueLocalUpdatedAt: Long,
        val payload: CloudProgressUploadItem,
    )

    private data class ResolvedCloudOverwrite(
        val expectedQueueLocalUpdatedAt: Long,
        val status: String,
        val notes: String,
        val revisit: String,
        val updatedAtMillis: Long,
        val requiresLocalUpdate: Boolean,
    )

    private sealed interface UploadBatchOutcome {
        data class Completed(val uploadedCount: Int, val conflictsResolved: Int) : UploadBatchOutcome
        data class AccessRevoked(val message: String) : UploadBatchOutcome
        data class AuthExpired(val message: String) : UploadBatchOutcome
        data class Failed(val message: String) : UploadBatchOutcome
    }

    private sealed interface DownloadOutcome {
        data class Completed(
            val downloadedCount: Int,
            val conflictsResolved: Int,
            val nextWatermarkIso: String?,
            val queuedMergedUploads: Boolean,
        ) : DownloadOutcome
        data class AccessRevoked(val message: String) : DownloadOutcome
        data class AuthExpired(val message: String) : DownloadOutcome
        data class Failed(val message: String) : DownloadOutcome
    }

    companion object {
        const val MAX_RETRY_COUNT = 5
        const val UPLOAD_BATCH_SIZE = 50
        const val DOWNLOAD_PAGE_SIZE = 200
        private const val MAX_UPLOAD_PASSES_PER_SYNC = 20
        private const val WATERMARK_OVERLAP_MILLIS = 5_000L

        fun computeBackoffMillis(retryCount: Int): Long = when (retryCount) {
            1 -> 30_000L
            2 -> 120_000L
            3 -> 300_000L
            4 -> 900_000L
            else -> 1_800_000L
        }
    }
}
