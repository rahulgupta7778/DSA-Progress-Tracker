package com.example.dsatracker.ui.screens.roadmap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RoadmapHierarchyBuilder
import com.example.dsatracker.domain.model.RoadmapSearchMatcher
import com.example.dsatracker.domain.model.RoadmapSubtopicGroup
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface TopicProblemsUiState {
    data object Loading : TopicProblemsUiState
    data class Empty(
        val phaseName: String,
        val topicName: String,
    ) : TopicProblemsUiState
    data class Content(
        val phaseName: String,
        val topicName: String,
        val totalProblems: Int,
        val subtopics: List<RoadmapSubtopicGroup>,
        val collapsedSubtopics: Set<String>,
        val highlightedProblemId: Long?,
        val activeUserId: Long?,
        val progressByProblemId: Map<Long, UserProgress>,
        val searchQuery: String = "",
        val matchingProblemCount: Int = totalProblems,
    ) : TopicProblemsUiState {
        val isSearchActive: Boolean get() = searchQuery.trim().isNotEmpty()
        val areAllCollapsed: Boolean
            get() = subtopics.isNotEmpty() && subtopics.all { it.subtopicName in collapsedSubtopics }

        fun statusForProblem(problemId: Long): ProblemStatus =
            progressByProblemId[problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED
    }
    data class Error(
        val phaseName: String,
        val topicName: String,
        val message: String,
    ) : TopicProblemsUiState
}

private sealed interface TopicLoadResult {
    data class Loaded(val problems: List<MasterProblem>) : TopicLoadResult
    data class Failed(val message: String) : TopicLoadResult
}

private data class UserProgressMapSnapshot(
    val userId: Long?,
    val progressByProblemId: Map<Long, UserProgress>,
)

class TopicProblemsViewModel(
    private val phaseName: String,
    private val topicName: String,
    private val highlightedProblemId: Long?,
    roadmapRepository: RoadmapRepository,
    userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
) : ViewModel() {

    private val collapsedSubtopicsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val searchQueryFlow = MutableStateFlow("")
    private val errorFeedbackFlow = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorFeedback: SharedFlow<String> = errorFeedbackFlow.asSharedFlow()

    private val topicDataFlow = roadmapRepository
        .observeProblemsByPhaseAndTopic(phase = phaseName, topic = topicName)
        .map<List<MasterProblem>, TopicLoadResult> { problems ->
            TopicLoadResult.Loaded(problems = problems)
        }
        .catch { error ->
            emit(TopicLoadResult.Failed(error.message ?: "Unable to load problems for this topic."))
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val userProgressFlow = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(UserProgressMapSnapshot(userId = null, progressByProblemId = emptyMap()))
            } else {
                progressRepository.observeProgressMapForUser(user.userId)
                    .map { progressMap ->
                        UserProgressMapSnapshot(
                            userId = user.userId,
                            progressByProblemId = progressMap,
                        )
                    }
                    .catch {
                        emit(UserProgressMapSnapshot(userId = user.userId, progressByProblemId = emptyMap()))
                    }
            }
        }

    val uiState: StateFlow<TopicProblemsUiState> = combine(
        topicDataFlow,
        collapsedSubtopicsFlow,
        userProgressFlow,
        searchQueryFlow,
    ) { loadResult, collapsed, progressSnapshot, query ->
        when (loadResult) {
            is TopicLoadResult.Failed -> TopicProblemsUiState.Error(
                phaseName = phaseName,
                topicName = topicName,
                message = loadResult.message,
            )

            is TopicLoadResult.Loaded -> {
                if (loadResult.problems.isEmpty()) {
                    TopicProblemsUiState.Empty(
                        phaseName = phaseName,
                        topicName = topicName,
                    )
                } else {
                    val isSearching = query.trim().isNotEmpty()
                    val visibleProblems = if (isSearching) {
                        RoadmapSearchMatcher.filter(
                            problems = loadResult.problems,
                            rawQuery = query,
                            progressByProblemId = progressSnapshot.progressByProblemId,
                        )
                    } else {
                        loadResult.problems
                    }
                    val groups = RoadmapHierarchyBuilder.buildSubtopicGroups(visibleProblems)
                    TopicProblemsUiState.Content(
                        phaseName = phaseName,
                        topicName = topicName,
                        totalProblems = loadResult.problems.size,
                        subtopics = groups,
                        collapsedSubtopics = if (isSearching) emptySet() else collapsed,
                        highlightedProblemId = highlightedProblemId,
                        activeUserId = progressSnapshot.userId,
                        progressByProblemId = progressSnapshot.progressByProblemId,
                        searchQuery = query,
                        matchingProblemCount = visibleProblems.size,
                    )
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = TopicProblemsUiState.Loading,
    )

    fun onSearchQueryChanged(query: String) {
        searchQueryFlow.value = query
    }

    fun clearSearch() {
        searchQueryFlow.value = ""
    }

    fun toggleSubtopic(subtopicName: String) {
        collapsedSubtopicsFlow.update { current ->
            if (subtopicName in current) {
                current - subtopicName
            } else {
                current + subtopicName
            }
        }
    }

    fun toggleExpandOrCollapseAll() {
        val currentState = uiState.value as? TopicProblemsUiState.Content ?: return
        collapsedSubtopicsFlow.value = if (currentState.areAllCollapsed) {
            emptySet()
        } else {
            currentState.subtopics.map { it.subtopicName }.toSet()
        }
    }

    fun updateProblemStatus(problemId: Long, status: ProblemStatus) {
        val currentState = uiState.value as? TopicProblemsUiState.Content ?: return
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
            topicName: String,
            highlightedProblemId: Long?,
            roadmapRepository: RoadmapRepository,
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TopicProblemsViewModel(
                    phaseName = phaseName,
                    topicName = topicName,
                    highlightedProblemId = highlightedProblemId,
                    roadmapRepository = roadmapRepository,
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
