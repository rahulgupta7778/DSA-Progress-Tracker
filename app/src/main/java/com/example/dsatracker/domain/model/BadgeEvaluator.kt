package com.example.dsatracker.domain.model

import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

enum class BadgeCategory {
    MILESTONE,
    PHASE,
    TOPIC,
}

enum class BadgeTier {
    BRONZE,
    COBALT,
    EMERALD,
    GOLD,
}

data class BadgeProgress(
    val id: String,
    val category: BadgeCategory,
    val tier: BadgeTier,
    val title: String,
    val subtitle: String,
    val currentCount: Int,
    val targetCount: Int,
    val progressRatio: Float,
    val isUnlocked: Boolean,
    val filterPhase: String? = null,
    val filterTopic: String? = null,
)

data class BadgeCollectionSummary(
    val badges: List<BadgeProgress> = emptyList(),
    val unlockedCount: Int = 0,
    val totalCount: Int = 0,
    val completionPercent: Int = 0,
    val closestNextBadge: BadgeProgress? = null,
) {
    companion object {
        val EMPTY = BadgeCollectionSummary()
    }
}

data class BadgeUnlockEvent(
    val primaryBadge: BadgeProgress,
    val unlockedBadges: List<BadgeProgress>,
    val additionalCount: Int,
)

/**
 * Pure deterministic badge evaluator backed solely by authentic master roadmap problems
 * and real user progress records. Mirrored identically with the Web badge evaluator.
 */
object BadgeEvaluator {

    private data class FixedMilestoneSpec(
        val threshold: Int,
        val title: String,
        val subtitle: String,
        val tier: BadgeTier,
    )

    private val fixedSolvedMilestones = listOf(
        FixedMilestoneSpec(1, "First Step", "Solve your first DSA problem", BadgeTier.BRONZE),
        FixedMilestoneSpec(10, "Momentum", "Solve 10 roadmap problems", BadgeTier.BRONZE),
        FixedMilestoneSpec(25, "Quarter Century", "Solve 25 roadmap problems", BadgeTier.COBALT),
        FixedMilestoneSpec(50, "Half Century", "Solve 50 roadmap problems", BadgeTier.COBALT),
        FixedMilestoneSpec(100, "Centurion", "Solve 100 roadmap problems", BadgeTier.EMERALD),
        FixedMilestoneSpec(250, "Halfway Summit", "Solve 250 roadmap problems", BadgeTier.EMERALD),
    )

    private val minorWords = setOf("and", "of", "the", "in", "to", "&")
    private val phasePrefixRegex = Regex("^phase\\s*\\d+\\s*[:\\-–—]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val nonSlugRegex = Regex("[^a-z0-9]+")

    fun evaluate(
        masterProblems: List<MasterProblem>,
        progressMap: Map<Long, UserProgress>,
        extraDoneProblemId: Long? = null,
    ): BadgeCollectionSummary {
        val totalProblems = masterProblems.size
        if (totalProblems == 0) return BadgeCollectionSummary.EMPTY

        var totalSolved = 0
        val phaseOrder = ArrayList<String>()
        val phaseTotals = HashMap<String, Int>()
        val phaseDones = HashMap<String, Int>()

        val topicOrder = ArrayList<String>()
        val topicMeta = HashMap<String, Pair<String, String>>()
        val topicTotals = HashMap<String, Int>()
        val topicDones = HashMap<String, Int>()

        for (problem in masterProblems) {
            val isDone = problem.problemId == extraDoneProblemId ||
                (progressMap[problem.problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED) == ProblemStatus.DONE
            if (isDone) totalSolved += 1

            if (problem.phase.isNotBlank()) {
                if (!phaseTotals.containsKey(problem.phase)) {
                    phaseOrder.add(problem.phase)
                    phaseTotals[problem.phase] = 0
                    phaseDones[problem.phase] = 0
                }
                phaseTotals[problem.phase] = (phaseTotals[problem.phase] ?: 0) + 1
                if (isDone) {
                    phaseDones[problem.phase] = (phaseDones[problem.phase] ?: 0) + 1
                }
            }

            if (problem.topic.isNotBlank()) {
                val topicKey = "${problem.phase}::${problem.topic}"
                if (!topicTotals.containsKey(topicKey)) {
                    topicOrder.add(topicKey)
                    topicMeta[topicKey] = problem.phase to problem.topic
                    topicTotals[topicKey] = 0
                    topicDones[topicKey] = 0
                }
                topicTotals[topicKey] = (topicTotals[topicKey] ?: 0) + 1
                if (isDone) {
                    topicDones[topicKey] = (topicDones[topicKey] ?: 0) + 1
                }
            }
        }

        val badges = ArrayList<BadgeProgress>(fixedSolvedMilestones.size + 1 + phaseOrder.size + topicOrder.size)

        // 1. Solved Count Milestones (1, 10, 25, 50, 100, 250, 502)
        for (spec in fixedSolvedMilestones) {
            if (spec.threshold < totalProblems) {
                val current = min(totalSolved, spec.threshold)
                badges.add(
                    BadgeProgress(
                        id = "milestone:${spec.threshold}",
                        category = BadgeCategory.MILESTONE,
                        tier = spec.tier,
                        title = spec.title,
                        subtitle = spec.subtitle,
                        currentCount = current,
                        targetCount = spec.threshold,
                        progressRatio = (current.toFloat() / spec.threshold.toFloat()).coerceIn(0f, 1f),
                        isUnlocked = totalSolved >= spec.threshold,
                    ),
                )
            }
        }

        // Final roadmap finisher badge (502 in full roadmap)
        val roadmapCurrent = min(totalSolved, totalProblems)
        badges.add(
            BadgeProgress(
                id = "milestone:roadmap",
                category = BadgeCategory.MILESTONE,
                tier = BadgeTier.GOLD,
                title = "Roadmap Finisher",
                subtitle = "Solve all $totalProblems roadmap problems",
                currentCount = roadmapCurrent,
                targetCount = totalProblems,
                progressRatio = (roadmapCurrent.toFloat() / totalProblems.toFloat()).coerceIn(0f, 1f),
                isUnlocked = totalSolved >= totalProblems,
            ),
        )

        // 2. Phase Mastery Badges (all 9 authentic roadmap phases)
        phaseOrder.forEachIndexed { index, rawPhase ->
            val total = phaseTotals[rawPhase] ?: 0
            if (total <= 0) return@forEachIndexed
            val done = phaseDones[rawPhase] ?: 0
            val phaseNumber = index + 1
            badges.add(
                BadgeProgress(
                    id = "phase:$phaseNumber:${slugify(rawPhase)}",
                    category = BadgeCategory.PHASE,
                    tier = BadgeTier.COBALT,
                    title = "Phase $phaseNumber Master",
                    subtitle = formatPhaseSubtitle(rawPhase),
                    currentCount = done,
                    targetCount = total,
                    progressRatio = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    isUnlocked = done >= total,
                    filterPhase = rawPhase,
                    filterTopic = null,
                ),
            )
        }

        // 3. Topic Mastery Badges (all 23 authentic roadmap topics)
        for (topicKey in topicOrder) {
            val total = topicTotals[topicKey] ?: 0
            if (total <= 0) continue
            val done = topicDones[topicKey] ?: 0
            val (phaseName, topicName) = topicMeta[topicKey] ?: continue
            badges.add(
                BadgeProgress(
                    id = "topic:${slugify(topicName)}",
                    category = BadgeCategory.TOPIC,
                    tier = BadgeTier.EMERALD,
                    title = "$topicName Master",
                    subtitle = "Complete all $total $topicName problems",
                    currentCount = done,
                    targetCount = total,
                    progressRatio = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    isUnlocked = done >= total,
                    filterPhase = phaseName.takeIf { it.isNotBlank() },
                    filterTopic = topicName,
                ),
            )
        }

        val unlockedCount = badges.count { it.isUnlocked }
        val totalCount = badges.size
        val completionPercent = if (totalCount > 0) {
            ((unlockedCount.toFloat() / totalCount.toFloat()) * 100f).roundToInt()
        } else {
            0
        }

        var closestNext: BadgeProgress? = null
        for (badge in badges) {
            if (badge.isUnlocked || badge.targetCount <= 0) continue
            val best = closestNext
            if (best == null) {
                closestNext = badge
            } else if (badge.progressRatio > best.progressRatio) {
                closestNext = badge
            } else if (badge.progressRatio == best.progressRatio) {
                val remCurrent = badge.targetCount - badge.currentCount
                val remBest = best.targetCount - best.currentCount
                if (remCurrent < remBest) {
                    closestNext = badge
                }
            }
        }

        return BadgeCollectionSummary(
            badges = badges,
            unlockedCount = unlockedCount,
            totalCount = totalCount,
            completionPercent = completionPercent,
            closestNextBadge = closestNext,
        )
    }

    /**
     * Detects all badges newly unlocked by transitioning [problemId] to [ProblemStatus.DONE].
     * Returns null if already Done or if no badge threshold is crossed.
     */
    fun detectNewlyUnlockedBadges(
        problemId: Long,
        masterProblems: List<MasterProblem>,
        progressMapBefore: Map<Long, UserProgress>,
        nextStatus: ProblemStatus,
    ): BadgeUnlockEvent? {
        if (nextStatus != ProblemStatus.DONE || masterProblems.isEmpty()) return null

        val previousStatus = progressMapBefore[problemId]?.status ?: ProblemStatus.NOT_ATTEMPTED
        if (previousStatus == ProblemStatus.DONE) return null

        val before = evaluate(masterProblems, progressMapBefore)
        val beforeUnlockedIds = before.badges.asSequence()
            .filter { it.isUnlocked }
            .map { it.id }
            .toHashSet()

        val after = evaluate(
            masterProblems = masterProblems,
            progressMap = progressMapBefore,
            extraDoneProblemId = problemId,
        )
        val newlyUnlocked = after.badges
            .filter { it.isUnlocked && it.id !in beforeUnlockedIds }
            .sortedWith(
                compareByDescending<BadgeProgress> { priorityRank(it) }
                    .thenByDescending { it.targetCount },
            )

        if (newlyUnlocked.isEmpty()) return null

        return BadgeUnlockEvent(
            primaryBadge = newlyUnlocked.first(),
            unlockedBadges = newlyUnlocked,
            additionalCount = newlyUnlocked.size - 1,
        )
    }

    fun formatPhaseSubtitle(rawPhase: String): String {
        val trimmed = rawPhase.trim()
        val match = phasePrefixRegex.find(trimmed)
        val extracted = match?.groupValues?.getOrNull(1) ?: trimmed
        return toTitleCasePhrase(extracted)
    }

    private fun priorityRank(badge: BadgeProgress): Int = when {
        badge.id == "milestone:roadmap" -> 4
        badge.category == BadgeCategory.PHASE -> 3
        badge.category == BadgeCategory.MILESTONE -> 2
        else -> 1
    }

    private fun slugify(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(nonSlugRegex, "-")
            .trim('-')
    }

    private fun toTitleCasePhrase(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .split(Regex("\\s+"))
            .mapIndexed { index, word ->
                if (word.isEmpty()) {
                    word
                } else if (index > 0 && word in minorWords) {
                    word
                } else {
                    word.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }
                }
            }
            .joinToString(" ")
    }
}
