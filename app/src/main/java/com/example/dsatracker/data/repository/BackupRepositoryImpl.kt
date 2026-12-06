package com.example.dsatracker.data.repository

import com.example.dsatracker.data.backup.BackupRestoreEngine
import com.example.dsatracker.domain.model.BackupRestoreOutcome
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.BackupValidationResult
import com.example.dsatracker.domain.model.PreparedBackupExport
import com.example.dsatracker.domain.model.RestoreMode
import com.example.dsatracker.domain.repository.BackupRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BackupRepositoryImpl(
    private val userRepository: UserRepository,
    private val backupRestoreEngine: BackupRestoreEngine,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackupRepository {

    override suspend fun prepareBackupExport(
        includeDateOfBirth: Boolean,
    ): Result<PreparedBackupExport> = withContext(ioDispatcher) {
        val activeUser = userRepository.getActiveUserOnce()
            ?: return@withContext Result.failure(AccountException.UserNotFound())
        backupRestoreEngine.prepareBackupExport(
            localUserId = activeUser.userId,
            includeDateOfBirth = includeDateOfBirth,
        )
    }

    override suspend fun validateBackupJson(
        rawJson: String,
    ): BackupValidationResult = withContext(ioDispatcher) {
        val activeUser = userRepository.getActiveUserOnce()
            ?: return@withContext BackupValidationResult.Invalid("No active account is signed in.")
        backupRestoreEngine.validateBackupJson(
            localUserId = activeUser.userId,
            rawJson = rawJson,
        )
    }

    override suspend fun restoreFromPreview(
        preview: BackupRestorePreview,
        mode: RestoreMode,
    ): BackupRestoreOutcome = withContext(ioDispatcher) {
        val activeUser = userRepository.getActiveUserOnce()
            ?: return@withContext BackupRestoreOutcome.Failure("No active account is signed in.")
        backupRestoreEngine.restoreFromPreview(
            localUserId = activeUser.userId,
            preview = preview,
            mode = mode,
        )
    }
}
