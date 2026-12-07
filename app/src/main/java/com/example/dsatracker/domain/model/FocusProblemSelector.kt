package com.example.dsatracker.domain.model

enum class UpNextReason {
    REVISIT,
    NEXT_IN_ROADMAP,
}

data class UpNextProblem(
    val problem: MasterProblem,
    val reason: UpNextReason,
    val currentStatus: ProblemStatus,
    val currentRevisit: RevisitStatus,
)

enum class MilestoneKind {
    ROADMAP,
    PHASE,
    TOPIC,
    PROBLEM,
}

data class CompletionMilestone(
    val kind: MilestoneKind,
    val title: String,
    val subtitle: String,
)

/**
 * Deterministic focus selection and real completion milestone detection backed solely
 * by the authentic roadmap and user progress records.
 */
object FocusProblemSelector {

    /**
     * Picks the next real problem to focus on:
     * 1. Earliest unsolved problem flagged "Revisit"
     * 2. Earliest unsolved problem in original roadmap order
     * 3. Earliest problem flagged "Revisit" or "Can Revisit" when all problems are Done
     * Returns null when the roadmap is empty or 100% solved with no pending revisits.
     */
    fun selectUpNextProblem(
        masterProblems: List<MasterProblem>,
        progressMap: Map<Long, UserProgress>,
    ): UpNextProblem? {
        if (masterProblems.isEmpty()) return null

        // 1. First unsolved problem explicitly flagged Revisit
        for (problem in masterProblems) {
            val progress = progressMap[problem.problemId]
            val status = progress?.status ?: ProblemStatus.NOT_ATTEMPTED
            val revisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED
            if (status != ProblemStatus.DONE && revisit == RevisitStatus.REVISIT) {
                return UpNextProblem(
                    problem = problem,
                    reason = UpNextReason.REVISIT,
                    currentStatus = status,
                    currentRevisit = revisit,
                )
            }
        }

        // 2. First unsolved problem in authentic roadmap order
        for (problem in masterProblems) {
            val progress = progressMap[problem.problemId]
            val status = progress?.status ?: ProblemStatus.NOT_ATTEMPTED
            val revisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED
            if (status != ProblemStatus.DONE) {
                return UpNextProblem(
                    problem = problem,
                    reason = UpNextReason.NEXT_IN_ROADMAP,
                    currentStatus = status,
                    currentRevisit = revisit,
                )
            }
        }

        // 3. All solved — surface next problem still flagged for Revisit / Can Revisit
        for (problem in masterProblems) {
            val progress = progressMap[problem.problemId]
            val status = progress?.status ?: ProblemStatus.NOT_ATTEMPTED
            val revisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED
            if (revisit == RevisitStatus.REVISIT || revisit == RevisitStatus.CAN_REVISIT) {
                return UpNextProblem(
                    problem = problem,
                    reason = UpNextReason.REVISIT,
                    currentStatus = status,
                    currentRevisit = revisit,
                )
            }
        }

        return null
    }

    /**
     * Detects whether newly transitioning [problem] to [ProblemStatus.DONE] completes
     * a real Topic, Phase, or the entire roadmap.
     */
    fun detectCompletionMilestone(
        problem: MasterProblem,
        masterProblems: List<MasterProblem>,
        progressMapBefore: Map<Long, UserProgress>,
        nextStatus: ProblemStatus,
    ): CompletionMilestone? {
        if (nextStatus != ProblemStatus.DONE) return null
        val previousStatus = progressMapBefore[problem.problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED
        if (previousStatus == ProblemStatus.DONE) return null

        fun isDoneAfter(candidate: MasterProblem): Boolean {
            return candidate.problemId == problem.problemId ||
                (progressMapBefore[candidate.problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED) == ProblemStatus.DONE
        }

        if (masterProblems.isNotEmpty() && masterProblems.all(::isDoneAfter)) {
            return CompletionMilestone(
                kind = MilestoneKind.ROADMAP,
                title = "Roadmap Complete!",
                subtitle = "All ${masterProblems.size} problems marked Done.",
            )
        }

        if (problem.phase.isNotBlank()) {
            val phaseProblems = masterProblems.filter { it.phase == problem.phase }
            if (phaseProblems.isNotEmpty() && phaseProblems.all(::isDoneAfter)) {
                return CompletionMilestone(
                    kind = MilestoneKind.PHASE,
                    title = "Phase Mastered!",
                    subtitle = "Completed all ${phaseProblems.size} problems in ${problem.phase}.",
                )
            }
        }

        if (problem.topic.isNotBlank()) {
            val topicProblems = masterProblems.filter {
                it.phase == problem.phase && it.topic == problem.topic
            }
            if (topicProblems.size > 1 && topicProblems.all(::isDoneAfter)) {
                return CompletionMilestone(
                    kind = MilestoneKind.TOPIC,
                    title = "Topic Completed!",
                    subtitle = "Finished all ${topicProblems.size} problems in ${problem.topic}.",
                )
            }
        }

        val serialSuffix = if (problem.subSerialNo.isNotBlank()) problem.subSerialNo else ""
        return CompletionMilestone(
            kind = MilestoneKind.PROBLEM,
            title = "Marked Done",
            subtitle = "#${problem.serialNo}$serialSuffix ${problem.problemName}",
        )
    }
}
