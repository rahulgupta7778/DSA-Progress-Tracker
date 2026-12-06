package com.example.dsatracker.ui.screens.roadmap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RoadmapHierarchyBuilder
import com.example.dsatracker.domain.model.RoadmapSearchMatcher
import com.example.dsatracker.domain.model.RoadmapTopicSummary
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PhaseDetailUiState {
    data object Loading : PhaseDetailUiState
    data class Empty(val phaseName: String) : PhaseDetailUiState
    data class Content(
        val phaseName: String,
        val totalProblems: Int,
        val topics: List<RoadmapTopicSummary>,
        val searchQuery: String = "",
        val searchResults: List<MasterProblem> = emptyList(),
        val activeUserId: Long? = null,
        val progressByProblemId: Map<Long, UserProgress> = emptyMap(),
    ) : PhaseDetailUiState {
        val isSearchActive: Boolean get() = searchQuery.trim().isNotEmpty()

        fun statusForProblem(problemId: Long): ProblemStatus =
            progressByProblemId[problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED
    }
    data class Error(val phaseName: String, val message: String) : PhaseDetailUiState
}

private sealed interface PhaseLoadResult {
    data class Loaded(
        val problems: List<MasterProblem>,
        val topics: List<RoadmapTopicSummary>,
    ) : PhaseLoadResult
    data class Failed(val message: String) : PhaseLoadResult
}

private data class PhaseUserProgressSnapshot(
    val userId: Long?,
    val progressByProblemId: Map<Long, UserProgress>,
)

class PhaseDetailViewModel(
    private val phaseName: String,
    roadmapRepository: RoadmapRepository,
    userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
) : ViewModel() {

    private val searchQueryFlow = MutableStateFlow("")
    private val errorFeedbackFlow = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorFeedback: SharedFlow<String> = errorFeedbackFlow.asSharedFlow()

    private val phaseDataFlow = roadmapRepository
        .observeProblemsByPhase(phaseName)
        .map<List<MasterProblem>, PhaseLoadResult> { problems ->
            PhaseLoadResult.Loaded(
                problems = problems,
                topics = RoadmapHierarchyBuilder.buildTopicsForPhase(phaseName, problems),
            )
        }
        .catch { error ->
            emit(PhaseLoadResult.Failed(error.message ?: "Unable to load topics for this phase."))
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val userProgressFlow = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(PhaseUserProgressSnapshot(userId = null, progressByProblemId = emptyMap()))
            } else {
                progressRepository.observeProgressMapForUser(user.userId)
                    .map { progressMap ->
                        PhaseUserProgressSnapshot(
                            userId = user.userId,
                            progressByProblemId = progressMap,
                        )
                    }
                    .catch {
                        emit(PhaseUserProgressSnapshot(userId = user.userId, progressByProblemId = emptyMap()))
                    }
            }
        }

    val uiState: StateFlow<PhaseDetailUiState> = combine(
        phaseDataFlow,
        searchQueryFlow,
        userProgressFlow,
    ) { loadResult, query, progressSnapshot ->
        when (loadResult) {
            is PhaseLoadResult.Failed -> PhaseDetailUiState.Error(
                phaseName = phaseName,
                message = loadResult.message,
            )

            is PhaseLoadResult.Loaded -> {
                if (loadResult.problems.isEmpty()) {
                    PhaseDetailUiState.Empty(phaseName)
                } else {
                    val searchResults = if (query.trim().isEmpty()) {
                        emptyList()
                    } else {
                        RoadmapSearchMatcher.filter(
                            problems = loadResult.problems,
                            rawQuery = query,
                            progressByProblemId = progressSnapshot.progressByProblemId,
                        )
                    }
                    PhaseDetailUiState.Content(
                        phaseName = phaseName,
                        totalProblems = loadResult.problems.size,
                        topics = loadResult.topics,
                        searchQuery = query,
                        searchResults = searchResults,
                        activeUserId = progressSnapshot.userId,
                        progressByProblemId = progressSnapshot.progressByProblemId,
                    )
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PhaseDetailUiState.Loading,
    )

    fun onSearchQueryChanged(query: String) {
        searchQueryFlow.value = query
    }

    fun clearSearch() {
        searchQueryFlow.value = ""
    }

    fun updateProblemStatus(problemId: Long, status: ProblemStatus) {
        val currentState = uiState.value as? PhaseDetailUiState.Content ?: return
        val userId = currentState.activeUserId ?: return
        viewModelScope.launch {
            progressRepository.updateProblemStatus(
                userId = userId,
                problemId = problemId,
                status = status,
            ).onFailure { error ->
                errorFeedbackFlow.tryEmit(error.message ?: "Unable to save progress locally.")
            }
        }
    }

    companion object {
        fun factory(
            phaseName: String,
            roadmapRepository: RoadmapRepository,
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PhaseDetailViewModel(
                    phaseName = phaseName,
                    roadmapRepository = roadmapRepository,
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
