package com.example.dsatracker.data.backup

import com.example.dsatracker.data.dao.MasterProblemDao
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.database.DsaTrackerDatabase
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.data.sync.ProgressConflictResolver
import com.example.dsatracker.data.sync.ReplacementGenerationStore
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.domain.model.AccountIdentityMatch
import com.example.dsatracker.domain.model.BackupRestoreOutcome
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.BackupSyncSnapshotState
import com.example.dsatracker.domain.model.BackupValidationResult
import com.example.dsatracker.domain.model.PreparedBackupExport
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RestoreMode
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.ValidatedBackupProgressRecord
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates consistent manual JSON backup snapshots and cloud-first transactional restores
 * across Room and Supabase PostgreSQL.
 */
class BackupRestoreEngine(
    private val userDao: UserDao,
    private val masterProblemDao: MasterProblemDao,
    private val userProgressDao: UserProgressDao,
    private val syncDao: SyncDao,
    private val cloudGateway: CloudProgressGateway,
    private val transactionRunner: SyncTransactionRunner,
    private val roadmapVersionProvider: suspend () -> Int,
    private val syncBeforeExport: suspend () -> SyncRunResult,
    private val replacementGenerationStore: ReplacementGenerationStore? = null,
    private val fetchAuthoritativeReplaceVersion: (suspend () -> Long?)? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val operationMutex = Mutex()

    suspend fun prepareBackupExport(
        localUserId: Long,
        includeDateOfBirth: Boolean,
    ): Result<PreparedBackupExport> = operationMutex.withLock {
        try {
            val initialUser = userDao.getUserById(localUserId)
                ?: return@withLock Result.failure(AccountException.UserNotFound())

            val isCloudLinked = !initialUser.supabaseUserId.isNullOrBlank() && cloudGateway.isConfigured
            var syncAttempted = false
            var syncSucceeded = false
            var syncWarning: String? = null

            // Attempt synchronization before creating backup without discarding pending local edits on failure.
            if (isCloudLinked) {
                syncAttempted = true
                when (val syncResult = runCatching { syncBeforeExport() }.getOrElse {
                    SyncRunResult.TransientFailure("Unable to synchronize before backup.")
                }) {
                    is SyncRunResult.Success -> {
                        syncSucceeded = true
                    }

                    SyncRunResult.SkippedOffline -> {
                        syncWarning = "Device is offline. This backup includes your latest local progress and any unsynchronized changes."
                    }

                    is SyncRunResult.AccessRevoked -> {
                        return@withLock Result.failure(
                            AccountException.AccessRevoked(syncResult.reason),
                        )
                    }

                    is SyncRunResult.AuthRequired,
                    is SyncRunResult.AuthMismatch,
                    -> {
                        syncWarning = "Cloud session is unavailable. This backup contains your local progress including any unsynchronized changes."
                    }

                    is SyncRunResult.TransientFailure -> {
                        syncWarning = "Cloud sync could not finish before export. All pending local changes were preserved in this backup."
                    }

                    SyncRunResult.SkippedLocalOnly,
                    SyncRunResult.SkippedNotConfigured,
                    -> Unit
                }
            }

            // Capture a consistent point-in-time snapshot inside a single Room transaction.
            val snapshot = transactionRunner.runInTransaction {
                val user = userDao.getUserById(localUserId)
                    ?: throw AccountException.UserNotFound()
                val progressRows = userProgressDao.getNonDefaultProgressForUser(
                    userId = localUserId,
                    defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                )
                val pendingQueue = syncDao.getQueueForUser(localUserId)
                val syncState = syncDao.getSyncStateForUser(localUserId)
                val masterProblems = masterProblemDao.getAllProblemsOnce()
                SnapshotBundle(
                    user = user,
                    progressRows = progressRows,
                    pendingQueueCount = pendingQueue.size,
                    syncState = syncState,
                    masterById = masterProblems.associateBy { it.problemId },
                )
            }

            // Opportunistically attach server-recorded created_at timestamps when cloud-linked & reachable.
            val cloudCreatedAtByProblemId: Map<Long, String> = if (isCloudLinked && syncSucceeded) {
                fetchCloudCreatedAtMap(expectedCloudUid = snapshot.user.supabaseUserId.orEmpty())
            } else {
                emptyMap()
            }

            val pendingCount = snapshot.pendingQueueCount
            val syncSnapshotState = when {
                !isCloudLinked -> BackupSyncSnapshotState.LOCAL_ONLY
                pendingCount == 0 && syncSucceeded -> BackupSyncSnapshotState.CLOUD_CONFIRMED
                pendingCount > 0 && snapshot.syncState?.lastSyncedAtMillis != null ->
                    BackupSyncSnapshotState.COMBINED_CLOUD_AND_LOCAL_PENDING
                else -> BackupSyncSnapshotState.LOCAL_PENDING
            }

            if (isCloudLinked && pendingCount > 0 && syncWarning == null) {
                syncWarning = "This backup includes $pendingCount unsynchronized local change(s)."
            }

            val now = clock()
            val roadmapVersion = runCatching { roadmapVersionProvider() }.getOrDefault(1)
            val progressItems = snapshot.progressRows.mapNotNull { row ->
                val master = snapshot.masterById[row.problemId] ?: return@mapNotNull null
                val updatedIso = SyncTimestampCodec.epochMillisToUtcIso(row.updatedAt)
                val createdIso = cloudCreatedAtByProblemId[row.problemId] ?: updatedIso
                BackupProgressItemDto(
                    problemId = row.problemId,
                    serialNo = master.serialNo,
                    subSerialNo = master.subSerialNo,
                    status = ProblemStatus.fromStorageValue(row.status).storageValue,
                    notes = row.notes,
                    revisit = RevisitStatus.fromStorageValue(row.revisit).storageValue,
                    createdAt = createdIso,
                    updatedAt = updatedIso,
                )
            }

            val jsonContent = BackupJsonCodecAndValidator.encodeBackup(
                user = snapshot.user,
                includeDateOfBirth = includeDateOfBirth,
                roadmapVersion = roadmapVersion,
                databaseSchemaVersion = DsaTrackerDatabase.DATABASE_VERSION,
                syncSnapshotState = syncSnapshotState,
                pendingLocalChangesCount = pendingCount,
                progressItems = progressItems,
                createdAtMillis = now,
            )

            Result.success(
                PreparedBackupExport(
                    suggestedFileName = BackupJsonCodecAndValidator.suggestedFileName(now),
                    jsonContent = jsonContent,
                    recordCount = progressItems.size,
                    syncSnapshotState = syncSnapshotState,
                    pendingLocalChangesCount = pendingCount,
                    includesDateOfBirth = includeDateOfBirth && snapshot.user.dateOfBirth.isNotBlank(),
                    syncAttemptedBeforeExport = syncAttempted,
                    syncSucceededBeforeExport = syncSucceeded,
                    syncWarningMessage = syncWarning,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    suspend fun validateBackupJson(
        localUserId: Long,
        rawJson: String,
    ): BackupValidationResult {
        val currentUser = userDao.getUserById(localUserId)
            ?: return BackupValidationResult.Invalid("No active user account is signed in.")
        val activeAuthUid = if (!currentUser.supabaseUserId.isNullOrBlank() && cloudGateway.isConfigured) {
            cloudGateway.getAuthenticatedSupabaseUserId()
        } else {
            null
        }
        val masterProblems = masterProblemDao.getAllProblemsOnce()
        return BackupJsonCodecAndValidator.validateAndBuildPreview(
            rawJson = rawJson,
            currentUser = currentUser,
            activeSupabaseAuthUid = activeAuthUid,
            masterProblems = masterProblems,
            nowMillis = clock(),
        )
    }

    suspend fun restoreFromPreview(
        localUserId: Long,
        preview: BackupRestorePreview,
        mode: RestoreMode,
    ): BackupRestoreOutcome = operationMutex.withLock {
        val currentUser = userDao.getUserById(localUserId)
            ?: return@withLock BackupRestoreOutcome.Failure("No active user account is signed in.")

        val masterProblems = masterProblemDao.getAllProblemsOnce()
        if (masterProblems.isEmpty()) {
            return@withLock BackupRestoreOutcome.Failure(
                "The master DSA roadmap is not loaded yet. Please restart the app before restoring.",
            )
        }
        val validMasterIds = masterProblems.map { it.problemId }.toSet()

        // Re-verify live account identity against active Supabase session right before mutating anything.
        val linkedCloudId = currentUser.supabaseUserId?.takeIf { it.isNotBlank() }
        val isCloudLinked = linkedCloudId != null && cloudGateway.isConfigured

        val activeAuthUid = if (isCloudLinked) {
            cloudGateway.getAuthenticatedSupabaseUserId()
        } else {
            null
        }

        if (!preview.canProceedWithRestore) {
            return@withLock BackupRestoreOutcome.Failure(
                when (preview.accountIdentityMatch) {
                    AccountIdentityMatch.CLOUD_SESSION_EXPIRED ->
                        "Your Supabase session expired. Sign in again before restoring this backup."
                    AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH ->
                        "This backup belongs to a different account and cannot be restored into @${currentUser.username}."
                    else -> "Backup identity verification failed."
                },
            )
        }

        if (isCloudLinked) {
            if (activeAuthUid.isNullOrBlank() || activeAuthUid != linkedCloudId) {
                return@withLock BackupRestoreOutcome.Failure(
                    "Your active Supabase session does not match this account. Please sign in again before restoring.",
                )
            }
            if (!preview.backupSupabaseUserId.isNullOrBlank() && preview.backupSupabaseUserId != activeAuthUid) {
                return@withLock BackupRestoreOutcome.Failure(
                    "This backup belongs to a different Supabase account and cannot be restored here.",
                )
            }
        } else if (!preview.backupSupabaseUserId.isNullOrBlank()) {
            return@withLock BackupRestoreOutcome.Failure(
                "Sign in to your Supabase account before restoring a cloud backup.",
            )
        }

        // Filter defensively against current master roadmap IDs & deduplicate by problemId.
        val cleanRecords = preview.validatedRecords
            .filter { it.problemId in validMasterIds }
            .distinctBy { it.problemId }
        val skippedInvalidOrUnmatched = preview.invalidRecordCount + preview.unmatchedProblemCount

        return@withLock when (mode) {
            RestoreMode.MERGE -> executeMergeRestore(
                currentUser = currentUser,
                isCloudLinked = isCloudLinked,
                expectedCloudUid = linkedCloudId,
                records = cleanRecords,
                skippedInvalidOrUnmatched = skippedInvalidOrUnmatched,
            )

            RestoreMode.REPLACE -> executeReplaceRestore(
                currentUser = currentUser,
                isCloudLinked = isCloudLinked,
                expectedCloudUid = linkedCloudId,
                records = cleanRecords,
                skippedInvalidOrUnmatched = skippedInvalidOrUnmatched,
            )
        }
    }

    private suspend fun executeMergeRestore(
        currentUser: UserEntity,
        isCloudLinked: Boolean,
        expectedCloudUid: String?,
        records: List<ValidatedBackupProgressRecord>,
        skippedInvalidOrUnmatched: Int,
    ): BackupRestoreOutcome {
        // Fetch current cloud rows FIRST when cloud-linked so we merge against latest cloud + local state.
        val cloudRowsByProblemId: Map<Long, CloudProgressRecord> = if (isCloudLinked && expectedCloudUid != null) {
            fetchAllCloudRowsForUser(expectedCloudUid).getOrElse { error ->
                return BackupRestoreOutcome.Failure(formatRestoreError(error))
            }
        } else {
            emptyMap()
        }

        val localRowsByProblemId: Map<Long, UserProgressEntity> = transactionRunner.runInTransaction {
            records.mapNotNull { record ->
                userProgressDao.getProgressForUserAndProblem(currentUser.userId, record.problemId)
                    ?.let { record.problemId to it }
            }.toMap()
        }

        var addedCount = 0
        var updatedCount = 0
        var skippedOlderOrIdenticalCount = 0

        val uploadCandidates = mutableListOf<CloudProgressUploadItem>()
        val localMergeTargets = mutableListOf<UserProgressEntity>()
        val touchedProblemIds = mutableListOf<Long>()

        for (backup in records) {
            val localRow = localRowsByProblemId[backup.problemId]
            val cloudRow = cloudRowsByProblemId[backup.problemId]

            val effectiveCurrent = chooseEffectiveCurrentState(localRow = localRow, cloudRow = cloudRow)
            if (effectiveCurrent == null) {
                addedCount++
                uploadCandidates.add(
                    CloudProgressUploadItem(
                        problemId = backup.problemId,
                        status = backup.status,
                        notes = backup.notes,
                        revisit = backup.revisit,
                    ),
                )
                localMergeTargets.add(
                    UserProgressEntity(
                        userId = currentUser.userId,
                        problemId = backup.problemId,
                        status = backup.status,
                        notes = backup.notes,
                        revisit = backup.revisit,
                        updatedAt = backup.updatedAtMillis,
                    ),
                )
                touchedProblemIds.add(backup.problemId)
                continue
            }

            // Apply deterministic conflict resolution (never overwrite newer data with older backup,
            // and never discard personal notes).
            val resolution = ProgressConflictResolver.resolve(
                local = UserProgressEntity(
                    userId = currentUser.userId,
                    problemId = backup.problemId,
                    status = backup.status,
                    notes = backup.notes,
                    revisit = backup.revisit,
                    updatedAt = backup.updatedAtMillis,
                ),
                cloud = CloudProgressRecord(
                    supabaseUserId = expectedCloudUid.orEmpty(),
                    problemId = backup.problemId,
                    status = effectiveCurrent.status,
                    notes = effectiveCurrent.notes,
                    revisit = effectiveCurrent.revisit,
                    updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(effectiveCurrent.updatedAtMillis),
                    updatedAtMillis = effectiveCurrent.updatedAtMillis,
                ),
                hasPendingLocalChange = true,
                localDirtyFields = "STATUS,REVISIT,NOTES",
                pendingLocalUpdatedAtMillis = backup.updatedAtMillis,
            )

            val differsFromCurrent = resolution.status != effectiveCurrent.status ||
                resolution.revisit != effectiveCurrent.revisit ||
                resolution.notes != effectiveCurrent.notes

            val differsFromCloud = cloudRow == null ||
                resolution.status != cloudRow.status ||
                resolution.revisit != cloudRow.revisit ||
                resolution.notes != cloudRow.notes

            if (differsFromCurrent) {
                updatedCount++
                touchedProblemIds.add(backup.problemId)
                if (differsFromCloud) {
                    uploadCandidates.add(
                        CloudProgressUploadItem(
                            problemId = backup.problemId,
                            status = resolution.status,
                            notes = resolution.notes,
                            revisit = resolution.revisit,
                        ),
                    )
                }
                localMergeTargets.add(
                    UserProgressEntity(
                        userId = currentUser.userId,
                        problemId = backup.problemId,
                        status = resolution.status,
                        notes = resolution.notes,
                        revisit = resolution.revisit,
                        updatedAt = resolution.resolvedUpdatedAtMillis,
                    ),
                )
            } else {
                skippedOlderOrIdenticalCount++
                // If local Room lagged behind the newer cloud row, catch Room up cleanly without re-uploading.
                if (cloudRow != null && (localRow == null ||
                        localRow.status != cloudRow.status ||
                        localRow.revisit != cloudRow.revisit ||
                        localRow.notes != cloudRow.notes)
                ) {
                    localMergeTargets.add(
                        UserProgressEntity(
                            userId = currentUser.userId,
                            problemId = backup.problemId,
                            status = cloudRow.status,
                            notes = cloudRow.notes,
                            revisit = cloudRow.revisit,
                            updatedAt = cloudRow.updatedAtMillis,
                        ),
                    )
                    touchedProblemIds.add(backup.problemId)
                }
            }
        }

        // Apply cloud changes FIRST for cloud-linked accounts.
        val confirmedByProblemId: Map<Long, CloudProgressRecord> = if (isCloudLinked && expectedCloudUid != null) {
            if (uploadCandidates.isNotEmpty()) {
                val uploadResult = cloudGateway.upsertProgressBatch(uploadCandidates)
                val confirmedRows = uploadResult.getOrElse { error ->
                    return BackupRestoreOutcome.Failure(formatRestoreError(error))
                }
                confirmedRows.filter { it.supabaseUserId == expectedCloudUid }.associateBy { it.problemId }
            } else {
                emptyMap()
            }
        } else {
            emptyMap()
        }

        // Update Room inside a single transaction ONLY after cloud confirmation succeeds.
        return try {
            val now = clock()
            transactionRunner.runInTransaction {
                for (target in localMergeTargets) {
                    val serverRow = confirmedByProblemId[target.problemId]
                    val entityToWrite = if (serverRow != null) {
                        UserProgressEntity(
                            userId = currentUser.userId,
                            problemId = serverRow.problemId,
                            status = serverRow.status,
                            notes = serverRow.notes,
                            revisit = serverRow.revisit,
                            updatedAt = serverRow.updatedAtMillis,
                        )
                    } else {
                        target
                    }
                    userProgressDao.upsertProgress(entityToWrite)
                }

                if (isCloudLinked) {
                    val confirmedIds = confirmedByProblemId.keys.toList()
                    if (confirmedIds.isNotEmpty()) {
                        syncDao.deleteQueueEntriesForProblems(currentUser.userId, confirmedIds)
                    }
                    val remainingPending = syncDao.getPendingCountForUser(currentUser.userId)
                    val remainingFailed = syncDao.getFailedCountForUser(currentUser.userId)
                    val existingState = syncDao.getSyncStateForUser(currentUser.userId)
                        ?: UserSyncStateEntity(userId = currentUser.userId)
                    syncDao.upsertSyncState(
                        existingState.copy(
                            lastSyncedAtMillis = if (remainingPending == 0 && remainingFailed == 0) {
                                now
                            } else {
                                existingState.lastSyncedAtMillis
                            },
                            lastSyncError = if (remainingFailed == 0) null else existingState.lastSyncError,
                            authExpired = false,
                        ),
                    )
                }
            }

            BackupRestoreOutcome.Success(
                mode = RestoreMode.MERGE,
                appliedCount = addedCount + updatedCount,
                addedCount = addedCount,
                updatedCount = updatedCount,
                skippedOlderOrIdenticalCount = skippedOlderOrIdenticalCount,
                skippedInvalidOrUnmatchedCount = skippedInvalidOrUnmatched,
                cloudConfirmed = isCloudLinked,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (isCloudLinked && confirmedByProblemId.isNotEmpty()) {
                recordLocalRecoveryWarning(
                    userId = currentUser.userId,
                    message = "Backup merge succeeded in Supabase, but local storage was interrupted. Tap Sync Now to complete reconciliation.",
                )
                BackupRestoreOutcome.InterruptedAfterCloudCommit(
                    "Backup merge succeeded in Supabase, but saving locally was interrupted. Tap Sync Now to finish syncing this device.",
                )
            } else {
                BackupRestoreOutcome.Failure("Unable to save merged progress locally. Please try again.")
            }
        }
    }

    private suspend fun executeReplaceRestore(
        currentUser: UserEntity,
        isCloudLinked: Boolean,
        expectedCloudUid: String?,
        records: List<ValidatedBackupProgressRecord>,
        skippedInvalidOrUnmatched: Int,
    ): BackupRestoreOutcome {
        val uploadItems = records.map { item ->
            CloudProgressUploadItem(
                problemId = item.problemId,
                status = item.status,
                notes = item.notes,
                revisit = item.revisit,
            )
        }

        // Step 1: Replace on Supabase FIRST inside an atomic PostgreSQL transaction RPC.
        val confirmedCloudRows: List<CloudProgressRecord> = if (isCloudLinked && expectedCloudUid != null) {
            val replaceResult = cloudGateway.replaceProgressForAuthenticatedUser(uploadItems)
            val rows = replaceResult.getOrElse { error ->
                return BackupRestoreOutcome.Failure(formatRestoreError(error))
            }
            rows.filter { it.supabaseUserId == expectedCloudUid }
        } else {
            emptyList()
        }

        // Step 2: Replace ONLY the active user's local Room progress & clear sync_queue in one transaction.
        return try {
            val now = clock()
            transactionRunner.runInTransaction {
                userProgressDao.deleteAllProgressForUser(currentUser.userId)
                syncDao.deleteAllQueueEntriesForUser(currentUser.userId)

                if (isCloudLinked) {
                    for (serverRow in confirmedCloudRows) {
                        userProgressDao.upsertProgress(
                            UserProgressEntity(
                                userId = currentUser.userId,
                                problemId = serverRow.problemId,
                                status = serverRow.status,
                                notes = serverRow.notes,
                                revisit = serverRow.revisit,
                                updatedAt = serverRow.updatedAtMillis,
                            ),
                        )
                    }
                    val maxServerIso = confirmedCloudRows.maxByOrNull { it.updatedAtMillis }?.updatedAtIso
                        ?: SyncTimestampCodec.epochMillisToUtcIso(now)
                    syncDao.upsertSyncState(
                        UserSyncStateEntity(
                            userId = currentUser.userId,
                            lastPulledAtIso = maxServerIso,
                            lastSyncedAtMillis = now,
                            lastSyncError = null,
                            authExpired = false,
                        ),
                    )
                } else {
                    for (item in records) {
                        userProgressDao.upsertProgress(
                            UserProgressEntity(
                                userId = currentUser.userId,
                                problemId = item.problemId,
                                status = item.status,
                                notes = item.notes,
                                revisit = item.revisit,
                                updatedAt = item.updatedAtMillis,
                            ),
                        )
                    }
                }

                // Restore untouched default rows via INSERT OR IGNORE so local UI stays consistent.
                userProgressDao.initializeDefaultProgressForUser(
                    userId = currentUser.userId,
                    defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                    updatedAt = now,
                )
            }

            if (isCloudLinked && replacementGenerationStore != null) {
                val previousVersion = replacementGenerationStore.getReconciledReplaceVersion(currentUser.userId)
                val serverVersion = runCatching { fetchAuthoritativeReplaceVersion?.invoke() }.getOrNull()
                val nextVersion = maxOf(previousVersion + 1L, serverVersion ?: (previousVersion + 1L))
                replacementGenerationStore.setReconciledReplaceVersion(currentUser.userId, nextVersion)
                replacementGenerationStore.clearAllPendingMutationGenerations(currentUser.userId)
                replacementGenerationStore.clearQuarantinedEdits(currentUser.userId)
            }

            val appliedCount = if (isCloudLinked) confirmedCloudRows.size else records.size
            BackupRestoreOutcome.Success(
                mode = RestoreMode.REPLACE,
                appliedCount = appliedCount,
                addedCount = appliedCount,
                updatedCount = 0,
                skippedOlderOrIdenticalCount = 0,
                skippedInvalidOrUnmatchedCount = skippedInvalidOrUnmatched,
                cloudConfirmed = isCloudLinked,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (isCloudLinked) {
                recordLocalRecoveryWarning(
                    userId = currentUser.userId,
                    message = "Cloud progress was replaced, but local update was interrupted. Re-run Replace or tap Sync Now to reconcile.",
                )
                BackupRestoreOutcome.InterruptedAfterCloudCommit(
                    "Your cloud progress was replaced in Supabase, but updating local storage was interrupted. Re-run Replace with the same backup file to finish reconciling this device.",
                )
            } else {
                BackupRestoreOutcome.Failure("Unable to replace local progress. Your previous local progress was preserved.")
            }
        }
    }

    private suspend fun fetchAllCloudRowsForUser(
        expectedCloudUid: String,
    ): Result<Map<Long, CloudProgressRecord>> {
        val result = linkedMapOf<Long, CloudProgressRecord>()
        var offset = 0L
        while (true) {
            val page = cloudGateway.fetchUserProgressPage(
                updatedAfterIso = null,
                offset = offset,
                limit = CLOUD_FETCH_PAGE_SIZE,
            ).getOrElse { return Result.failure(it) }
            if (page.isEmpty()) break
            page.filter { it.supabaseUserId == expectedCloudUid }.forEach { record ->
                result[record.problemId] = record
            }
            if (page.size < CLOUD_FETCH_PAGE_SIZE) break
            offset += page.size
        }
        return Result.success(result)
    }

    private suspend fun fetchCloudCreatedAtMap(expectedCloudUid: String): Map<Long, String> {
        if (expectedCloudUid.isBlank()) return emptyMap()
        return fetchAllCloudRowsForUser(expectedCloudUid)
            .getOrDefault(emptyMap())
            .mapNotNull { (problemId, record) ->
                record.createdAtIso?.let { problemId to it }
            }
            .toMap()
    }

    private fun chooseEffectiveCurrentState(
        localRow: UserProgressEntity?,
        cloudRow: CloudProgressRecord?,
    ): EffectiveCurrentProgress? {
        val nonDefaultLocal = localRow?.takeUnless { ProgressConflictResolver.isUntouchedDefault(it) }
        if (nonDefaultLocal == null && cloudRow == null) return null
        if (nonDefaultLocal == null && cloudRow != null) {
            return EffectiveCurrentProgress(
                status = ProblemStatus.fromStorageValue(cloudRow.status).storageValue,
                notes = cloudRow.notes,
                revisit = RevisitStatus.fromStorageValue(cloudRow.revisit).storageValue,
                updatedAtMillis = cloudRow.updatedAtMillis,
            )
        }
        if (nonDefaultLocal != null && cloudRow == null) {
            return EffectiveCurrentProgress(
                status = ProblemStatus.fromStorageValue(nonDefaultLocal.status).storageValue,
                notes = nonDefaultLocal.notes,
                revisit = RevisitStatus.fromStorageValue(nonDefaultLocal.revisit).storageValue,
                updatedAtMillis = nonDefaultLocal.updatedAt,
            )
        }
        val local = nonDefaultLocal!!
        val cloud = cloudRow!!
        return if (cloud.updatedAtMillis >= local.updatedAt) {
            EffectiveCurrentProgress(
                status = ProblemStatus.fromStorageValue(cloud.status).storageValue,
                notes = cloud.notes,
                revisit = RevisitStatus.fromStorageValue(cloud.revisit).storageValue,
                updatedAtMillis = cloud.updatedAtMillis,
            )
        } else {
            EffectiveCurrentProgress(
                status = ProblemStatus.fromStorageValue(local.status).storageValue,
                notes = local.notes,
                revisit = RevisitStatus.fromStorageValue(local.revisit).storageValue,
                updatedAtMillis = local.updatedAt,
            )
        }
    }

    private suspend fun recordLocalRecoveryWarning(userId: Long, message: String) {
        runCatching {
            val existing = syncDao.getSyncStateForUser(userId) ?: UserSyncStateEntity(userId = userId)
            syncDao.upsertSyncState(existing.copy(lastSyncError = message))
        }
    }

    private fun formatRestoreError(error: Throwable): String = when (error) {
        is AccountException.UnauthenticatedCloudSession ->
            "Your cloud session expired. Sign in again to restore this backup."
        is AccountException.NetworkError ->
            "Unable to reach Supabase right now. No local or cloud data was overwritten. Check your connection and try again."
        is AccountException.SupabaseNotConfigured ->
            "Supabase is not configured."
        else ->
            error.message?.takeIf { it.isNotBlank() }
                ?: "Restore failed before applying changes. Your existing progress remains intact."
    }

    private data class SnapshotBundle(
        val user: UserEntity,
        val progressRows: List<UserProgressEntity>,
        val pendingQueueCount: Int,
        val syncState: UserSyncStateEntity?,
        val masterById: Map<Long, com.example.dsatracker.data.entities.MasterProblemEntity>,
    )

    private data class EffectiveCurrentProgress(
        val status: String,
        val notes: String,
        val revisit: String,
        val updatedAtMillis: Long,
    )

    companion object {
        private const val CLOUD_FETCH_PAGE_SIZE = 200
    }
}
