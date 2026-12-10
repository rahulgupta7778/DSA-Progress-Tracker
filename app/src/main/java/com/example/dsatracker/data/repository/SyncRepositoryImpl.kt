package com.example.dsatracker.data.repository

import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.sync.ConnectivityObserver
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.ReplacementGenerationStore
import com.example.dsatracker.data.sync.SyncWorkScheduler
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Pure deterministic resolver that maps Room outbox counts, persisted sync watermarks,
 * live connectivity, and active sync progress into the exact user-visible [SyncStatusSnapshot].
 *
 * Guarantees:
 * - Never emits [SyncStatus.SYNCED] unless server confirmation has persisted [lastSyncedAtMillis]
 *   and zero pending or failed items remain.
 * - Always emits [SyncStatus.LOCAL_ONLY] for non-cloud accounts or unconfigured builds.
 */
object SyncStatusResolver {

    fun resolve(
        isCloudLinked: Boolean,
        isCloudConfigured: Boolean,
        isOnline: Boolean,
        isSyncing: Boolean,
        pendingCount: Int,
        failedCount: Int,
        syncState: UserSyncStateEntity?,
        supersededOfflineEditCount: Int = 0,
    ): SyncStatusSnapshot {
        if (!isCloudLinked || !isCloudConfigured) {
            return SyncStatusSnapshot(
                status = SyncStatus.LOCAL_ONLY,
                isCloudLinked = isCloudLinked,
                isCloudConfigured = isCloudConfigured,
                isOnline = isOnline,
                pendingCount = 0,
                failedCount = 0,
                lastSyncedAtMillis = null,
                errorMessage = null,
                authExpired = false,
                supersededOfflineEditCount = 0,
            )
        }

        val authExpired = syncState?.authExpired == true
        val lastError = syncState?.lastSyncError?.takeIf { it.isNotBlank() }
        val lastSynced = syncState?.lastSyncedAtMillis

        val computedStatus = when {
            isSyncing -> SyncStatus.SYNCING
            authExpired -> SyncStatus.SYNC_FAILED
            !isOnline -> SyncStatus.OFFLINE
            failedCount > 0 || lastError != null -> SyncStatus.SYNC_FAILED
            pendingCount > 0 -> SyncStatus.PENDING_CHANGES
            lastSynced != null -> SyncStatus.SYNCED
            else -> SyncStatus.PENDING_CHANGES
        }

        return SyncStatusSnapshot(
            status = computedStatus,
            isCloudLinked = true,
            isCloudConfigured = true,
            isOnline = isOnline,
            pendingCount = pendingCount,
            failedCount = failedCount,
            lastSyncedAtMillis = lastSynced,
            errorMessage = if (computedStatus == SyncStatus.SYNC_FAILED) {
                lastError ?: if (authExpired) {
                    "Your cloud session expired. Sign in again to synchronize."
                } else {
                    "Unable to synchronize right now."
                }
            } else {
                null
            },
            authExpired = authExpired,
            supersededOfflineEditCount = supersededOfflineEditCount,
        )
    }
}

/**
 * Coordinates offline-first two-way synchronization triggers:
 * - Immediate login & app-start synchronization
 * - Debounced local progress edit synchronization (plus WorkManager handoff when offline)
 * - Automatic synchronization when internet connectivity returns
 * - Opportunistic Supabase Realtime listener scoped strictly to the active cloud user
 * - Manual "Sync Now" requests
 */
class SyncRepositoryImpl(
    private val userRepository: UserRepository,
    private val syncDao: SyncDao,
    private val syncEngine: ProgressSyncEngine,
    private val cloudGateway: CloudProgressGateway,
    private val connectivityObserver: ConnectivityObserver,
    private val workScheduler: SyncWorkScheduler,
    private val replacementGenerationStore: ReplacementGenerationStore? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val localChangeDebounceMillis: Long = DEFAULT_LOCAL_CHANGE_DEBOUNCE_MS,
    private val realtimeDebounceMillis: Long = DEFAULT_REALTIME_DEBOUNCE_MS,
    private val foregroundPollIntervalMillis: Long = DEFAULT_FOREGROUND_POLL_INTERVAL_MS,
    autoStartObservers: Boolean = true,
) : SyncRepository {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val isSyncingFlow = MutableStateFlow(false)

    private var localDebounceJob: Job? = null
    private var realtimeDebounceJob: Job? = null
    private var connectivityObserverJob: Job? = null
    private var realtimeObserverJob: Job? = null
    private var foregroundSyncJob: Job? = null

    init {
        if (autoStartObservers) {
            startObservers()
        }
    }

    fun startObservers() {
        if (connectivityObserverJob == null) {
            connectivityObserverJob = scope.launch {
                var wasOnline = connectivityObserver.isOnline.value
                connectivityObserver.isOnline.collect { nowOnline ->
                    val reconnected = !wasOnline && nowOnline
                    wasOnline = nowOnline
                    if (reconnected) {
                        val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
                        if (activeUser != null && activeUser.isCloudLinked && cloudGateway.isConfigured) {
                            syncNow(
                                trigger = SyncTrigger.CONNECTIVITY_RESTORED,
                                forceRetry = false,
                                fullPull = false,
                            )
                        }
                    }
                }
            }
        }

        if (realtimeObserverJob == null) {
            realtimeObserverJob = scope.launch {
                userRepository.observeActiveUser()
                    .map { user -> user?.takeIf { it.isCloudLinked }?.supabaseUserId }
                    .distinctUntilChanged()
                    .collectLatest { cloudUid ->
                        if (cloudUid.isNullOrBlank() || !cloudGateway.isConfigured) {
                            return@collectLatest
                        }
                        workScheduler.schedulePeriodicSync()
                        cloudGateway.observeRemoteProgressChanges(cloudUid).collect {
                            scheduleDebouncedRealtimePull()
                        }
                    }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSyncStatus(): Flow<SyncStatusSnapshot> {
        return userRepository.observeActiveUser().flatMapLatest { activeUser ->
            if (activeUser == null || !activeUser.isCloudLinked || !cloudGateway.isConfigured) {
                combine(
                    connectivityObserver.isOnline,
                    isSyncingFlow,
                ) { isOnline, isSyncing ->
                    SyncStatusResolver.resolve(
                        isCloudLinked = activeUser?.isCloudLinked == true,
                        isCloudConfigured = cloudGateway.isConfigured,
                        isOnline = isOnline,
                        isSyncing = isSyncing,
                        pendingCount = 0,
                        failedCount = 0,
                        syncState = null,
                    )
                }
            } else {
                val baseSnapshotFlow = combine(
                    syncDao.observePendingCountForUser(activeUser.userId),
                    syncDao.observeFailedCountForUser(activeUser.userId),
                    syncDao.observeSyncStateForUser(activeUser.userId),
                    connectivityObserver.isOnline,
                    isSyncingFlow,
                ) { pendingCount, failedCount, syncState, isOnline, isSyncing ->
                    SyncStatusResolver.resolve(
                        isCloudLinked = true,
                        isCloudConfigured = cloudGateway.isConfigured,
                        isOnline = isOnline,
                        isSyncing = isSyncing,
                        pendingCount = pendingCount,
                        failedCount = failedCount,
                        syncState = syncState,
                    )
                }
                val quarantinedCountFlow = replacementGenerationStore
                    ?.observeQuarantinedEdits(activeUser.userId)
                    ?.map { it.size }
                    ?: flowOf(0)
                combine(baseSnapshotFlow, quarantinedCountFlow) { snapshot, quarantinedCount ->
                    snapshot.copy(supersededOfflineEditCount = quarantinedCount)
                }
            }
        }
    }

    override suspend fun syncNow(
        trigger: SyncTrigger,
        forceRetry: Boolean,
        fullPull: Boolean,
    ): SyncRunResult {
        if (!cloudGateway.isConfigured) {
            return SyncRunResult.SkippedNotConfigured
        }
        val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
            ?: return SyncRunResult.SkippedLocalOnly
        if (!activeUser.isCloudLinked) {
            return SyncRunResult.SkippedLocalOnly
        }
        if (!connectivityObserver.isOnline.value) {
            workScheduler.enqueueOneTimeSync()
            return SyncRunResult.SkippedOffline
        }

        isSyncingFlow.value = true
        return try {
            val result = syncEngine.synchronizeUser(
                localUserId = activeUser.userId,
                forceRetry = forceRetry,
                fullPull = fullPull,
            )
            when (result) {
                is SyncRunResult.AccessRevoked -> {
                    runCatching {
                        userRepository.revokeAndPurgeLocalUser(
                            userId = activeUser.userId,
                            reason = result.reason,
                        )
                    }
                }
                is SyncRunResult.TransientFailure -> {
                    workScheduler.enqueueOneTimeSync()
                }
                else -> Unit
            }
            result
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            workScheduler.enqueueOneTimeSync()
            SyncRunResult.TransientFailure(
                "Unable to synchronize right now. Pending changes were kept safely on this device.",
            )
        } finally {
            isSyncingFlow.value = false
        }
    }

    override fun requestBackgroundSync(trigger: SyncTrigger) {
        scope.launch {
            val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
            if (activeUser == null || !activeUser.isCloudLinked || !cloudGateway.isConfigured) {
                return@launch
            }
            if (trigger != SyncTrigger.LOGIN && trigger != SyncTrigger.MANUAL) {
                val syncState = runCatching { syncDao.getSyncStateForUser(activeUser.userId) }.getOrNull()
                if (syncState?.authExpired == true) {
                    return@launch
                }
            }
            workScheduler.schedulePeriodicSync()
            if (connectivityObserver.isOnline.value) {
                syncNow(
                    trigger = trigger,
                    forceRetry = trigger == SyncTrigger.MANUAL || trigger == SyncTrigger.LOGIN,
                    fullPull = trigger == SyncTrigger.LOGIN,
                )
            } else {
                workScheduler.enqueueOneTimeSync()
            }
        }
    }

    override fun onLocalProgressUpdated(userId: Long) {
        localDebounceJob?.cancel()
        localDebounceJob = scope.launch {
            if (localChangeDebounceMillis > 0L) {
                delay(localChangeDebounceMillis)
            }
            val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
            if (activeUser == null || activeUser.userId != userId || !activeUser.isCloudLinked) {
                return@launch
            }
            if (!cloudGateway.isConfigured) return@launch

            if (connectivityObserver.isOnline.value) {
                syncNow(
                    trigger = SyncTrigger.LOCAL_CHANGE,
                    forceRetry = false,
                    fullPull = false,
                )
            } else {
                workScheduler.enqueueOneTimeSync()
            }
        }
    }

    override fun onLocalProfileUpdated(userId: Long) {
        scope.launch {
            val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
            if (activeUser == null || activeUser.userId != userId || !activeUser.isCloudLinked) {
                return@launch
            }
            if (!cloudGateway.isConfigured) return@launch

            if (connectivityObserver.isOnline.value) {
                syncNow(
                    trigger = SyncTrigger.PROFILE_CHANGE,
                    forceRetry = false,
                    fullPull = false,
                )
            } else {
                workScheduler.enqueueOneTimeSync()
            }
        }
    }

    override fun onAppForegrounded() {
        foregroundSyncJob?.cancel()
        foregroundSyncJob = scope.launch {
            // Immediate fast delta + profile sync whenever user returns to this device.
            runForegroundSyncTick()
            if (foregroundPollIntervalMillis <= 0L) return@launch
            while (true) {
                delay(foregroundPollIntervalMillis)
                runForegroundSyncTick()
            }
        }
    }

    override fun onAppBackgrounded() {
        foregroundSyncJob?.cancel()
        foregroundSyncJob = null
    }

    override fun onSessionAuthenticated() {
        workScheduler.schedulePeriodicSync()
        requestBackgroundSync(SyncTrigger.LOGIN)
    }

    override fun onUserSignedOut() {
        localDebounceJob?.cancel()
        localDebounceJob = null
        realtimeDebounceJob?.cancel()
        realtimeDebounceJob = null
        foregroundSyncJob?.cancel()
        foregroundSyncJob = null
        workScheduler.cancelScheduledSync()
    }

    override suspend fun reapplySupersededOfflineEdits(): Int {
        val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull() ?: return 0
        val count = syncEngine.reapplyQuarantinedOfflineEdits(activeUser.userId)
        if (count > 0 && activeUser.isCloudLinked && cloudGateway.isConfigured) {
            if (connectivityObserver.isOnline.value) {
                syncNow(
                    trigger = SyncTrigger.MANUAL,
                    forceRetry = true,
                    fullPull = false,
                )
            } else {
                workScheduler.enqueueOneTimeSync()
            }
        }
        return count
    }

    override suspend fun discardSupersededOfflineEdits() {
        val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull() ?: return
        syncEngine.discardQuarantinedOfflineEdits(activeUser.userId)
    }

    private suspend fun runForegroundSyncTick() {
        val activeUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull() ?: return
        if (!activeUser.isCloudLinked || !cloudGateway.isConfigured) return
        if (!connectivityObserver.isOnline.value) return
        val syncState = runCatching { syncDao.getSyncStateForUser(activeUser.userId) }.getOrNull()
        if (syncState?.authExpired == true) return
        syncNow(
            trigger = SyncTrigger.APP_FOREGROUND,
            forceRetry = false,
            fullPull = false,
        )
    }

    private fun scheduleDebouncedRealtimePull() {
        realtimeDebounceJob?.cancel()
        realtimeDebounceJob = scope.launch {
            if (realtimeDebounceMillis > 0L) {
                delay(realtimeDebounceMillis)
            }
            if (connectivityObserver.isOnline.value) {
                syncNow(
                    trigger = SyncTrigger.REALTIME_EVENT,
                    forceRetry = false,
                    fullPull = false,
                )
            }
        }
    }

    companion object {
        private const val DEFAULT_LOCAL_CHANGE_DEBOUNCE_MS = 350L
        private const val DEFAULT_REALTIME_DEBOUNCE_MS = 150L
        private const val DEFAULT_FOREGROUND_POLL_INTERVAL_MS = 15_000L
    }
}
