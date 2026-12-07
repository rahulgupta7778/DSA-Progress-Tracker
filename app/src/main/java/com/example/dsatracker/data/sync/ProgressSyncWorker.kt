package com.example.dsatracker.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.DsaTrackerApplication
import com.example.dsatracker.domain.model.SyncRunResult
import com.example.dsatracker.domain.model.SyncTrigger
import java.util.concurrent.TimeUnit

/**
 * Abstraction over WorkManager scheduling so sync coordination can be verified in JVM tests
 * without requiring Android WorkManager runtime initialization.
 */
interface SyncWorkScheduler {
    fun enqueueOneTimeSync()
    fun schedulePeriodicSync()
    fun cancelScheduledSync()
}

/**
 * Background WorkManager worker that synchronizes pending local changes and downloads
 * cross-device cloud updates whenever network connectivity is available.
 */
class ProgressSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? DsaTrackerApplication ?: return Result.failure()
        val syncRepository = app.appContainer.syncRepository

        return when (
            syncRepository.syncNow(
                trigger = SyncTrigger.BACKGROUND_WORKER,
                forceRetry = false,
                fullPull = false,
            )
        ) {
            is SyncRunResult.Success,
            SyncRunResult.SkippedLocalOnly,
            SyncRunResult.SkippedNotConfigured,
            -> Result.success()

            SyncRunResult.SkippedOffline -> {
                if (runAttemptCount < MAX_WORKER_ATTEMPTS) Result.retry() else Result.success()
            }

            is SyncRunResult.TransientFailure -> {
                if (runAttemptCount < MAX_WORKER_ATTEMPTS) Result.retry() else Result.failure()
            }

            is SyncRunResult.AuthRequired,
            is SyncRunResult.AuthMismatch,
            is SyncRunResult.AccessRevoked,
            -> Result.failure()
        }
    }

    companion object {
        const val UNIQUE_ONE_TIME_WORK_NAME = "dsa_tracker_progress_sync_once"
        const val UNIQUE_PERIODIC_WORK_NAME = "dsa_tracker_progress_sync_periodic"
        private const val MAX_WORKER_ATTEMPTS = 3
    }
}

class WorkManagerSyncScheduler(
    context: Context,
) : SyncWorkScheduler {

    private val appContext = context.applicationContext

    private val connectedConstraints: Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    override fun enqueueOneTimeSync() {
        runCatching {
            val request = OneTimeWorkRequestBuilder<ProgressSyncWorker>()
                .setConstraints(connectedConstraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30L,
                    TimeUnit.SECONDS,
                )
                .build()

            WorkManager.getInstance(appContext).enqueueUniqueWork(
                ProgressSyncWorker.UNIQUE_ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }

    override fun schedulePeriodicSync() {
        runCatching {
            val periodicRequest = PeriodicWorkRequestBuilder<ProgressSyncWorker>(
                15L,
                TimeUnit.MINUTES,
            )
                .setConstraints(connectedConstraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30L,
                    TimeUnit.SECONDS,
                )
                .build()

            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                ProgressSyncWorker.UNIQUE_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest,
            )
        }
    }

    override fun cancelScheduledSync() {
        runCatching {
            val wm = WorkManager.getInstance(appContext)
            wm.cancelUniqueWork(ProgressSyncWorker.UNIQUE_ONE_TIME_WORK_NAME)
            wm.cancelUniqueWork(ProgressSyncWorker.UNIQUE_PERIODIC_WORK_NAME)
        }
    }
}
