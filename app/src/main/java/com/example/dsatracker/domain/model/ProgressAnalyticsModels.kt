package com.example.dsatracker.domain.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Count and proportional share of authentic master problems currently in a specific [ProblemStatus]
 * for the active local user.
 */
data class StatusCountItem(
    val status: ProblemStatus,
    val count: Int,
    val fraction: Float,
)

/**
 * Count and proportional share of authentic master problems currently in a specific [RevisitStatus]
 * for the active local user.
 */
data class RevisitCountItem(
    val revisit: RevisitStatus,
    val count: Int,
    val fraction: Float,
)

/**
 * Phase-level completion breakdown derived strictly from master_problems and the active user's progress.
 */
data class PhaseProgressItem(
    val phaseIndex: Int,
    val phaseName: String,
    val totalProblems: Int,
    val completedProblems: Int,
    val remainingProblems: Int,
    val completionPercentage: Double,
    val completionFraction: Float,
)

/**
 * Topic-level completion breakdown preserving original roadmap ordering and parent phase association.
 */
data class TopicProgressItem(
    val phaseName: String,
    val topicName: String,
    val totalProblems: Int,
    val completedProblems: Int,
    val remainingProblems: Int,
    val completionPercentage: Double,
    val completionFraction: Float,
)

/**
 * Platform-level completion breakdown derived strictly from master_problems.platform
 * and the active user's Done statuses (e.g. LeetCode, GeeksforGeeks, CSES, HackerRank, Naukri).
 */
data class PlatformProgressItem(
    val platformName: String,
    val totalProblems: Int,
    val completedProblems: Int,
    val remainingProblems: Int,
    val completionPercentage: Double,
    val completionFraction: Float,
)

/**
 * Complete Progress Dashboard snapshot calculated strictly from Room master_problems
 * and user_progress records belonging to a single user.
 */
data class ProgressDashboardAnalytics(
    val totalProblems: Int,
    val completedProblems: Int,
    val remainingProblems: Int,
    val completionPercentage: Double,
    val completionFraction: Float,
    val statusDistribution: List<StatusCountItem>,
    val platformProgress: List<PlatformProgressItem>,
    val phaseProgress: List<PhaseProgressItem>,
    val topicProgress: List<TopicProgressItem>,
    val revisitDistribution: List<RevisitCountItem>,
    val revisitMarkedProblems: List<MasterProblem>,
    val canRevisitProblems: List<MasterProblem>,
    val activityConsistency: ActivityConsistencySummary = ActivityConsistencySummary.EMPTY,
) {
    val isRoadmapEmpty: Boolean get() = totalProblems == 0

    val revisitCount: Int
        get() = revisitDistribution.firstOrNull { it.revisit == RevisitStatus.REVISIT }?.count ?: 0

    val canRevisitCount: Int
        get() = revisitDistribution.firstOrNull { it.revisit == RevisitStatus.CAN_REVISIT }?.count ?: 0

    val hasAnyTrackedProgress: Boolean
        get() = statusDistribution.any { it.status != ProblemStatus.NOT_ATTEMPTED && it.count > 0 } ||
            revisitDistribution.any { it.revisit != RevisitStatus.NOT_ATTEMPTED && it.count > 0 }

    fun problemsForRevisit(revisit: RevisitStatus): List<MasterProblem> = when (revisit) {
        RevisitStatus.REVISIT -> revisitMarkedProblems
        RevisitStatus.CAN_REVISIT -> canRevisitProblems
        else -> emptyList()
    }
}

/**
 * Clean percentage formatting preserving sub-1% precision for large problem counts (e.g. 1/502 = 0.2%)
 * while rendering exact integers cleanly (0%, 25%, 100%).
 */
object ProgressPercentageFormatter {
    fun format(percentage: Double): String {
        val clamped = percentage.coerceIn(0.0, 100.0)
        if (clamped == 0.0) return "0%"
        if (clamped == 100.0) return "100%"
        val roundedOneDecimal = (clamped * 10.0).roundToInt() / 10.0
        val nearestInt = roundedOneDecimal.roundToInt()
        return if (abs(roundedOneDecimal - nearestInt) < 0.0001) {
            "$nearestInt%"
        } else {
            String.format(Locale.US, "%.1f%%", roundedOneDecimal)
        }
    }
}

/**
 * Pure domain analytics calculator.
 *
 * Guarantees:
 * - Every master problem is counted exactly once in statusDistribution and revisitDistribution.
 * - Master problems with no user_progress row default to ProblemStatus.NOT_ATTEMPTED and
 *   RevisitStatus.NOT_ATTEMPTED.
 * - Only ProblemStatus.DONE counts toward completedProblems (notes/revisit/other statuses never do).
 * - Division-by-zero is impossible when totalProblems == 0.
 * - Original workbook phase and topic ordering is preserved via LinkedHashMap over sorted problems.
 * - Cross-user records are excluded whenever expectedUserId is supplied.
 */
object ProgressAnalyticsCalculator {

    private class Counter(
        var total: Int = 0,
        var completed: Int = 0,
    )

    fun compute(
        masterProblems: List<MasterProblem>,
        userProgress: List<UserProgress>,
        expectedUserId: Long? = null,
    ): ProgressDashboardAnalytics {
        if (masterProblems.isEmpty()) {
            return ProgressDashboardAnalytics(
                totalProblems = 0,
                completedProblems = 0,
                remainingProblems = 0,
                completionPercentage = 0.0,
                completionFraction = 0f,
                statusDistribution = ProblemStatus.entries.map { status ->
                    StatusCountItem(status = status, count = 0, fraction = 0f)
                },
                platformProgress = emptyList(),
                phaseProgress = emptyList(),
                topicProgress = emptyList(),
                revisitDistribution = RevisitStatus.entries.map { revisit ->
                    RevisitCountItem(revisit = revisit, count = 0, fraction = 0f)
                },
                revisitMarkedProblems = emptyList(),
                canRevisitProblems = emptyList(),
            )
        }

        val orderedProblems = masterProblems.sortedWith(
            compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo },
        )

        val progressByProblemId = HashMap<Long, UserProgress>(userProgress.size)
        for (entry in userProgress) {
            if (expectedUserId != null && entry.userId != expectedUserId) continue
            progressByProblemId[entry.problemId] = entry
        }

        val statusCounts = LinkedHashMap<ProblemStatus, Int>(ProblemStatus.entries.size).apply {
            ProblemStatus.entries.forEach { put(it, 0) }
        }
        val revisitCounts = LinkedHashMap<RevisitStatus, Int>(RevisitStatus.entries.size).apply {
            RevisitStatus.entries.forEach { put(it, 0) }
        }
        val phaseCounters = LinkedHashMap<String, Counter>()
        val topicCounters = LinkedHashMap<Pair<String, String>, Counter>()
        val platformCounters = LinkedHashMap<String, Counter>()
        val revisitMarked = mutableListOf<MasterProblem>()
        val canRevisit = mutableListOf<MasterProblem>()

        var completedCount = 0

        for (problem in orderedProblems) {
            val progress = progressByProblemId[problem.problemId]
            val status = progress?.status ?: ProblemStatus.NOT_ATTEMPTED
            val revisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED
            val isCompleted = status == ProblemStatus.DONE

            statusCounts[status] = (statusCounts[status] ?: 0) + 1
            revisitCounts[revisit] = (revisitCounts[revisit] ?: 0) + 1

            if (isCompleted) {
                completedCount += 1
            }

            val phaseCounter = phaseCounters.getOrPut(problem.phase) { Counter() }
            phaseCounter.total += 1
            if (isCompleted) phaseCounter.completed += 1

            val topicCounter = topicCounters.getOrPut(problem.phase to problem.topic) { Counter() }
            topicCounter.total += 1
            if (isCompleted) topicCounter.completed += 1

            val platformKey = problem.platform.trim().ifEmpty { PlatformIdentifier.PLATFORM_UNKNOWN }
            val platformCounter = platformCounters.getOrPut(platformKey) { Counter() }
            platformCounter.total += 1
            if (isCompleted) platformCounter.completed += 1

            when (revisit) {
                RevisitStatus.REVISIT -> revisitMarked += problem
                RevisitStatus.CAN_REVISIT -> canRevisit += problem
                else -> Unit
            }
        }

        val totalCount = orderedProblems.size
        val remainingCount = (totalCount - completedCount).coerceAtLeast(0)
        val overallPercentage = safePercentage(completedCount, totalCount)
        val overallFraction = safeFraction(completedCount, totalCount)

        val statusDistribution = ProblemStatus.entries.map { status ->
            val count = statusCounts[status] ?: 0
            StatusCountItem(
                status = status,
                count = count,
                fraction = safeFraction(count, totalCount),
            )
        }

        val revisitDistribution = RevisitStatus.entries.map { revisit ->
            val count = revisitCounts[revisit] ?: 0
            RevisitCountItem(
                revisit = revisit,
                count = count,
                fraction = safeFraction(count, totalCount),
            )
        }

        val phaseProgress = phaseCounters.entries.mapIndexed { index, (phaseName, counter) ->
            val remaining = (counter.total - counter.completed).coerceAtLeast(0)
            PhaseProgressItem(
                phaseIndex = index + 1,
                phaseName = phaseName,
                totalProblems = counter.total,
                completedProblems = counter.completed,
                remainingProblems = remaining,
                completionPercentage = safePercentage(counter.completed, counter.total),
                completionFraction = safeFraction(counter.completed, counter.total),
            )
        }

        val topicProgress = topicCounters.entries.map { (key, counter) ->
            val (phaseName, topicName) = key
            val remaining = (counter.total - counter.completed).coerceAtLeast(0)
            TopicProgressItem(
                phaseName = phaseName,
                topicName = topicName,
                totalProblems = counter.total,
                completedProblems = counter.completed,
                remainingProblems = remaining,
                completionPercentage = safePercentage(counter.completed, counter.total),
                completionFraction = safeFraction(counter.completed, counter.total),
            )
        }

        val platformProgress = platformCounters.entries
            .map { (platformName, counter) ->
                val remaining = (counter.total - counter.completed).coerceAtLeast(0)
                PlatformProgressItem(
                    platformName = platformName,
                    totalProblems = counter.total,
                    completedProblems = counter.completed,
                    remainingProblems = remaining,
                    completionPercentage = safePercentage(counter.completed, counter.total),
                    completionFraction = safeFraction(counter.completed, counter.total),
                )
            }
            .sortedWith(
                compareBy<PlatformProgressItem> { it.platformName == PlatformIdentifier.PLATFORM_UNKNOWN }
                    .thenByDescending { it.totalProblems }
                    .thenBy { it.platformName },
            )

        val activityConsistency = ActivityConsistencyCalculator.compute(
            userProgress = progressByProblemId.values.toList(),
        )

        return ProgressDashboardAnalytics(
            totalProblems = totalCount,
            completedProblems = completedCount,
            remainingProblems = remainingCount,
            completionPercentage = overallPercentage,
            completionFraction = overallFraction,
            statusDistribution = statusDistribution,
            platformProgress = platformProgress,
            phaseProgress = phaseProgress,
            topicProgress = topicProgress,
            revisitDistribution = revisitDistribution,
            revisitMarkedProblems = revisitMarked,
            canRevisitProblems = canRevisit,
            activityConsistency = activityConsistency,
        )
    }

    private fun safePercentage(numerator: Int, denominator: Int): Double {
        if (denominator <= 0) return 0.0
        return ((numerator.toDouble() / denominator.toDouble()) * 100.0).coerceIn(0.0, 100.0)
    }

    private fun safeFraction(numerator: Int, denominator: Int): Float {
        if (denominator <= 0) return 0f
        return (numerator.toFloat() / denominator.toFloat()).coerceIn(0f, 1f)
    }
}
