package com.example.dsatracker.ui.screens.roadmap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.AvailableFilterOptions
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemFilterCriteria
import com.example.dsatracker.domain.model.ProblemSortOption
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.RoadmapFilterEngine
import com.example.dsatracker.domain.model.RoadmapHierarchyBuilder
import com.example.dsatracker.domain.model.RoadmapPhaseSummary
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RoadmapViewMode {
    PHASES,
    ALL_PROBLEMS,
}

data class RoadmapOverviewUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val viewMode: RoadmapViewMode = RoadmapViewMode.PHASES,
    val phases: List<RoadmapPhaseSummary> = emptyList(),
    val totalProblems: Int = 0,
    val totalTopics: Int = 0,
    val searchQuery: String = "",
    val filterCriteria: ProblemFilterCriteria = ProblemFilterCriteria(),
    val availableFilters: AvailableFilterOptions = AvailableFilterOptions(),
    val filteredProblems: List<MasterProblem> = emptyList(),
    val searchResults: List<MasterProblem> = emptyList(),
    val activeUserId: Long? = null,
    val progressByProblemId: Map<Long, UserProgress> = emptyMap(),
) {
    val isSearchActive: Boolean get() = filterCriteria.isSearchActive
    val hasActiveFilters: Boolean get() = filterCriteria.hasAnyFilter
    val activeFilterCount: Int get() = filterCriteria.activeFilterCount
    val hasNonDefaultSort: Boolean get() = filterCriteria.hasNonDefaultSort
    val isResultsModeActive: Boolean get() = filterCriteria.isAnyCriteriaActive
    val isEmptyRoadmap: Boolean get() = !isLoading && errorMessage == null && phases.isEmpty()

    // Compatibility accessors preserving existing API across screens and tests
    val selectedStatusFilter: ProblemStatus? get() = filterCriteria.selectedStatus
    val selectedPlatformFilter: String? get() = filterCriteria.selectedPlatform
    val availablePlatforms: List<String> get() = availableFilters.platforms
    val filteredAllProblems: List<MasterProblem> get() = filteredProblems
    val hasActiveListFilters: Boolean
        get() = filterCriteria.hasAnyFilter || filterCriteria.hasNonDefaultSort

    fun statusForProblem(problemId: Long): ProblemStatus =
        progressByProblemId[problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED

    fun revisitForProblem(problemId: Long): RevisitStatus =
        progressByProblemId[problemId]?.revisit ?: RevisitStatus.NOT_ATTEMPTED
}

private data class RoadmapDataResult(
    val isLoading: Boolean,
    val problems: List<MasterProblem>,
    val phases: List<RoadmapPhaseSummary>,
    val totalProblems: Int,
    val totalTopics: Int,
    val errorMessage: String? = null,
)

private data class OverviewUserProgressSnapshot(
    val userId: Long?,
    val progressByProblemId: Map<Long, UserProgress>,
)

private data class CombinedControlState(
    val viewMode: RoadmapViewMode,
    val rawSearchQuery: String,
    val debouncedSearchQuery: String,
    val filterCriteria: ProblemFilterCriteria,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class RoadmapOverviewViewModel(
    roadmapRepository: RoadmapRepository,
    userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
    private val searchDebounceMs: Long = DEFAULT_SEARCH_DEBOUNCE_MS,
) : ViewModel() {

    private val viewModeFlow = MutableStateFlow(RoadmapViewMode.PHASES)
    private val rawSearchQueryFlow = MutableStateFlow("")
    private val filterCriteriaFlow = MutableStateFlow(ProblemFilterCriteria())
    private val errorFeedbackFlow = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorFeedback: SharedFlow<String> = errorFeedbackFlow.asSharedFlow()

    private val debouncedSearchQueryFlow = rawSearchQueryFlow
        .debounce { query -> if (query.isBlank()) 0L else searchDebounceMs }
        .distinctUntilChanged()

    private val roadmapDataFlow = roadmapRepository.observeMasterProblems()
        .map { problems ->
            val orderedProblems = problems.sortedWith(
                compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo },
            )
            val phases = RoadmapHierarchyBuilder.buildPhases(orderedProblems)
            RoadmapDataResult(
                isLoading = false,
                problems = orderedProblems,
                phases = phases,
                totalProblems = orderedProblems.size,
                totalTopics = phases.sumOf { it.topicCount },
                errorMessage = null,
            )
        }
        .catch { error ->
            emit(
                RoadmapDataResult(
                    isLoading = false,
                    problems = emptyList(),
                    phases = emptyList(),
                    totalProblems = 0,
                    totalTopics = 0,
                    errorMessage = error.message ?: "Unable to load roadmap from local database.",
                ),
            )
        }

    private val userProgressFlow = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(OverviewUserProgressSnapshot(userId = null, progressByProblemId = emptyMap()))
            } else {
                progressRepository.observeProgressMapForUser(user.userId)
                    .map { progressMap ->
                        OverviewUserProgressSnapshot(
                            userId = user.userId,
                            progressByProblemId = progressMap,
                        )
                    }
                    .catch {
                        emit(OverviewUserProgressSnapshot(userId = user.userId, progressByProblemId = emptyMap()))
                    }
            }
        }

    private val controlStateFlow = combine(
        viewModeFlow,
        rawSearchQueryFlow,
        debouncedSearchQueryFlow,
        filterCriteriaFlow,
    ) { mode, rawQuery, debouncedQuery, criteria ->
        CombinedControlState(
            viewMode = mode,
            rawSearchQuery = rawQuery,
            debouncedSearchQuery = debouncedQuery,
            filterCriteria = criteria,
        )
    }

    val uiState: StateFlow<RoadmapOverviewUiState> = combine(
        roadmapDataFlow,
        controlStateFlow,
        userProgressFlow,
    ) { roadmapData, controls, progressSnapshot ->
        val effectiveCriteria = controls.filterCriteria.copy(
            searchQuery = controls.debouncedSearchQuery,
        )

        val availableFilters = RoadmapFilterEngine.computeAvailableOptions(
            allProblems = roadmapData.problems,
            selectedPhase = effectiveCriteria.selectedPhase,
            selectedTopic = effectiveCriteria.selectedTopic,
        )

        val filteredProblems = RoadmapFilterEngine.applyFiltersAndSort(
            allProblems = roadmapData.problems,
            criteria = effectiveCriteria,
            progressByProblemId = progressSnapshot.progressByProblemId,
            expectedUserId = progressSnapshot.userId,
        )

        val searchResults = if (effectiveCriteria.isAnyCriteriaActive) {
            filteredProblems
        } else {
            emptyList()
        }

        RoadmapOverviewUiState(
            isLoading = roadmapData.isLoading,
            errorMessage = roadmapData.errorMessage,
            viewMode = controls.viewMode,
            phases = roadmapData.phases,
            totalProblems = roadmapData.totalProblems,
            totalTopics = roadmapData.totalTopics,
            searchQuery = controls.rawSearchQuery,
            filterCriteria = effectiveCriteria,
            availableFilters = availableFilters,
            filteredProblems = filteredProblems,
            searchResults = searchResults,
            activeUserId = progressSnapshot.userId,
            progressByProblemId = progressSnapshot.progressByProblemId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RoadmapOverviewUiState(isLoading = true),
    )

    fun selectViewMode(mode: RoadmapViewMode) {
        viewModeFlow.value = mode
    }

    fun onSearchQueryChanged(query: String) {
        rawSearchQueryFlow.value = query
    }

    fun clearSearch() {
        rawSearchQueryFlow.value = ""
    }

    fun selectPhaseFilter(phase: String?) {
        filterCriteriaFlow.update { current ->
            if (current.selectedPhase == phase) {
                current
            } else {
                current.copy(
                    selectedPhase = phase,
                    selectedTopic = null,
                    selectedSubtopic = null,
                )
            }
        }
    }

    fun selectTopicFilter(topic: String?) {
        filterCriteriaFlow.update { current ->
            if (current.selectedTopic == topic) {
                current
            } else {
                current.copy(
                    selectedTopic = topic,
                    selectedSubtopic = null,
                )
            }
        }
    }

    fun selectSubtopicFilter(subtopic: String?) {
        filterCriteriaFlow.update { current ->
            current.copy(selectedSubtopic = subtopic)
        }
    }

    fun selectPlatformFilter(platform: String?) {
        filterCriteriaFlow.update { current ->
            current.copy(selectedPlatform = platform)
        }
    }

    fun toggleDifficultyFilter(difficulty: String) {
        val normalized = difficulty.trim()
        if (normalized.isEmpty()) return
        filterCriteriaFlow.update { current ->
            val updated = if (normalized in current.selectedDifficulties) {
                current.selectedDifficulties - normalized
            } else {
                current.selectedDifficulties + normalized
            }
            current.copy(selectedDifficulties = updated)
        }
    }

    fun clearDifficultyFilter() {
        filterCriteriaFlow.update { current ->
            current.copy(selectedDifficulties = emptySet())
        }
    }

    fun selectStatusFilter(status: ProblemStatus?) {
        filterCriteriaFlow.update { current ->
            current.copy(selectedStatus = status)
        }
    }

    fun selectRevisitFilter(revisit: RevisitStatus?) {
        filterCriteriaFlow.update { current ->
            current.copy(selectedRevisit = revisit)
        }
    }

    fun selectSortOption(sortOption: ProblemSortOption) {
        filterCriteriaFlow.update { current ->
            current.copy(sortOption = sortOption)
        }
    }

    fun resetSortOption() {
        selectSortOption(ProblemSortOption.ORIGINAL_ORDER)
    }

    fun clearAllFilters() {
        rawSearchQueryFlow.value = ""
        filterCriteriaFlow.value = ProblemFilterCriteria()
    }

    fun clearAllListFilters() {
        clearAllFilters()
    }

    fun updateProblemStatus(problemId: Long, status: ProblemStatus) {
        val userId = uiState.value.activeUserId ?: return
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
        const val DEFAULT_SEARCH_DEBOUNCE_MS = 180L

        fun factory(
            roadmapRepository: RoadmapRepository,
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return RoadmapOverviewViewModel(
                        roadmapRepository = roadmapRepository,
                        userRepository = userRepository,
                        progressRepository = progressRepository,
                    ) as T
                }
            }
    }
}
