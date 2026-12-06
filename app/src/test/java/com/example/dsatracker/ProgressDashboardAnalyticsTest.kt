package com.example.dsatracker

import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.ProgressPercentageFormatter
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.ui.screens.dashboard.DashboardUiState
import com.example.dsatracker.ui.screens.dashboard.DashboardViewModel
import com.example.dsatracker.ui.screens.progress.ProgressDashboardUiState
import com.example.dsatracker.ui.screens.progress.ProgressDashboardViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressDashboardAnalyticsTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var authenticProblems: List<MasterProblem>

    private val userA = UserProfile(1L, "Aarav Sharma", "aarav_dev", "2002-05-14", 1_000L)
    private val userB = UserProfile(2L, "Meera Nair", "meera_dsa", "2001-09-20", 2_000L)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        authenticProblems = loadBundledRoadmapProblems()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `new user with zero progress sees exact 502 total 0 completed all 9 phases 23 topics and full Not Attempted counts`() {
        val analytics = ProgressAnalyticsCalculator.compute(
            masterProblems = authenticProblems,
            userProgress = emptyList(),
            expectedUserId = userA.userId,
        )

        assertEquals(502, analytics.totalProblems)
        assertEquals(0, analytics.completedProblems)
        assertEquals(502, analytics.remainingProblems)
        assertEquals(0.0, analytics.completionPercentage, 0.0001)
        assertEquals(0f, analytics.completionFraction, 0.0001f)
        assertEquals("0%", ProgressPercentageFormatter.format(analytics.completionPercentage))
        assertFalse(analytics.hasAnyTrackedProgress)

        // Exact 5 status categories summing to 502, missing rows counted as Not Attempted
        assertEquals(ProblemStatus.entries, analytics.statusDistribution.map { it.status })
        assertEquals(502, analytics.statusDistribution.sumOf { it.count })
        assertEquals(502, analytics.statusDistribution.first { it.status == ProblemStatus.NOT_ATTEMPTED }.count)
        assertTrue(
            analytics.statusDistribution
                .filter { it.status != ProblemStatus.NOT_ATTEMPTED }
                .all { it.count == 0 },
        )

        // Exact 4 revisit categories summing to 502, missing rows counted as Not Attempted
        assertEquals(RevisitStatus.entries, analytics.revisitDistribution.map { it.revisit })
        assertEquals(502, analytics.revisitDistribution.sumOf { it.count })
        assertEquals(502, analytics.revisitDistribution.first { it.revisit == RevisitStatus.NOT_ATTEMPTED }.count)
        assertEquals(0, analytics.revisitCount)
        assertTrue(analytics.revisitMarkedProblems.isEmpty())

        // Exact 9 phases in original workbook order
        assertEquals(9, analytics.phaseProgress.size)
        assertEquals(502, analytics.phaseProgress.sumOf { it.totalProblems })
        assertEquals("PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES", analytics.phaseProgress.first().phaseName)
        assertEquals(64, analytics.phaseProgress.first().totalProblems)
        assertEquals("PHASE 9 : EXHAUSTIVE SEARCH & OPTIMISATION", analytics.phaseProgress.last().phaseName)
        assertEquals(77, analytics.phaseProgress.last().totalProblems)
        assertTrue(analytics.phaseProgress.all { it.completedProblems == 0 && it.remainingProblems == it.totalProblems && it.completionPercentage == 0.0 })

        // Exact 23 topics in original workbook order
        assertEquals(23, analytics.topicProgress.size)
        assertEquals(502, analytics.topicProgress.sumOf { it.totalProblems })
        assertEquals("Arrays", analytics.topicProgress.first().topicName)
        assertEquals(29, analytics.topicProgress.first().totalProblems)
        assertEquals("Dynamic Programming", analytics.topicProgress.last().topicName)
        assertEquals(55, analytics.topicProgress.last().totalProblems)
        assertTrue(analytics.topicProgress.all { it.completedProblems == 0 && it.completionPercentage == 0.0 })
    }

    @Test
    fun `empty roadmap handles zero division safely and preserves all status and revisit buckets`() {
        val analytics = ProgressAnalyticsCalculator.compute(
            masterProblems = emptyList(),
            userProgress = emptyList(),
            expectedUserId = userA.userId,
        )

        assertTrue(analytics.isRoadmapEmpty)
        assertEquals(0, analytics.totalProblems)
        assertEquals(0, analytics.completedProblems)
        assertEquals(0, analytics.remainingProblems)
        assertEquals(0.0, analytics.completionPercentage, 0.0001)
        assertEquals(0f, analytics.completionFraction, 0.0001f)
        assertEquals(5, analytics.statusDistribution.size)
        assertTrue(analytics.statusDistribution.all { it.count == 0 && it.fraction == 0f })
        assertEquals(4, analytics.revisitDistribution.size)
        assertTrue(analytics.revisitDistribution.all { it.count == 0 && it.fraction == 0f })
        assertTrue(analytics.phaseProgress.isEmpty())
        assertTrue(analytics.topicProgress.isEmpty())
    }

    @Test
    fun `only Done counts as completed while notes revisit and intermediate statuses never inflate completion`() {
        val arrayProblems = authenticProblems.filter { it.topic == "Arrays" }
        val p1 = arrayProblems[0]
        val p2 = arrayProblems[1]
        val p3 = arrayProblems[2]
        val p4 = arrayProblems[3]
        val p5 = arrayProblems[4]

        val progress = listOf(
            // Notes + Revisit on NOT_ATTEMPTED must NOT count as completed
            UserProgress(1L, userA.userId, p1.problemId, ProblemStatus.NOT_ATTEMPTED, "Important note", RevisitStatus.REVISIT, 100L),
            // Intermediate statuses must NOT count as completed
            UserProgress(2L, userA.userId, p2.problemId, ProblemStatus.TRIED, "", RevisitStatus.CAN_REVISIT, 101L),
            UserProgress(3L, userA.userId, p3.problemId, ProblemStatus.LOGIC_DONE, "", RevisitStatus.REVISIT, 102L),
            UserProgress(4L, userA.userId, p4.problemId, ProblemStatus.CODE_DONE, "Off-by-one bug", RevisitStatus.NO_REVISIT_REQUIRED, 103L),
            // Only DONE counts as completed
            UserProgress(5L, userA.userId, p5.problemId, ProblemStatus.DONE, "Solved cleanly", RevisitStatus.NO_REVISIT_REQUIRED, 104L),
            // Foreign user's DONE record must be ignored when expectedUserId = userA.userId
            UserProgress(6L, userB.userId, arrayProblems[5].problemId, ProblemStatus.DONE, "", RevisitStatus.REVISIT, 105L),
        )

        val analytics = ProgressAnalyticsCalculator.compute(
            masterProblems = authenticProblems,
            userProgress = progress,
            expectedUserId = userA.userId,
        )

        assertEquals(502, analytics.totalProblems)
        assertEquals(1, analytics.completedProblems)
        assertEquals(501, analytics.remainingProblems)
        assertEquals((1.0 / 502.0) * 100.0, analytics.completionPercentage, 0.0001)
        assertEquals("0.2%", ProgressPercentageFormatter.format(analytics.completionPercentage))

        // Every problem counted exactly once in status distribution
        val statusMap = analytics.statusDistribution.associate { it.status to it.count }
        assertEquals(498, statusMap[ProblemStatus.NOT_ATTEMPTED])
        assertEquals(1, statusMap[ProblemStatus.TRIED])
        assertEquals(1, statusMap[ProblemStatus.LOGIC_DONE])
        assertEquals(1, statusMap[ProblemStatus.CODE_DONE])
        assertEquals(1, statusMap[ProblemStatus.DONE])
        assertEquals(502, statusMap.values.sum())

        // Every problem counted exactly once in revisit distribution
        val revisitMap = analytics.revisitDistribution.associate { it.revisit to it.count }
        assertEquals(497, revisitMap[RevisitStatus.NOT_ATTEMPTED])
        assertEquals(2, revisitMap[RevisitStatus.REVISIT])
        assertEquals(1, revisitMap[RevisitStatus.CAN_REVISIT])
        assertEquals(2, revisitMap[RevisitStatus.NO_REVISIT_REQUIRED])
        assertEquals(502, revisitMap.values.sum())
        assertEquals(listOf(p1.problemId, p3.problemId), analytics.revisitMarkedProblems.map { it.problemId })
        assertEquals(listOf(p2.problemId), analytics.canRevisitProblems.map { it.problemId })

        // Phase 1 and Arrays topic reflect exact 1 completion
        val phase1 = analytics.phaseProgress.first()
        assertEquals(1, phase1.completedProblems)
        assertEquals(63, phase1.remainingProblems)
        assertEquals((1.0 / 64.0) * 100.0, phase1.completionPercentage, 0.0001)

        val arraysTopic = analytics.topicProgress.first { it.topicName == "Arrays" }
        assertEquals(1, arraysTopic.completedProblems)
        assertEquals(28, arraysTopic.remainingProblems)
        assertEquals((1.0 / 29.0) * 100.0, arraysTopic.completionPercentage, 0.0001)
    }

    @Test
    fun `progress dashboard viewmodel updates live on status and revisit edits and strictly isolates users`() = runTest(testDispatcher) {
        val userRepo = SwitchableUserRepository(userA)
        val progressRepo = ReactiveAnalyticsProgressRepository(authenticProblems)
        val viewModel = ProgressDashboardViewModel(userRepo, progressRepo)

        val job = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val initial = viewModel.uiState.value as ProgressDashboardUiState.Content
        assertEquals(userA.userId, initial.user.userId)
        assertEquals(502, initial.analytics.totalProblems)
        assertEquals(0, initial.analytics.completedProblems)
        assertFalse(initial.isTopicsExpanded)
        assertNull(initial.expandedRevisitFilter)

        // Toggle topic section expansion
        viewModel.toggleTopicsExpanded()
        advanceUntilIdle()
        assertTrue((viewModel.uiState.value as ProgressDashboardUiState.Content).isTopicsExpanded)

        // Update User A status -> live reactive update in ViewModel
        val oopsProblems = authenticProblems.filter { it.topic == "OOPS" }
        progressRepo.updateProblemStatus(userA.userId, oopsProblems[0].problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(userA.userId, oopsProblems[1].problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(userA.userId, oopsProblems[2].problemId, ProblemStatus.DONE)
        progressRepo.updateProblemRevisit(userA.userId, oopsProblems[0].problemId, RevisitStatus.REVISIT)
        advanceUntilIdle()

        val afterUserAUpdates = viewModel.uiState.value as ProgressDashboardUiState.Content
        assertEquals(3, afterUserAUpdates.analytics.completedProblems)
        assertEquals(499, afterUserAUpdates.analytics.remainingProblems)
        val oopsPhase = afterUserAUpdates.analytics.phaseProgress.first { it.phaseName == "PHASE 4 : OBJECT ORIENTED CONCEPTS" }
        assertEquals(6, oopsPhase.totalProblems)
        assertEquals(3, oopsPhase.completedProblems)
        assertEquals(3, oopsPhase.remainingProblems)
        assertEquals(50.0, oopsPhase.completionPercentage, 0.0001)
        assertEquals("50%", ProgressPercentageFormatter.format(oopsPhase.completionPercentage))

        val oopsTopic = afterUserAUpdates.analytics.topicProgress.first { it.topicName == "OOPS" }
        assertEquals(3, oopsTopic.completedProblems)
        assertEquals(50.0, oopsTopic.completionPercentage, 0.0001)
        assertEquals(1, afterUserAUpdates.analytics.revisitCount)

        // Expand Revisit problem list
        viewModel.toggleRevisitProblemList(RevisitStatus.REVISIT)
        advanceUntilIdle()
        assertEquals(
            RevisitStatus.REVISIT,
            (viewModel.uiState.value as ProgressDashboardUiState.Content).expandedRevisitFilter,
        )

        // Switch to User B -> User B starts cleanly at 0 without any of User A's progress
        userRepo.switchUser(userB)
        advanceUntilIdle()
        val userBInitial = viewModel.uiState.value as ProgressDashboardUiState.Content
        assertEquals(userB.userId, userBInitial.user.userId)
        assertEquals(0, userBInitial.analytics.completedProblems)
        assertEquals(502, userBInitial.analytics.remainingProblems)
        assertEquals(0, userBInitial.analytics.revisitCount)
        assertNull(userBInitial.expandedRevisitFilter)

        // User B completes 1 DP problem
        val dpProblem = authenticProblems.first { it.topic == "Dynamic Programming" }
        progressRepo.updateProblemStatus(userB.userId, dpProblem.problemId, ProblemStatus.DONE)
        advanceUntilIdle()
        val userBAfterUpdate = viewModel.uiState.value as ProgressDashboardUiState.Content
        assertEquals(1, userBAfterUpdate.analytics.completedProblems)
        assertEquals(1, userBAfterUpdate.analytics.topicProgress.first { it.topicName == "Dynamic Programming" }.completedProblems)
        assertEquals(0, userBAfterUpdate.analytics.topicProgress.first { it.topicName == "OOPS" }.completedProblems)

        // Switch back to User A -> User A still has exact 3 OOPS completions and 0 DP completions
        userRepo.switchUser(userA)
        advanceUntilIdle()
        val userARestored = viewModel.uiState.value as ProgressDashboardUiState.Content
        assertEquals(3, userARestored.analytics.completedProblems)
        assertEquals(3, userARestored.analytics.topicProgress.first { it.topicName == "OOPS" }.completedProblems)
        assertEquals(0, userARestored.analytics.topicProgress.first { it.topicName == "Dynamic Programming" }.completedProblems)

        // Sign out -> NoActiveUser state
        userRepo.switchUser(null)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value is ProgressDashboardUiState.NoActiveUser)

        job.cancel()
    }

    @Test
    fun `progress dashboard viewmodel handles empty roadmap and error states cleanly`() = runTest(testDispatcher) {
        val userRepo = SwitchableUserRepository(userA)
        val emptyRoadmapRepo = ReactiveAnalyticsProgressRepository(emptyList())
        val emptyVm = ProgressDashboardViewModel(userRepo, emptyRoadmapRepo)
        val emptyJob = backgroundScope.launch { emptyVm.uiState.collect {} }
        advanceUntilIdle()
        assertTrue(emptyVm.uiState.value is ProgressDashboardUiState.EmptyRoadmap)
        emptyJob.cancel()

        val failingRepo = object : ProgressRepository by emptyRoadmapRepo {
            override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> = flow {
                throw IllegalStateException("Local SQLite read error")
            }
        }
        val errorVm = ProgressDashboardViewModel(userRepo, failingRepo)
        val errorJob = backgroundScope.launch { errorVm.uiState.collect {} }
        advanceUntilIdle()
        val errorState = errorVm.uiState.value as ProgressDashboardUiState.Error
        assertEquals("Local SQLite read error", errorState.message)
        errorJob.cancel()
    }

    @Test
    fun `percentage formatter handles zero sub-percent integers and 100 percent cleanly`() {
        assertEquals("0%", ProgressPercentageFormatter.format(0.0))
        assertEquals("0.2%", ProgressPercentageFormatter.format((1.0 / 502.0) * 100.0))
        assertEquals("12.5%", ProgressPercentageFormatter.format(12.5))
        assertEquals("25%", ProgressPercentageFormatter.format(25.0))
        assertEquals("100%", ProgressPercentageFormatter.format(100.0))
    }

    @Test
    fun `platform progress analytics accurately tracks LeetCode GeeksforGeeks and other platforms in Dashboard and Progress`() = runTest(testDispatcher) {
        val userRepo = SwitchableUserRepository(userA)
        val progressRepo = ReactiveAnalyticsProgressRepository(authenticProblems)

        // Initialize all 502 problems explicitly as Not Attempted for userA
        progressRepo.ensureInitialProgressForUser(userA.userId)
        assertEquals(502, progressRepo.rowCountForUser(userA.userId))

        val dashboardVm = DashboardViewModel(userRepo, progressRepo)
        val dashJob = backgroundScope.launch { dashboardVm.uiState.collect {} }
        advanceUntilIdle()

        val initialDash = dashboardVm.uiState.value as DashboardUiState.Content
        assertEquals(502, initialDash.summary.totalProblems)
        assertEquals(0, initialDash.summary.solvedProblems)
        assertEquals(502, initialDash.platformProgress.sumOf { it.totalProblems })
        assertEquals("LeetCode", initialDash.platformProgress[0].platformName)
        assertEquals(341, initialDash.platformProgress[0].totalProblems)
        assertEquals(0, initialDash.platformProgress[0].completedProblems)
        assertEquals("GeeksforGeeks", initialDash.platformProgress[1].platformName)
        assertEquals(147, initialDash.platformProgress[1].totalProblems)
        assertEquals("Unknown", initialDash.platformProgress.last().platformName)
        assertEquals(11, initialDash.platformProgress.last().totalProblems)

        // Mark 2 LeetCode problems and 1 GeeksforGeeks problem as Done, plus 1 LeetCode problem as Tried
        val lcProblems = authenticProblems.filter { it.platform == "LeetCode" }
        val gfgProblems = authenticProblems.filter { it.platform == "GeeksforGeeks" }
        progressRepo.updateProblemStatus(userA.userId, lcProblems[0].problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(userA.userId, lcProblems[1].problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(userA.userId, lcProblems[2].problemId, ProblemStatus.TRIED)
        progressRepo.updateProblemStatus(userA.userId, gfgProblems[0].problemId, ProblemStatus.DONE)

        // Calling ensureInitialProgressForUser again must NEVER overwrite existing Done/Tried rows
        progressRepo.ensureInitialProgressForUser(userA.userId)
        advanceUntilIdle()

        val updatedDash = dashboardVm.uiState.value as DashboardUiState.Content
        assertEquals(3, updatedDash.summary.solvedProblems)
        val lcStats = updatedDash.platformProgress.first { it.platformName == "LeetCode" }
        assertEquals(2, lcStats.completedProblems)
        assertEquals(339, lcStats.remainingProblems)
        assertEquals((2.0 / 341.0) * 100.0, lcStats.completionPercentage, 0.0001)

        val gfgStats = updatedDash.platformProgress.first { it.platformName == "GeeksforGeeks" }
        assertEquals(1, gfgStats.completedProblems)
        assertEquals(146, gfgStats.remainingProblems)
        assertEquals(3, updatedDash.platformProgress.sumOf { it.completedProblems })

        dashJob.cancel()
    }

    private class SwitchableUserRepository(initialUser: UserProfile?) : UserRepository {
        private val activeUser = MutableStateFlow(initialUser)

        fun switchUser(user: UserProfile?) {
            activeUser.value = user
        }

        override val isCloudConfigured: Boolean = false
        override fun observeActiveUser(): Flow<UserProfile?> = activeUser
        override suspend fun getActiveUserOnce(): UserProfile? = activeUser.value
        override suspend fun hasAnyLocalUsers(): Boolean = activeUser.value != null
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = activeUser.value?.isCloudLinked == false
        override suspend fun restoreCloudSessionIfAvailable() = Unit
        override suspend fun registerCloudUser(name: String, username: String, email: String, password: String, dateOfBirthIso: String) =
            Result.failure<com.example.dsatracker.domain.model.CloudAuthOutcome>(UnsupportedOperationException())
        override suspend fun loginCloudUser(email: String, password: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String) =
            Result.failure<com.example.dsatracker.domain.model.CloudAuthOutcome>(UnsupportedOperationException())
        override suspend fun changeCloudPasswordWithDob(userId: Long, confirmedDateOfBirthIso: String, newPassword: String) =
            Result.failure<Unit>(UnsupportedOperationException())
        override suspend fun createLocalUser(name: String, username: String, dateOfBirthIso: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun loginLocalUser(username: String, password: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun signOutLocalUser() {
            activeUser.value = null
        }
        override suspend fun updateName(userId: Long, newName: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun updateUsername(userId: Long, newUsername: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String) =
            Result.failure<Unit>(UnsupportedOperationException())
        override fun observeAllUsers(): Flow<List<UserProfile>> =
            MutableStateFlow(listOfNotNull(activeUser.value))
    }

    private class ReactiveAnalyticsProgressRepository(
        masterProblems: List<MasterProblem>,
    ) : ProgressRepository {
        private val masterFlow = MutableStateFlow(masterProblems)
        private val rows = MutableStateFlow<Map<Pair<Long, Long>, UserProgress>>(emptyMap())
        private var nextId = 1L

        override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> =
            combine(masterFlow, rows) { problems, map ->
                val done = map.values.count { it.userId == userId && it.status == ProblemStatus.DONE }
                DashboardSummary(problems.size, done, (problems.size - done).coerceAtLeast(0), problems.isNotEmpty())
            }

        override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> =
            combine(masterFlow, rows) { problems, map ->
                ProgressAnalyticsCalculator.compute(
                    masterProblems = problems,
                    userProgress = map.values.filter { it.userId == userId },
                    expectedUserId = userId,
                )
            }

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgress>> =
            rows.map { map -> map.values.filter { it.userId == userId } }

        override fun observeProgressMapForUser(userId: Long): Flow<Map<Long, UserProgress>> =
            rows.map { map -> map.values.filter { it.userId == userId }.associateBy { it.problemId } }

        override fun observeProgressForProblem(userId: Long, problemId: Long): Flow<UserProgress?> =
            rows.map { map -> map[userId to problemId] }

        override suspend fun updateProblemStatus(userId: Long, problemId: Long, status: ProblemStatus): Result<Unit> {
            val key = userId to problemId
            val existing = rows.value[key]
            val updated = existing?.copy(status = status, updatedAtMillis = 2_000L) ?: UserProgress(
                progressId = nextId++,
                userId = userId,
                problemId = problemId,
                status = status,
                notes = "",
                revisit = RevisitStatus.NOT_ATTEMPTED,
                updatedAtMillis = 2_000L,
            )
            rows.value = rows.value + (key to updated)
            return Result.success(Unit)
        }

        override suspend fun updateProblemRevisit(userId: Long, problemId: Long, revisit: RevisitStatus): Result<Unit> {
            val key = userId to problemId
            val existing = rows.value[key]
            val updated = existing?.copy(revisit = revisit, updatedAtMillis = 2_000L) ?: UserProgress(
                progressId = nextId++,
                userId = userId,
                problemId = problemId,
                status = ProblemStatus.NOT_ATTEMPTED,
                notes = "",
                revisit = revisit,
                updatedAtMillis = 2_000L,
            )
            rows.value = rows.value + (key to updated)
            return Result.success(Unit)
        }

        override suspend fun updateProblemNotes(userId: Long, problemId: Long, notes: String): Result<Unit> {
            val key = userId to problemId
            val existing = rows.value[key]
            val updated = existing?.copy(notes = notes, updatedAtMillis = 2_000L) ?: UserProgress(
                progressId = nextId++,
                userId = userId,
                problemId = problemId,
                status = ProblemStatus.NOT_ATTEMPTED,
                notes = notes,
                revisit = RevisitStatus.NOT_ATTEMPTED,
                updatedAtMillis = 2_000L,
            )
            rows.value = rows.value + (key to updated)
            return Result.success(Unit)
        }

        override suspend fun ensureInitialProgressForUser(userId: Long) {
            val current = rows.value.toMutableMap()
            for (problem in masterFlow.value) {
                val key = userId to problem.problemId
                if (key !in current) {
                    current[key] = UserProgress(
                        progressId = nextId++,
                        userId = userId,
                        problemId = problem.problemId,
                        status = ProblemStatus.NOT_ATTEMPTED,
                        notes = "",
                        revisit = RevisitStatus.NOT_ATTEMPTED,
                        updatedAtMillis = 1_000L,
                    )
                }
            }
            rows.value = current
        }

        fun rowCountForUser(userId: Long): Int = rows.value.values.count { it.userId == userId }
    }

    private fun loadBundledRoadmapProblems(): List<MasterProblem> {
        val assetFile = listOf(
            File("src/main/assets/dsa_roadmap.json"),
            File("app/src/main/assets/dsa_roadmap.json"),
        ).first { it.exists() }
        val text = assetFile.readText(Charsets.UTF_8)
        val blockRegex = Regex("""\{[^{}]*"problemId"\s*:\s*\d+[^{}]*\}""")

        fun extractString(block: String, key: String): String {
            val match = Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""").find(block) ?: return ""
            return match.groupValues[1]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }

        fun extractNullableString(block: String, key: String): String? {
            if (Regex(""""$key"\s*:\s*null""").containsMatchIn(block)) return null
            return extractString(block, key).takeIf { it.isNotEmpty() }
        }

        fun extractLong(block: String, key: String): Long =
            Regex(""""$key"\s*:\s*(\d+)""").find(block)!!.groupValues[1].toLong()

        return blockRegex.findAll(text).map { match ->
            val block = match.value
            MasterProblem(
                problemId = extractLong(block, "problemId"),
                orderIndex = extractLong(block, "orderIndex").toInt(),
                serialNo = extractLong(block, "serialNo").toInt(),
                subSerialNo = extractString(block, "subSerialNo"),
                phase = extractString(block, "phase"),
                topic = extractString(block, "topic"),
                subtopic = extractString(block, "subtopic"),
                problemName = extractString(block, "problemName"),
                problemUrl = extractNullableString(block, "problemUrl"),
                platform = extractString(block, "platform"),
                difficulty = extractString(block, "difficulty"),
            )
        }.toList()
    }
}
