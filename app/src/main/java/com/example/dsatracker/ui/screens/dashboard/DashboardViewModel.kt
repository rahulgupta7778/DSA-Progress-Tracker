package com.example.dsatracker.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.PlatformProgressItem
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
        val syncStatus: SyncStatusSnapshot = SyncStatusSnapshot(),
    ) : DashboardUiState
    data object NoProfile : DashboardUiState
}

class DashboardViewModel(
    userRepository: UserRepository,
    progressRepository: ProgressRepository,
    private val syncRepository: SyncRepository? = null,
) : ViewModel() {

    private val syncStatusFlow = syncRepository?.observeSyncStatus() ?: flowOf(SyncStatusSnapshot())

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<DashboardUiState> = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(DashboardUiState.NoProfile)
            } else {
                combine(
                    progressRepository.observeProgressAnalytics(user.userId),
                    syncStatusFlow,
                ) { analytics, syncStatus ->
                    DashboardUiState.Content(
                        user = user,
                        summary = DashboardSummary(
                            totalProblems = analytics.totalProblems,
                            solvedProblems = analytics.completedProblems,
                            remainingProblems = analytics.remainingProblems,
                            isRoadmapInitialized = analytics.totalProblems > 0,
                        ),
                        platformProgress = analytics.platformProgress,
                        syncStatus = syncStatus,
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = DashboardUiState.Loading,
        )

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
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DashboardViewModel(
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                    syncRepository = syncRepository,
                ) as T
            }
        }
    }
}
