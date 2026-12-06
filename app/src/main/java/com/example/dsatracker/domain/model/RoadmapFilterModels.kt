package com.example.dsatracker.domain.model

import java.util.Locale

/**
 * Supported sorting modes for DSA roadmap search and filtering.
 * Original roadmap order is always the default and never mutates stored records.
 */
enum class ProblemSortOption {
    ORIGINAL_ORDER,
    NAME_ASC,
    DIFFICULTY_ASC,
    DIFFICULTY_DESC,
}

/**
 * Combined search, filter, and sorting state for roadmap exploration.
 */
data class ProblemFilterCriteria(
    val searchQuery: String = "",
    val selectedPhase: String? = null,
    val selectedTopic: String? = null,
    val selectedSubtopic: String? = null,
    val selectedPlatform: String? = null,
    val selectedDifficulties: Set<String> = emptySet(),
    val selectedStatus: ProblemStatus? = null,
    val selectedRevisit: RevisitStatus? = null,
    val sortOption: ProblemSortOption = ProblemSortOption.ORIGINAL_ORDER,
) {
    val trimmedQuery: String get() = searchQuery.trim()
    val isSearchActive: Boolean get() = trimmedQuery.isNotEmpty()
    val hasNonDefaultSort: Boolean get() = sortOption != ProblemSortOption.ORIGINAL_ORDER

    val activeFilterCount: Int
        get() {
            var count = 0
            if (selectedPhase != null) count++
            if (selectedTopic != null) count++
            if (selectedSubtopic != null) count++
            if (selectedPlatform != null) count++
            if (selectedDifficulties.isNotEmpty()) count++
            if (selectedStatus != null) count++
            if (selectedRevisit != null) count++
            return count
        }

    val hasAnyFilter: Boolean get() = activeFilterCount > 0

    val isAnyCriteriaActive: Boolean
        get() = isSearchActive || hasAnyFilter || hasNonDefaultSort
}

/**
 * Authentic filter options derived strictly from actual Room master roadmap records.
 * Hierarchical options (topics and subtopics) dynamically narrow based on parent selections.
 */
data class AvailableFilterOptions(
    val phases: List<String> = emptyList(),
    val topics: List<String> = emptyList(),
    val subtopics: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
    val difficulties: List<String> = emptyList(),
)

/**
 * Pure, deterministic filtering, cascading option derivation, and sorting engine
 * operating exclusively on authentic master roadmap records and the active user's progress.
 */
object RoadmapFilterEngine {

    fun computeAvailableOptions(
        allProblems: List<MasterProblem>,
        selectedPhase: String?,
        selectedTopic: String?,
    ): AvailableFilterOptions {
        if (allProblems.isEmpty()) return AvailableFilterOptions()

        val ordered = ensureRoadmapOrder(allProblems)

        val phases = LinkedHashSet<String>()
        val topics = LinkedHashSet<String>()
        val subtopics = LinkedHashSet<String>()
        val platformCounts = HashMap<String, Int>()
        val difficulties = LinkedHashSet<String>()

        for (problem in ordered) {
            if (problem.phase.isNotBlank()) {
                phases += problem.phase
            }

            val matchesPhase = selectedPhase == null || problem.phase == selectedPhase
            if (matchesPhase && problem.topic.isNotBlank()) {
                topics += problem.topic
            }

            val matchesTopic = selectedTopic == null || problem.topic == selectedTopic
            if (matchesPhase && matchesTopic && problem.subtopic.isNotBlank()) {
                subtopics += problem.subtopic
            }

            val platformKey = normalizePlatform(problem.platform)
            platformCounts[platformKey] = (platformCounts[platformKey] ?: 0) + 1

            val diff = problem.difficulty.trim()
            if (diff.isNotEmpty()) {
                difficulties += diff
            }
        }

        val sortedPlatforms = platformCounts.entries
            .sortedWith(
                compareBy<Map.Entry<String, Int>> { it.key == PlatformIdentifier.PLATFORM_UNKNOWN }
                    .thenByDescending { it.value }
                    .thenBy { it.key },
            )
            .map { it.key }

        val sortedDifficulties = difficulties.sortedWith(
            compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it },
        )

        return AvailableFilterOptions(
            phases = phases.toList(),
            topics = topics.toList(),
            subtopics = subtopics.toList(),
            platforms = sortedPlatforms,
            difficulties = sortedDifficulties,
        )
    }

    /**
     * Applies search query, all active filters (AND across dimensions, OR across selected difficulties),
     * and the active sorting mode without mutating any original MasterProblem records.
     *
     * Missing user progress rows are always treated as ProblemStatus.NOT_ATTEMPTED and
     * RevisitStatus.NOT_ATTEMPTED.
     */
    fun applyFiltersAndSort(
        allProblems: List<MasterProblem>,
        criteria: ProblemFilterCriteria,
        progressByProblemId: Map<Long, UserProgress>,
        expectedUserId: Long? = null,
    ): List<MasterProblem> {
        if (allProblems.isEmpty()) return emptyList()

        // Defensive user isolation guard: ignore any map entry that does not belong to expectedUserId
        val scopedProgress = if (expectedUserId != null) {
            progressByProblemId.filterValues { it.userId == expectedUserId }
        } else {
            progressByProblemId
        }

        val orderedBase = ensureRoadmapOrder(allProblems)

        val searchBase = if (criteria.isSearchActive) {
            RoadmapSearchMatcher.filter(
                problems = orderedBase,
                rawQuery = criteria.trimmedQuery,
                progressByProblemId = scopedProgress,
            )
        } else {
            orderedBase
        }

        val filtered = if (!criteria.hasAnyFilter) {
            searchBase
        } else {
            searchBase.filter { problem ->
                matchesAllFilters(
                    problem = problem,
                    criteria = criteria,
                    progress = scopedProgress[problem.problemId],
                )
            }
        }

        return applySort(filtered, criteria.sortOption)
    }

    private fun matchesAllFilters(
        problem: MasterProblem,
        criteria: ProblemFilterCriteria,
        progress: UserProgress?,
    ): Boolean {
        if (criteria.selectedPhase != null && problem.phase != criteria.selectedPhase) {
            return false
        }
        if (criteria.selectedTopic != null && problem.topic != criteria.selectedTopic) {
            return false
        }
        if (criteria.selectedSubtopic != null && problem.subtopic != criteria.selectedSubtopic) {
            return false
        }
        if (criteria.selectedPlatform != null) {
            val normalizedPlatform = normalizePlatform(problem.platform)
            if (!normalizedPlatform.equals(criteria.selectedPlatform, ignoreCase = true)) {
                return false
            }
        }
        if (criteria.selectedDifficulties.isNotEmpty()) {
            val normalizedDifficulty = problem.difficulty.trim()
            if (normalizedDifficulty !in criteria.selectedDifficulties) {
                return false
            }
        }
        if (criteria.selectedStatus != null) {
            val effectiveStatus = progress?.status ?: ProblemStatus.NOT_ATTEMPTED
            if (effectiveStatus != criteria.selectedStatus) {
                return false
            }
        }
        if (criteria.selectedRevisit != null) {
            val effectiveRevisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED
            if (effectiveRevisit != criteria.selectedRevisit) {
                return false
            }
        }
        return true
    }

    private fun applySort(
        problems: List<MasterProblem>,
        sortOption: ProblemSortOption,
    ): List<MasterProblem> {
        return when (sortOption) {
            ProblemSortOption.ORIGINAL_ORDER -> problems
            ProblemSortOption.NAME_ASC -> problems.sortedWith(
                compareBy<MasterProblem> { it.problemName.trim().lowercase(Locale.US) }
                    .thenBy { it.orderIndex }
                    .thenBy { it.serialNo },
            )
            ProblemSortOption.DIFFICULTY_ASC -> problems.sortedWith(
                compareBy<MasterProblem> { it.difficulty.trim().toIntOrNull() ?: Int.MAX_VALUE }
                    .thenBy { it.orderIndex }
                    .thenBy { it.serialNo },
            )
            ProblemSortOption.DIFFICULTY_DESC -> problems.sortedWith(
                compareByDescending<MasterProblem> { it.difficulty.trim().toIntOrNull() ?: Int.MIN_VALUE }
                    .thenBy { it.orderIndex }
                    .thenBy { it.serialNo },
            )
        }
    }

    private fun ensureRoadmapOrder(problems: List<MasterProblem>): List<MasterProblem> {
        for (i in 1 until problems.size) {
            val prev = problems[i - 1]
            val curr = problems[i]
            if (curr.orderIndex < prev.orderIndex ||
                (curr.orderIndex == prev.orderIndex && curr.serialNo < prev.serialNo)
            ) {
                return problems.sortedWith(
                    compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo },
                )
            }
        }
        return problems
    }

    fun normalizePlatform(rawPlatform: String): String =
        rawPlatform.trim().ifEmpty { PlatformIdentifier.PLATFORM_UNKNOWN }
}
