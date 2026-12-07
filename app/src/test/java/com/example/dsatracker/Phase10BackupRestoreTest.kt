package com.example.dsatracker

import com.example.dsatracker.data.backup.BackupJsonCodecAndValidator
import com.example.dsatracker.data.backup.BackupProgressItemDto
import com.example.dsatracker.data.backup.BackupRestoreEngine
import com.example.dsatracker.data.dao.MasterProblemDao
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.database.DsaTrackerDatabase
import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.SyncQueueStatus
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.domain.model.AccountIdentityMatch
import com.example.dsatracker.domain.model.BackupIssueType
import com.example.dsatracker.domain.model.BackupRestoreOutcome
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.BackupSyncSnapshotState
import com.example.dsatracker.domain.model.BackupValidationResult
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PreparedBackupExport
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.RestoreMode
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.BackupRepository
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.ui.screens.profile.ProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class Phase10BackupRestoreTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var authenticMasterEntities: List<MasterProblemEntity>
    private lateinit var authenticMasterDomain: List<MasterProblem>

    private var p1Id: Long = 0L
    private var p2Id: Long = 0L
    private var p3Id: Long = 0L
    private var p4Id: Long = 0L
    private var p5Id: Long = 0L
    private var p10Id: Long = 0L
    private var p11Id: Long = 0L

    private val nowMillis = 1_760_000_000_000L // 2025-10-09T08:53:20.000Z

    private val userA = UserEntity(
        userId = 1L,
        fullName = "Aarav Sharma",
        username = "aarav_dev",
        dateOfBirth = "2002-05-14",
        passwordHash = "",
        passwordSalt = "",
        supabaseUserId = "uuid-aarav-1111",
        email = "aarav@example.com",
        createdAt = 1_700_000_000_000L,
    )

    private val userB = UserEntity(
        userId = 2L,
        fullName = "Meera Nair",
        username = "meera_dsa",
        dateOfBirth = "2001-09-20",
        passwordHash = "",
        passwordSalt = "",
        supabaseUserId = "uuid-meera-2222",
        email = "meera@example.com",
        createdAt = 1_700_000_000_500L,
    )

    private val localOnlyUser = UserEntity(
        userId = 3L,
        fullName = "Kabir Verma",
        username = "kabir_local",
        dateOfBirth = "2000-01-12",
        passwordHash = "secret-hash-must-never-export",
        passwordSalt = "secret-salt-must-never-export",
        supabaseUserId = null,
        email = null,
        createdAt = 1_700_000_001_000L,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        authenticMasterEntities = loadBundledMasterEntities()
        authenticMasterDomain = authenticMasterEntities.map { it.toDomain() }
        assertEquals(502, authenticMasterEntities.size)
        p1Id = authenticMasterEntities[0].problemId
        p2Id = authenticMasterEntities[1].problemId
        p3Id = authenticMasterEntities[2].problemId
        p4Id = authenticMasterEntities[3].problemId
        p5Id = authenticMasterEntities[4].problemId
        p10Id = authenticMasterEntities[9].problemId
        p11Id = authenticMasterEntities[10].problemId
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // =========================================================================
    // 1. BACKUP CREATION TESTS
    // =========================================================================

    @Test
    fun `backup with empty progress exports valid cloud-confirmed JSON with zero records and exact filename format`() = runTest {
        val harness = createHarness(users = listOf(userA), authUid = userA.supabaseUserId)

        val result = harness.engine.prepareBackupExport(localUserId = userA.userId, includeDateOfBirth = false)
        assertTrue(result.isSuccess)
        val prepared = result.getOrThrow()

        assertTrue(prepared.suggestedFileName.matches(Regex("""DSA_Tracker_Backup_\d{4}-\d{2}-\d{2}\.json""")))
        assertEquals(0, prepared.recordCount)
        assertEquals(BackupSyncSnapshotState.CLOUD_CONFIRMED, prepared.syncSnapshotState)
        assertEquals(0, prepared.pendingLocalChangesCount)
        assertFalse(prepared.includesDateOfBirth)
        assertTrue(prepared.syncAttemptedBeforeExport)
        assertTrue(prepared.syncSucceededBeforeExport)
        assertNull(prepared.syncWarningMessage)

        val root = Json.parseToJsonElement(prepared.jsonContent).jsonObject
        val meta = root["metadata"]!!.jsonObject
        assertEquals(1, meta["backup_format_version"]!!.jsonPrimitive.content.toInt())
        assertEquals("DSA Tracker", meta["application_name"]!!.jsonPrimitive.content)
        assertEquals("com.example.dsatracker", meta["application_id"]!!.jsonPrimitive.content)
        assertEquals(DsaTrackerDatabase.DATABASE_VERSION, meta["database_schema_version"]!!.jsonPrimitive.content.toInt())
        assertEquals("CLOUD_CONFIRMED", meta["sync_snapshot_state"]!!.jsonPrimitive.content)

        val userObj = root["user"]!!.jsonObject
        assertEquals(userA.supabaseUserId, userObj["supabase_user_id"]!!.jsonPrimitive.content)
        assertEquals(userA.username, userObj["username"]!!.jsonPrimitive.content)
        assertEquals("null", userObj["date_of_birth"].toString())
        assertEquals(0, root["progress"]!!.jsonArray.size)
    }

    @Test
    fun `backup exports multiple records with Unicode multiline notes optional DOB and strictly excludes other users secrets and roadmap`() = runTest {
        val harness = createHarness(users = listOf(userA, userB, localOnlyUser), authUid = userA.supabaseUserId)
        val unicodeNotes = "Use HashMap<Int, Int> ✅\nLine 2: 时间复杂度 O(n) — दो-पॉइंटर\n\"Quoted\" \\ backslash \t tab"

        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userA.userId,
                problemId = p1Id,
                status = ProblemStatus.DONE.storageValue,
                notes = unicodeNotes,
                revisit = RevisitStatus.NO_REVISIT_REQUIRED.storageValue,
                updatedAt = nowMillis - 10_000L,
            ),
        )
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userA.userId,
                problemId = p2Id,
                status = ProblemStatus.TRIED.storageValue,
                notes = "Edge case with negative weights",
                revisit = RevisitStatus.REVISIT.storageValue,
                updatedAt = nowMillis - 5_000L,
            ),
        )
        // Other user's data must NEVER leak into userA's backup
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userB.userId,
                problemId = p3Id,
                status = ProblemStatus.DONE.storageValue,
                notes = "MEERA_PRIVATE_NOTE_DO_NOT_EXPORT",
                revisit = RevisitStatus.CAN_REVISIT.storageValue,
                updatedAt = nowMillis - 1_000L,
            ),
        )
        // Cloud created_at timestamps should be preserved when available
        harness.cloudBackend.directRemoteWrite(
            supabaseUserId = userA.supabaseUserId!!,
            problemId = p1Id,
            status = ProblemStatus.DONE.storageValue,
            notes = unicodeNotes,
            revisit = RevisitStatus.NO_REVISIT_REQUIRED.storageValue,
            createdMillis = nowMillis - 90_000L,
            updatedMillis = nowMillis - 10_000L,
        )

        val prepared = harness.engine.prepareBackupExport(
            localUserId = userA.userId,
            includeDateOfBirth = true,
        ).getOrThrow()

        assertEquals(2, prepared.recordCount)
        assertTrue(prepared.includesDateOfBirth)

        val raw = prepared.jsonContent
        // Strict negative assertions: no secrets, no other user data, no 502 roadmap definitions
        assertFalse(raw.contains("MEERA_PRIVATE_NOTE_DO_NOT_EXPORT"))
        assertFalse(raw.contains(userB.username))
        assertFalse(raw.contains("secret-hash"))
        assertFalse(raw.contains("secret-salt"))
        assertFalse(raw.contains("password"))
        assertFalse(raw.contains("service_role"))
        assertFalse(raw.contains("access_token"))
        assertFalse(raw.contains("problemUrl"))
        assertFalse(raw.contains("PHASE 1 : FUNDAMENTALS"))

        // Round-trip Unicode & multiline notes + DOB + server created_at
        val root = Json.parseToJsonElement(raw).jsonObject
        assertEquals(userA.dateOfBirth, root["user"]!!.jsonObject["date_of_birth"]!!.jsonPrimitive.content)
        val recordP1 = root["progress"]!!.jsonArray
            .map { it.jsonObject }
            .first { it["problem_id"]!!.jsonPrimitive.content.toLong() == p1Id }
        assertEquals(unicodeNotes, recordP1["notes"]!!.jsonPrimitive.content)
        assertEquals(SyncTimestampCodec.epochMillisToUtcIso(nowMillis - 90_000L), recordP1["created_at"]!!.jsonPrimitive.content)
        assertEquals(RevisitStatus.NO_REVISIT_REQUIRED.storageValue, recordP1["revisit"]!!.jsonPrimitive.content)
    }

    @Test
    fun `backup with pending sync changes offline preserves queue and marks snapshot as COMBINED with warning`() = runTest {
        val harness = createHarness(
            users = listOf(userA),
            authUid = userA.supabaseUserId,
            syncBeforeExport = { SyncRunResult.SkippedOffline },
        )
        harness.syncDao.upsertSyncState(
            UserSyncStateEntity(
                userId = userA.userId,
                lastPulledAtIso = SyncTimestampCodec.epochMillisToUtcIso(nowMillis - 60_000L),
                lastSyncedAtMillis = nowMillis - 60_000L,
            ),
        )
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userA.userId,
                problemId = p1Id,
                status = ProblemStatus.LOGIC_DONE.storageValue,
                notes = "Offline edit",
                revisit = RevisitStatus.CAN_REVISIT.storageValue,
                updatedAt = nowMillis - 2_000L,
            ),
        )
        harness.syncDao.insertQueueIgnore(
            SyncQueueEntity(
                userId = userA.userId,
                problemId = p1Id,
                operationType = "UPSERT",
                dirtyFields = "STATUS,NOTES",
                localUpdatedAt = nowMillis - 2_000L,
                syncStatus = SyncQueueStatus.PENDING.storageValue,
                createdAt = nowMillis - 2_000L,
                updatedAt = nowMillis - 2_000L,
            ),
        )

        val prepared = harness.engine.prepareBackupExport(userA.userId, includeDateOfBirth = false).getOrThrow()

        assertEquals(1, prepared.recordCount)
        assertEquals(1, prepared.pendingLocalChangesCount)
        assertEquals(BackupSyncSnapshotState.COMBINED_CLOUD_AND_LOCAL_PENDING, prepared.syncSnapshotState)
        assertFalse(prepared.syncSucceededBeforeExport)
        assertNotNull(prepared.syncWarningMessage)
        assertTrue(prepared.syncWarningMessage!!.contains("offline", ignoreCase = true))
        // Pending queue entry MUST NOT be lost or discarded when sync fails before backup
        assertEquals(1, harness.syncDao.getPendingCountForUser(userA.userId))
    }

    @Test
    fun `offline backup when never synced before marks snapshot LOCAL_PENDING and preserves queue`() = runTest {
        val harness = createHarness(
            users = listOf(userA),
            authUid = userA.supabaseUserId,
            syncBeforeExport = { SyncRunResult.TransientFailure("Temporary outage") },
        )
        harness.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userA.userId,
                problemId = p5Id,
                status = ProblemStatus.CODE_DONE.storageValue,
                notes = "Need to fix off-by-one",
                revisit = RevisitStatus.REVISIT.storageValue,
                updatedAt = nowMillis - 1_000L,
            ),
        )
        harness.syncDao.insertQueueIgnore(
            SyncQueueEntity(
                userId = userA.userId,
                problemId = p5Id,
                operationType = "UPSERT",
                dirtyFields = "STATUS",
                localUpdatedAt = nowMillis - 1_000L,
                syncStatus = SyncQueueStatus.PENDING.storageValue,
                createdAt = nowMillis - 1_000L,
                updatedAt = nowMillis - 1_000L,
            ),
        )

        val prepared = harness.engine.prepareBackupExport(userA.userId, includeDateOfBirth = false).getOrThrow()

        assertEquals(BackupSyncSnapshotState.LOCAL_PENDING, prepared.syncSnapshotState)
        assertEquals(1, prepared.pendingLocalChangesCount)
        assertNotNull(prepared.syncWarningMessage)
        assertEquals(1, harness.syncDao.getPendingCountForUser(userA.userId))
    }

    @Test
    fun `ProfileViewModel reports file-writing failure accurately without claiming backup succeeded`() = runTest {
        val activeProfile = UserProfile(
            userId = userA.userId,
            name = userA.fullName,
            username = userA.username,
            dateOfBirthIso = userA.dateOfBirth,
            createdAtMillis = userA.createdAt,
            email = userA.email,
            supabaseUserId = userA.supabaseUserId,
        )
        val viewModel = ProfileViewModel(
            userRepository = SingleUserRepoFake(activeProfile),
            preferencesRepository = InMemoryPrefsRepoFake(),
            backupRepository = NoOpBackupRepoFake(),
        )
        val collector = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val prepared = PreparedBackupExport(
            suggestedFileName = "DSA_Tracker_Backup_2025-10-09.json",
            jsonContent = "{}",
            recordCount = 3,
            syncSnapshotState = BackupSyncSnapshotState.CLOUD_CONFIRMED,
            pendingLocalChangesCount = 0,
            includesDateOfBirth = false,
            syncAttemptedBeforeExport = true,
            syncSucceededBeforeExport = true,
            syncWarningMessage = null,
        )

        viewModel.onBackupWriteStarted()
        viewModel.onBackupWriteCompleted(
            prepared = prepared,
            writeResult = Result.failure(IOException("Storage full while writing backup file.")),
        )
        advanceUntilIdle()

        val banner = viewModel.uiState.value.backupStatusBanner
        assertNotNull(banner)
        assertTrue(banner!!.isError)
        assertTrue(banner.message.contains("Storage full"))
        assertFalse(viewModel.uiState.value.isWritingBackupFile)
        assertNull(viewModel.uiState.value.pendingBackupExport)

        collector.cancel()
    }

    // =========================================================================
    // 2. RESTORE VALIDATION TESTS (ALL 12 CHECKS)
    // =========================================================================

    @Test
    fun `validation rejects invalid JSON syntax unsupported versions wrong app ID missing sections and unavailable roadmap`() = runTest {
        val harness = createHarness(users = listOf(userA), authUid = userA.supabaseUserId)

        // 1. Invalid JSON syntax
        val badSyntax = harness.engine.validateBackupJson(userA.userId, "{ not valid json")
        assertTrue(badSyntax is BackupValidationResult.Invalid)

        // 2. Empty file
        val emptyFile = harness.engine.validateBackupJson(userA.userId, "   ")
        assertTrue(emptyFile is BackupValidationResult.Invalid)

        // 3. Unsupported backup format version
        val validJson = harness.engine.prepareBackupExport(userA.userId, false).getOrThrow().jsonContent
        val version2Json = validJson.replace("\"backup_format_version\": 1", "\"backup_format_version\": 2")
        val unsupportedVersion = harness.engine.validateBackupJson(userA.userId, version2Json)
        assertTrue(unsupportedVersion is BackupValidationResult.Invalid)
        assertTrue((unsupportedVersion as BackupValidationResult.Invalid).errorMessage.contains("Unsupported backup format version"))

        // 4. Wrong application identifier
        val wrongAppJson = validJson.replace("com.example.dsatracker", "com.other.app")
        val wrongApp = harness.engine.validateBackupJson(userA.userId, wrongAppJson)
        assertTrue(wrongApp is BackupValidationResult.Invalid)

        // 5. Missing progress array
        val missingProgress = BackupJsonCodecAndValidator.validateAndBuildPreview(
            rawJson = """{"metadata":{},"user":{"username":"aarav_dev"}}""",
            currentUser = userA,
            activeSupabaseAuthUid = userA.supabaseUserId,
            masterProblems = authenticMasterEntities,
            nowMillis = nowMillis,
        )
        assertTrue(missingProgress is BackupValidationResult.Invalid)

        // 6. Unavailable master roadmap
        val noRoadmap = BackupJsonCodecAndValidator.validateAndBuildPreview(
            rawJson = validJson,
            currentUser = userA,
            activeSupabaseAuthUid = userA.supabaseUserId,
            masterProblems = emptyList(),
            nowMillis = nowMillis,
        )
        assertTrue(noRoadmap is BackupValidationResult.Invalid)
        assertTrue((noRoadmap as BackupValidationResult.Invalid).errorMessage.contains("roadmap", ignoreCase = true))
    }

    @Test
    fun `validation catches duplicate problem IDs unknown problem IDs invalid status invalid revisit and corrupted timestamps`() {
        val validIso = SyncTimestampCodec.epochMillisToUtcIso(nowMillis - 10_000L)
        val rawJson = """
            {
              "metadata": {
                "backup_format_version": 1,
                "application_name": "DSA Tracker",
                "application_id": "com.example.dsatracker",
                "backup_created_at": "$validIso",
                "roadmap_version": 1,
                "database_schema_version": 7,
                "sync_snapshot_state": "CLOUD_CONFIRMED",
                "pending_local_changes_count": 0
              },
              "user": {
                "supabase_user_id": "${userA.supabaseUserId}",
                "username": "${userA.username}",
                "date_of_birth": null
              },
              "progress": [
                {
                  "problem_id": $p1Id,
                  "serial_no": 1,
                  "sub_serial_no": "1",
                  "status": "Done",
                  "notes": "Valid record",
                  "revisit": "No Revisit Required",
                  "created_at": "$validIso",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": $p1Id,
                  "serial_no": 1,
                  "sub_serial_no": "1",
                  "status": "Done",
                  "notes": "Duplicate ID",
                  "revisit": "Revisit",
                  "created_at": "$validIso",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": 999999999,
                  "serial_no": 999,
                  "sub_serial_no": "999",
                  "status": "Done",
                  "notes": "Unknown problem",
                  "revisit": "Revisit",
                  "created_at": "$validIso",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": $p2Id,
                  "serial_no": 2,
                  "sub_serial_no": "2",
                  "status": "Completed_Invalid",
                  "notes": "Bad status",
                  "revisit": "Revisit",
                  "created_at": "$validIso",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": $p3Id,
                  "serial_no": 3,
                  "sub_serial_no": "3",
                  "status": "Done",
                  "notes": "Bad revisit",
                  "revisit": "Maybe Later",
                  "created_at": "$validIso",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": $p4Id,
                  "serial_no": 4,
                  "sub_serial_no": "4",
                  "status": "Done",
                  "notes": "Corrupted timestamp (1970)",
                  "revisit": "Can Revisit",
                  "created_at": "1970-01-01T00:00:00.000Z",
                  "updated_at": "$validIso"
                },
                {
                  "problem_id": $p5Id,
                  "serial_no": 5,
                  "sub_serial_no": "5",
                  "status": "Done",
                  "notes": "Unparseable timestamp",
                  "revisit": "Can Revisit",
                  "created_at": "$validIso",
                  "updated_at": "not-a-timestamp"
                }
              ]
            }
        """.trimIndent()

        val result = BackupJsonCodecAndValidator.validateAndBuildPreview(
            rawJson = rawJson,
            currentUser = userA,
            activeSupabaseAuthUid = userA.supabaseUserId,
            masterProblems = authenticMasterEntities,
            nowMillis = nowMillis,
        )
        assertTrue(result is BackupValidationResult.Valid)
        val preview = (result as BackupValidationResult.Valid).preview

        assertEquals(AccountIdentityMatch.EXACT_CLOUD_MATCH, preview.accountIdentityMatch)
        assertTrue(preview.canProceedWithRestore)
        assertEquals(7, preview.totalProgressRecords)
        assertEquals(1, preview.matchedProblemCount)
        assertEquals(1, preview.unmatchedProblemCount)
        assertEquals(5, preview.invalidRecordCount)
        assertEquals(1, preview.duplicateProblemCount)
        assertEquals(p1Id, preview.validatedRecords.single().problemId)

        val issueTypes = preview.issues.map { it.type }.toSet()
        assertTrue(BackupIssueType.DUPLICATE_PROBLEM_ID in issueTypes)
        assertTrue(BackupIssueType.UNKNOWN_PROBLEM_ID in issueTypes)
        assertTrue(BackupIssueType.INVALID_STATUS in issueTypes)
        assertTrue(BackupIssueType.INVALID_REVISIT in issueTypes)
        assertTrue(BackupIssueType.CORRUPTED_TIMESTAMP in issueTypes)
    }

    @Test
    fun `backup from another account or expired cloud session is strictly blocked from restoring`() = runTest {
        val harnessA = createHarness(users = listOf(userA, userB), authUid = userA.supabaseUserId)
        harnessA.progressDao.upsertProgress(
            UserProgressEntity(
                userId = userA.userId,
                problemId = p1Id,
                status = ProblemStatus.DONE.storageValue,
                notes = "Aarav note",
                revisit = RevisitStatus.NO_REVISIT_REQUIRED.storageValue,
                updatedAt = nowMillis - 5_000L,
            ),
        )
        val aaravBackupJson = harnessA.engine.prepareBackupExport(userA.userId, false).getOrThrow().jsonContent

        // User B attempts to restore User A's backup -> BLOCKED
        harnessA.cloudGateway.activeAuthUid = userB.supabaseUserId
        val mismatchValidation = harnessA.engine.validateBackupJson(userB.userId, aaravBackupJson)
        assertTrue(mismatchValidation is BackupValidationResult.Valid)
        val mismatchPreview = (mismatchValidation as BackupValidationResult.Valid).preview
        assertEquals(AccountIdentityMatch.DIFFERENT_ACCOUNT_MISMATCH, mismatchPreview.accountIdentityMatch)
        assertFalse(mismatchPreview.canProceedWithRestore)

        val blockedOutcome = harnessA.engine.restoreFromPreview(
            localUserId = userB.userId,
            preview = mismatchPreview,
            mode = RestoreMode.MERGE,
        )
        assertTrue(blockedOutcome is BackupRestoreOutcome.Failure)
        assertNull(harnessA.progressDao.getProgressForUserAndProblem(userB.userId, p1Id))
        assertEquals(0, harnessA.cloudBackend.getRowCountForUser(userB.supabaseUserId!!))

        // Expired Supabase session for User A -> BLOCKED
        harnessA.cloudGateway.activeAuthUid = null
        val expiredValidation = harnessA.engine.validateBackupJson(userA.userId, aaravBackupJson)
        val expiredPreview = (expiredValidation as BackupValidationResult.Valid).preview
        assertEquals(AccountIdentityMatch.CLOUD_SESSION_EXPIRED, expiredPreview.accountIdentityMatch)
        assertFalse(expiredPreview.canProceedWithRestore)

        val expiredOutcome = harnessA.engine.restoreFromPreview(
            localUserId = userA.userId,
            preview = expiredPreview,
            mode = RestoreMode.REPLACE,
        )
        assertTrue(expiredOutcome is BackupRestoreOutcome.Failure)
    }

    // =========================================================================
    // 3. MERGE RESTORE TESTS
    // =========================================================================

    @Test
    fun `merge restore adds missing updates older preserves newer keeps notes losslessly preserves absent records and leaves profile intact`() = runTest {
        val harness = createHarness(users = listOf(userA), authUid = userA.supabaseUserId)

        // Prepare a backup with:
        // - Problem 1: missing locally -> should be ADDED
        // - Problem 2: backup is NEWER than existing -> should UPDATE status/revisit/notes
        // - Problem 3: backup is OLDER than existing, different notes -> should KEEP newer status/revisit & MERGE notes losslessly
        val backupT = nowMillis - 20_000L
        val rawBackup = buildValidBackupJson(
            user = userA,
            createdAtMillis = backupT,
            records = listOf(
                TestRecord(p1Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Two Sum hash map", backupT),
                TestRecord(p2Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Newer backup solution", nowMillis - 5_000L),
                TestRecord(p3Id, ProblemStatus.TRIED, RevisitStatus.REVISIT, "Older backup thought", nowMillis - 60_000L),
            ),
        )

        // Seed current cloud + local state BEFORE merge:
        // Problem 2 is older than backup
        harness.seedSyncedRow(userA, p2Id, ProblemStatus.TRIED, RevisitStatus.REVISIT, "Old draft", nowMillis - 40_000L)
        // Problem 3 is newer than backup with distinct notes
        harness.seedSyncedRow(userA, p3Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Latest solved approach", nowMillis - 10_000L)
        // Problem 4 is NOT in backup -> must remain completely preserved
        harness.seedSyncedRow(userA, p4Id, ProblemStatus.CODE_DONE, RevisitStatus.CAN_REVISIT, "Keep untouched", nowMillis - 15_000L)
        // Unrelated pending queue item for problem 4 should remain intact
        harness.syncDao.insertQueueIgnore(
            SyncQueueEntity(
                userId = userA.userId,
                problemId = p4Id,
                operationType = "UPSERT",
                dirtyFields = "NOTES",
                localUpdatedAt = nowMillis - 15_000L,
                syncStatus = SyncQueueStatus.PENDING.storageValue,
                createdAt = nowMillis - 15_000L,
                updatedAt = nowMillis - 15_000L,
            ),
        )

        val preview = (harness.engine.validateBackupJson(userA.userId, rawBackup) as BackupValidationResult.Valid).preview
        val outcome = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.MERGE)

        assertTrue(outcome is BackupRestoreOutcome.Success)
        val success = outcome as BackupRestoreOutcome.Success
        assertEquals(RestoreMode.MERGE, success.mode)
        assertTrue(success.cloudConfirmed)
        assertEquals(1, success.addedCount)
        assertEquals(2, success.updatedCount) // #2 updated + #3 merged notes losslessly

        // Verify Problem 1 added in both Supabase and Room
        assertEquals(ProblemStatus.DONE.storageValue, harness.progressDao.getProgressForUserAndProblem(userA.userId, p1Id)?.status)
        assertEquals(ProblemStatus.DONE.storageValue, harness.cloudBackend.getRow(userA.supabaseUserId!!, p1Id)?.status)

        // Verify Problem 2 updated to newer backup
        val p2Room = harness.progressDao.getProgressForUserAndProblem(userA.userId, p2Id)!!
        assertEquals(ProblemStatus.DONE.storageValue, p2Room.status)
        assertTrue(p2Room.notes.contains("Newer backup solution"))

        // Verify Problem 3 kept NEWER status (DONE) & did NOT discard either note!
        val p3Room = harness.progressDao.getProgressForUserAndProblem(userA.userId, p3Id)!!
        val p3Cloud = harness.cloudBackend.getRow(userA.supabaseUserId!!, p3Id)!!
        assertEquals(ProblemStatus.DONE.storageValue, p3Room.status)
        assertEquals(RevisitStatus.NO_REVISIT_REQUIRED.storageValue, p3Room.revisit)
        assertTrue(p3Room.notes.contains("Latest solved approach"))
        assertTrue(p3Room.notes.contains("Older backup thought"))
        assertEquals(p3Room.notes, p3Cloud.notes)

        // Verify Problem 4 (absent from backup) was preserved untouched along with its pending queue entry
        assertEquals(ProblemStatus.CODE_DONE.storageValue, harness.progressDao.getProgressForUserAndProblem(userA.userId, p4Id)?.status)
        assertEquals("Keep untouched", harness.cloudBackend.getRow(userA.supabaseUserId!!, p4Id)?.notes)
        assertNotNull(harness.syncDao.getQueueEntry(userA.userId, p4Id))

        // Verify user account was never duplicated or modified
        assertEquals(1, harness.userDao.getUserCount())
        assertEquals(userA.username, harness.userDao.getUserById(userA.userId)!!.username)
        assertEquals(userA.dateOfBirth, harness.userDao.getUserById(userA.userId)!!.dateOfBirth)
    }

    // =========================================================================
    // 4. REPLACE RESTORE TESTS
    // =========================================================================

    @Test
    fun `replace restore replaces only active user progress clears queue preserves 502 roadmap and preserves other users`() = runTest {
        val harness = createHarness(users = listOf(userA, userB), authUid = userA.supabaseUserId)

        // Seed User A with existing progress + pending queue
        harness.seedSyncedRow(userA, p10Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Old A #10", nowMillis - 30_000L)
        harness.seedSyncedRow(userA, p11Id, ProblemStatus.TRIED, RevisitStatus.REVISIT, "Old A #11", nowMillis - 25_000L)
        harness.syncDao.insertQueueIgnore(
            SyncQueueEntity(
                userId = userA.userId,
                problemId = p11Id,
                operationType = "UPSERT",
                dirtyFields = "STATUS",
                localUpdatedAt = nowMillis - 25_000L,
                syncStatus = SyncQueueStatus.PENDING.storageValue,
                createdAt = nowMillis - 25_000L,
                updatedAt = nowMillis - 25_000L,
            ),
        )

        // Seed User B with independent local + cloud progress
        harness.seedSyncedRow(userB, p10Id, ProblemStatus.DONE, RevisitStatus.CAN_REVISIT, "Meera #10 untouched", nowMillis - 20_000L)

        // Backup contains ONLY problem #1 and #2 for User A
        val backupJson = buildValidBackupJson(
            user = userA,
            createdAtMillis = nowMillis - 5_000L,
            records = listOf(
                TestRecord(p1Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Restored #1", nowMillis - 6_000L),
                TestRecord(p2Id, ProblemStatus.LOGIC_DONE, RevisitStatus.REVISIT, "Restored #2", nowMillis - 5_500L),
            ),
        )

        val preview = (harness.engine.validateBackupJson(userA.userId, backupJson) as BackupValidationResult.Valid).preview
        val outcome = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.REPLACE)

        assertTrue(outcome is BackupRestoreOutcome.Success)
        val success = outcome as BackupRestoreOutcome.Success
        assertEquals(RestoreMode.REPLACE, success.mode)
        assertEquals(2, success.appliedCount)
        assertTrue(success.cloudConfirmed)

        // User A cloud has ONLY #1 and #2 (old #10 and #11 removed)
        assertEquals(2, harness.cloudBackend.getRowCountForUser(userA.supabaseUserId!!))
        assertNotNull(harness.cloudBackend.getRow(userA.supabaseUserId!!, p1Id))
        assertNotNull(harness.cloudBackend.getRow(userA.supabaseUserId!!, p2Id))
        assertNull(harness.cloudBackend.getRow(userA.supabaseUserId!!, p10Id))
        assertNull(harness.cloudBackend.getRow(userA.supabaseUserId!!, p11Id))

        // User A Room non-default progress matches exactly #1 and #2
        val nonDefaultRoomA = harness.progressDao.getNonDefaultProgressForUser(
            userId = userA.userId,
            defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
            defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
        )
        assertEquals(setOf(p1Id, p2Id), nonDefaultRoomA.map { it.problemId }.toSet())

        // Sync queue for User A is completely cleared (restored rows are NOT re-uploaded as new edits)
        assertEquals(0, harness.syncDao.getPendingCountForUser(userA.userId))
        assertNotNull(harness.syncDao.getSyncStateForUser(userA.userId)?.lastSyncedAtMillis)

        // User B data in Room and Supabase is 100% untouched
        assertEquals("Meera #10 untouched", harness.progressDao.getProgressForUserAndProblem(userB.userId, p10Id)?.notes)
        assertEquals("Meera #10 untouched", harness.cloudBackend.getRow(userB.supabaseUserId!!, p10Id)?.notes)

        // 502 master roadmap is 100% untouched
        assertEquals(502, harness.masterProblemDao.getTotalProblemCount())
    }

    // =========================================================================
    // 5. NETWORK FAILURE & INTERRUPTED RESTORE RECOVERY TESTS
    // =========================================================================

    @Test
    fun `network failure during merge or replace leaves both Supabase and Room completely unmodified`() = runTest {
        val harness = createHarness(users = listOf(userA), authUid = userA.supabaseUserId)
        harness.seedSyncedRow(userA, p1Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Existing #1", nowMillis - 10_000L)

        val backupJson = buildValidBackupJson(
            user = userA,
            createdAtMillis = nowMillis - 2_000L,
            records = listOf(
                TestRecord(p2Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Backup #2", nowMillis - 2_000L),
            ),
        )
        val preview = (harness.engine.validateBackupJson(userA.userId, backupJson) as BackupValidationResult.Valid).preview

        harness.cloudGateway.simulatedNetworkError = AccountException.NetworkError("Offline")

        val replaceFail = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.REPLACE)
        assertTrue(replaceFail is BackupRestoreOutcome.Failure)
        assertEquals("Existing #1", harness.progressDao.getProgressForUserAndProblem(userA.userId, p1Id)?.notes)
        assertNull(harness.progressDao.getProgressForUserAndProblem(userA.userId, p2Id))
        assertEquals(1, harness.cloudBackend.getRowCountForUser(userA.supabaseUserId!!))

        val mergeFail = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.MERGE)
        assertTrue(mergeFail is BackupRestoreOutcome.Failure)
        assertNull(harness.progressDao.getProgressForUserAndProblem(userA.userId, p2Id))
    }

    @Test
    fun `interrupted local Room transaction after Supabase commit returns InterruptedAfterCloudCommit and recovers cleanly on retry`() = runTest {
        val flakyTx = FlakyTransactionRunner()
        val harness = createHarness(
            users = listOf(userA),
            authUid = userA.supabaseUserId,
            transactionRunner = flakyTx,
        )
        harness.seedSyncedRow(userA, p10Id, ProblemStatus.TRIED, RevisitStatus.REVISIT, "Before interrupt", nowMillis - 20_000L)

        val backupJson = buildValidBackupJson(
            user = userA,
            createdAtMillis = nowMillis - 2_000L,
            records = listOf(
                TestRecord(p1Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Committed to cloud", nowMillis - 2_000L),
            ),
        )
        val preview = (harness.engine.validateBackupJson(userA.userId, backupJson) as BackupValidationResult.Valid).preview

        // Cause the Room transaction to fail AFTER Supabase already committed Replace
        flakyTx.failNextTransaction = true
        val interrupted = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.REPLACE)

        assertTrue(interrupted is BackupRestoreOutcome.InterruptedAfterCloudCommit)
        // Supabase holds the new state, Room was not left half-written, and recovery error is persisted
        assertEquals(1, harness.cloudBackend.getRowCountForUser(userA.supabaseUserId!!))
        assertNotNull(harness.syncDao.getSyncStateForUser(userA.userId)?.lastSyncError)

        // Retrying Replace reconciles Room cleanly with Supabase and clears recovery error
        flakyTx.failNextTransaction = false
        val recovered = harness.engine.restoreFromPreview(userA.userId, preview, RestoreMode.REPLACE)
        assertTrue(recovered is BackupRestoreOutcome.Success)
        assertEquals("Committed to cloud", harness.progressDao.getProgressForUserAndProblem(userA.userId, p1Id)?.notes)
        assertNull(harness.syncDao.getSyncStateForUser(userA.userId)?.lastSyncError)
    }

    // =========================================================================
    // 6. SIMULATED DEVICE A -> DEVICE B BACKUP TRANSFER & ANALYTICS VERIFICATION
    // =========================================================================

    @Test
    fun `simulated device A export restored on fresh device B matches Supabase Room and Progress Dashboard analytics`() = runTest {
        val sharedSupabaseBackend = InMemorySupabaseCloudBackend(serverTimeMillis = nowMillis - 5_000L)

        // --- Device A ---
        val deviceA = createHarness(
            users = listOf(userA),
            authUid = userA.supabaseUserId,
            sharedBackend = sharedSupabaseBackend,
        )
        deviceA.seedSyncedRow(userA, p1Id, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED, "Two Sum O(n)", nowMillis - 10_000L)
        deviceA.seedSyncedRow(userA, p2Id, ProblemStatus.DONE, RevisitStatus.CAN_REVISIT, "Kadane algorithm", nowMillis - 9_000L)
        deviceA.seedSyncedRow(userA, p3Id, ProblemStatus.TRIED, RevisitStatus.REVISIT, "Retry DP transition", nowMillis - 8_000L)
        deviceA.seedSyncedRow(userA, p4Id, ProblemStatus.LOGIC_DONE, RevisitStatus.REVISIT, "Need clean code", nowMillis - 7_000L)
        deviceA.seedSyncedRow(userA, p5Id, ProblemStatus.CODE_DONE, RevisitStatus.CAN_REVISIT, "Edge case empty input", nowMillis - 6_000L)

        val exportedBackup = deviceA.engine.prepareBackupExport(userA.userId, includeDateOfBirth = false).getOrThrow()
        assertEquals(5, exportedBackup.recordCount)
        assertEquals(BackupSyncSnapshotState.CLOUD_CONFIRMED, exportedBackup.syncSnapshotState)

        val analyticsDeviceA = computeAnalytics(deviceA.progressDao, userA.userId)
        assertEquals(502, analyticsDeviceA.totalProblems)
        assertEquals(2, analyticsDeviceA.completedProblems)
        assertEquals(500, analyticsDeviceA.remainingProblems)
        assertEquals(2, analyticsDeviceA.revisitCount)

        // --- Fresh Device B (signed in to the same Supabase account, completely empty local Room progress) ---
        val deviceBUser = userA.copy(userId = 99L)
        val deviceB = createHarness(
            users = listOf(deviceBUser),
            authUid = deviceBUser.supabaseUserId,
            sharedBackend = sharedSupabaseBackend,
        )
        assertEquals(
            0,
            deviceB.progressDao.getNonDefaultProgressForUser(
                deviceBUser.userId,
                ProblemStatus.NOT_ATTEMPTED.storageValue,
                RevisitStatus.NOT_ATTEMPTED.storageValue,
            ).size,
        )

        // Validate and preview on Device B
        val validation = deviceB.engine.validateBackupJson(deviceBUser.userId, exportedBackup.jsonContent)
        assertTrue(validation is BackupValidationResult.Valid)
        val preview = (validation as BackupValidationResult.Valid).preview
        assertEquals(AccountIdentityMatch.EXACT_CLOUD_MATCH, preview.accountIdentityMatch)
        assertEquals(5, preview.matchedProblemCount)
        assertEquals(0, preview.unmatchedProblemCount)
        assertEquals(0, preview.invalidRecordCount)

        // Restore using Replace on Device B
        val restoreOutcome = deviceB.engine.restoreFromPreview(deviceBUser.userId, preview, RestoreMode.REPLACE)
        assertTrue(restoreOutcome is BackupRestoreOutcome.Success)
        assertEquals(0, deviceB.syncDao.getPendingCountForUser(deviceBUser.userId))

        // Verify Room, Supabase, and Dashboard Analytics match Device A identically
        val analyticsDeviceB = computeAnalytics(deviceB.progressDao, deviceBUser.userId)
        assertEquals(analyticsDeviceA.totalProblems, analyticsDeviceB.totalProblems)
        assertEquals(analyticsDeviceA.completedProblems, analyticsDeviceB.completedProblems)
        assertEquals(analyticsDeviceA.remainingProblems, analyticsDeviceB.remainingProblems)
        assertEquals(analyticsDeviceA.completionPercentage, analyticsDeviceB.completionPercentage, 0.0001)
        assertEquals(analyticsDeviceA.revisitCount, analyticsDeviceB.revisitCount)
        assertEquals(
            analyticsDeviceA.statusDistribution.map { it.status to it.count },
            analyticsDeviceB.statusDistribution.map { it.status to it.count },
        )
        assertEquals(
            analyticsDeviceA.revisitDistribution.map { it.revisit to it.count },
            analyticsDeviceB.revisitDistribution.map { it.revisit to it.count },
        )
        assertEquals(5, sharedSupabaseBackend.getRowCountForUser(userA.supabaseUserId!!))
    }

    // =========================================================================
    // 7. SUPABASE ATOMIC RPC SQL MIGRATION VERIFICATION
    // =========================================================================

    @Test
    fun `supabase 005 backup restore RPC migration enforces SECURITY INVOKER and auth uid isolation`() {
        val candidates = listOf(
            File("supabase/migrations/005_backup_restore_rpc.sql"),
            File("../supabase/migrations/005_backup_restore_rpc.sql"),
        )
        val sqlFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected supabase/migrations/005_backup_restore_rpc.sql to exist", sqlFile)
        val sql = sqlFile!!.readText()

        assertTrue(sql.contains("replace_user_progress_from_backup"))
        assertTrue(sql.contains("SECURITY INVOKER"))
        assertFalse(sql.contains("SECURITY DEFINER"))
        assertTrue(sql.contains("auth.uid()"))
        assertTrue(sql.contains("DELETE FROM public.user_progress"))
        assertTrue(sql.contains("GRANT EXECUTE ON FUNCTION public.replace_user_progress_from_backup(JSONB) TO authenticated"))
    }

    // =========================================================================
    // TEST HARNESS & HELPERS
    // =========================================================================

    private data class TestRecord(
        val problemId: Long,
        val status: ProblemStatus,
        val revisit: RevisitStatus,
        val notes: String,
        val updatedAtMillis: Long,
    )

    private fun buildValidBackupJson(
        user: UserEntity,
        createdAtMillis: Long,
        records: List<TestRecord>,
    ): String {
        val masterById = authenticMasterEntities.associateBy { it.problemId }
        val items = records.map { r ->
            val master = masterById.getValue(r.problemId)
            val iso = SyncTimestampCodec.epochMillisToUtcIso(r.updatedAtMillis)
            BackupProgressItemDto(
                problemId = r.problemId,
                serialNo = master.serialNo,
                subSerialNo = master.subSerialNo,
                status = r.status.storageValue,
                notes = r.notes,
                revisit = r.revisit.storageValue,
                createdAt = iso,
                updatedAt = iso,
            )
        }
        return BackupJsonCodecAndValidator.encodeBackup(
            user = user,
            includeDateOfBirth = false,
            roadmapVersion = 1,
            databaseSchemaVersion = DsaTrackerDatabase.DATABASE_VERSION,
            syncSnapshotState = BackupSyncSnapshotState.CLOUD_CONFIRMED,
            pendingLocalChangesCount = 0,
            progressItems = items,
            createdAtMillis = createdAtMillis,
        )
    }

    private fun computeAnalytics(progressDao: InMemoryUserProgressDao, userId: Long) =
        ProgressAnalyticsCalculator.compute(
            masterProblems = authenticMasterDomain,
            userProgress = progressDao.getAllRowsForUser(userId).map {
                UserProgress(
                    progressId = it.progressId,
                    userId = it.userId,
                    problemId = it.problemId,
                    status = ProblemStatus.fromStorageValue(it.status),
                    notes = it.notes,
                    revisit = RevisitStatus.fromStorageValue(it.revisit),
                    updatedAtMillis = it.updatedAt,
                )
            },
            expectedUserId = userId,
        )

    private class Harness(
        val userDao: InMemoryUserDao,
        val masterProblemDao: InMemoryMasterProblemDao,
        val progressDao: InMemoryUserProgressDao,
        val syncDao: InMemorySyncDao,
        val cloudBackend: InMemorySupabaseCloudBackend,
        val cloudGateway: SimulatedCloudGateway,
        val engine: BackupRestoreEngine,
    ) {
        suspend fun seedSyncedRow(
            user: UserEntity,
            problemId: Long,
            status: ProblemStatus,
            revisit: RevisitStatus,
            notes: String,
            millis: Long,
        ) {
            progressDao.upsertProgress(
                UserProgressEntity(
                    userId = user.userId,
                    problemId = problemId,
                    status = status.storageValue,
                    notes = notes,
                    revisit = revisit.storageValue,
                    updatedAt = millis,
                ),
            )
            user.supabaseUserId?.let { uid ->
                cloudBackend.directRemoteWrite(
                    supabaseUserId = uid,
                    problemId = problemId,
                    status = status.storageValue,
                    notes = notes,
                    revisit = revisit.storageValue,
                    createdMillis = millis,
                    updatedMillis = millis,
                )
            }
        }
    }

    private fun createHarness(
        users: List<UserEntity>,
        authUid: String?,
        sharedBackend: InMemorySupabaseCloudBackend = InMemorySupabaseCloudBackend(nowMillis),
        transactionRunner: SyncTransactionRunner = SyncTransactionRunner.Direct,
        syncBeforeExport: suspend () -> SyncRunResult = { SyncRunResult.Success(0, 0, 0) },
    ): Harness {
        val userDao = InMemoryUserDao(users)
        val masterDao = InMemoryMasterProblemDao(authenticMasterEntities)
        val progressDao = InMemoryUserProgressDao()
        val syncDao = InMemorySyncDao()
        val gateway = SimulatedCloudGateway(sharedBackend, authUid)
        val engine = BackupRestoreEngine(
            userDao = userDao,
            masterProblemDao = masterDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = gateway,
            transactionRunner = transactionRunner,
            roadmapVersionProvider = { 1 },
            syncBeforeExport = syncBeforeExport,
            clock = { nowMillis },
        )
        return Harness(userDao, masterDao, progressDao, syncDao, sharedBackend, gateway, engine)
    }

    private class FlakyTransactionRunner : SyncTransactionRunner {
        var failNextTransaction = false
        override suspend fun <T> runInTransaction(block: suspend () -> T): T {
            if (failNextTransaction) {
                throw IllegalStateException("Simulated SQLite disk I/O interruption")
            }
            return block()
        }
    }

    private class InMemorySupabaseCloudBackend(
        private var serverTimeMillis: Long,
    ) {
        private val rows = linkedMapOf<Pair<String, Long>, CloudProgressRecord>()

        fun directRemoteWrite(
            supabaseUserId: String,
            problemId: Long,
            status: String,
            notes: String,
            revisit: String,
            createdMillis: Long,
            updatedMillis: Long,
        ) {
            rows[supabaseUserId to problemId] = CloudProgressRecord(
                supabaseUserId = supabaseUserId,
                problemId = problemId,
                status = status,
                notes = notes,
                revisit = revisit,
                createdAtIso = SyncTimestampCodec.epochMillisToUtcIso(createdMillis),
                updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(updatedMillis),
                updatedAtMillis = updatedMillis,
            )
        }

        fun fetchForIds(authUid: String, problemIds: List<Long>): List<CloudProgressRecord> =
            problemIds.distinct().mapNotNull { rows[authUid to it] }

        fun upsertBatch(authUid: String, items: List<CloudProgressUploadItem>): List<CloudProgressRecord> =
            items.map { item ->
                serverTimeMillis += 1L
                val existing = rows[authUid to item.problemId]
                val nowIso = SyncTimestampCodec.epochMillisToUtcIso(serverTimeMillis)
                val stamped = CloudProgressRecord(
                    supabaseUserId = authUid,
                    problemId = item.problemId,
                    status = item.status,
                    notes = item.notes,
                    revisit = item.revisit,
                    createdAtIso = existing?.createdAtIso ?: nowIso,
                    updatedAtIso = nowIso,
                    updatedAtMillis = serverTimeMillis,
                )
                rows[authUid to item.problemId] = stamped
                stamped
            }

        fun replaceForUser(authUid: String, items: List<CloudProgressUploadItem>): List<CloudProgressRecord> {
            rows.keys.filter { it.first == authUid }.forEach { rows.remove(it) }
            return upsertBatch(authUid, items)
        }

        fun fetchPage(authUid: String, updatedAfterIso: String?, offset: Long, limit: Int): List<CloudProgressRecord> {
            val watermark = SyncTimestampCodec.parseIsoToEpochMillis(updatedAfterIso)
            return rows.values
                .asSequence()
                .filter { it.supabaseUserId == authUid }
                .filter { watermark == null || it.updatedAtMillis >= watermark }
                .sortedWith(compareBy<CloudProgressRecord> { it.updatedAtMillis }.thenBy { it.problemId })
                .drop(offset.toInt())
                .take(limit)
                .toList()
        }

        fun getRow(authUid: String, problemId: Long): CloudProgressRecord? = rows[authUid to problemId]
        fun getRowCountForUser(authUid: String): Int = rows.values.count { it.supabaseUserId == authUid }
    }

    private class SimulatedCloudGateway(
        private val backend: InMemorySupabaseCloudBackend,
        initialAuthUid: String?,
    ) : CloudProgressGateway {
        override var isConfigured: Boolean = true
        var activeAuthUid: String? = initialAuthUid
        var simulatedNetworkError: Throwable? = null
        private val realtime = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

        override suspend fun getAuthenticatedSupabaseUserId(): String? = activeAuthUid

        override suspend fun fetchProgressForProblemIds(problemIds: List<Long>): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.fetchForIds(uid, problemIds))
        }

        override suspend fun upsertProgressBatch(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.upsertBatch(uid, items))
        }

        override suspend fun replaceProgressForAuthenticatedUser(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.replaceForUser(uid, items))
        }

        override suspend fun fetchUserProgressPage(updatedAfterIso: String?, offset: Long, limit: Int): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.fetchPage(uid, updatedAfterIso, offset, limit))
        }

        override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> = realtime
    }

    private class InMemoryMasterProblemDao(
        private val problems: List<MasterProblemEntity>,
    ) : MasterProblemDao {
        override fun observeTotalProblemCount(): Flow<Int> = flowOf(problems.size)
        override suspend fun getTotalProblemCount(): Int = problems.size
        override fun observeAllProblems(): Flow<List<MasterProblemEntity>> = flowOf(problems)
        override suspend fun getAllProblemsOnce(): List<MasterProblemEntity> = problems
        override suspend fun getProblemById(problemId: Long): MasterProblemEntity? = problems.firstOrNull { it.problemId == problemId }
        override fun observeProblemById(problemId: Long): Flow<MasterProblemEntity?> = flowOf(problems.firstOrNull { it.problemId == problemId })
        override fun observeDistinctTopics(): Flow<List<String>> = flowOf(problems.map { it.topic }.distinct())
        override fun observeProblemsByTopic(topic: String): Flow<List<MasterProblemEntity>> = flowOf(problems.filter { it.topic == topic })
        override fun observeProblemsByPhase(phase: String): Flow<List<MasterProblemEntity>> = flowOf(problems.filter { it.phase == phase })
        override fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblemEntity>> =
            flowOf(problems.filter { it.phase == phase && it.topic == topic })
        override fun searchProblems(escapedPattern: String): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override suspend fun insertMasterProblemsIgnoreConflicts(problems: List<MasterProblemEntity>): List<Long> = emptyList()
        override suspend fun updateMasterProblems(problems: List<MasterProblemEntity>) = Unit
    }

    private class InMemoryUserDao(initialUsers: List<UserEntity>) : UserDao {
        private val users = MutableStateFlow(initialUsers.associateBy { it.userId })
        override suspend fun insertUser(user: UserEntity): Long {
            val id = if (user.userId == 0L) (users.value.keys.maxOrNull() ?: 0L) + 1L else user.userId
            users.value = users.value + (id to user.copy(userId = id))
            return id
        }
        override fun observeUserById(userId: Long): Flow<UserEntity?> = users.map { it[userId] }
        override suspend fun getUserById(userId: Long): UserEntity? = users.value[userId]
        override suspend fun getLatestUser(): UserEntity? = users.value.values.maxByOrNull { it.createdAt }
        override suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity? =
            users.value.values.firstOrNull { it.username.equals(username, ignoreCase = true) }
        override suspend fun findUserByUsernameIgnoreCaseAndDob(username: String, dateOfBirth: String): UserEntity? =
            users.value.values.firstOrNull { it.username.equals(username, ignoreCase = true) && it.dateOfBirth == dateOfBirth }
        override suspend fun updateFullName(userId: Long, fullName: String): Int = 0
        override suspend fun updateUsername(userId: Long, username: String): Int = 0
        override suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int = 0
        override suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity? =
            users.value.values.firstOrNull { it.supabaseUserId == supabaseUserId }
        override suspend fun findUserByEmailIgnoreCase(email: String): UserEntity? =
            users.value.values.firstOrNull { it.email.equals(email, ignoreCase = true) }
        override suspend fun linkUserToSupabase(userId: Long, supabaseUserId: String, email: String): Int = 0
        override suspend fun updateCloudProfileFields(userId: Long, fullName: String, username: String, dateOfBirth: String, email: String?): Int = 0
        override fun observeAllUsers(): Flow<List<UserEntity>> = users.map { it.values.toList() }
        override suspend fun getUserCount(): Int = users.value.size
        override suspend fun getUnlinkedLocalUserCount(): Int = users.value.values.count { it.supabaseUserId.isNullOrBlank() }
        override suspend fun deleteUserById(userId: Long): Int {
            val existed = users.value.containsKey(userId)
            users.value = users.value - userId
            return if (existed) 1 else 0
        }
    }

    private class InMemoryUserProgressDao : UserProgressDao {
        private val rows = MutableStateFlow<Map<Pair<Long, Long>, UserProgressEntity>>(emptyMap())
        private var nextId = 1L

        fun getAllRowsForUser(userId: Long): List<UserProgressEntity> =
            rows.value.values.filter { it.userId == userId }

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>> =
            rows.map { m -> m.values.filter { it.userId == userId } }

        override fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?> =
            rows.map { it[userId to problemId] }

        override fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int> =
            rows.map { m -> m.values.count { it.userId == userId && it.status == solvedStatus } }

        override suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity? =
            rows.value[userId to problemId]

        override suspend fun getNonDefaultProgressForUser(
            userId: Long,
            defaultStatus: String,
            defaultRevisit: String,
        ): List<UserProgressEntity> = rows.value.values
            .filter {
                it.userId == userId &&
                    (it.status != defaultStatus || it.revisit != defaultRevisit || it.notes.trim().isNotEmpty())
            }
            .sortedBy { it.problemId }

        override suspend fun insertProgressIgnore(progress: UserProgressEntity): Long {
            val key = progress.userId to progress.problemId
            if (rows.value.containsKey(key)) return -1L
            val id = nextId++
            rows.value = rows.value + (key to progress.copy(progressId = id))
            return id
        }

        override suspend fun initializeDefaultProgressForUser(
            userId: Long,
            defaultStatus: String,
            defaultRevisit: String,
            updatedAt: Long,
        ) = Unit

        override suspend fun updateStatusOnly(userId: Long, problemId: Long, status: String, updatedAt: Long): Int = 0
        override suspend fun updateRevisitOnly(userId: Long, problemId: Long, revisit: String, updatedAt: Long): Int = 0
        override suspend fun updateNotesOnly(userId: Long, problemId: Long, notes: String, updatedAt: Long): Int = 0

        override suspend fun updateProgressFields(
            userId: Long,
            problemId: Long,
            status: String,
            notes: String,
            revisit: String,
            updatedAt: Long,
        ): Int {
            val existing = rows.value[userId to problemId] ?: return 0
            rows.value = rows.value + ((userId to problemId) to existing.copy(
                status = status,
                notes = notes,
                revisit = revisit,
                updatedAt = updatedAt,
            ))
            return 1
        }

        override suspend fun deleteAllProgressForUser(userId: Long): Int {
            val before = rows.value.size
            rows.value = rows.value.filterKeys { it.first != userId }
            return before - rows.value.size
        }
    }

    private class InMemorySyncDao : SyncDao {
        private val queue = MutableStateFlow<Map<Pair<Long, Long>, SyncQueueEntity>>(emptyMap())
        private val state = MutableStateFlow<Map<Long, UserSyncStateEntity>>(emptyMap())
        private var nextQueueId = 1L

        override suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity> =
            queue.value.values.filter { it.userId == userId }
        override suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity? = queue.value[userId to problemId]
        override suspend fun getEligibleQueueEntries(userId: Long, maxRetries: Int, nowMillis: Long, limit: Int): List<SyncQueueEntity> = emptyList()
        override fun observePendingCountForUser(userId: Long): Flow<Int> = queue.map { m -> m.values.count { it.userId == userId } }
        override suspend fun getPendingCountForUser(userId: Long): Int = queue.value.values.count { it.userId == userId }
        override fun observeFailedCountForUser(userId: Long): Flow<Int> = flowOf(0)
        override suspend fun getFailedCountForUser(userId: Long): Int = 0
        override fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?> = flowOf(null)

        override suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long {
            val key = entry.userId to entry.problemId
            if (queue.value.containsKey(key)) return -1L
            val id = nextQueueId++
            queue.value = queue.value + (key to entry.copy(queueId = id))
            return id
        }

        override suspend fun resetQueueEntryForNewEdit(
            userId: Long,
            problemId: Long,
            operationType: String,
            dirtyFields: String,
            localUpdatedAt: Long,
            syncStatus: String,
            updatedAt: Long,
        ): Int = 0

        override suspend fun markEntriesStatus(userId: Long, problemIds: List<Long>, status: String, updatedAt: Long) = Unit
        override suspend fun recordEntryFailure(userId: Long, problemId: Long, nextRetryAt: Long, lastError: String?, updatedAt: Long) = Unit
        override suspend fun markAllUserEntriesAuthRequired(userId: Long, lastError: String, updatedAt: Long) = Unit
        override suspend fun resetRetryStateForUser(userId: Long, updatedAt: Long) = Unit
        override suspend fun deleteEntryIfUnchanged(userId: Long, problemId: Long, confirmedLocalUpdatedAt: Long): Int = 0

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

        override fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?> = state.map { it[userId] }
        override suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity? = state.value[userId]
        override suspend fun upsertSyncState(state: UserSyncStateEntity) {
            this.state.value = this.state.value + (state.userId to state)
        }
        override suspend fun deleteSyncStateForUser(userId: Long): Int {
            val existed = this.state.value.containsKey(userId)
            this.state.value = this.state.value - userId
            return if (existed) 1 else 0
        }
    }

    private class SingleUserRepoFake(user: UserProfile?) : UserRepository {
        private val flow = MutableStateFlow(user)
        override val isCloudConfigured: Boolean = true
        override fun observeActiveUser(): Flow<UserProfile?> = flow
        override suspend fun getActiveUserOnce(): UserProfile? = flow.value
        override suspend fun hasAnyLocalUsers(): Boolean = flow.value != null
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = false
        override suspend fun restoreCloudSessionIfAvailable() = Unit
        override suspend fun registerCloudUser(name: String, username: String, email: String, password: String, dateOfBirthIso: String): Result<CloudAuthOutcome> = Result.failure(UnsupportedOperationException())
        override suspend fun loginCloudUser(email: String, password: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String): Result<CloudAuthOutcome> = Result.failure(UnsupportedOperationException())
        override suspend fun changeCloudPasswordWithDob(userId: Long, confirmedDateOfBirthIso: String, newPassword: String): Result<Unit> = Result.failure(UnsupportedOperationException())
        override suspend fun createLocalUser(name: String, username: String, dateOfBirthIso: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun loginLocalUser(username: String, password: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun signOutLocalUser() { flow.value = null }
        override suspend fun updateName(userId: Long, newName: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String): Result<Unit> = Result.failure(UnsupportedOperationException())
        override fun observeAllUsers(): Flow<List<UserProfile>> = flowOf(listOfNotNull(flow.value))
    }

    private class InMemoryPrefsRepoFake : PreferencesRepository {
        override val themePreference: Flow<ThemePreference> = flowOf(ThemePreference.SYSTEM)
        override val seededRoadmapVersion: Flow<Int> = flowOf(1)
        override suspend fun updateThemePreference(preference: ThemePreference) = Unit
    }

    private class NoOpBackupRepoFake : BackupRepository {
        override suspend fun prepareBackupExport(includeDateOfBirth: Boolean): Result<PreparedBackupExport> =
            Result.failure(UnsupportedOperationException())
        override suspend fun validateBackupJson(rawJson: String): BackupValidationResult =
            BackupValidationResult.Invalid("Not used")
        override suspend fun restoreFromPreview(preview: BackupRestorePreview, mode: RestoreMode): BackupRestoreOutcome =
            BackupRestoreOutcome.Failure("Not used")
    }

    private fun loadBundledMasterEntities(): List<MasterProblemEntity> {
        val candidates = listOf(
            File("app/src/main/assets/dsa_roadmap.json"),
            File("src/main/assets/dsa_roadmap.json"),
        )
        val assetFile = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate bundled dsa_roadmap.json asset")
        val root = Json.parseToJsonElement(assetFile.readText()).jsonObject
        val array = root["problems"] as JsonArray
        return array.mapIndexed { idx, element ->
            val obj = element as JsonObject
            val urlElement = obj["problemUrl"]
            val url = if (urlElement == null || urlElement is JsonNull) null else urlElement.jsonPrimitive.content
            MasterProblemEntity(
                problemId = obj["problemId"]!!.jsonPrimitive.content.toLong(),
                serialNo = obj["serialNo"]!!.jsonPrimitive.content.toInt(),
                subSerialNo = obj["subSerialNo"]!!.jsonPrimitive.content,
                phase = obj["phase"]!!.jsonPrimitive.content,
                topic = obj["topic"]!!.jsonPrimitive.content,
                subtopic = obj["subtopic"]!!.jsonPrimitive.content,
                problemName = obj["problemName"]!!.jsonPrimitive.content,
                problemUrl = url,
                platform = obj["platform"]!!.jsonPrimitive.content,
                difficulty = obj["difficulty"]!!.jsonPrimitive.content,
                orderIndex = obj["orderIndex"]?.jsonPrimitive?.content?.toInt() ?: (idx + 1),
            )
        }
    }

    private fun MasterProblemEntity.toDomain() = MasterProblem(
        problemId = problemId,
        serialNo = serialNo,
        subSerialNo = subSerialNo,
        phase = phase,
        topic = topic,
        subtopic = subtopic,
        problemName = problemName,
        problemUrl = problemUrl,
        platform = platform,
        difficulty = difficulty,
        orderIndex = orderIndex,
    )
}
