package com.example.dsatracker.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeEvaluatorTest {

    private fun makeProblem(
        id: Long,
        serial: Int,
        phase: String,
        topic: String,
    ): MasterProblem = MasterProblem(
        problemId = id,
        orderIndex = serial - 1,
        serialNo = serial,
        subSerialNo = "1",
        phase = phase,
        topic = topic,
        subtopic = "Core",
        problemName = "Problem $serial",
        problemUrl = "https://leetcode.com/problems/example-$serial/",
        platform = "LeetCode",
        difficulty = "2",
    )

    private fun makeDoneProgress(problemId: Long, status: ProblemStatus = ProblemStatus.DONE): UserProgress =
        UserProgress(
            progressId = problemId,
            userId = 1L,
            problemId = problemId,
            status = status,
            notes = "",
            revisit = RevisitStatus.NO_REVISIT_REQUIRED,
            updatedAtMillis = 1_760_000_000_000L,
        )

    @Test
    fun emptyRoadmapReturnsEmptySummary() {
        val summary = BadgeEvaluator.evaluate(emptyList(), emptyMap())
        assertEquals(0, summary.totalCount)
        assertEquals(0, summary.unlockedCount)
        assertNull(summary.closestNextBadge)
    }

    @Test
    fun evaluatesAllThreeCategoriesAndClosestBadgeAccurately() {
        val problems = (1..12).map { i ->
            val phase = if (i <= 6) "PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES" else "PHASE 2 : SEARCHING ALGORITHM"
            val topic = when {
                i <= 3 -> "Arrays"
                i <= 6 -> "Strings"
                else -> "Binary Search"
            }
            makeProblem(id = i.toLong(), serial = i, phase = phase, topic = topic)
        }

        // 0 solved: milestones (1, 10, 12) + 2 phases + 3 topics = 8 badges
        val zeroSummary = BadgeEvaluator.evaluate(problems, emptyMap())
        assertEquals(8, zeroSummary.totalCount)
        assertEquals(0, zeroSummary.unlockedCount)
        assertEquals("milestone:1", zeroSummary.closestNextBadge?.id)

        // Solving 1st problem unlocks First Step only
        val firstUnlock = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = 1L,
            masterProblems = problems,
            progressMapBefore = emptyMap(),
            nextStatus = ProblemStatus.DONE,
        )
        assertNotNull(firstUnlock)
        assertEquals("milestone:1", firstUnlock?.primaryBadge?.id)
        assertEquals(0, firstUnlock?.additionalCount)

        // Solving 2nd problem does NOT unlock any badge
        val afterFirst = mapOf(1L to makeDoneProgress(1L))
        val secondUnlock = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = 2L,
            masterProblems = problems,
            progressMapBefore = afterFirst,
            nextStatus = ProblemStatus.DONE,
        )
        assertNull(secondUnlock)

        // Solving 3rd problem unlocks Arrays Master
        val afterTwo = mapOf(1L to makeDoneProgress(1L), 2L to makeDoneProgress(2L))
        val thirdUnlock = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = 3L,
            masterProblems = problems,
            progressMapBefore = afterTwo,
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals("Arrays Master", thirdUnlock?.primaryBadge?.title)
        assertEquals(BadgeCategory.TOPIC, thirdUnlock?.primaryBadge?.category)
    }

    @Test
    fun prioritizesPhaseAndRoadmapWhenMultipleBadgesUnlockTogether() {
        val problems = listOf(
            makeProblem(1L, 1, "PHASE 1 : BASICS", "Arrays"),
            makeProblem(2L, 2, "PHASE 1 : BASICS", "Strings"),
            makeProblem(3L, 3, "PHASE 2 : TREES", "Binary Trees"),
        )

        // Completing problem 2 finishes Strings + Phase 1 -> Phase 1 Master wins priority
        val progressAfterOne = mapOf(1L to makeDoneProgress(1L))
        val phaseUnlock = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = 2L,
            masterProblems = problems,
            progressMapBefore = progressAfterOne,
            nextStatus = ProblemStatus.DONE,
        )
        assertNotNull(phaseUnlock)
        assertEquals(BadgeCategory.PHASE, phaseUnlock?.primaryBadge?.category)
        assertEquals(1, phaseUnlock?.additionalCount)

        // Completing problem 3 finishes Binary Trees + Phase 2 + Roadmap Finisher -> Roadmap Finisher wins
        val progressAfterTwo = mapOf(1L to makeDoneProgress(1L), 2L to makeDoneProgress(2L))
        val roadmapUnlock = BadgeEvaluator.detectNewlyUnlockedBadges(
            problemId = 3L,
            masterProblems = problems,
            progressMapBefore = progressAfterTwo,
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals("milestone:roadmap", roadmapUnlock?.primaryBadge?.id)
        assertEquals(2, roadmapUnlock?.additionalCount)

        // Reverting problem 3 from Done truthfully locks Roadmap Finisher back
        val reverted = BadgeEvaluator.evaluate(
            masterProblems = problems,
            progressMap = mapOf(
                1L to makeDoneProgress(1L),
                2L to makeDoneProgress(2L),
                3L to makeDoneProgress(3L, ProblemStatus.NOT_ATTEMPTED),
            ),
        )
        assertTrue(reverted.badges.none { it.id == "milestone:roadmap" && it.isUnlocked })
    }
}
