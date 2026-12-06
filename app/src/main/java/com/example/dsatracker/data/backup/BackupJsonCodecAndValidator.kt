package com.example.dsatracker.data.backup

import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.domain.model.AccountIdentityMatch
import com.example.dsatracker.domain.model.BackupIssueType
import com.example.dsatracker.domain.model.BackupRecordIssue
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.BackupSyncSnapshotState
import com.example.dsatracker.domain.model.BackupValidationResult
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.ValidatedBackupProgressRecord
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class BackupDocumentDto(
    @SerialName("metadata")
    val metadata: BackupMetadataDto,
    @SerialName("user")
    val user: BackupUserDto,
    @SerialName("progress")
    val progress: List<BackupProgressItemDto>,
)

@Serializable
data class BackupMetadataDto(
    @SerialName("backup_format_version")
    val backupFormatVersion: Int,
    @SerialName("application_name")
    val applicationName: String,
    @SerialName("application_id")
    val applicationId: String,
    @SerialName("backup_created_at")
    val backupCreatedAt: String,
    @SerialName("roadmap_version")
    val roadmapVersion: Int,
    @SerialName("database_schema_version")
    val databaseSchemaVersion: Int,
    @SerialName("sync_snapshot_state")
    val syncSnapshotState: String,
    @SerialName("pending_local_changes_count")
    val pendingLocalChangesCount: Int,
)

@Serializable
data class BackupUserDto(
    @SerialName("supabase_user_id")
    val supabaseUserId: String? = null,
    @SerialName("username")
    val username: String,
    @SerialName("date_of_birth")
    val dateOfBirth: String? = null,
)

@Serializable
data class BackupProgressItemDto(
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("serial_no")
    val serialNo: Int,
    @SerialName("sub_serial_no")
    val subSerialNo: String,
    @SerialName("status")
    val status: String,
    @SerialName("notes")
    val notes: String,
    @SerialName("revisit")
    val revisit: String,
    @SerialName("created_at")
    val createdAt: String,
    @SerialName("updated_at")
    val updatedAt: String,
)

/**
 * Pure JSON encoder and 12-point validator for DSA Tracker manual backups.
 *
 * Security & correctness guarantees:
 * - Never includes passwords, tokens, session info, API keys, other users' data, or the 502 master roadmap.
 * - Uses strict JSON element inspection rather than permissive deserialization so corrupted
 *   types, invalid statuses/revisits, malformed timestamps, and duplicate problem IDs are caught explicitly.
 * - Never logs backup contents, DOB, or user notes.
 */
object BackupJsonCodecAndValidator {

    const val SUPPORTED_FORMAT_VERSION = 1
    const val APPLICATION_NAME = "DSA Tracker"
    const val APPLICATION_ID = "com.example.dsatracker"

    // Year 2000 UTC lower bound to catch obviously corrupted/negative/zero timestamps
    private const val MIN_VALID_EPOCH_MILLIS = 946_684_800_000L
    private const val MAX_FUTURE_SKEW_MILLIS = 86_400_000L // +24h clock skew allowance

    private val allowedStatuses: Set<String> = ProblemStatus.entries.map { it.storageValue }.toSet()
    private val allowedRevisits: Set<String> = RevisitStatus.entries.map { it.storageValue }.toSet()

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = true
    }

    fun suggestedFileName(nowMillis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return "DSA_Tracker_Backup_${formatter.format(Date(nowMillis))}.json"
    }

    fun encodeBackup(
        user: UserEntity,
        includeDateOfBirth: Boolean,
        roadmapVersion: Int,
        databaseSchemaVersion: Int,
        syncSnapshotState: BackupSyncSnapshotState,
        pendingLocalChangesCount: Int,
        progressItems: List<BackupProgressItemDto>,
        createdAtMillis: Long,
    ): String {
        val document = BackupDocumentDto(
            metadata = BackupMetadataDto(
                backupFormatVersion = SUPPORTED_FORMAT_VERSION,
                applicationName = APPLICATION_NAME,
                applicationId = APPLICATION_ID,
                backupCreatedAt = SyncTimestampCodec.epochMillisToUtcIso(createdAtMillis),
                roadmapVersion = roadmapVersion,
                databaseSchemaVersion = databaseSchemaVersion,
                syncSnapshotState = syncSnapshotState.storageValue,
                pendingLocalChangesCount = pendingLocalChangesCount.coerceAtLeast(0),
            ),
            user = BackupUserDto(
                supabaseUserId = user.supabaseUserId?.takeIf { it.isNotBlank() },
                username = user.username,
                dateOfBirth = if (includeDateOfBirth) user.dateOfBirth.takeIf { it.isNotBlank() } else null,
            ),
            progress = progressItems.sortedBy { it.problemId },
        )
        return prettyJson.encodeToString(BackupDocumentDto.serializer(), document)
    }

    /**
     * Executes all 12 mandatory backup validation checks before returning either
     * [BackupValidationResult.Invalid] or a detailed [BackupRestorePreview].
     */
    fun validateAndBuildPreview(
        rawJson: String,
        currentUser: UserEntity,
        activeSupabaseAuthUid: String?,
        masterProblems: List<MasterProblemEntity>,
        nowMillis: Long = System.currentTimeMillis(),
    ): BackupValidationResult {
        // 12. Existing master roadmap availability
        if (masterProblems.isEmpty()) {
            return BackupValidationResult.Invalid(
                "The master DSA roadmap is not initialized yet. Please reopen the app so the roadmap loads before restoring.",
            )
        }
        val masterById = masterProblems.associateBy { it.problemId }

        if (rawJson.isBlank()) {
            return BackupValidationResult.Invalid("The selected backup file is empty.")
        }

        // 1. JSON syntax
        val rootElement = try {
            prettyJson.parseToJsonElement(rawJson)
        } catch (_: Throwable) {
            return BackupValidationResult.Invalid("The selected file is not valid JSON.")
        }

        val rootObject = rootElement as? JsonObject
            ?: return BackupValidationResult.Invalid("Backup root must be a JSON object.")

        // 4. Required top-level sections
        val metadataObj = rootObject["metadata"] as? JsonObject
            ?: return BackupValidationResult.Invalid("Backup is missing the required 'metadata' section.")
        val userObj = rootObject["user"] as? JsonObject
            ?: return BackupValidationResult.Invalid("Backup is missing the required 'user' section.")
        val progressArray = rootObject["progress"] as? JsonArray
            ?: return BackupValidationResult.Invalid("Backup is missing the required 'progress' array.")

        // 2. Backup format version (strict integer check)
        val formatVersion = metadataObj.strictInt("backup_format_version")
            ?: return BackupValidationResult.Invalid("Backup is missing a valid numeric 'backup_format_version'.")
        if (formatVersion != SUPPORTED_FORMAT_VERSION) {
            return BackupValidationResult.Invalid(
                "Unsupported backup format version ($formatVersion). This version of DSA Tracker supports format version $SUPPORTED_FORMAT_VERSION.",
            )
        }

        // 3. Application identifier
        val appName = metadataObj.strictString("application_name")?.trim()
        val appId = metadataObj.strictString("application_id")?.trim()
        if (appName != APPLICATION_NAME || appId != APPLICATION_ID) {
            return BackupValidationResult.Invalid(
                "This file does not appear to be a valid DSA Tracker backup.",
            )
        }

        // 4 & 6. Metadata timestamps & schema versions
        val backupCreatedAtIso = metadataObj.strictString("backup_created_at")?.trim()
            ?: return BackupValidationResult.Invalid("Backup metadata is missing 'backup_created_at'.")
        val backupCreatedAtMillis = parseValidatedTimestamp(backupCreatedAtIso, nowMillis)
            ?: return BackupValidationResult.Invalid("Backup metadata contains a corrupted creation timestamp.")

        val roadmapVersion = metadataObj.strictInt("roadmap_version")
            ?: return BackupValidationResult.Invalid("Backup metadata is missing a valid 'roadmap_version'.")
        if (roadmapVersion < 0) {
            return BackupValidationResult.Invalid("Backup metadata contains an invalid 'roadmap_version'.")
        }

        val dbSchemaVersion = metadataObj.strictInt("database_schema_version")
            ?: return BackupValidationResult.Invalid("Backup metadata is missing a valid 'database_schema_version'.")
        if (dbSchemaVersion <= 0) {
            return BackupValidationResult.Invalid("Backup metadata contains an invalid 'database_schema_version'.")
        }

        val syncSnapshotState = metadataObj.strictString("sync_snapshot_state")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "UNKNOWN"

        // User identity fields
        val backupUsername = userObj.strictString("username")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return BackupValidationResult.Invalid("Backup user section is missing a valid 'username'.")
        val backupSupabaseUserId = userObj.strictNullableString("supabase_user_id")?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (userObj.containsKey("supabase_user_id") &&
            userObj["supabase_user_id"] !is JsonNull &&
            backupSupabaseUserId == null &&
            userObj.strictString("supabase_user_id") == null
        ) {
            return BackupValidationResult.Invalid("Backup 'supabase_user_id' has an invalid data type.")
        }
        val backupDob = userObj.strictNullableString("date_of_birth")?.trim()?.takeIf { it.isNotEmpty() }

        // 11. Authenticated user identity validation (NEVER trust backup user_id over active Supabase session)
        val accountMatch = evaluateAccountIdentityMatch(
            currentUser = currentUser,
            activeSupabaseAuthUid = activeSupabaseAuthUid,
            backupSupabaseUserId = backupSupabaseUserId,
            backupUsername = backupUsername,
        )

        // 5, 6, 7, 8, 9, 10: Per-record strict validation
        val seenProblemIds = hashSetOf<Long>()
        val validatedRecords = mutableListOf<ValidatedBackupProgressRecord>()
        val issues = mutableListOf<BackupRecordIssue>()
        var unmatchedCount = 0
        var invalidCount = 0
        var duplicateCount = 0

        progressArray.forEachIndexed { index, element ->
            val obj = element as? JsonObject
            if (obj == null) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = null,
                        type = BackupIssueType.INVALID_FIELD_TYPE,
                        message = "Record #$index is not a JSON object.",
                    ),
                )
                return@forEachIndexed
            }

            val problemId = obj.strictLong("problem_id")
            if (problemId == null || problemId <= 0L) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.INVALID_FIELD_TYPE,
                        message = "Record #$index has a missing or invalid 'problem_id'.",
                    ),
                )
                return@forEachIndexed
            }

            // 9. Duplicate problem_id detection
            if (!seenProblemIds.add(problemId)) {
                invalidCount++
                duplicateCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.DUPLICATE_PROBLEM_ID,
                        message = "Duplicate entry for problem #$problemId skipped.",
                    ),
                )
                return@forEachIndexed
            }

            val serialNo = obj.strictInt("serial_no")
            val subSerialNo = obj.strictString("sub_serial_no")
            val status = obj.strictString("status")
            val notes = obj.strictString("notes")
            val revisit = obj.strictString("revisit")
            val createdAtIso = obj.strictString("created_at")
            val updatedAtIso = obj.strictString("updated_at")

            if (serialNo == null || serialNo < 0 ||
                subSerialNo == null ||
                status == null ||
                notes == null ||
                revisit == null ||
                createdAtIso == null ||
                updatedAtIso == null
            ) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.INVALID_FIELD_TYPE,
                        message = "Problem #$problemId has missing or mistyped required fields.",
                    ),
                )
                return@forEachIndexed
            }

            // 7. Strict status validation (exact 5 values)
            if (status !in allowedStatuses) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.INVALID_STATUS,
                        message = "Problem #$problemId has an unsupported status value.",
                    ),
                )
                return@forEachIndexed
            }

            // 8. Strict revisit validation (exact 4 values)
            if (revisit !in allowedRevisits) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.INVALID_REVISIT,
                        message = "Problem #$problemId has an unsupported revisit value.",
                    ),
                )
                return@forEachIndexed
            }

            // 6. Timestamp validation
            val createdAtMillis = parseValidatedTimestamp(createdAtIso, nowMillis)
            val updatedAtMillis = parseValidatedTimestamp(updatedAtIso, nowMillis)
            if (createdAtMillis == null || updatedAtMillis == null) {
                invalidCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.CORRUPTED_TIMESTAMP,
                        message = "Problem #$problemId has a corrupted timestamp.",
                    ),
                )
                return@forEachIndexed
            }

            // 10. Problem ID & roadmap compatibility
            val masterProblem = masterById[problemId]
            if (masterProblem == null) {
                unmatchedCount++
                issues.add(
                    BackupRecordIssue(
                        recordIndex = index,
                        problemId = problemId,
                        type = BackupIssueType.UNKNOWN_PROBLEM_ID,
                        message = "Problem #$problemId does not exist in the current master roadmap.",
                    ),
                )
                return@forEachIndexed
            }

            validatedRecords.add(
                ValidatedBackupProgressRecord(
                    problemId = problemId,
                    serialNo = masterProblem.serialNo,
                    subSerialNo = masterProblem.subSerialNo,
                    status = status,
                    notes = notes,
                    revisit = revisit,
                    createdAtIso = createdAtIso,
                    createdAtMillis = createdAtMillis,
                    updatedAtIso = updatedAtIso,
                    updatedAtMillis = updatedAtMillis,
                ),
            )
        }

        return BackupValidationResult.Valid(
            BackupRestorePreview(
                backupFormatVersion = formatVersion,
                applicationName = appName,
                backupCreatedAtIso = backupCreatedAtIso,
                backupCreatedAtMillis = backupCreatedAtMillis,
                roadmapVersion = roadmapVersion,
                databaseSchemaVersion = dbSchemaVersion,
                syncSnapshotState = syncSnapshotState,
                backupSupabaseUserId = backupSupabaseUserId,
                backupUsername = backupUsername,
                backupDateOfBirthIso = backupDob,
                currentAccountUsername = currentUser.username,
                currentAccountEmail = currentUser.email,
                currentAccountIsCloudLinked = !currentUser.supabaseUserId.isNullOrBlank(),
                accountIdentityMatch = accountMatch,
                totalProgressRecords = progressArray.size,
                matchedProblemCount = validatedRecords.size,
                unmatchedProblemCount = unmatchedCount,
                invalidRecordCount = invalidCount,
                duplicateProblemCount = duplicateCount,
                issues = issues,
                validatedRecords = validatedRecords,
            ),
        )
    }

    private fun evaluateAccountIdentityMatch(
        currentUser: UserEntity,
        activeSupabaseAuthUid: String?,
        backupSupabaseUserId: String?,
        backupUsername: String,
    ): AccountIdentityMatch {
        val currentCloudId = currentUser.supabaseUserId?.takeIf { it.isNotBlank() }

        if (currentCloudId != null) {
            if (activeSupabaseAuthUid.isNullOrBlank() || activeSupabaseAuthUid != currentCloudId) {
                return AccountIdentityMatch.CLOUD_SESSION_EXPIRED
            }
            return if (!backupSupabaseUserId.isNullOrBlank()) {
                if (backupSupabaseUserId == activeSupabaseAuthUid) {
                    AccountIdentityMatch.EXACT_CLOUD_MATCH
                } else {
                    AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH
                }
            } else {
                // Backup was exported from an offline local profile prior to linking; require username match
                if (backupUsername.equals(currentUser.username, ignoreCase = true)) {
                    AccountIdentityMatch.LOCAL_USERNAME_MATCH
                } else {
                    AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH
                }
            }
        }

        // Current active account is a local-only profile
        if (!backupSupabaseUserId.isNullOrBlank()) {
            // Cloud backup cannot be restored into an unauthenticated local-only profile
            return AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH
        }
        return if (backupUsername.equals(currentUser.username, ignoreCase = true)) {
            AccountIdentityMatch.LOCAL_USERNAME_MATCH
        } else {
            AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH
        }
    }

    private fun parseValidatedTimestamp(iso: String, nowMillis: Long): Long? {
        val parsed = SyncTimestampCodec.parseIsoToEpochMillis(iso) ?: return null
        if (parsed < MIN_VALID_EPOCH_MILLIS) return null
        if (parsed > nowMillis + MAX_FUTURE_SKEW_MILLIS) return null
        return parsed
    }

    private fun JsonObject.strictString(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content
    }

    private fun JsonObject.strictNullableString(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content
    }

    private fun JsonObject.strictInt(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.isString || primitive.booleanOrNull != null) return null
        return primitive.intOrNull
    }

    private fun JsonObject.strictLong(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (primitive.isString || primitive.booleanOrNull != null) return null
        return primitive.longOrNull
    }
}
