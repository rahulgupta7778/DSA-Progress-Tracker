package com.example.dsatracker

import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.SupabaseErrorMapper
import com.example.dsatracker.data.repository.SyncRepositoryImpl
import com.example.dsatracker.data.sync.ConnectivityObserver
import com.example.dsatracker.data.sync.ProfileSyncDelegate
import com.example.dsatracker.data.sync.ProfileSyncOutcome
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.data.sync.SyncWorkScheduler
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AllowlistAccessControlTest {

    @Test
    fun `migration 008 enforces server-side allowlist trigger, cascade delete, strict search_path, and RLS without dummy emails`() {
        val projectRoot = locateProjectRoot()
        val sql = File(projectRoot, "supabase/migrations/008_email_allowlist_access_control.sql").readText()
        val nonCommentSql = sql.lineSequence()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")

        assertTrue(nonCommentSql.contains("CREATE TABLE IF NOT EXISTS public.allowed_emails"))
        assertTrue(nonCommentSql.contains("ALTER TABLE public.allowed_emails ENABLE ROW LEVEL SECURITY"))
        assertTrue(nonCommentSql.contains("ALTER TABLE public.allowed_emails FORCE ROW LEVEL SECURITY"))
        assertTrue(nonCommentSql.contains("REVOKE ALL ON TABLE public.allowed_emails FROM PUBLIC, anon, authenticated"))
        assertTrue(nonCommentSql.contains("CREATE OR REPLACE FUNCTION public.is_current_user_allowed()"))
        assertTrue(nonCommentSql.contains("CREATE OR REPLACE FUNCTION public.check_registration_email_allowed("))
        assertTrue(nonCommentSql.contains("CREATE OR REPLACE FUNCTION public.enforce_allowed_email_on_signup()"))
        assertTrue(nonCommentSql.contains("CREATE OR REPLACE FUNCTION public.cascade_delete_removed_allowed_user()"))
        assertTrue(nonCommentSql.contains("SET search_path = public, auth"))
        assertTrue(nonCommentSql.contains("ERRCODE = '42501'"))
        assertTrue(nonCommentSql.contains("EMAIL_NOT_AUTHORIZED"))
        assertTrue(nonCommentSql.contains("DELETE FROM auth.users"))
        assertTrue(nonCommentSql.contains("ON auth.users"))
        assertTrue(nonCommentSql.contains("ON public.allowed_emails"))
        assertTrue(nonCommentSql.contains("public.is_current_user_allowed()"))
        assertTrue(nonCommentSql.contains("DROP POLICY IF EXISTS profiles_select_own ON public.profiles"))
        assertTrue(nonCommentSql.contains("DROP POLICY IF EXISTS user_progress_select_own ON public.user_progress"))
        assertTrue(nonCommentSql.contains("DROP POLICY IF EXISTS master_problems_select_read_only ON public.master_problems"))

        // Zero dummy emails hardcoded in SQL
        assertFalse("Migration must not insert dummy emails", nonCommentSql.contains("@example.com"))
        assertFalse("Migration must not insert test emails", nonCommentSql.contains("@test.com"))
    }

    @Test
    fun `supabase error mapper maps allowlist rejection and deleted user revocation accurately`() {
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("EMAIL_NOT_AUTHORIZED: Email is not allowed"))
                is AccountException.EmailNotAuthorized,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("Database error saving new user"))
                is AccountException.EmailNotAuthorized,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("User from sub claim in JWT does not exist"))
                is AccountException.AccessRevoked,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("user_not_found"))
                is AccountException.AccessRevoked,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("user_banned"))
                is AccountException.AccessRevoked,
        )
    }

    @Test
    fun `sync repository immediately triggers revokeAndPurgeLocalUser when profile or progress detects revocation`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val user = UserEntity(
            userId = 7L,
            fullName = "Revoked Member",
            username = "revoked_member",
            dateOfBirth = "2001-03-15",
            passwordHash = "",
            passwordSalt = "",
            createdAt = 1_700_000_000_000L,
            supabaseUserId = "uuid-revoked-7",
            email = "revoked@domain.org",
        )
        val userDao = SingleUserDao(user)
        val progressDao = EmptyProgressDao()
        val syncDao = MinimalSyncDao()
        val cloudGateway = RevokingCloudGateway(activeUid = "uuid-revoked-7")
        val profileDelegate = object : ProfileSyncDelegate {
            override suspend fun syncProfileForUser(localUserId: Long): ProfileSyncOutcome =
                ProfileSyncOutcome.AccessRevoked("Your access has been revoked by the administrator.")
        }

        val engine = ProgressSyncEngine(
            userDao = userDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = cloudGateway,
            transactionRunner = object : SyncTransactionRunner {
                override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
            },
            profileSyncDelegate = profileDelegate,
        )

        val userProfile = UserProfile(
            userId = 7L,
            name = "Revoked Member",
            username = "revoked_member",
            dateOfBirthIso = "2001-03-15",
            createdAtMillis = 1_700_000_000_000L,
            email = "revoked@domain.org",
            supabaseUserId = "uuid-revoked-7",
        )
        val recordingUserRepo = RecordingRevokeUserRepository(userProfile)
        val connectivity = object : ConnectivityObserver {
            override val isOnline: StateFlow<Boolean> = MutableStateFlow(true)
        }
        val scheduler = object : SyncWorkScheduler {
            override fun enqueueOneTimeSync() = Unit
            override fun schedulePeriodicSync() = Unit
            override fun cancelScheduledSync() = Unit
        }

        val syncRepository = SyncRepositoryImpl(
            userRepository = recordingUserRepo,
            syncDao = syncDao,
            syncEngine = engine,
            cloudGateway = cloudGateway,
            connectivityObserver = connectivity,
            workScheduler = scheduler,
            ioDispatcher = dispatcher,
            autoStartObservers = false,
        )

        val result = syncRepository.syncNow(
            trigger = SyncTrigger.MANUAL,
            forceRetry = true,
            fullPull = false,
        )

        assertTrue(result is SyncRunResult.AccessRevoked)
        assertEquals(7L, recordingUserRepo.revokedUserId)
        assertTrue(recordingUserRepo.revokedReason.orEmpty().contains("revoked", ignoreCase = true))
        assertNull(recordingUserRepo.getActiveUserOnce())
    }

    private fun locateProjectRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            val candidate = dir
            if (candidate != null && File(candidate, "supabase/migrations/008_email_allowlist_access_control.sql").exists()) {
                return candidate
            }
            dir = candidate?.parentFile
        }
        return File(".")
    }

    private class RecordingRevokeUserRepository(initialUser: UserProfile) : UserRepository {
        private val activeUser = MutableStateFlow<UserProfile?>(initialUser)
        private val notice = MutableStateFlow<String?>(null)
        var revokedUserId: Long? = null
        var revokedReason: String? = null

        override val isCloudConfigured: Boolean = true
        override val accessRevokedNotice: Flow<String?> = notice
        override fun observeActiveUser(): Flow<UserProfile?> = activeUser
        override suspend fun getActiveUserOnce(): UserProfile? = activeUser.value
        override suspend fun hasAnyLocalUsers(): Boolean = activeUser.value != null
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = false
        override suspend fun restoreCloudSessionIfAvailable() = Unit
        override suspend fun revokeAndPurgeLocalUser(userId: Long, reason: String) {
            revokedUserId = userId
            revokedReason = reason
            activeUser.value = null
            notice.value = reason
        }
        override suspend fun registerCloudUser(name: String, username: String, email: String, password: String, dateOfBirthIso: String) =
            Result.failure<CloudAuthOutcome>(UnsupportedOperationException())
        override suspend fun loginCloudUser(email: String, password: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String) =
            Result.failure<CloudAuthOutcome>(UnsupportedOperationException())
        override suspend fun changeCloudPasswordWithDob(userId: Long, confirmedDateOfBirthIso: String, newPassword: String) =
            Result.failure<Unit>(UnsupportedOperationException())
        override suspend fun createLocalUser(name: String, username: String, dateOfBirthIso: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun loginLocalUser(username: String, password: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun signOutLocalUser() { activeUser.value = null }
        override suspend fun updateName(userId: Long, newName: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun updateUsername(userId: Long, newUsername: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String) =
            Result.failure<Unit>(UnsupportedOperationException())
        override fun observeAllUsers(): Flow<List<UserProfile>> = flowOf(listOfNotNull(activeUser.value))
    }

    private class RevokingCloudGateway(private val activeUid: String) : CloudProgressGateway {
        override val isConfigured: Boolean = true
        override suspend fun getAuthenticatedSupabaseUserId(): String? = activeUid
        override suspend fun fetchProgressForProblemIds(problemIds: List<Long>): Result<List<CloudProgressRecord>> =
            Result.failure(AccountException.AccessRevoked())
        override suspend fun upsertProgressBatch(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> =
            Result.failure(AccountException.AccessRevoked())
        override suspend fun replaceProgressForAuthenticatedUser(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> =
            Result.failure(AccountException.AccessRevoked())
        override suspend fun fetchUserProgressPage(
            updatedAfterIso: String?,
            offset: Long,
            limit: Int,
        ): Result<List<CloudProgressRecord>> = Result.failure(AccountException.AccessRevoked())
        override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> = flowOf()
    }

    private class SingleUserDao(initial: UserEntity) : UserDao {
        private val map = MutableStateFlow(mapOf(initial.userId to initial))
        override suspend fun insertUser(user: UserEntity): Long = user.userId
        override fun observeUserById(userId: Long): Flow<UserEntity?> = map.map { it[userId] }
        override suspend fun getUserById(userId: Long): UserEntity? = map.value[userId]
        override suspend fun getLatestUser(): UserEntity? = map.value.values.firstOrNull()
        override suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity? = null
        override suspend fun findUserByUsernameIgnoreCaseAndDob(username: String, dateOfBirth: String): UserEntity? = null
        override suspend fun updateFullName(userId: Long, fullName: String): Int = 0
        override suspend fun updateUsername(userId: Long, username: String): Int = 0
        override suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int = 0
        override suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity? =
            map.value.values.firstOrNull { it.supabaseUserId == supabaseUserId }
        override suspend fun findUserByEmailIgnoreCase(email: String): UserEntity? = null
        override suspend fun linkUserToSupabase(userId: Long, supabaseUserId: String, email: String): Int = 0
        override suspend fun updateCloudProfileFields(userId: Long, fullName: String, username: String, dateOfBirth: String, email: String?): Int = 0
        override fun observeAllUsers(): Flow<List<UserEntity>> = map.map { it.values.toList() }
        override suspend fun getUserCount(): Int = map.value.size
        override suspend fun getUnlinkedLocalUserCount(): Int = 0
        override suspend fun deleteUserById(userId: Long): Int {
            val existed = map.value.containsKey(userId)
            map.value = map.value - userId
            return if (existed) 1 else 0
        }
    }

    private class EmptyProgressDao : UserProgressDao {
        override fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>> = flowOf(emptyList())
        override fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?> = flowOf(null)
        override fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int> = flowOf(0)
        override suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity? = null
        override suspend fun getNonDefaultProgressForUser(userId: Long, defaultStatus: String, defaultRevisit: String): List<UserProgressEntity> = emptyList()
        override suspend fun insertProgressIgnore(progress: UserProgressEntity): Long = 1L
        override suspend fun initializeDefaultProgressForUser(userId: Long, defaultStatus: String, defaultRevisit: String, updatedAt: Long) = Unit
        override suspend fun updateStatusOnly(userId: Long, problemId: Long, status: String, updatedAt: Long): Int = 0
        override suspend fun updateRevisitOnly(userId: Long, problemId: Long, revisit: String, updatedAt: Long): Int = 0
        override suspend fun updateNotesOnly(userId: Long, problemId: Long, notes: String, updatedAt: Long): Int = 0
        override suspend fun updateProgressFields(userId: Long, problemId: Long, status: String, notes: String, revisit: String, updatedAt: Long): Int = 0
        override suspend fun deleteAllProgressForUser(userId: Long): Int = 0
    }

    private class MinimalSyncDao : SyncDao {
        private val state = MutableStateFlow<Map<Long, UserSyncStateEntity>>(emptyMap())
        override suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity> = emptyList()
        override suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity? = null
        override suspend fun getEligibleQueueEntries(userId: Long, maxRetries: Int, nowMillis: Long, limit: Int): List<SyncQueueEntity> = emptyList()
        override fun observePendingCountForUser(userId: Long): Flow<Int> = flowOf(0)
        override suspend fun getPendingCountForUser(userId: Long): Int = 0
        override fun observeFailedCountForUser(userId: Long): Flow<Int> = flowOf(0)
        override suspend fun getFailedCountForUser(userId: Long): Int = 0
        override fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?> = flowOf(null)
        override suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long = 1L
        override suspend fun resetQueueEntryForNewEdit(userId: Long, problemId: Long, operationType: String, dirtyFields: String, localUpdatedAt: Long, syncStatus: String, updatedAt: Long): Int = 0
        override suspend fun markEntriesStatus(userId: Long, problemIds: List<Long>, status: String, updatedAt: Long) = Unit
        override suspend fun recordEntryFailure(userId: Long, problemId: Long, nextRetryAt: Long, lastError: String?, updatedAt: Long) = Unit
        override suspend fun markAllUserEntriesAuthRequired(userId: Long, lastError: String, updatedAt: Long) = Unit
        override suspend fun resetRetryStateForUser(userId: Long, updatedAt: Long) = Unit
        override suspend fun deleteEntryIfUnchanged(userId: Long, problemId: Long, confirmedLocalUpdatedAt: Long): Int = 0
        override suspend fun deleteAllQueueEntriesForUser(userId: Long): Int = 0
        override suspend fun deleteQueueEntriesForProblems(userId: Long, problemIds: List<Long>): Int = 0
        override fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?> = state.map { it[userId] }
        override suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity? = state.value[userId]
        override suspend fun upsertSyncState(state: UserSyncStateEntity) { this.state.value = this.state.value + (state.userId to state) }
        override suspend fun deleteSyncStateForUser(userId: Long): Int {
            val existed = state.value.containsKey(userId)
            state.value = state.value - userId
            return if (existed) 1 else 0
        }
    }
}
