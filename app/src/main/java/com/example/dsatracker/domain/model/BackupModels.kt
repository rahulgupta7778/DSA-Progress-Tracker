package com.example.dsatracker.domain.model

/**
 * Documents the synchronization provenance of an exported backup snapshot so the user
 * always knows whether the file contains cloud-confirmed, local-pending, or combined data.
 */
enum class BackupSyncSnapshotState(val storageValue: String) {
    CLOUD_CONFIRMED("CLOUD_CONFIRMED"),
    LOCAL_PENDING("LOCAL_PENDING"),
    COMBINED_CLOUD_AND_LOCAL_PENDING("COMBINED_CLOUD_AND_LOCAL_PENDING"),
    LOCAL_ONLY("LOCAL_ONLY"),
}

enum class RestoreMode {
    MERGE,
    REPLACE,
}

enum class AccountIdentityMatch {
    EXACT_CLOUD_MATCH,
    LOCAL_USERNAME_MATCH,
    CLOUD_SESSION_EXPIRED,
    DIFFERENT_ACCOUNT_MISMATCH,
}

enum class BackupIssueType {
    INVALID_FIELD_TYPE,
    INVALID_STATUS,
    INVALID_REVISIT,
    CORRUPTED_TIMESTAMP,
    DUPLICATE_PROBLEM_ID,
    UNKNOWN_PROBLEM_ID,
}

data class BackupRecordIssue(
    val recordIndex: Int,
    val problemId: Long?,
    val type: BackupIssueType,
    val message: String,
)

data class ValidatedBackupProgressRecord(
    val problemId: Long,
    val serialNo: Int,
    val subSerialNo: String,
    val status: String,
    val notes: String,
    val revisit: String,
    val createdAtIso: String,
    val createdAtMillis: Long,
    val updatedAtIso: String,
    val updatedAtMillis: Long,
)

/**
 * Prepared backup payload ready to be written to a user-chosen SAF document URI.
 */
data class PreparedBackupExport(
    val suggestedFileName: String,
    val jsonContent: String,
    val recordCount: Int,
    val syncSnapshotState: BackupSyncSnapshotState,
    val pendingLocalChangesCount: Int,
    val includesDateOfBirth: Boolean,
    val syncAttemptedBeforeExport: Boolean,
    val syncSucceededBeforeExport: Boolean,
    val syncWarningMessage: String?,
)

sealed interface BackupExportOutcome {
    data class Success(
        val recordCount: Int,
        val bytesWritten: Long,
        val syncSnapshotState: BackupSyncSnapshotState,
        val pendingLocalChangesCount: Int,
        val syncWarningMessage: String?,
    ) : BackupExportOutcome

    data class Failure(
        val message: String,
    ) : BackupExportOutcome
}

/**
 * Validated summary displayed in the Restore Preview before any data is imported.
 */
data class BackupRestorePreview(
    val backupFormatVersion: Int,
    val applicationName: String,
    val backupCreatedAtIso: String,
    val backupCreatedAtMillis: Long,
    val roadmapVersion: Int,
    val databaseSchemaVersion: Int,
    val syncSnapshotState: String,
    val backupSupabaseUserId: String?,
    val backupUsername: String,
    val backupDateOfBirthIso: String?,
    val currentAccountUsername: String,
    val currentAccountEmail: String?,
    val currentAccountIsCloudLinked: Boolean,
    val accountIdentityMatch: AccountIdentityMatch,
    val totalProgressRecords: Int,
    val matchedProblemCount: Int,
    val unmatchedProblemCount: Int,
    val invalidRecordCount: Int,
    val duplicateProblemCount: Int,
    val issues: List<BackupRecordIssue>,
    val validatedRecords: List<ValidatedBackupProgressRecord>,
) {
    val canProceedWithRestore: Boolean
        get() = accountIdentityMatch == AccountIdentityMatch.EXACT_CLOUD_MATCH ||
            accountIdentityMatch == AccountIdentityMatch.LOCAL_USERNAME_MATCH
}

sealed interface BackupValidationResult {
    data class Valid(val preview: BackupRestorePreview) : BackupValidationResult
    data class Invalid(val errorMessage: String) : BackupValidationResult
}

sealed interface BackupRestoreOutcome {
    data class Success(
        val mode: RestoreMode,
        val appliedCount: Int,
        val addedCount: Int,
        val updatedCount: Int,
        val skippedOlderOrIdenticalCount: Int,
        val skippedInvalidOrUnmatchedCount: Int,
        val cloudConfirmed: Boolean,
    ) : BackupRestoreOutcome

    data class InterruptedAfterCloudCommit(
        val message: String,
    ) : BackupRestoreOutcome

    data class Failure(
        val message: String,
    ) : BackupRestoreOutcome
}
