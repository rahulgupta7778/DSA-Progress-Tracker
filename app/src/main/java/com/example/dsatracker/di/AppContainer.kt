package com.example.dsatracker.di

import android.content.Context
import androidx.room.withTransaction
import com.example.dsatracker.data.backup.BackupRestoreEngine
import com.example.dsatracker.data.database.DsaTrackerDatabase
import com.example.dsatracker.data.database.RoadmapSeeder
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.remote.AppUpdateChecker
import com.example.dsatracker.data.remote.CloudProgressGateway
import com.example.dsatracker.data.remote.GitHubAppUpdateChecker
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.data.remote.SupabaseAuthGatewayImpl
import com.example.dsatracker.data.remote.SupabaseClientProvider
import com.example.dsatracker.data.remote.SupabaseProgressSyncGatewayImpl
import com.example.dsatracker.data.repository.BackupRepositoryImpl
import com.example.dsatracker.data.repository.PreferencesRepositoryImpl
import com.example.dsatracker.data.repository.ProgressRepositoryImpl
import com.example.dsatracker.data.repository.RoadmapRepositoryImpl
import com.example.dsatracker.data.repository.SyncRepositoryImpl
import com.example.dsatracker.data.repository.UserRepositoryImpl
import com.example.dsatracker.data.sync.AndroidConnectivityMonitor
import com.example.dsatracker.data.sync.CloudProfileSyncDelegate
import com.example.dsatracker.data.sync.ConnectivityObserver
import com.example.dsatracker.data.sync.DataStoreReplacementGenerationStore
import com.example.dsatracker.data.sync.ProfileSyncDelegate
import com.example.dsatracker.data.sync.ProgressSyncEngine
import com.example.dsatracker.data.sync.ReplacementGenerationStore
import com.example.dsatracker.data.sync.SyncTransactionRunner
import com.example.dsatracker.data.sync.SyncWorkScheduler
import com.example.dsatracker.data.sync.WorkManagerSyncScheduler
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.repository.BackupRepository
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.flow.first

/**
 * Manual Dependency Injection container for DSA Tracker.
 * Keeps creation of Room, DataStore, Supabase client, Sync Engine, Seeder, and Repositories cleanly decoupled from UI classes.
 */
interface AppContainer {
    val supabaseClientProvider: SupabaseClientProvider
    val userRepository: UserRepository
    val roadmapRepository: RoadmapRepository
    val progressRepository: ProgressRepository
    val preferencesRepository: PreferencesRepository
    val syncRepository: SyncRepository
    val backupRepository: BackupRepository
    val appUpdateChecker: AppUpdateChecker
}

class DefaultAppContainer(context: Context) : AppContainer {

    private val appContext = context.applicationContext

    private val database: DsaTrackerDatabase by lazy {
        DsaTrackerDatabase.getInstance(appContext)
    }

    private val transactionRunner: SyncTransactionRunner by lazy {
        object : SyncTransactionRunner {
            override suspend fun <T> runInTransaction(block: suspend () -> T): T {
                return database.withTransaction { block() }
            }
        }
    }

    private val preferencesDataStore: AppPreferencesDataStore by lazy {
        AppPreferencesDataStore(appContext)
    }

    override val supabaseClientProvider: SupabaseClientProvider by lazy {
        SupabaseClientProvider()
    }

    private val supabaseAuthGateway: SupabaseAuthGateway by lazy {
        SupabaseAuthGatewayImpl(clientProvider = supabaseClientProvider)
    }

    private val cloudProgressGateway: CloudProgressGateway by lazy {
        SupabaseProgressSyncGatewayImpl(clientProvider = supabaseClientProvider)
    }

    private val connectivityObserver: ConnectivityObserver by lazy {
        AndroidConnectivityMonitor(appContext)
    }

    private val syncWorkScheduler: SyncWorkScheduler by lazy {
        WorkManagerSyncScheduler(appContext)
    }

    private val replacementGenerationStore: ReplacementGenerationStore by lazy {
        DataStoreReplacementGenerationStore(preferencesDataStore = preferencesDataStore)
    }

    private val profileSyncDelegate: ProfileSyncDelegate by lazy {
        CloudProfileSyncDelegate(
            userDao = database.userDao(),
            preferencesDataStore = preferencesDataStore,
            supabaseAuthGateway = supabaseAuthGateway,
        )
    }

    private val progressSyncEngine: ProgressSyncEngine by lazy {
        ProgressSyncEngine(
            userDao = database.userDao(),
            userProgressDao = database.userProgressDao(),
            syncDao = database.syncDao(),
            cloudGateway = cloudProgressGateway,
            transactionRunner = transactionRunner,
            profileSyncDelegate = profileSyncDelegate,
            replacementGenerationStore = replacementGenerationStore,
        )
    }

    private val roadmapSeeder: RoadmapSeeder by lazy {
        RoadmapSeeder(
            context = appContext,
            database = database,
            preferencesDataStore = preferencesDataStore,
        )
    }

    override val userRepository: UserRepository by lazy {
        UserRepositoryImpl(
            userDao = database.userDao(),
            preferencesDataStore = preferencesDataStore,
            userProgressDao = database.userProgressDao(),
            syncDao = database.syncDao(),
            supabaseAuthGateway = supabaseAuthGateway,
            onCloudSessionReady = { syncRepository.onSessionAuthenticated() },
            onUserSignedOutCallback = { syncRepository.onUserSignedOut() },
            onLocalProfileUpdated = { userId -> syncRepository.onLocalProfileUpdated(userId) },
        )
    }

    override val roadmapRepository: RoadmapRepository by lazy {
        RoadmapRepositoryImpl(
            masterProblemDao = database.masterProblemDao(),
            roadmapSeeder = roadmapSeeder,
        )
    }

    override val progressRepository: ProgressRepository by lazy {
        ProgressRepositoryImpl(
            masterProblemDao = database.masterProblemDao(),
            userProgressDao = database.userProgressDao(),
            syncDao = database.syncDao(),
            transactionRunner = transactionRunner,
            replacementGenerationStore = replacementGenerationStore,
            onProgressMutated = { userId -> syncRepository.onLocalProgressUpdated(userId) },
        )
    }

    override val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepositoryImpl(
            preferencesDataStore = preferencesDataStore,
        )
    }

    override val syncRepository: SyncRepository by lazy {
        SyncRepositoryImpl(
            userRepository = userRepository,
            syncDao = database.syncDao(),
            syncEngine = progressSyncEngine,
            cloudGateway = cloudProgressGateway,
            connectivityObserver = connectivityObserver,
            workScheduler = syncWorkScheduler,
            replacementGenerationStore = replacementGenerationStore,
        )
    }

    private val backupRestoreEngine: BackupRestoreEngine by lazy {
        BackupRestoreEngine(
            userDao = database.userDao(),
            masterProblemDao = database.masterProblemDao(),
            userProgressDao = database.userProgressDao(),
            syncDao = database.syncDao(),
            cloudGateway = cloudProgressGateway,
            transactionRunner = transactionRunner,
            roadmapVersionProvider = { preferencesDataStore.seededRoadmapVersion.first() },
            syncBeforeExport = {
                syncRepository.syncNow(
                    trigger = SyncTrigger.MANUAL,
                    forceRetry = false,
                    fullPull = true,
                )
            },
            replacementGenerationStore = replacementGenerationStore,
            fetchAuthoritativeReplaceVersion = {
                supabaseAuthGateway.fetchLiveCloudProfile().getOrNull()?.progressReplaceVersion
            },
        )
    }

    override val backupRepository: BackupRepository by lazy {
        BackupRepositoryImpl(
            userRepository = userRepository,
            backupRestoreEngine = backupRestoreEngine,
        )
    }

    override val appUpdateChecker: AppUpdateChecker by lazy {
        GitHubAppUpdateChecker()
    }
}
