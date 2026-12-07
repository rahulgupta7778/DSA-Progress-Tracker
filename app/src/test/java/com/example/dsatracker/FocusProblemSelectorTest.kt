package com.example.dsatracker

import com.example.dsatracker.domain.model.FocusProblemSelector
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.MilestoneKind
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UpNextReason
import com.example.dsatracker.domain.model.UserProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FocusProblemSelectorTest {

    private fun makeProblem(
        id: Long,
        serialNo: Int,
        phase: String,
        topic: String,
    ) = MasterProblem(
        problemId = id,
        orderIndex = serialNo - 1,
        serialNo = serialNo,
        subSerialNo = "",
        phase = phase,
        topic = topic,
        subtopic = "Core",
        problemName = "Problem $serialNo",
        problemUrl = "https://leetcode.com/problems/example/",
        platform = "LeetCode",
        difficulty = "2",
    )

    private fun makeProgress(
        problemId: Long,
        status: ProblemStatus,
        revisit: RevisitStatus = RevisitStatus.NOT_ATTEMPTED,
    ) = UserProgress(
        progressId = problemId,
        userId = 1L,
        problemId = problemId,
        status = status,
        notes = "",
        revisit = revisit,
        updatedAtMillis = 1_700_000_000_000L,
    )

    private val problems = listOf(
        makeProblem(101L, 1, "Phase 1", "Arrays"),
        makeProblem(102L, 2, "Phase 1", "Arrays"),
        makeProblem(103L, 3, "Phase 1", "Strings"),
        makeProblem(104L, 4, "Phase 2", "Trees"),
    )

    @Test
    fun `selectUpNextProblem returns null for empty roadmap`() {
        assertNull(FocusProblemSelector.selectUpNextProblem(emptyList(), emptyMap()))
    }

    @Test
    fun `selectUpNextProblem prioritizes unsolved Revisit problem`() {
        val progress = mapOf(
            103L to makeProgress(103L, ProblemStatus.TRIED, RevisitStatus.REVISIT),
        )
        val result = FocusProblemSelector.selectUpNextProblem(problems, progress)
        assertEquals(103L, result?.problem?.problemId)
        assertEquals(UpNextReason.REVISIT, result?.reason)
    }

    @Test
    fun `selectUpNextProblem picks earliest unsolved problem when no unsolved revisits exist`() {
        val progress = mapOf(
            101L to makeProgress(101L, ProblemStatus.DONE),
        )
        val result = FocusProblemSelector.selectUpNextProblem(problems, progress)
        assertEquals(102L, result?.problem?.problemId)
        assertEquals(UpNextReason.NEXT_IN_ROADMAP, result?.reason)
    }

    @Test
    fun `selectUpNextProblem surfaces solved Can Revisit problem when all Done`() {
        val progress = mapOf(
            101L to makeProgress(101L, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED),
            102L to makeProgress(102L, ProblemStatus.DONE, RevisitStatus.CAN_REVISIT),
            103L to makeProgress(103L, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED),
            104L to makeProgress(104L, ProblemStatus.DONE, RevisitStatus.NO_REVISIT_REQUIRED),
        )
        val result = FocusProblemSelector.selectUpNextProblem(problems, progress)
        assertEquals(102L, result?.problem?.problemId)
        assertEquals(UpNextReason.REVISIT, result?.reason)
    }

    @Test
    fun `detectCompletionMilestone identifies Problem, Topic, Phase, and Roadmap milestones`() {
        val single = FocusProblemSelector.detectCompletionMilestone(
            problem = problems[0],
            masterProblems = problems,
            progressMapBefore = emptyMap(),
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals(MilestoneKind.PROBLEM, single?.kind)

        val topic = FocusProblemSelector.detectCompletionMilestone(
            problem = problems[1],
            masterProblems = problems,
            progressMapBefore = mapOf(101L to makeProgress(101L, ProblemStatus.DONE)),
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals(MilestoneKind.TOPIC, topic?.kind)

        val phase = FocusProblemSelector.detectCompletionMilestone(
            problem = problems[2],
            masterProblems = problems,
            progressMapBefore = mapOf(
                101L to makeProgress(101L, ProblemStatus.DONE),
                102L to makeProgress(102L, ProblemStatus.DONE),
            ),
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals(MilestoneKind.PHASE, phase?.kind)

        val roadmap = FocusProblemSelector.detectCompletionMilestone(
            problem = problems[3],
            masterProblems = problems,
            progressMapBefore = mapOf(
                101L to makeProgress(101L, ProblemStatus.DONE),
                102L to makeProgress(102L, ProblemStatus.DONE),
                103L to makeProgress(103L, ProblemStatus.DONE),
            ),
            nextStatus = ProblemStatus.DONE,
        )
        assertEquals(MilestoneKind.ROADMAP, roadmap?.kind)

        val duplicate = FocusProblemSelector.detectCompletionMilestone(
            problem = problems[0],
            masterProblems = problems,
            progressMapBefore = mapOf(101L to makeProgress(101L, ProblemStatus.DONE)),
            nextStatus = ProblemStatus.DONE,
        )
        assertNull(duplicate)
    }
}
