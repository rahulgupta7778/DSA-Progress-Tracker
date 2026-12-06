package com.example.dsatracker.domain.model

/**
 * Domain projection of a roadmap phase derived directly from Room master_problems records,
 * preserving original workbook order and exact counts.
 */
data class RoadmapPhaseSummary(
    val phaseIndex: Int,
    val phaseName: String,
    val problemCount: Int,
    val topics: List<RoadmapTopicSummary>,
) {
    val topicCount: Int get() = topics.size
}

/**
 * Domain projection of a topic within a phase derived directly from Room master_problems records.
 */
data class RoadmapTopicSummary(
    val phaseName: String,
    val topicName: String,
    val problemCount: Int,
    val subtopicCount: Int,
)

/**
 * Domain projection of a subtopic and its ordered problems within a selected topic.
 */
data class RoadmapSubtopicGroup(
    val subtopicName: String,
    val problems: List<MasterProblem>,
) {
    val problemCount: Int get() = problems.size
}

/**
 * Pure domain builder transforming Room-ordered MasterProblem rows into the authentic
 * Phase -> Topic -> Subtopic -> Problems hierarchy without altering order or inventing entries.
 */
object RoadmapHierarchyBuilder {

    fun buildPhases(problems: List<MasterProblem>): List<RoadmapPhaseSummary> {
        if (problems.isEmpty()) return emptyList()

        val ordered = problems.sortedWith(compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo })
        val byPhase = LinkedHashMap<String, MutableList<MasterProblem>>()
        for (problem in ordered) {
            byPhase.getOrPut(problem.phase) { mutableListOf() }.add(problem)
        }

        return byPhase.entries.mapIndexed { idx, (phaseName, phaseProblems) ->
            RoadmapPhaseSummary(
                phaseIndex = idx + 1,
                phaseName = phaseName,
                problemCount = phaseProblems.size,
                topics = buildTopicsForPhase(phaseName, phaseProblems),
            )
        }
    }

    fun buildTopicsForPhase(
        phaseName: String,
        phaseProblems: List<MasterProblem>,
    ): List<RoadmapTopicSummary> {
        if (phaseProblems.isEmpty()) return emptyList()

        val ordered = phaseProblems.sortedWith(compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo })
        val byTopic = LinkedHashMap<String, MutableList<MasterProblem>>()
        for (problem in ordered) {
            byTopic.getOrPut(problem.topic) { mutableListOf() }.add(problem)
        }

        return byTopic.entries.map { (topicName, topicProblems) ->
            val distinctSubtopics = LinkedHashSet<String>()
            for (problem in topicProblems) {
                distinctSubtopics.add(problem.subtopic)
            }
            RoadmapTopicSummary(
                phaseName = phaseName,
                topicName = topicName,
                problemCount = topicProblems.size,
                subtopicCount = distinctSubtopics.size,
            )
        }
    }

    fun buildSubtopicGroups(topicProblems: List<MasterProblem>): List<RoadmapSubtopicGroup> {
        if (topicProblems.isEmpty()) return emptyList()

        val ordered = topicProblems.sortedWith(compareBy<MasterProblem> { it.orderIndex }.thenBy { it.serialNo })
        val bySubtopic = LinkedHashMap<String, MutableList<MasterProblem>>()
        for (problem in ordered) {
            bySubtopic.getOrPut(problem.subtopic) { mutableListOf() }.add(problem)
        }

        return bySubtopic.entries.map { (subtopicName, groupProblems) ->
            RoadmapSubtopicGroup(
                subtopicName = subtopicName,
                problems = groupProblems,
            )
        }
    }
}
