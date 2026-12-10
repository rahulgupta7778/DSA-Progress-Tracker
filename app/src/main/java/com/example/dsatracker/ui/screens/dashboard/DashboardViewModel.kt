package com.example.dsatracker.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.data.remote.AppUpdateCheckResult
import com.example.dsatracker.data.remote.AppUpdateChecker
import com.example.dsatracker.domain.model.ActivityConsistencySummary
import com.example.dsatracker.domain.model.BadgeEvaluator
import com.example.dsatracker.domain.model.CompletionMilestone
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.FocusProblemSelector
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.UpNextProblem
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
        val upNextProblem: UpNextProblem? = null,
    ) : DashboardUiState
    data object NoProfile : DashboardUiState
}

class DashboardViewModel(
    userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
    private val syncRepository: SyncRepository? = null,
    private val preferencesRepository: PreferencesRepository? = null,
    private val appUpdateChecker: AppUpdateChecker? = null,
    private val roadmapRepository: RoadmapRepository? = null,
) : ViewModel() {

    private val syncStatusFlow = syncRepository?.observeSyncStatus() ?: flowOf(SyncStatusSnapshot())
    private val dismissedUpdateFlow = preferencesRepository?.dismissedUpdateVersion ?: flowOf(null)
    private val masterProblemsFlow = roadmapRepository?.observeMasterProblems() ?: flowOf(emptyList())
    private val latestAvailableRelease = MutableStateFlow<AppReleaseInfo?>(null)
    private val installedVersion: String = appUpdateChecker?.installedVersion ?: BuildConfig.VERSION_NAME

    private val _celebrations = MutableSharedFlow<CompletionMilestone>(extraBufferCapacity = 4)
    val celebrations: SharedFlow<CompletionMilestone> = _celebrations.asSharedFlow()

    @Volatile
    private var latestUserId: Long? = null

    @Volatile
    private var latestMasterProblems: List<MasterProblem> = emptyList()

    @Volatile
    private var latestProgressMap: Map<Long, UserProgress> = emptyMap()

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
                latestUserId = null
                latestProgressMap = emptyMap()
                flowOf(DashboardUiState.NoProfile)
            } else {
                latestUserId = user.userId
                val focusFlow = combine(
                    masterProblemsFlow,
                    progressRepository.observeProgressMapForUser(user.userId),
                ) { problems, progressMap ->
                    latestMasterProblems = problems
                    latestProgressMap = progressMap
                    FocusProblemSelector.selectUpNextProblem(problems, progressMap)
                }

                combine(
                    progressRepository.observeProgressAnalytics(user.userId),
                    syncStatusFlow,
                    latestAvailableRelease,
                    dismissedUpdateFlow,
                    focusFlow,
                ) { analytics, syncStatus, latestRelease, dismissedVersion, upNextProblem ->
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
                        upNextProblem = upNextProblem,
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DashboardUiState.Loading,
        )

    fun markUpNextDone(problem: MasterProblem) {
        val userId = latestUserId ?: return
        val unlocksBadge = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = problem.problemId,
            masterProblems = latestMasterProblems,
            progressMapBefore = latestProgressMap,
            nextStatus = ProblemStatus.DONE,
        ) != null
        val milestone = if (unlocksBadge) {
            null
        } else {
            FocusProblemSelector.detectCompletionMilestone(
                problem = problem,
                masterProblems = latestMasterProblems,
                progressMapBefore = latestProgressMap,
                nextStatus = ProblemStatus.DONE,
            )
        }
        viewModelScope.launch {
            val result = progressRepository.updateProblemStatus(
                userId = userId,
                problemId = problem.problemId,
                status = ProblemStatus.DONE,
            )
            if (result.isSuccess && milestone != null) {
                _celebrations.tryEmit(milestone)
            }
        }
    }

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
            roadmapRepository: RoadmapRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DashboardViewModel(
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                    syncRepository = syncRepository,
                    preferencesRepository = preferencesRepository,
                    appUpdateChecker = appUpdateChecker,
                    roadmapRepository = roadmapRepository,
                ) as T
            }
        }
    }
}
