package com.example.dsatracker

import com.example.dsatracker.data.dao.MasterProblemDao
import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.MasterProblemEntity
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
import com.example.dsatracker.data.repository.ProgressRepositoryImpl
import com.example.dsatracker.data.repository.SyncRepositoryImpl
import com.example.dsatracker.data.repository.SyncStatusResolver
import com.example.dsatracker.data.sync.ConflictWinner
import com.example.dsatracker.data.sync.ConnectivityObserver
import com.example.dsatracker.data.sync.ProgressConflictResolver
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.data.sync.SyncWorkScheduler
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase 9 automated JVM verification suite covering:
 * - Unit tests: SyncTimestampCodec, SyncStatusResolver, ProgressConflictResolver, retry backoff
 * - Transactional outbox tests: offline Room writes, queue deduplication, race-condition guards
 * - Two-client multi-device simulation tests against a shared RLS-enforcing in-memory cloud backend
 * - Failure & security tests: pagination, bounded retries, expired sessions, logout/account isolation
 */
class Phase9SyncTest {

    // -------------------------------------------------------------------------
    // 1. Offline local persistence, transactional queueing & deduplication
    // -------------------------------------------------------------------------

    @Test
    fun offlineProgressMutationsPersistLocallyAndDeduplicateQueueEntry() = runBlocking {
        var now = 1_700_000_000_000L
        val progressDao = InMemoryUserProgressDao()
        val syncDao = InMemorySyncDao()
        val progressRepo = ProgressRepositoryImpl(
            masterProblemDao = EmptyMasterProblemDao(),
            userProgressDao = progressDao,
            clock = { now },
            syncDao = syncDao,
            transactionRunner = SyncTransactionRunner.Direct,
        )

        progressRepo.updateProblemStatus(userId = 1L, problemId = 42L, status = ProblemStatus.TRIED)
        now += 1_000L
        progressRepo.updateProblemRevisit(userId = 1L, problemId = 42L, revisit = RevisitStatus.REVISIT)
        now += 1_000L
        progressRepo.updateProblemNotes(userId = 1L, problemId = 42L, notes = "Use sliding window")
        now += 1_000L
        progressRepo.updateProblemStatus(userId = 1L, problemId = 42L, status = ProblemStatus.DONE)

        // Room immediately holds the latest values while completely offline
        val savedRow = progressDao.getProgressForUserAndProblem(userId = 1L, problemId = 42L)
        assertNotNull(savedRow)
        assertEquals(ProblemStatus.DONE.storageValue, savedRow!!.status)
        assertEquals(RevisitStatus.REVISIT.storageValue, savedRow.revisit)
        assertEquals("Use sliding window", savedRow.notes)

        // Only ONE deduplicated outbox entry exists with all touched fields accumulated
        val queue = syncDao.getQueueForUser(1L)
        assertEquals(1, queue.size)
        assertEquals(42L, queue.single().problemId)
        assertEquals(now, queue.single().localUpdatedAt)
        assertTrue(queue.single().dirtyFields.contains(SyncDirtyFields.STATUS))
        assertTrue(queue.single().dirtyFields.contains(SyncDirtyFields.REVISIT))
        assertTrue(queue.single().dirtyFields.contains(SyncDirtyFields.NOTES))
    }

    // -------------------------------------------------------------------------
    // 2. Upload synchronization, idempotency, untouched master rows & race guard
    // -------------------------------------------------------------------------

    @Test
    fun initialCloudSyncUploadsOnlyNonDefaultProgressRowsNeverUntouchedDefaults() = runBlocking {
        val cloudBackend = InMemorySupabaseCloudBackend()
        val device = SimulatedDeviceClient(
            cloudBackend = cloudBackend,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-alice"),
            initialTimeMillis = 1_700_000_010_000L,
        )

        // Initialize 502 default 'Not Attempted' rows locally (simulating freshly seeded roadmap)
        for (problemId in 1L..502L) {
            device.progressDao.upsertProgress(
                UserProgressEntity(
                    userId = 1L,
                    problemId = problemId,
                    status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    notes = "",
                    revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                    updatedAt = 1_700_000_010_000L,
                ),
            )
        }
        // User actually updates only 2 problems before linking/syncing
        device.progressRepo.updateProblemStatus(1L, 1L, ProblemStatus.DONE)
        device.progressRepo.updateProblemNotes(1L, 5L, "Check edge case n=0")

        val result = device.syncEngine.synchronizeUser(localUserId = 1L)
        assertTrue(result is SyncRunResult.Success)
        val success = result as SyncRunResult.Success
        assertEquals(2, success.uploadedCount)

        // Cloud stores strictly the 2 real progress rows, never 502 blank defaults
        assertEquals(2, cloudBackend.getRowCountForUser("uid-alice"))
        assertEquals(0, device.syncDao.getPendingCountForUser(1L))
    }

    @Test
    fun midUploadLocalEditIsPreservedByRaceGuardAndSyncedOnNextPass() = runBlocking {
        val cloudBackend = InMemorySupabaseCloudBackend()
        val device = SimulatedDeviceClient(
            cloudBackend = cloudBackend,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-alice"),
            initialTimeMillis = 1_700_000_100_000L,
        )

        device.progressRepo.updateProblemStatus(1L, 10L, ProblemStatus.CODE_DONE)

        // Simulate user editing the SAME problem to DONE while the first upload is in flight
        var injectedConcurrentEdit = false
        device.gateway.onBeforeUpsertHook = {
            if (!injectedConcurrentEdit) {
                injectedConcurrentEdit = true
                device.advanceClock(5_000L)
                device.progressRepo.updateProblemStatus(1L, 10L, ProblemStatus.DONE)
            }
        }

        // First sync uploads CODE_DONE, but race guard sees local_updated_at increased so it keeps DONE queued
        val firstRun = device.syncEngine.synchronizeUser(1L)
        assertTrue(firstRun is SyncRunResult.Success)
        assertEquals(
            ProblemStatus.DONE.storageValue,
            device.progressDao.getProgressForUserAndProblem(1L, 10L)?.status,
        )
        assertEquals(1, device.syncDao.getPendingCountForUser(1L))

        // Second sync uploads DONE and clears the queue
        device.advanceClock(5_000L)
        val secondRun = device.syncEngine.synchronizeUser(1L)
        assertTrue(secondRun is SyncRunResult.Success)
        assertEquals(0, device.syncDao.getPendingCountForUser(1L))
        assertEquals(
            ProblemStatus.DONE.storageValue,
            cloudBackend.getRow("uid-alice", 10L)?.status,
        )
    }

    // -------------------------------------------------------------------------
    // 3. Download synchronization & multi-page pagination (>200 rows)
    // -------------------------------------------------------------------------

    @Test
    fun downloadSynchronizationPaginatesAllRowsAndOverridesUntouchedLocalDefaults() = runBlocking {
        val cloudBackend = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_000_050_000L)
        // Seed 245 authentic cloud rows (exceeds DOWNLOAD_PAGE_SIZE = 200)
        for (problemId in 1L..245L) {
            cloudBackend.directRemoteWrite(
                supabaseUserId = "uid-alice",
                problemId = problemId,
                status = ProblemStatus.DONE.storageValue,
                notes = "Cloud note #$problemId",
                revisit = RevisitStatus.CAN_REVISIT.storageValue,
                serverMillis = 1_700_000_050_000L + problemId * 10L,
            )
        }

        // Fresh device initializes default 'Not Attempted' rows with a LATER local clock timestamp
        val freshDevice = SimulatedDeviceClient(
            cloudBackend = cloudBackend,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-alice"),
            initialTimeMillis = 1_700_000_999_000L,
        )
        for (problemId in 1L..245L) {
            freshDevice.progressDao.upsertProgress(
                UserProgressEntity(
                    userId = 1L,
                    problemId = problemId,
                    status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                    notes = "",
                    revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                    updatedAt = 1_700_000_999_000L,
                ),
            )
        }

        val result = freshDevice.syncEngine.synchronizeUser(localUserId = 1L)
        assertTrue(result is SyncRunResult.Success)
        assertEquals(245, (result as SyncRunResult.Success).downloadedCount)

        // Every single paginated row is applied cleanly into local Room
        assertEquals(ProblemStatus.DONE.storageValue, freshDevice.progressDao.getProgressForUserAndProblem(1L, 1L)?.status)
        assertEquals("Cloud note #245", freshDevice.progressDao.getProgressForUserAndProblem(1L, 245L)?.notes)
        assertEquals(0, freshDevice.syncDao.getPendingCountForUser(1L))
    }

    // -------------------------------------------------------------------------
    // 4. Two-client multi-device simulation (Android <-> Cloud <-> Simulated Web)
    // -------------------------------------------------------------------------

    @Test
    fun twoClientSimulationSyncsBidirectionallyBetweenAndroidAndSecondClient() = runBlocking {
        val sharedCloud = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_001_000_000L)

        val androidClient = SimulatedDeviceClient(
            cloudBackend = sharedCloud,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-shared"),
            initialTimeMillis = 1_700_001_000_000L,
        )
        val secondClient = SimulatedDeviceClient(
            cloudBackend = sharedCloud,
            localUser = cloudUser(localId = 99L, cloudUid = "uid-shared"),
            initialTimeMillis = 1_700_001_000_000L,
        )

        // Scenario A: Android marks Problem #1 (Two Sum) as Done -> syncs -> Second client retrieves Done
        androidClient.progressRepo.updateProblemStatus(1L, 1L, ProblemStatus.DONE)
        val uploadRes = androidClient.syncEngine.synchronizeUser(1L)
        assertTrue(uploadRes is SyncRunResult.Success)
        assertEquals(ProblemStatus.DONE.storageValue, sharedCloud.getRow("uid-shared", 1L)?.status)

        val pullOnSecond = secondClient.syncEngine.synchronizeUser(99L)
        assertTrue(pullOnSecond is SyncRunResult.Success)
        assertEquals(
            ProblemStatus.DONE.storageValue,
            secondClient.progressDao.getProgressForUserAndProblem(99L, 1L)?.status,
        )

        // Scenario B: Second client (e.g. web app) updates Problem #2 with notes & revisit -> Android pulls it
        sharedCloud.advanceServerClock(10_000L)
        secondClient.advanceClock(10_000L)
        secondClient.progressRepo.updateProblemStatus(99L, 2L, ProblemStatus.LOGIC_DONE)
        secondClient.progressRepo.updateProblemRevisit(99L, 2L, RevisitStatus.REVISIT)
        secondClient.progressRepo.updateProblemNotes(99L, 2L, "Web note: track prefix sum map")
        assertTrue(secondClient.syncEngine.synchronizeUser(99L) is SyncRunResult.Success)

        androidClient.advanceClock(15_000L)
        val pullOnAndroid = androidClient.syncEngine.synchronizeUser(1L)
        assertTrue(pullOnAndroid is SyncRunResult.Success)

        val observedOnAndroid = androidClient.progressRepo.observeProgressForProblem(1L, 2L).first()
        assertNotNull(observedOnAndroid)
        assertEquals(ProblemStatus.LOGIC_DONE, observedOnAndroid!!.status)
        assertEquals(RevisitStatus.REVISIT, observedOnAndroid.revisit)
        assertEquals("Web note: track prefix sum map", observedOnAndroid.notes)
    }

    // -------------------------------------------------------------------------
    // 5. Conflict resolution: timestamps, equal-timestamp tie-breaker & lossless notes
    // -------------------------------------------------------------------------

    @Test
    fun conflictResolutionAppliesTimestampOrderingDeterministicTieBreakerAndLosslessNotes() = runBlocking {
        // Case A: Local newer than cloud -> local wins status/revisit
        val localNewer = UserProgressEntity(
            userId = 1L,
            problemId = 7L,
            status = ProblemStatus.DONE.storageValue,
            notes = "Local proof",
            revisit = RevisitStatus.NO_REVISIT_REQUIRED.storageValue,
            updatedAt = 2_000L,
        )
        val cloudOlder = CloudProgressRecord(
            supabaseUserId = "uid-1",
            problemId = 7L,
            status = ProblemStatus.TRIED.storageValue,
            notes = "Local proof",
            revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
            updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(1_000L),
            updatedAtMillis = 1_000L,
        )
        val resA = ProgressConflictResolver.resolve(
            local = localNewer,
            cloud = cloudOlder,
            hasPendingLocalChange = true,
            localDirtyFields = SyncDirtyFields.ALL,
            pendingLocalUpdatedAtMillis = 2_000L,
        )
        assertEquals(ConflictWinner.LOCAL, resA.winner)
        assertEquals(ProblemStatus.DONE.storageValue, resA.status)
        assertTrue(resA.requiresUpload)

        // Case B: Cloud newer than local -> cloud wins status/revisit (no blind overwrite)
        val resB = ProgressConflictResolver.resolve(
            local = localNewer.copy(status = ProblemStatus.TRIED.storageValue, updatedAt = 1_000L),
            cloud = cloudOlder.copy(status = ProblemStatus.DONE.storageValue, updatedAtMillis = 5_000L),
            hasPendingLocalChange = true,
            localDirtyFields = SyncDirtyFields.STATUS,
            pendingLocalUpdatedAtMillis = 1_000L,
        )
        assertEquals(ConflictWinner.CLOUD, resB.winner)
        assertEquals(ProblemStatus.DONE.storageValue, resB.status)
        assertFalse(resB.requiresUpload)
        assertTrue(resB.requiresLocalUpdate)

        // Case C: Identical timestamps -> deterministic progression tie-breaker regardless of order
        val equalLocal = UserProgressEntity(
            userId = 1L,
            problemId = 8L,
            status = ProblemStatus.DONE.storageValue,
            notes = "",
            revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
            updatedAt = 3_000L,
        )
        val equalCloud = CloudProgressRecord(
            supabaseUserId = "uid-1",
            problemId = 8L,
            status = ProblemStatus.CODE_DONE.storageValue,
            notes = "",
            revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
            updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(3_000L),
            updatedAtMillis = 3_000L,
        )
        val resEqual1 = ProgressConflictResolver.resolve(
            local = equalLocal,
            cloud = equalCloud,
            hasPendingLocalChange = true,
            localDirtyFields = SyncDirtyFields.STATUS,
            pendingLocalUpdatedAtMillis = 3_000L,
        )
        assertEquals(ProblemStatus.DONE.storageValue, resEqual1.status)

        // Reverse sides: cloud has DONE, local has CODE_DONE at same timestamp -> DONE still wins
        val resEqual2 = ProgressConflictResolver.resolve(
            local = equalLocal.copy(status = ProblemStatus.CODE_DONE.storageValue),
            cloud = equalCloud.copy(status = ProblemStatus.DONE.storageValue),
            hasPendingLocalChange = true,
            localDirtyFields = SyncDirtyFields.STATUS,
            pendingLocalUpdatedAtMillis = 3_000L,
        )
        assertEquals(ProblemStatus.DONE.storageValue, resEqual2.status)

        // Case D: Concurrent divergent note edits across two offline devices -> lossless merge, zero note loss
        val sharedCloud = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_002_000_000L)
        val deviceA = SimulatedDeviceClient(
            cloudBackend = sharedCloud,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-notes"),
            initialTimeMillis = 1_700_002_000_000L,
        )
        val deviceB = SimulatedDeviceClient(
            cloudBackend = sharedCloud,
            localUser = cloudUser(localId = 2L, cloudUid = "uid-notes"),
            initialTimeMillis = 1_700_002_000_000L,
        )

        // Both devices edit notes for Problem #15 while offline
        deviceA.advanceClock(1_000L)
        deviceA.progressRepo.updateProblemNotes(1L, 15L, "Android note: O(n) hash map")
        deviceB.advanceClock(2_000L)
        deviceB.progressRepo.updateProblemNotes(2L, 15L, "Web note: watch duplicate indices")

        // Device B syncs first, then Device A syncs -> Device A merges both notes and uploads merged result
        assertTrue(deviceB.syncEngine.synchronizeUser(2L) is SyncRunResult.Success)
        sharedCloud.advanceServerClock(5_000L)
        assertTrue(deviceA.syncEngine.synchronizeUser(1L) is SyncRunResult.Success)
        // Device B pulls the merged notes
        assertTrue(deviceB.syncEngine.synchronizeUser(2L) is SyncRunResult.Success)

        val finalA = deviceA.progressDao.getProgressForUserAndProblem(1L, 15L)!!.notes
        val finalB = deviceB.progressDao.getProgressForUserAndProblem(2L, 15L)!!.notes
        assertTrue("Device A must keep Android note", finalA.contains("Android note: O(n) hash map"))
        assertTrue("Device A must keep Web note", finalA.contains("Web note: watch duplicate indices"))
        assertEquals("Both devices must converge identically", finalA, finalB)
    }

    // -------------------------------------------------------------------------
    // 6. Offline/online recovery & SyncStatusResolver accuracy (no fake Synced)
    // -------------------------------------------------------------------------

    @Test
    fun syncStatusNeverShowsSyncedBeforeServerConfirmationAndRecoversWhenOnline() = runBlocking {
        // Pure state-machine checks
        val initialUnconfirmed = SyncStatusResolver.resolve(
            isCloudLinked = true,
            isCloudConfigured = true,
            isOnline = true,
            isSyncing = false,
            pendingCount = 0,
            failedCount = 0,
            syncState = null,
        )
        assertEquals(SyncStatus.PENDING_CHANGES, initialUnconfirmed.status)

        val localOnly = SyncStatusResolver.resolve(
            isCloudLinked = false,
            isCloudConfigured = true,
            isOnline = true,
            isSyncing = false,
            pendingCount = 3,
            failedCount = 0,
            syncState = null,
        )
        assertEquals(SyncStatus.LOCAL_ONLY, localOnly.status)

        // Live SyncRepository offline -> edit -> online transition
        val sharedCloud = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_003_000_000L)
        val user = cloudUser(localId = 1L, cloudUid = "uid-offline")
        val device = SimulatedDeviceClient(
            cloudBackend = sharedCloud,
            localUser = user,
            initialTimeMillis = 1_700_003_000_000L,
        )
        val onlineState = MutableStateFlow(false)
        val scheduler = RecordingSyncWorkScheduler()
        val fakeUserRepo = SingleUserRepositoryFake(user.toDomainProfile())

        val syncRepo = SyncRepositoryImpl(
            userRepository = fakeUserRepo,
            syncDao = device.syncDao,
            syncEngine = device.syncEngine,
            cloudGateway = device.gateway,
            connectivityObserver = object : ConnectivityObserver {
                override val isOnline: StateFlow<Boolean> = onlineState
            },
            workScheduler = scheduler,
            ioDispatcher = Dispatchers.Unconfined,
            localChangeDebounceMillis = 0L,
            realtimeDebounceMillis = 0L,
            autoStartObservers = false,
        )

        // Make local change while offline
        device.progressRepo.updateProblemStatus(1L, 3L, ProblemStatus.DONE)
        val skipped = syncRepo.syncNow(SyncTrigger.LOCAL_CHANGE)
        assertEquals(SyncRunResult.SkippedOffline, skipped)
        assertTrue(scheduler.oneTimeEnqueuedCount >= 1)

        val offlineSnapshot = syncRepo.observeSyncStatus().first()
        assertEquals(SyncStatus.OFFLINE, offlineSnapshot.status)
        assertEquals(1, offlineSnapshot.pendingCount)
        assertNull(offlineSnapshot.lastSyncedAtMillis)

        // Connectivity returns -> sync confirms with server -> status transitions to SYNCED
        onlineState.value = true
        val syncedResult = syncRepo.syncNow(SyncTrigger.CONNECTIVITY_RESTORED)
        assertTrue(syncedResult is SyncRunResult.Success)

        val syncedSnapshot = syncRepo.observeSyncStatus().first()
        assertEquals(SyncStatus.SYNCED, syncedSnapshot.status)
        assertEquals(0, syncedSnapshot.pendingCount)
        assertNotNull(syncedSnapshot.lastSyncedAtMillis)
    }

    // -------------------------------------------------------------------------
    // 7. Bounded retries & expired session preservation
    // -------------------------------------------------------------------------

    @Test
    fun transientFailuresCapRetriesAtMaxAndManualRetryRecovers() = runBlocking {
        val cloudBackend = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_004_000_000L)
        val device = SimulatedDeviceClient(
            cloudBackend = cloudBackend,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-retry"),
            initialTimeMillis = 1_700_004_000_000L,
        )
        device.progressRepo.updateProblemStatus(1L, 21L, ProblemStatus.DONE)
        device.gateway.simulatedNetworkError = AccountException.NetworkError("Temporary outage")

        // Fail 5 times across advancing backoff windows
        repeat(ProgressSyncEngine.MAX_RETRY_COUNT) { attempt ->
            val res = device.syncEngine.synchronizeUser(localUserId = 1L, forceRetry = false)
            assertTrue("Attempt ${attempt + 1} should fail", res is SyncRunResult.TransientFailure)
            device.advanceClock(3_600_000L)
        }

        val exhaustedEntry = device.syncDao.getQueueEntry(1L, 21L)
        assertNotNull(exhaustedEntry)
        assertEquals(ProgressSyncEngine.MAX_RETRY_COUNT, exhaustedEntry!!.retryCount)
        assertEquals(SyncQueueStatus.FAILED.storageValue, exhaustedEntry.syncStatus)

        // Automatic retry must stop (no infinite loop): 0 eligible entries
        val eligible = device.syncDao.getEligibleQueueEntries(
            userId = 1L,
            maxRetries = ProgressSyncEngine.MAX_RETRY_COUNT,
            nowMillis = device.currentTimeMillis + 10_000_000L,
            limit = 50,
        )
        assertTrue(eligible.isEmpty())

        // Server recovers + user triggers manual Sync Now (forceRetry = true) -> uploads cleanly
        device.gateway.simulatedNetworkError = null
        val recovered = device.syncEngine.synchronizeUser(localUserId = 1L, forceRetry = true)
        assertTrue(recovered is SyncRunResult.Success)
        assertEquals(0, device.syncDao.getPendingCountForUser(1L))
        assertEquals(ProblemStatus.DONE.storageValue, cloudBackend.getRow("uid-retry", 21L)?.status)
    }

    @Test
    fun expiredSessionPreservesPendingQueueAndFlagsAuthRequired() = runBlocking {
        val cloudBackend = InMemorySupabaseCloudBackend()
        val device = SimulatedDeviceClient(
            cloudBackend = cloudBackend,
            localUser = cloudUser(localId = 1L, cloudUid = "uid-expired"),
            initialTimeMillis = 1_700_005_000_000L,
        )
        device.progressRepo.updateProblemStatus(1L, 11L, ProblemStatus.TRIED)
        device.gateway.activeAuthUid = null // Expired or signed-out token

        val result = device.syncEngine.synchronizeUser(localUserId = 1L)
        assertTrue(result is SyncRunResult.AuthRequired)

        // Pending change is preserved safely and marked AUTH_REQUIRED
        val entry = device.syncDao.getQueueEntry(1L, 11L)
        assertNotNull(entry)
        assertEquals(SyncQueueStatus.AUTH_REQUIRED.storageValue, entry!!.syncStatus)
        assertEquals(true, device.syncDao.getSyncStateForUser(1L)?.authExpired)
    }

    // -------------------------------------------------------------------------
    // 8. Strict user isolation, logout & account switching
    // -------------------------------------------------------------------------

    @Test
    fun logoutAndAccountSwitchingStrictlyIsolatePendingQueuesAndCloudData() = runBlocking {
        val sharedCloud = InMemorySupabaseCloudBackend(serverTimeMillis = 1_700_006_000_000L)
        val userA = cloudUser(localId = 1L, cloudUid = "uid-user-a")
        val userB = cloudUser(localId = 2L, cloudUid = "uid-user-b")

        val userDao = InMemoryUserDao(listOf(userA, userB))
        val progressDao = InMemoryUserProgressDao()
        val syncDao = InMemorySyncDao()
        val gateway = SimulatedCloudGateway(sharedCloud, initialAuthUid = "uid-user-a")
        val progressRepo = ProgressRepositoryImpl(
            masterProblemDao = EmptyMasterProblemDao(),
            userProgressDao = progressDao,
            clock = { 1_700_006_000_000L },
            syncDao = syncDao,
            transactionRunner = SyncTransactionRunner.Direct,
        )
        val engine = ProgressSyncEngine(
            userDao = userDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = gateway,
            transactionRunner = SyncTransactionRunner.Direct,
            clock = { 1_700_006_000_000L },
        )

        // User A updates Problem #100 offline, then logs out and User B logs in
        progressRepo.updateProblemStatus(1L, 100L, ProblemStatus.DONE)
        assertEquals(1, syncDao.getPendingCountForUser(1L))

        gateway.activeAuthUid = "uid-user-b"

        // Attempting to sync User A while User B is authenticated MUST fail with AuthMismatch
        val mismatch = engine.synchronizeUser(localUserId = 1L)
        assertTrue(mismatch is SyncRunResult.AuthMismatch)
        assertNull(sharedCloud.getRow("uid-user-b", 100L))
        assertNull(sharedCloud.getRow("uid-user-a", 100L))

        // User B updates Problem #200 and syncs cleanly without touching User A's queue
        progressRepo.updateProblemStatus(2L, 200L, ProblemStatus.LOGIC_DONE)
        val userBSync = engine.synchronizeUser(localUserId = 2L)
        assertTrue(userBSync is SyncRunResult.Success)
        assertEquals(ProblemStatus.LOGIC_DONE.storageValue, sharedCloud.getRow("uid-user-b", 200L)?.status)
        assertNull(sharedCloud.getRow("uid-user-b", 100L))
        assertNull(progressDao.getProgressForUserAndProblem(2L, 100L))
        // User A's pending queue is still intact locally for when User A logs back in
        assertEquals(1, syncDao.getPendingCountForUser(1L))

        // User A signs back in -> User A's queued Problem #100 uploads ONLY to uid-user-a
        gateway.activeAuthUid = "uid-user-a"
        val userASync = engine.synchronizeUser(localUserId = 1L)
        assertTrue(userASync is SyncRunResult.Success)
        assertEquals(ProblemStatus.DONE.storageValue, sharedCloud.getRow("uid-user-a", 100L)?.status)
        assertNull(progressDao.getProgressForUserAndProblem(1L, 200L))
    }

    // -------------------------------------------------------------------------
    // 9. Min-SDK 24 Timestamp Codec & Migration SQL Verification
    // -------------------------------------------------------------------------

    @Test
    fun timestampCodecParsesPostgresTimestamptzVariantsAndRealtimeMigrationExists() {
        val utcZ = SyncTimestampCodec.parseIsoToEpochMillis("2026-06-15T14:30:45.123456Z")
        val utcOffset = SyncTimestampCodec.parseIsoToEpochMillis("2026-06-15T14:30:45.123+00:00")
        val istOffset = SyncTimestampCodec.parseIsoToEpochMillis("2026-06-15T20:00:45.123+05:30")
        assertNotNull(utcZ)
        assertEquals(utcZ, utcOffset)
        assertEquals(utcZ, istOffset)

        val formatted = SyncTimestampCodec.epochMillisToUtcIso(utcZ!!)
        assertEquals("2026-06-15T14:30:45.123Z", formatted)

        val migrationFile = findRepoFile("supabase/migrations/004_sync_realtime_support.sql")
        assertTrue("004_sync_realtime_support.sql must exist", migrationFile.exists())
        val sql = migrationFile.readText()
        assertTrue(sql.contains("idx_user_progress_user_updated_problem"))
        assertTrue(sql.contains("supabase_realtime"))
    }

    // =========================================================================
    // Test Harness: Shared RLS Cloud Backend + In-Memory Room DAOs
    // =========================================================================

    private fun cloudUser(localId: Long, cloudUid: String): UserEntity = UserEntity(
        userId = localId,
        fullName = "User $localId",
        username = "user_$localId",
        email = "user_$localId@example.com",
        supabaseUserId = cloudUid,
        dateOfBirth = "2000-01-01",
        createdAt = 1_700_000_000_000L,
    )

    private fun UserEntity.toDomainProfile(): UserProfile = UserProfile(
        userId = userId,
        name = fullName,
        username = username,
        email = email,
        supabaseUserId = supabaseUserId,
        dateOfBirthIso = dateOfBirth,
        createdAtMillis = createdAt,
    )

    private fun findRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.firstOrNull { it.exists() } ?: File(relativePath)
    }

    private class SimulatedDeviceClient(
        cloudBackend: InMemorySupabaseCloudBackend,
        localUser: UserEntity,
        initialTimeMillis: Long,
    ) {
        var currentTimeMillis: Long = initialTimeMillis
        val userDao = InMemoryUserDao(listOf(localUser))
        val progressDao = InMemoryUserProgressDao()
        val syncDao = InMemorySyncDao()
        val gateway = SimulatedCloudGateway(cloudBackend, initialAuthUid = localUser.supabaseUserId)
        val progressRepo = ProgressRepositoryImpl(
            masterProblemDao = EmptyMasterProblemDao(),
            userProgressDao = progressDao,
            clock = { currentTimeMillis },
            syncDao = syncDao,
            transactionRunner = SyncTransactionRunner.Direct,
        )
        val syncEngine = ProgressSyncEngine(
            userDao = userDao,
            userProgressDao = progressDao,
            syncDao = syncDao,
            cloudGateway = gateway,
            transactionRunner = SyncTransactionRunner.Direct,
            clock = { currentTimeMillis },
        )

        fun advanceClock(deltaMillis: Long) {
            currentTimeMillis += deltaMillis
        }
    }

    /**
     * Simulates Supabase PostgreSQL public.user_progress with UNIQUE(user_id, problem_id),
     * server-controlled updated_at, and strict RLS filtering by authUid.
     */
    private class InMemorySupabaseCloudBackend(
        private var serverTimeMillis: Long = 1_700_000_000_000L,
    ) {
        private val rows = linkedMapOf<Pair<String, Long>, CloudProgressRecord>()

        fun advanceServerClock(deltaMillis: Long) {
            serverTimeMillis += deltaMillis
        }

        fun directRemoteWrite(
            supabaseUserId: String,
            problemId: Long,
            status: String,
            notes: String,
            revisit: String,
            serverMillis: Long,
        ) {
            rows[supabaseUserId to problemId] = CloudProgressRecord(
                supabaseUserId = supabaseUserId,
                problemId = problemId,
                status = status,
                notes = notes,
                revisit = revisit,
                updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(serverMillis),
                updatedAtMillis = serverMillis,
            )
        }

        fun fetchForIds(authUid: String, problemIds: List<Long>): List<CloudProgressRecord> {
            return problemIds.distinct().mapNotNull { pid -> rows[authUid to pid] }
        }

        fun upsertBatch(authUid: String, items: List<CloudProgressUploadItem>): List<CloudProgressRecord> {
            return items.map { item ->
                serverTimeMillis += 1L
                val stamped = CloudProgressRecord(
                    supabaseUserId = authUid,
                    problemId = item.problemId,
                    status = item.status,
                    notes = item.notes,
                    revisit = item.revisit,
                    updatedAtIso = SyncTimestampCodec.epochMillisToUtcIso(serverTimeMillis),
                    updatedAtMillis = serverTimeMillis,
                )
                rows[authUid to item.problemId] = stamped
                stamped
            }
        }

        fun fetchPage(
            authUid: String,
            updatedAfterIso: String?,
            offset: Long,
            limit: Int,
        ): List<CloudProgressRecord> {
            val watermarkMillis = SyncTimestampCodec.parseIsoToEpochMillis(updatedAfterIso)
            return rows.values
                .asSequence()
                .filter { it.supabaseUserId == authUid }
                .filter { watermarkMillis == null || it.updatedAtMillis >= watermarkMillis }
                .sortedWith(compareBy<CloudProgressRecord> { it.updatedAtMillis }.thenBy { it.problemId })
                .drop(offset.toInt())
                .take(limit)
                .toList()
        }

        fun getRow(authUid: String, problemId: Long): CloudProgressRecord? = rows[authUid to problemId]

        fun getRowCountForUser(authUid: String): Int = rows.values.count { it.supabaseUserId == authUid }

        fun replaceForUser(authUid: String, items: List<CloudProgressUploadItem>): List<CloudProgressRecord> {
            val keysToRemove = rows.keys.filter { it.first == authUid }
            keysToRemove.forEach { rows.remove(it) }
            return upsertBatch(authUid, items)
        }
    }

    private class SimulatedCloudGateway(
        private val backend: InMemorySupabaseCloudBackend,
        initialAuthUid: String?,
    ) : CloudProgressGateway {
        override var isConfigured: Boolean = true
        var activeAuthUid: String? = initialAuthUid
        var simulatedNetworkError: Throwable? = null
        var onBeforeUpsertHook: (suspend () -> Unit)? = null
        private val realtimeSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

        override suspend fun getAuthenticatedSupabaseUserId(): String? = activeAuthUid

        override suspend fun fetchProgressForProblemIds(
            problemIds: List<Long>,
        ): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.fetchForIds(uid, problemIds))
        }

        override suspend fun upsertProgressBatch(
            items: List<CloudProgressUploadItem>,
        ): Result<List<CloudProgressRecord>> {
            onBeforeUpsertHook?.invoke()
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.upsertBatch(uid, items))
        }

        override suspend fun fetchUserProgressPage(
            updatedAfterIso: String?,
            offset: Long,
            limit: Int,
        ): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.fetchPage(uid, updatedAfterIso, offset, limit))
        }

        override suspend fun replaceProgressForAuthenticatedUser(
            items: List<CloudProgressUploadItem>,
        ): Result<List<CloudProgressRecord>> {
            simulatedNetworkError?.let { return Result.failure(it) }
            val uid = activeAuthUid ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            return Result.success(backend.replaceForUser(uid, items))
        }

        override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> = realtimeSignals
    }

    private class RecordingSyncWorkScheduler : SyncWorkScheduler {
        var oneTimeEnqueuedCount = 0
        var periodicScheduledCount = 0
        var cancelledCount = 0

        override fun enqueueOneTimeSync() {
            oneTimeEnqueuedCount++
        }

        override fun schedulePeriodicSync() {
            periodicScheduledCount++
        }

        override fun cancelScheduledSync() {
            cancelledCount++
        }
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
        private val rowsFlow = MutableStateFlow<Map<Pair<Long, Long>, UserProgressEntity>>(emptyMap())
        private var nextId = 1L

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgressEntity>> =
            rowsFlow.map { map -> map.values.filter { it.userId == userId }.sortedByDescending { it.updatedAt } }

        override fun observeProgressForUserAndProblem(userId: Long, problemId: Long): Flow<UserProgressEntity?> =
            rowsFlow.map { it[userId to problemId] }

        override fun observeCountByStatusForUser(userId: Long, solvedStatus: String): Flow<Int> =
            rowsFlow.map { map -> map.values.count { it.userId == userId && it.status == solvedStatus } }

        override suspend fun getProgressForUserAndProblem(userId: Long, problemId: Long): UserProgressEntity? =
            rowsFlow.value[userId to problemId]

        override suspend fun getNonDefaultProgressForUser(
            userId: Long,
            defaultStatus: String,
            defaultRevisit: String,
        ): List<UserProgressEntity> = rowsFlow.value.values
            .filter {
                it.userId == userId &&
                    (it.status != defaultStatus || it.revisit != defaultRevisit || it.notes.trim().isNotEmpty())
            }
            .sortedBy { it.updatedAt }

        override suspend fun insertProgressIgnore(progress: UserProgressEntity): Long {
            val key = progress.userId to progress.problemId
            if (rowsFlow.value.containsKey(key)) return -1L
            val id = nextId++
            rowsFlow.value = rowsFlow.value + (key to progress.copy(progressId = id))
            return id
        }

        override suspend fun initializeDefaultProgressForUser(
            userId: Long,
            defaultStatus: String,
            defaultRevisit: String,
            updatedAt: Long,
        ) = Unit

        override suspend fun updateStatusOnly(userId: Long, problemId: Long, status: String, updatedAt: Long): Int {
            val existing = rowsFlow.value[userId to problemId] ?: return 0
            rowsFlow.value = rowsFlow.value + ((userId to problemId) to existing.copy(status = status, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateRevisitOnly(userId: Long, problemId: Long, revisit: String, updatedAt: Long): Int {
            val existing = rowsFlow.value[userId to problemId] ?: return 0
            rowsFlow.value = rowsFlow.value + ((userId to problemId) to existing.copy(revisit = revisit, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateNotesOnly(userId: Long, problemId: Long, notes: String, updatedAt: Long): Int {
            val existing = rowsFlow.value[userId to problemId] ?: return 0
            rowsFlow.value = rowsFlow.value + ((userId to problemId) to existing.copy(notes = notes, updatedAt = updatedAt))
            return 1
        }

        override suspend fun updateProgressFields(
            userId: Long,
            problemId: Long,
            status: String,
            notes: String,
            revisit: String,
            updatedAt: Long,
        ): Int {
            val existing = rowsFlow.value[userId to problemId] ?: return 0
            rowsFlow.value = rowsFlow.value + ((userId to problemId) to existing.copy(
                status = status,
                notes = notes,
                revisit = revisit,
                updatedAt = updatedAt,
            ))
            return 1
        }

        override suspend fun deleteAllProgressForUser(userId: Long): Int {
            val before = rowsFlow.value.size
            rowsFlow.value = rowsFlow.value.filterKeys { it.first != userId }
            return before - rowsFlow.value.size
        }
    }

    private class InMemorySyncDao : SyncDao {
        private val queueFlow = MutableStateFlow<Map<Pair<Long, Long>, SyncQueueEntity>>(emptyMap())
        private val stateFlow = MutableStateFlow<Map<Long, UserSyncStateEntity>>(emptyMap())
        private var nextQueueId = 1L

        override suspend fun getQueueForUser(userId: Long): List<SyncQueueEntity> =
            queueFlow.value.values.filter { it.userId == userId }.sortedBy { it.localUpdatedAt }

        override suspend fun getQueueEntry(userId: Long, problemId: Long): SyncQueueEntity? =
            queueFlow.value[userId to problemId]

        override suspend fun getEligibleQueueEntries(
            userId: Long,
            maxRetries: Int,
            nowMillis: Long,
            limit: Int,
        ): List<SyncQueueEntity> = queueFlow.value.values
            .filter {
                it.userId == userId &&
                    it.retryCount < maxRetries &&
                    it.nextRetryAt <= nowMillis &&
                    it.syncStatus in setOf("PENDING", "FAILED", "IN_PROGRESS")
            }
            .sortedBy { it.localUpdatedAt }
            .take(limit)

        override fun observePendingCountForUser(userId: Long): Flow<Int> =
            queueFlow.map { map -> map.values.count { it.userId == userId } }

        override suspend fun getPendingCountForUser(userId: Long): Int =
            queueFlow.value.values.count { it.userId == userId }

        override fun observeFailedCountForUser(userId: Long): Flow<Int> =
            queueFlow.map { map ->
                map.values.count { it.userId == userId && (it.syncStatus == "FAILED" || it.syncStatus == "AUTH_REQUIRED") }
            }

        override suspend fun getFailedCountForUser(userId: Long): Int =
            queueFlow.value.values.count {
                it.userId == userId && (it.syncStatus == "FAILED" || it.syncStatus == "AUTH_REQUIRED")
            }

        override fun observeLatestQueueEntryForUser(userId: Long): Flow<SyncQueueEntity?> =
            queueFlow.map { map -> map.values.filter { it.userId == userId }.maxByOrNull { it.updatedAt } }

        override suspend fun insertQueueIgnore(entry: SyncQueueEntity): Long {
            val key = entry.userId to entry.problemId
            if (queueFlow.value.containsKey(key)) return -1L
            val id = nextQueueId++
            queueFlow.value = queueFlow.value + (key to entry.copy(queueId = id))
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
        ): Int {
            val existing = queueFlow.value[userId to problemId] ?: return 0
            queueFlow.value = queueFlow.value + ((userId to problemId) to existing.copy(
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

        override suspend fun markEntriesStatus(
            userId: Long,
            problemIds: List<Long>,
            status: String,
            updatedAt: Long,
        ) {
            val mutable = queueFlow.value.toMutableMap()
            problemIds.forEach { pid ->
                val existing = mutable[userId to pid] ?: return@forEach
                mutable[userId to pid] = existing.copy(syncStatus = status, updatedAt = updatedAt)
            }
            queueFlow.value = mutable
        }

        override suspend fun recordEntryFailure(
            userId: Long,
            problemId: Long,
            nextRetryAt: Long,
            lastError: String?,
            updatedAt: Long,
        ) {
            val existing = queueFlow.value[userId to problemId] ?: return
            queueFlow.value = queueFlow.value + ((userId to problemId) to existing.copy(
                syncStatus = SyncQueueStatus.FAILED.storageValue,
                retryCount = existing.retryCount + 1,
                nextRetryAt = nextRetryAt,
                lastError = lastError,
                updatedAt = updatedAt,
            ))
        }

        override suspend fun markAllUserEntriesAuthRequired(userId: Long, lastError: String, updatedAt: Long) {
            val mutable = queueFlow.value.toMutableMap()
            mutable.entries.filter { it.key.first == userId }.forEach { (key, value) ->
                mutable[key] = value.copy(
                    syncStatus = SyncQueueStatus.AUTH_REQUIRED.storageValue,
                    lastError = lastError,
                    updatedAt = updatedAt,
                )
            }
            queueFlow.value = mutable
        }

        override suspend fun resetRetryStateForUser(userId: Long, updatedAt: Long) {
            val mutable = queueFlow.value.toMutableMap()
            mutable.entries.filter { it.key.first == userId }.forEach { (key, value) ->
                mutable[key] = value.copy(
                    syncStatus = SyncQueueStatus.PENDING.storageValue,
                    retryCount = 0,
                    nextRetryAt = 0L,
                    lastError = null,
                    updatedAt = updatedAt,
                )
            }
            queueFlow.value = mutable
        }

        override suspend fun deleteEntryIfUnchanged(
            userId: Long,
            problemId: Long,
            confirmedLocalUpdatedAt: Long,
        ): Int {
            val existing = queueFlow.value[userId to problemId] ?: return 0
            if (existing.localUpdatedAt > confirmedLocalUpdatedAt) return 0
            queueFlow.value = queueFlow.value - (userId to problemId)
            return 1
        }

        override suspend fun deleteAllQueueEntriesForUser(userId: Long): Int {
            val before = queueFlow.value.size
            queueFlow.value = queueFlow.value.filterKeys { it.first != userId }
            return before - queueFlow.value.size
        }

        override suspend fun deleteQueueEntriesForProblems(userId: Long, problemIds: List<Long>): Int {
            val idSet = problemIds.toSet()
            val before = queueFlow.value.size
            queueFlow.value = queueFlow.value.filterKeys { !(it.first == userId && it.second in idSet) }
            return before - queueFlow.value.size
        }

        override fun observeSyncStateForUser(userId: Long): Flow<UserSyncStateEntity?> =
            stateFlow.map { it[userId] }

        override suspend fun getSyncStateForUser(userId: Long): UserSyncStateEntity? =
            stateFlow.value[userId]

        override suspend fun upsertSyncState(state: UserSyncStateEntity) {
            stateFlow.value = stateFlow.value + (state.userId to state)
        }

        override suspend fun deleteSyncStateForUser(userId: Long): Int {
            val existed = stateFlow.value.containsKey(userId)
            stateFlow.value = stateFlow.value - userId
            return if (existed) 1 else 0
        }
    }

    private class EmptyMasterProblemDao : MasterProblemDao {
        override fun observeTotalProblemCount(): Flow<Int> = flowOf(0)
        override suspend fun getTotalProblemCount(): Int = 0
        override fun observeAllProblems(): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override suspend fun getAllProblemsOnce(): List<MasterProblemEntity> = emptyList()
        override suspend fun getProblemById(problemId: Long): MasterProblemEntity? = null
        override fun observeProblemById(problemId: Long): Flow<MasterProblemEntity?> = flowOf(null)
        override fun observeDistinctTopics(): Flow<List<String>> = flowOf(emptyList())
        override fun observeProblemsByTopic(topic: String): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override fun observeProblemsByPhase(phase: String): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override fun searchProblems(escapedPattern: String): Flow<List<MasterProblemEntity>> = flowOf(emptyList())
        override suspend fun insertMasterProblemsIgnoreConflicts(problems: List<MasterProblemEntity>): List<Long> = emptyList()
        override suspend fun updateMasterProblems(problems: List<MasterProblemEntity>) = Unit
    }

    private class SingleUserRepositoryFake(
        initialUser: UserProfile?,
    ) : UserRepository {
        private val activeUserFlow = MutableStateFlow(initialUser)
        override val isCloudConfigured: Boolean = true
        override fun observeActiveUser(): Flow<UserProfile?> = activeUserFlow
        override suspend fun getActiveUserOnce(): UserProfile? = activeUserFlow.value
        override suspend fun hasAnyLocalUsers(): Boolean = activeUserFlow.value != null
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = false
        override suspend fun restoreCloudSessionIfAvailable() = Unit
        override suspend fun registerCloudUser(name: String, username: String, email: String, password: String, dateOfBirthIso: String): Result<CloudAuthOutcome> = Result.failure(UnsupportedOperationException())
        override suspend fun loginCloudUser(email: String, password: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String): Result<CloudAuthOutcome> = Result.failure(UnsupportedOperationException())
        override suspend fun changeCloudPasswordWithDob(userId: Long, confirmedDateOfBirthIso: String, newPassword: String): Result<Unit> = Result.failure(UnsupportedOperationException())
        override suspend fun createLocalUser(name: String, username: String, dateOfBirthIso: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun loginLocalUser(username: String, password: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun signOutLocalUser() { activeUserFlow.value = null }
        override suspend fun updateName(userId: Long, newName: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String): Result<Unit> = Result.failure(UnsupportedOperationException())
        override fun observeAllUsers(): Flow<List<UserProfile>> = flowOf(listOfNotNull(activeUserFlow.value))
    }
}
