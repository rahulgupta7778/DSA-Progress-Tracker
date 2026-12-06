package com.example.dsatracker.ui.screens.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

sealed interface ProgressDashboardUiState {
    data object Loading : ProgressDashboardUiState
    data object NoActiveUser : ProgressDashboardUiState
    data class EmptyRoadmap(val user: UserProfile) : ProgressDashboardUiState
    data class Error(val message: String) : ProgressDashboardUiState
    data class Content(
        val user: UserProfile,
        val analytics: ProgressDashboardAnalytics,
        val isTopicsExpanded: Boolean,
        val expandedRevisitFilter: RevisitStatus?,
    ) : ProgressDashboardUiState
}

private sealed interface AnalyticsLoadState {
    data object NoUser : AnalyticsLoadState
    data class Loaded(
        val user: UserProfile,
        val analytics: ProgressDashboardAnalytics,
    ) : AnalyticsLoadState
    data class Failed(val message: String) : AnalyticsLoadState
}

class ProgressDashboardViewModel(
    userRepository: UserRepository,
    progressRepository: ProgressRepository,
) : ViewModel() {

    private val isTopicsExpandedFlow = MutableStateFlow(false)
    private val expandedRevisitFilterFlow = MutableStateFlow<RevisitStatus?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val analyticsLoadFlow = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(AnalyticsLoadState.NoUser)
            } else {
                progressRepository.observeProgressAnalytics(user.userId)
                    .map<ProgressDashboardAnalytics, AnalyticsLoadState> { analytics ->
                        AnalyticsLoadState.Loaded(
                            user = user,
                            analytics = analytics,
                        )
                    }
                    .catch { error ->
                        emit(
                            AnalyticsLoadState.Failed(
                                error.message ?: "Unable to calculate progress analytics from local database.",
                            ),
                        )
                    }
            }
        }
        .catch { error ->
            emit(
                AnalyticsLoadState.Failed(
                    error.message ?: "Unable to load active user profile.",
                ),
            )
        }

    val uiState: StateFlow<ProgressDashboardUiState> = combine(
        analyticsLoadFlow,
        isTopicsExpandedFlow,
        expandedRevisitFilterFlow,
    ) { loadState, topicsExpanded, expandedRevisit ->
        when (loadState) {
            is AnalyticsLoadState.NoUser -> ProgressDashboardUiState.NoActiveUser
            is AnalyticsLoadState.Failed -> ProgressDashboardUiState.Error(loadState.message)
            is AnalyticsLoadState.Loaded -> {
                if (loadState.analytics.isRoadmapEmpty) {
                    ProgressDashboardUiState.EmptyRoadmap(loadState.user)
                } else {
                    val activeRevisitFilter = expandedRevisit?.takeIf { filter ->
                        loadState.analytics.problemsForRevisit(filter).isNotEmpty()
                    }
                    ProgressDashboardUiState.Content(
                        user = loadState.user,
                        analytics = loadState.analytics,
                        isTopicsExpanded = topicsExpanded,
                        expandedRevisitFilter = activeRevisitFilter,
                    )
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProgressDashboardUiState.Loading,
    )

    fun toggleTopicsExpanded() {
        isTopicsExpandedFlow.update { !it }
    }

    fun toggleRevisitProblemList(revisitStatus: RevisitStatus) {
        if (revisitStatus != RevisitStatus.REVISIT && revisitStatus != RevisitStatus.CAN_REVISIT) return
        expandedRevisitFilterFlow.update { current ->
            if (current == revisitStatus) null else revisitStatus
        }
    }

    companion object {
        fun factory(
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProgressDashboardViewModel(
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
