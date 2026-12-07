package com.example.dsatracker.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.data.remote.AppUpdateCheckResult
import com.example.dsatracker.data.remote.AppUpdateChecker
import com.example.dsatracker.domain.model.ActivityConsistencySummary
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DashboardUiState {
    data object Loading : DashboardUiState
    data class Content(
        val user: UserProfile,
        val summary: DashboardSummary,
        val platformProgress: List<PlatformProgressItem> = emptyList(),
        val activityConsistency: ActivityConsistencySummary = ActivityConsistencySummary.EMPTY,
        val syncStatus: SyncStatusSnapshot = SyncStatusSnapshot(),
        val installedVersion: String = BuildConfig.VERSION_NAME,
        val availableUpdate: AppReleaseInfo? = null,
    ) : DashboardUiState
    data object NoProfile : DashboardUiState
}

class DashboardViewModel(
    userRepository: UserRepository,
    progressRepository: ProgressRepository,
    private val syncRepository: SyncRepository? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val appUpdateChecker: AppUpdateChecker? = null,
) : ViewModel() {

    private val syncStatusFlow = syncRepository?.observeSyncStatus() ?: flowOf(SyncStatusSnapshot())
    private val dismissedUpdateFlow = preferencesRepository?.dismissedUpdateVersion ?: flowOf(null)
    private val latestAvailableRelease = MutableStateFlow<AppReleaseInfo?>(null)
    private val installedVersion: String = appUpdateChecker?.installedVersion ?: BuildConfig.VERSION_NAME

    init {
        if (appUpdateChecker != null) {
            viewModelScope.launch {
                val result = runCatching { appUpdateChecker.checkForUpdates() }.getOrNull()
                if (result is AppUpdateCheckResult.UpdateAvailable) {
                    latestAvailableRelease.value = result.release
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<DashboardUiState> = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(DashboardUiState.NoProfile)
            } else {
                combine(
                    progressRepository.observeProgressAnalytics(user.userId),
                    syncStatusFlow,
                    latestAvailableRelease,
                    dismissedUpdateFlow,
                ) { analytics, syncStatus, latestRelease, dismissedVersion ->
                    val visibleUpdate = latestRelease?.takeIf { release ->
                        dismissedVersion.isNullOrBlank() ||
                            !dismissedVersion.equals(release.versionTag, ignoreCase = true)
                    }
                    DashboardUiState.Content(
                        user = user,
                        summary = DashboardSummary(
                            totalProblems = analytics.totalProblems,
                            solvedProblems = analytics.completedProblems,
                            remainingProblems = analytics.remainingProblems,
                            isRoadmapInitialized = analytics.totalProblems > 0,
                        ),
                        platformProgress = analytics.platformProgress,
                        activityConsistency = analytics.activityConsistency,
                        syncStatus = syncStatus,
                        installedVersion = installedVersion,
                        availableUpdate = visibleUpdate,
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DashboardUiState.Loading,
        )

    fun dismissAvailableUpdate(versionTag: String) {
        viewModelScope.launch {
            preferencesRepository?.setDismissedUpdateVersion(versionTag)
            if (latestAvailableRelease.value?.versionTag.equals(versionTag, ignoreCase = true)) {
                latestAvailableRelease.value = null
            }
        }
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            syncRepository?.syncNow(
                trigger = SyncTrigger.MANUAL,
                forceRetry = true,
                fullPull = true,
            )
        }
    }

    fun reapplySupersededOfflineEdits() {
        viewModelScope.launch {
            syncRepository?.reapplySupersededOfflineEdits()
        }
    }

    fun discardSupersededOfflineEdits() {
        viewModelScope.launch {
            syncRepository?.discardSupersededOfflineEdits()
        }
    }

    companion object {
        fun factory(
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
            syncRepository: SyncRepository? = null,
            preferencesRepository: PreferencesRepository? = null,
            appUpdateChecker: AppUpdateChecker? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DashboardViewModel(
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                    syncRepository = syncRepository,
                    preferencesRepository = preferencesRepository,
                    appUpdateChecker = appUpdateChecker,
                ) as T
            }
        }
    }
}
