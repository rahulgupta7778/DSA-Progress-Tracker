package com.example.dsatracker

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.SyncQueueEntity
import com.example.dsatracker.data.entities.SyncQueueStatus
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.data.remote.CloudProgressUploadItem
import com.example.dsatracker.data.remote.CloudSignUpResult
import com.example.dsatracker.data.remote.CloudUserRecord
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.data.remote.SyncTimestampCodec
import com.example.dsatracker.data.repository.SyncRepositoryImpl
import com.example.dsatracker.data.repository.UserRepositoryImpl
import com.example.dsatracker.data.sync.CloudProfileSyncDelegate
import com.example.dsatracker.data.sync.ConnectivityObserver
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.data.sync.SyncWorkScheduler
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CrossDeviceSyncTest {

    private val cloudUidA = "uuid-cross-device-user-a"
    private val cloudUidB = "uuid-cross-device-user-b"

    @Test
    fun `name username and progress updated on Device A sync instantly to Device B via Realtime event`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cloud = SharedSupabaseCluster()
        cloud.seedAccount(
            uid = cloudUidA,
            email = "aarav@example.com",
            fullName = "Aarav Sharma",
            username = "aarav_dev",
            dob = "2002-05-14",
            password = "Password123!",
        )

        val deviceA = createDevice(cloud, cloudUidA, dispatcher)
        val deviceB = createDevice(cloud, cloudUidA, dispatcher)
        deviceB.syncRepo.startObservers()
        advanceUntilIdle()

        // Device A updates full name & username -> pushes to Supabase & emits Realtime event
        val nameResult = deviceA.userRepo.updateName(deviceA.localUserId, "Aarav K. Sharma")
        assertTrue(nameResult.isSuccess)
        val usernameResult = deviceA.userRepo.updateUsername(deviceA.localUserId, "aarav_pro")
        assertTrue(usernameResult.isSuccess)

        // Device A also marks problem #101 Done and syncs
        deviceA.progressDao.upsertProgress(
            UserProgressEntity(
                userId = deviceA.localUserId,
                problemId = 101L,
                status = ProblemStatus.DONE.storageValue,
                notes = "Solved with sliding window",
                revisit = RevisitStatus.NO_REVISIT_REQUIRED.storageValue,
                updatedAt = 1_760_000_000_000L,
            ),
        )
        deviceA.syncDao.enqueueOrCoalesceProgressChange(
            userId = deviceA.localUserId,
            problemId = 101L,
            dirtyField = "STATUS,REVISIT,NOTES",
            localUpdatedAt = 1_760_000_000_000L,
            nowMillis = 1_760_000_000_000L,
        )
        val syncA = deviceA.syncRepo.syncNow()
        assertTrue(syncA is SyncRunResult.Success)

        // Allow Device B's Realtime observer (150ms debounce) to process incoming Supabase events
        advanceUntilIdle()

        val userOnB = deviceB.userDao.getUserById(deviceB.localUserId)!!
        assertEquals("Aarav K. Sharma", userOnB.fullName)
        assertEquals("aarav_pro", userOnB.username)
        assertEquals("aarav@example.com", userOnB.email)
        assertEquals("2002-05-14", userOnB.dateOfBirth)
        // Passwords MUST never be stored in Room for cloud accounts
        assertEquals("", userOnB.passwordHash)
        assertEquals("", userOnB.passwordSalt)

        val progressOnB = deviceB.progressDao.getProgressForUserAndProblem(deviceB.localUserId, 101L)
        assertNotNull(progressOnB)
        assertEquals(ProblemStatus.DONE.storageValue, progressOnB!!.status)
        assertEquals("Solved with sliding window", progressOnB.notes)

        deviceB.syncRepo.onUserSignedOut()
    }

    @Test
    fun `offline name and username edits on Device A persist in pending queue and sync to Device B once reconnected`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cloud = SharedSupabaseCluster()
        cloud.seedAccount(
            uid = cloudUidA,
            email = "aarav@example.com",
            fullName = "Initial Name",
            username = "initial_user",
            dob = "2002-05-14",
            password = "Password123!",
        )

        val deviceA = createDevice(cloud, cloudUidA, dispatcher)
        val deviceB = createDevice(cloud, cloudUidA, dispatcher)
        deviceA.syncRepo.startObservers()
        advanceUntilIdle()

        // Device A goes offline and edits both name and username
        deviceA.connectivity.setOnline(false)
        deviceA.authGateway.simulatedError = AccountException.NetworkError("Offline")

        val offlineName = deviceA.userRepo.updateName(deviceA.localUserId, "Offline Updated Name")
        val offlineUsername = deviceA.userRepo.updateUsername(deviceA.localUserId, "offline_renamed")
        assertTrue(offlineName.isSuccess)
        assertTrue(offlineUsername.isSuccess)
        advanceUntilIdle()

        // Pending profile sync is recorded cleanly in DataStore (no passwords stored)
        val pending = deviceA.prefs.pendingProfileSync.first()
        assertNotNull(pending)
        assertEquals("Offline Updated Name", pending!!.fullName)
        assertEquals("offline_renamed", pending.username)
        assertTrue(deviceA.workScheduler.oneTimeEnqueuedCount >= 1)

        // Device A regains internet -> connectivity observer automatically pushes pending profile edits!
        deviceA.authGateway.simulatedError = null
        deviceA.connectivity.setOnline(true)
        advanceUntilIdle()

        assertNull(deviceA.prefs.pendingProfileSync.first())

        // Device B foregrounds and immediately pulls the updated profile details
        deviceB.syncRepo.onAppForegrounded()
        advanceUntilIdle()

        val userOnB = deviceB.userDao.getUserById(deviceB.localUserId)!!
        assertEquals("Offline Updated Name", userOnB.fullName)
        assertEquals("offline_renamed", userOnB.username)

        deviceA.syncRepo.onUserSignedOut()
        deviceB.syncRepo.onAppBackgrounded()
    }

    @Test
    fun `password change on Device A updates Supabase Auth immediately and Device B detects revoked session cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cloud = SharedSupabaseCluster()
        cloud.seedAccount(
            uid = cloudUidA,
            email = "aarav@example.com",
            fullName = "Aarav Sharma",
            username = "aarav_dev",
            dob = "2002-05-14",
            password = "OldPassword123!",
        )

        val deviceA = createDevice(cloud, cloudUidA, dispatcher)
        val deviceB = createDevice(cloud, cloudUidA, dispatcher)

        // Device A changes password via verified DOB -> Supabase Auth updates credential globally
        // and revokes Device B's older session token
        val changeResult = deviceA.userRepo.changeCloudPasswordWithDob(
            userId = deviceA.localUserId,
            confirmedDateOfBirthIso = "2002-05-14",
            newPassword = "NewStrongPassword456!",
        )
        assertTrue(changeResult.isSuccess)
        assertEquals("NewStrongPassword456!", cloud.getAuthoritativePasswordForTest(cloudUidA))

        // Simulate Supabase invalidating Device B's previous session after password rotation
        deviceB.authGateway.sessionRevoked = true

        // Device B syncs (e.g. via Realtime profile touch or foreground resume) -> detects expired session immediately
        val syncB = deviceB.syncRepo.syncNow()
        assertTrue(syncB is SyncRunResult.AuthRequired)
        val syncStateB = deviceB.syncDao.getSyncStateForUser(deviceB.localUserId)
        assertNotNull(syncStateB)
        assertTrue(syncStateB!!.authExpired)

        // Verify password was NEVER persisted into Room on either device
        assertEquals("", deviceA.userDao.getUserById(deviceA.localUserId)!!.passwordHash)
        assertEquals("", deviceB.userDao.getUserById(deviceB.localUserId)!!.passwordHash)
    }

    @Test
    fun `strict multi-user isolation prevents User A profile or progress updates from leaking into User B`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cloud = SharedSupabaseCluster()
        cloud.seedAccount(cloudUidA, "a@example.com", "Alice", "alice_dsa", "2000-01-01", "PassA123!")
        cloud.seedAccount(cloudUidB, "b@example.com", "Bob", "bob_dsa", "2001-02-02", "PassB123!")

        val deviceA = createDevice(cloud, cloudUidA, dispatcher)
        val deviceB = createDevice(cloud, cloudUidB, dispatcher)

        deviceA.userRepo.updateName(deviceA.localUserId, "Alice Updated")
        deviceB.syncRepo.syncNow()

        assertEquals("Bob", deviceB.userDao.getUserById(deviceB.localUserId)!!.fullName)
        assertEquals("bob_dsa", deviceB.userDao.getUserById(deviceB.localUserId)!!.username)
    }

    @Test
    fun `supabase 006 cross-device realtime migration configures REPLICA IDENTITY FULL and realtime publication for profiles and user_progress`() {
        val candidates = listOf(
            File("supabase/migrations/006_cross_device_profile_sync.sql"),
            File("../supabase/migrations/006_cross_device_profile_sync.sql"),
        )
        val sqlFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Expected supabase/migrations/006_cross_device_profile_sync.sql", sqlFile)
        val sql = sqlFile!!.readText()

        assertTrue(sql.contains("ALTER TABLE public.profiles REPLICA IDENTITY FULL"))
        assertTrue(sql.contains("ALTER TABLE public.user_progress REPLICA IDENTITY FULL"))
        assertTrue(sql.contains("ALTER PUBLICATION supabase_realtime ADD TABLE public.profiles"))
        assertTrue(sql.contains("ALTER PUBLICATION supabase_realtime ADD TABLE public.user_progress"))
    }

    // =========================================================================
    // MULTI-DEVICE SIMULATION HARNESS
    // =========================================================================

    private class SimulatedDevice(
        val localUserId: Long,
        val userDao: TestUserDao,
        val progressDao: TestProgressDao,
        val syncDao: TestSyncDao,
        val prefs: AppPreferencesDataStore,
        val connectivity: MutableConnectivityObserver,
        val workScheduler: RecordingScheduler,
        val authGateway: SimulatedAuthGateway,
        val userRepo: UserRepositoryImpl,
        val syncRepo: SyncRepositoryImpl,
    )

    private suspend fun createDevice(
        cloud: SharedSupabaseCluster,
        cloudUid: String,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ): SimulatedDevice {
        val account = cloud.getAccount(cloudUid)
        val initialEntity = UserEntity(
            userId = 1L,
            fullName = account.fullName,
            username = account.username,
            dateOfBirth = account.dob,
            passwordHash = "",
            passwordSalt = "",
            supabaseUserId = cloudUid,
            email = account.email,
            createdAt = 1_700_000_000_000L,
        )
        val userDao = TestUserDao(listOf(initialEntity))
        val progressDao = TestProgressDao()
        val syncDao = TestSyncDao()
        val prefs = AppPreferencesDataStore(InMemoryPreferencesDataStore())
        prefs.setActiveUserId(1L)

        val connectivity = MutableConnectivityObserver(true)
        val scheduler = RecordingScheduler()
        val authGateway = SimulatedAuthGateway(cloud, cloudUid)
        val progressGateway = SimulatedProgressGateway(cloud, cloudUid)

        lateinit var syncRepo: SyncRepositoryImpl
        val userRepo = UserRepositoryImpl(
            userDao = userDao,
            preferencesDataStore = prefs,
            userProgressDao = progressDao,
            supabaseAuthGateway = authGateway,
            ioDispatcher = dispatcher,
            onLocalProfileUpdated = { uid -> syncRepo.onLocalProfileUpdated(uid) },
        )

        val profileDelegate = CloudProfileSyncDelegate(
            userDao = userDao,
            preferencesDataStore = prefs,
            supabaseAuthGateway = authGateway,
        )
        val engine = ProgressSyncEngine(
            userDao = userDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = progressGateway,
            transactionRunner = SyncTransactionRunner.Direct,
            profileSyncDelegate = profileDelegate,
        )
        syncRepo = SyncRepositoryImpl(
            userRepository = userRepo,
            syncDao = syncDao,
            syncEngine = engine,
            cloudGateway = progressGateway,
            connectivityObserver = connectivity,
            workScheduler = scheduler,
            ioDispatcher = dispatcher,
            localChangeDebounceMillis = 0L,
            realtimeDebounceMillis = 0L,
            foregroundPollIntervalMillis = 0L,
            autoStartObservers = false,
        )

        return SimulatedDevice(
            localUserId = 1L,
            userDao = userDao,
            progressDao = progressDao,
            syncDao = syncDao,
            prefs = prefs,
            connectivity = connectivity,
            workScheduler = scheduler,
            authGateway = authGateway,
            userRepo = userRepo,
            syncRepo = syncRepo,
        )
    }

    private data class CloudAccountState(
        val uid: String,
        var email: String,
        var fullName: String,
        var username: String,
        var dob: String,
        var password: String,
    )

    private class SharedSupabaseCluster {
        private val accounts = linkedMapOf<String, CloudAccountState>()
        private val progressRows = linkedMapOf<Pair<String, Long>, CloudProgressRecord>()
        private val realtimeStreams = linkedMapOf<String, MutableSharedFlow<Unit>>()
        private var serverTime = 1_760_000_000_000L

        fun seedAccount(uid: String, email: String, fullName: String, username: String, dob: String, password: String) {
            accounts[uid] = CloudAccountState(uid, email, fullName, username, dob, password)
        }

        fun getAccount(uid: String): CloudAccountState = accounts.getValue(uid)

        fun getAuthoritativePasswordForTest(uid: String): String = accounts.getValue(uid).password

        fun realtimeFor(uid: String): MutableSharedFlow<Unit> =
            realtimeStreams.getOrPut(uid) { MutableSharedFlow(extraBufferCapacity = 16) }

        fun updateFullName(uid: String, fullName: String) {
            accounts.getValue(uid).fullName = fullName
            realtimeFor(uid).tryEmit(Unit)
        }

        fun updateUsername(uid: String, username: String) {
            val conflict = accounts.values.any { it.uid != uid && it.username.equals(username, ignoreCase = true) }
            if (conflict) throw AccountException.DuplicateAccount()
            accounts.getValue(uid).username = username
            realtimeFor(uid).tryEmit(Unit)
        }

        fun changePassword(uid: String, dob: String, newPassword: String) {
            val acc = accounts.getValue(uid)
            if (acc.dob != dob) throw AccountException.DobVerificationFailed()
            acc.password = newPassword
            realtimeFor(uid).tryEmit(Unit)
        }

        fun upsertProgress(uid: String, items: List<CloudProgressUploadItem>): List<CloudProgressRecord> {
            val stamped = items.map { item ->
                serverTime += 10L
                val iso = SyncTimestampCodec.epochMillisToUtcIso(serverTime)
                val record = CloudProgressRecord(
                    supabaseUserId = uid,
                    problemId = item.problemId,
                    status = item.status,
                    notes = item.notes,
                    revisit = item.revisit,
                    updatedAtIso = iso,
                    updatedAtMillis = serverTime,
                    createdAtIso = iso,
                )
                progressRows[uid to item.problemId] = record
                record
            }
            realtimeFor(uid).tryEmit(Unit)
            return stamped
        }

        fun fetchForIds(uid: String, ids: List<Long>): List<CloudProgressRecord> =
            ids.mapNotNull { progressRows[uid to it] }

        fun fetchPage(uid: String, updatedAfterIso: String?, offset: Long, limit: Int): List<CloudProgressRecord> {
            val watermark = SyncTimestampCodec.parseIsoToEpochMillis(updatedAfterIso)
            return progressRows.values
                .asSequence()
                .filter { it.supabaseUserId == uid }
                .filter { watermark == null || it.updatedAtMillis >= watermark }
                .sortedWith(compareBy<CloudProgressRecord> { it.updatedAtMillis }.thenBy { it.problemId })
                .drop(offset.toInt())
                .take(limit)
                .toList()
        }
    }

    private class SimulatedAuthGateway(
        private val cloud: SharedSupabaseCluster,
        private val uid: String,
    ) : SupabaseAuthGateway {
        override val isConfigured: Boolean = true
        var simulatedError: Throwable? = null
        var sessionRevoked: Boolean = false

        override suspend fun signUpWithEmail(email: String, password: String, fullName: String, username: String, dateOfBirthIso: String): Result<CloudSignUpResult> =
            Result.failure(UnsupportedOperationException())

        override suspend fun signInWithEmail(email: String, password: String): Result<CloudUserRecord> =
            Result.failure(UnsupportedOperationException())

        override suspend fun restoreCurrentSession(): Result<CloudUserRecord?> =
            fetchLiveCloudProfile().map { it }

        override suspend fun signOut(): Result<Unit> = Result.success(Unit)

        override suspend fun updateProfileName(supabaseUserId: String, fullName: String): Result<Unit> {
            simulatedError?.let { return Result.failure(it) }
            if (sessionRevoked) return Result.failure(AccountException.UnauthenticatedCloudSession())
            return runCatching { cloud.updateFullName(supabaseUserId, fullName) }
        }

        override suspend fun updateProfileUsername(supabaseUserId: String, username: String): Result<Unit> {
            simulatedError?.let { return Result.failure(it) }
            if (sessionRevoked) return Result.failure(AccountException.UnauthenticatedCloudSession())
            return runCatching { cloud.updateUsername(supabaseUserId, username) }
        }

        override suspend fun fetchLiveCloudProfile(): Result<CloudUserRecord> {
            simulatedError?.let { return Result.failure(it) }
            if (sessionRevoked) return Result.failure(AccountException.UnauthenticatedCloudSession())
            val acc = cloud.getAccount(uid)
            return Result.success(
                CloudUserRecord(
                    supabaseUserId = acc.uid,
                    email = acc.email,
                    fullName = acc.fullName,
                    username = acc.username,
                    dateOfBirthIso = acc.dob,
                ),
            )
        }

        override suspend fun verifyDobAndChangePassword(confirmedDobIso: String, newPassword: String): Result<Unit> {
            simulatedError?.let { return Result.failure(it) }
            if (sessionRevoked) return Result.failure(AccountException.UnauthenticatedCloudSession())
            return runCatching { cloud.changePassword(uid, confirmedDobIso, newPassword) }
        }
    }

    private class SimulatedProgressGateway(
        private val cloud: SharedSupabaseCluster,
        private val uid: String,
    ) : CloudProgressGateway {
        override val isConfigured: Boolean = true

        override suspend fun getAuthenticatedSupabaseUserId(): String = uid
        override suspend fun fetchProgressForProblemIds(problemIds: List<Long>): Result<List<CloudProgressRecord>> =
            Result.success(cloud.fetchForIds(uid, problemIds))
        override suspend fun upsertProgressBatch(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> =
            Result.success(cloud.upsertProgress(uid, items))
        override suspend fun replaceProgressForAuthenticatedUser(items: List<CloudProgressUploadItem>): Result<List<CloudProgressRecord>> =
            Result.success(cloud.upsertProgress(uid, items))
        override suspend fun fetchUserProgressPage(updatedAfterIso: String?, offset: Long, limit: Int): Result<List<CloudProgressRecord>> =
            Result.success(cloud.fetchPage(uid, updatedAfterIso, offset, limit))
        override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> =
            cloud.realtimeFor(expectedSupabaseUserId)
    }

    private class MutableConnectivityObserver(initial: Boolean) : ConnectivityObserver {
        private val state = MutableStateFlow(initial)
        override val isOnline: StateFlow<Boolean> = state
        fun setOnline(online: Boolean) { state.value = online }
    }

    private class RecordingScheduler : SyncWorkScheduler {
        var oneTimeEnqueuedCount = 0
        override fun enqueueOneTimeSync() { oneTimeEnqueuedCount++ }
        override fun schedulePeriodicSync() = Unit
        override fun cancelScheduledSync() = Unit
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val flow = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(flow.value)
            flow.value = updated
            return updated
        }
    }

    private class TestUserDao(initial: List<UserEntity>) : UserDao {
        private val users = MutableStateFlow(initial.associateBy { it.userId })
        override suspend fun insertUser(user: UserEntity): Long = user.userId
        override fun observeUserById(userId: Long): Flow<UserEntity?> = users.map { it[userId] }
        override suspend fun getUserById(userId: Long): UserEntity? = users.value[userId]
        override suspend fun getLatestUser(): UserEntity? = users.value.values.firstOrNull()
        override suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity? =
            users.value.values.firstOrNull { it.username.equals(username, ignoreCase = true) }
        override suspend fun findUserByUsernameIgnoreCaseAndDob(username: String, dateOfBirth: String): UserEntity? = null
        override suspend fun updateFullName(userId: Long, fullName: String): Int {
            val u = users.value[userId] ?: return 0
            users.value = users.value + (userId to u.copy(fullName = fullName))
            return 1
        }
        override suspend fun updateUsername(userId: Long, username: String): Int {
            val u = users.value[userId] ?: return 0
            users.value = users.value + (userId to u.copy(username = username))
            return 1
        }
        override suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int = 0
        override suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity? =
            users.value.values.firstOrNull { it.supabaseUserId == supabaseUserId }
        override suspend fun findUserByEmailIgnoreCase(email: String): UserEntity? = null
        override suspend fun linkUserToSupabase(userId: Long, supabaseUserId: String, email: String): Int = 0
        override suspend fun updateCloudProfileFields(userId: Long, fullName: String, username: String, dateOfBirth: String, email: String?): Int {
            val u = users.value[userId] ?: return 0
            users.value = users.value + (userId to u.copy(fullName = fullName, username = username, dateOfBirth = dateOfBirth, email = email))
            return 1
        }
        override fun observeAllUsers(): Flow<List<UserEntity>> = users.map { it.values.toList() }
        override suspend fun getUserCount(): Int = users.value.size
        override suspend fun getUnlinkedLocalUserCount(): Int = 0
        override suspend fun deleteUserById(userId: Long): Int {
            val existed = users.value.containsKey(userId)
            users.value = users.value - userId
            return if (existed) 1 else 0
        }
    }

    private class TestProgressDao : UserProgressDao {
        private val rows = MutableStateFlow<Map<Pair<Long, Long>, UserProgressEntity>>(emptyMap())
        private var nextId = 1L
        override fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>> = rows.map { m -> m.values.filter { it.userId == userId } }
        override fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?> = rows.map { it[userId to problemId] }
        override fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int> = rows.map { m -> m.values.count { it.userId == userId && it.status == solvedStatus } }
        override suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity? = rows.value[userId to problemId]
        override suspend fun getNonDefaultProgressForUser(userId: Long, defaultStatus: String, defaultRevisit: String): List<UserProgressEntity> =
            rows.value.values.filter { it.userId == userId && (it.status != defaultStatus || it.revisit != defaultRevisit || it.notes.isNotBlank()) }
        override suspend fun insertProgressIgnore(progress: UserProgressEntity): Long {
            val key = progress.userId to progress.problemId
            if (rows.value.containsKey(key)) return -1L
            val id = nextId++
            rows.value = rows.value + (key to progress.copy(progressId = id))
            return id
        }
        override suspend fun initializeDefaultProgressForUser(userId: Long, defaultStatus: String, defaultRevisit: String, updatedAt: Long) = Unit
        override suspend fun updateStatusOnly(userId: Long, problemId: Long, status: String, updatedAt: Long): Int = 0
        override suspend fun updateRevisitOnly(userId: Long, problemId: Long, revisit: String, updatedAt: Long): Int = 0
        override suspend fun updateNotesOnly(userId: Long, problemId: Long, notes: String, updatedAt: Long): Int = 0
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

    private class TestSyncDao : SyncDao {
        private val queue = MutableStateFlow<Map<Pair<Long, Long>, SyncQueueEntity>>(emptyMap())
        private val state = MutableStateFlow<Map<Long, UserSyncStateEntity>>(emptyMap())
        private var nextId = 1L
        override suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity> = queue.value.values.filter { it.userId == userId }
        override suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity? = queue.value[userId to problemId]
        override suspend fun getEligibleQueueEntries(userId: Long, maxRetries: Int, nowMillis: Long, limit: Int): List<SyncQueueEntity> =
            queue.value.values.filter { it.userId == userId && it.retryCount < maxRetries && it.nextRetryAt <= nowMillis }.take(limit)
        override fun observePendingCountForUser(userId: Long): Flow<Int> = queue.map { m -> m.values.count { it.userId == userId } }
        override suspend fun getPendingCountForUser(userId: Long): Int = queue.value.values.count { it.userId == userId }
        override fun observeFailedCountForUser(userId: Long): Flow<Int> = queue.map { m -> m.values.count { it.userId == userId && it.syncStatus in setOf("FAILED", "AUTH_REQUIRED") } }
        override suspend fun getFailedCountForUser(userId: Long): Int = queue.value.values.count { it.userId == userId && it.syncStatus in setOf("FAILED", "AUTH_REQUIRED") }
        override fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?> = queue.map { m -> m.values.filter { it.userId == userId }.maxByOrNull { it.updatedAt } }
        override suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long {
            val key = entry.userId to entry.problemId
            if (queue.value.containsKey(key)) return -1L
            val id = nextId++
            queue.value = queue.value + (key to entry.copy(queueId = id))
            return id
        }
        override suspend fun resetQueueEntryForNewEdit(userId: Long, problemId: Long, operationType: String, dirtyFields: String, localUpdatedAt: Long, syncStatus: String, updatedAt: Long): Int {
            val e = queue.value[userId to problemId] ?: return 0
            queue.value = queue.value + ((userId to problemId) to e.copy(operationType = operationType, dirtyFields = dirtyFields, localUpdatedAt = localUpdatedAt, syncStatus = syncStatus, retryCount = 0, nextRetryAt = 0L, lastError = null, updatedAt = updatedAt))
            return 1
        }
        override suspend fun markEntriesStatus(userId: Long, problemIds: List<Long>, status: String, updatedAt: Long) {
            val m = queue.value.toMutableMap()
            problemIds.forEach { pid -> m[userId to pid]?.let { m[userId to pid] = it.copy(syncStatus = status, updatedAt = updatedAt) } }
            queue.value = m
        }
        override suspend fun recordEntryFailure(userId: Long, problemId: Long, nextRetryAt: Long, lastError: String?, updatedAt: Long) {
            val e = queue.value[userId to problemId] ?: return
            queue.value = queue.value + ((userId to problemId) to e.copy(syncStatus = SyncQueueStatus.FAILED.storageValue, retryCount = e.retryCount + 1, nextRetryAt = nextRetryAt, lastError = lastError, updatedAt = updatedAt))
        }
        override suspend fun markAllUserEntriesAuthRequired(userId: Long, lastError: String, updatedAt: Long) {
            val m = queue.value.toMutableMap()
            m.entries.filter { it.key.first == userId }.forEach { (k, v) -> m[k] = v.copy(syncStatus = SyncQueueStatus.AUTH_REQUIRED.storageValue, lastError = lastError, updatedAt = updatedAt) }
            queue.value = m
        }
        override suspend fun resetRetryStateForUser(userId: Long, updatedAt: Long) = Unit
        override suspend fun deleteEntryIfUnchanged(userId: Long, problemId: Long, confirmedLocalUpdatedAt: Long): Int {
            val e = queue.value[userId to problemId] ?: return 0
            if (e.localUpdatedAt > confirmedLocalUpdatedAt) return 0
            queue.value = queue.value - (userId to problemId)
            return 1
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
        override fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?> = state.map { it[userId] }
        override suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity? = state.value[userId]
        override suspend fun upsertSyncState(state: UserSyncStateEntity) { this.state.value = this.state.value + (state.userId to state) }
        override suspend fun deleteSyncStateForUser(userId: Long): Int {
            val existed = this.state.value.containsKey(userId)
            this.state.value = this.state.value - userId
            return if (existed) 1 else 0
        }
    }
}
