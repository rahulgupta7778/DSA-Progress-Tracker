package com.example.dsatracker

import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.RoadmapHierarchyBuilder
import com.example.dsatracker.domain.model.RoadmapSearchMatcher
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.ui.navigation.RouteArgCodec
import com.example.dsatracker.ui.navigation.ScreenRoutes
import com.example.dsatracker.ui.screens.roadmap.PhaseDetailUiState
import com.example.dsatracker.ui.screens.roadmap.PhaseDetailViewModel
import com.example.dsatracker.ui.screens.roadmap.RoadmapOverviewViewModel
import com.example.dsatracker.ui.screens.roadmap.RoadmapViewMode
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsUiState
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class RoadmapNavigationAndViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var authenticProblems: List<MasterProblem>

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        authenticProblems = loadBundledRoadmapProblemsForTest()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `route arg codec safely round trips slashes colons ampersands and apostrophes`() {
        val trickyNames = listOf(
            "PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES",
            "Heaps / Priority Queues",
            "Two Pointers & Sliding Window",
            "Bridges, Articulation Points & Strongly Connected Components",
            "Kosaraju's Algorithm",
        )
        for (name in trickyNames) {
            val encoded = RouteArgCodec.encode(name)
            assertFalse("Encoded arg must not contain '/'", encoded.contains('/'))
            assertFalse("Encoded arg must not contain '?'", encoded.contains('?'))
            assertEquals(name, RouteArgCodec.decode(encoded))
        }
        assertTrue(ScreenRoutes.isRoadmapRoute(ScreenRoutes.ROUTE_ROADMAP))
        assertTrue(ScreenRoutes.isRoadmapRoute(ScreenRoutes.roadmapPhaseRoute(trickyNames[0])))
        assertTrue(ScreenRoutes.isRoadmapRoute(ScreenRoutes.roadmapTopicRoute(trickyNames[0], trickyNames[1], 42L)))
        assertTrue(ScreenRoutes.isRoadmapRoute(ScreenRoutes.roadmapProblemRoute(42L)))
        assertFalse(ScreenRoutes.isRoadmapRoute(ScreenRoutes.ROUTE_HOME))
    }

    @Test
    fun `hierarchy builder produces exact 9 phases 23 topics and 502 ordered problems from bundled data`() {
        assertEquals(502, authenticProblems.size)

        val phases = RoadmapHierarchyBuilder.buildPhases(authenticProblems)
        assertEquals(9, phases.size)
        assertEquals(23, phases.sumOf { it.topicCount })
        assertEquals(502, phases.sumOf { it.problemCount })

        assertEquals("PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES", phases.first().phaseName)
        assertEquals(64, phases.first().problemCount)
        assertEquals("Arrays", phases.first().topics.first().topicName)
        assertEquals(29, phases.first().topics.first().problemCount)

        assertEquals("PHASE 9 : EXHAUSTIVE SEARCH & OPTIMISATION", phases.last().phaseName)
        assertEquals(77, phases.last().problemCount)
        assertEquals("Dynamic Programming", phases.last().topics.last().topicName)
        assertEquals(55, phases.last().topics.last().problemCount)
    }

    @Test
    fun `overview viewmodel loads all phases and searches across problem name topic and subtopic`() = runTest {
        val repo = InMemoryRoadmapRepository(authenticProblems)
        val userRepo = TestActiveUserRepository(UserProfile(1L, "Test User", "test_user", "2001-01-01", 1_000L))
        val progressRepo = TestInMemoryProgressRepository()
        val viewModel = RoadmapOverviewViewModel(repo, userRepo, progressRepo)

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val initial = viewModel.uiState.value
        assertFalse(initial.isLoading)
        assertEquals(9, initial.phases.size)
        assertEquals(23, initial.totalTopics)
        assertEquals(502, initial.totalProblems)
        assertFalse(initial.isSearchActive)

        // Search by problem name (appears in Recursion and DP)
        viewModel.onSearchQueryChanged("Fibonacci Number")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSearchActive)
        assertEquals(2, viewModel.uiState.value.searchResults.size)
        assertEquals(listOf("Recursion", "Dynamic Programming"), viewModel.uiState.value.searchResults.map { it.topic })

        // Search by topic
        viewModel.onSearchQueryChanged("Heaps / Priority Queues")
        advanceUntilIdle()
        assertEquals(15, viewModel.uiState.value.searchResults.size)

        // Search by subtopic prioritizes the 16 exact "Array Basics" matches first ("Array Basics" [6] + "BS on 1D Array Basics" [10])
        viewModel.onSearchQueryChanged("Array Basics")
        advanceUntilIdle()
        val arrayBasicsResults = viewModel.uiState.value.searchResults
        assertTrue(arrayBasicsResults.size >= 16)
        assertTrue(arrayBasicsResults.take(16).all { it.subtopic.contains("Array Basics", ignoreCase = true) })

        // Non-matching search yields clean empty state
        viewModel.onSearchQueryChanged("zz_non_existent_query_999")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.searchResults.isEmpty())

        // Clear search restores overview
        viewModel.clearSearch()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSearchActive)
        assertEquals(9, viewModel.uiState.value.phases.size)

        collectJob.cancel()
    }

    @Test
    fun `phase detail and topic problems viewmodels preserve authentic hierarchy and expand collapse`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepository(authenticProblems)
        val userRepo = TestActiveUserRepository(UserProfile(1L, "Test User", "test_user", "2001-01-01", 1_000L))
        val progressRepo = TestInMemoryProgressRepository()
        val phaseName = "PHASE 4 : OBJECT ORIENTED CONCEPTS"

        val phaseVm = PhaseDetailViewModel(phaseName, repo, userRepo, progressRepo)
        val phaseJob = backgroundScope.launch { phaseVm.uiState.collect {} }
        advanceUntilIdle()

        val phaseState = phaseVm.uiState.value as PhaseDetailUiState.Content
        assertEquals(1, phaseState.topics.size)
        assertEquals("OOPS", phaseState.topics.first().topicName)
        assertEquals(6, phaseState.topics.first().problemCount)
        assertEquals(2, phaseState.topics.first().subtopicCount)

        val firstOopsId = authenticProblems.first { it.topic == "OOPS" }.problemId
        val topicVm = TopicProblemsViewModel(
            phaseName = phaseName,
            topicName = "OOPS",
            highlightedProblemId = firstOopsId,
            roadmapRepository = repo,
            userRepository = userRepo,
            progressRepository = progressRepo,
        )
        val topicJob = backgroundScope.launch { topicVm.uiState.collect {} }
        advanceUntilIdle()

        val topicState = topicVm.uiState.value as TopicProblemsUiState.Content
        assertEquals(6, topicState.totalProblems)
        assertEquals(listOf("OOPS Fundamentals", "Design Patterns"), topicState.subtopics.map { it.subtopicName })
        assertEquals(firstOopsId, topicState.highlightedProblemId)
        assertTrue(topicState.subtopics.flatMap { it.problems }.all { it.problemUrl == null && it.platform == "Unknown" })

        // Collapse single subtopic
        topicVm.toggleSubtopic("Design Patterns")
        advanceUntilIdle()
        assertEquals(setOf("Design Patterns"), (topicVm.uiState.value as TopicProblemsUiState.Content).collapsedSubtopics)

        // Collapse all then expand all
        topicVm.toggleExpandOrCollapseAll()
        advanceUntilIdle()
        assertTrue((topicVm.uiState.value as TopicProblemsUiState.Content).areAllCollapsed)

        topicVm.toggleExpandOrCollapseAll()
        advanceUntilIdle()
        assertTrue((topicVm.uiState.value as TopicProblemsUiState.Content).collapsedSubtopics.isEmpty())

        phaseJob.cancel()
        topicJob.cancel()
    }

    @Test
    fun `search matcher supports problem numbers sub-serials platforms difficulty status notes and multi-word queries`() {
        val problem42 = authenticProblems.first { it.serialNo == 42 }
        val progressMap = mapOf(
            problem42.problemId to UserProgress(
                progressId = 1L,
                userId = 1L,
                problemId = problem42.problemId,
                status = ProblemStatus.DONE,
                notes = "Remember optimal two pointer invariant",
                revisit = RevisitStatus.REVISIT,
                updatedAtMillis = 2_000L,
            ),
        )

        // Exact "#42" returns only serial 42
        val exactHash = RoadmapSearchMatcher.filter(authenticProblems, "#42", progressMap)
        assertEquals(listOf(problem42.problemId), exactHash.map { it.problemId })

        // Pure numeric "42" prioritizes exact serial 42 first, followed by secondary matches containing 42
        val pureNumeric = RoadmapSearchMatcher.filter(authenticProblems, "42", progressMap)
        assertTrue(pureNumeric.size > 1)
        assertEquals(42, pureNumeric.first().serialNo)

        // Sub-serial match (e.g. a problem with a non-empty subSerialNo if present, or serial #1)
        val firstProblem = authenticProblems.first { it.serialNo == 1 }
        assertEquals(listOf(firstProblem.problemId), RoadmapSearchMatcher.filter(authenticProblems, "#1").map { it.problemId })

        // Platform search
        val leetCodeResults = RoadmapSearchMatcher.filter(authenticProblems, "LeetCode")
        assertTrue(leetCodeResults.isNotEmpty())
        assertTrue(leetCodeResults.all { it.platform.equals("LeetCode", ignoreCase = true) || it.problemName.contains("leetcode", ignoreCase = true) })

        // Explicit difficulty search (e.g. "difficulty 3" / "diff 3")
        val existingDifficulty = authenticProblems.firstOrNull { it.difficulty.isNotBlank() && it.difficulty.all(Char::isDigit) }?.difficulty
        if (existingDifficulty != null) {
            val byDifficulty = RoadmapSearchMatcher.filter(authenticProblems, "difficulty $existingDifficulty")
            val byShortDiff = RoadmapSearchMatcher.filter(authenticProblems, "diff $existingDifficulty")
            assertTrue(byDifficulty.isNotEmpty())
            assertEquals(byDifficulty.map { it.problemId }, byShortDiff.map { it.problemId })
            assertTrue(byDifficulty.all { it.difficulty == existingDifficulty })
        }

        // Multi-word combined query (topic/subtopic/name + platform)
        val combined = RoadmapSearchMatcher.filter(authenticProblems, "Arrays LeetCode")
        assertTrue(combined.isNotEmpty())
        assertTrue(
            combined.all { problem ->
                val matchesArrays = problem.topic.contains("Arrays", ignoreCase = true) ||
                    problem.subtopic.contains("Arrays", ignoreCase = true) ||
                    problem.problemName.contains("Arrays", ignoreCase = true)
                matchesArrays && problem.platform.contains("LeetCode", ignoreCase = true)
            },
        )

        // Active user status + notes search
        val byNoteToken = RoadmapSearchMatcher.filter(authenticProblems, "invariant", progressMap)
        assertEquals(listOf(problem42.problemId), byNoteToken.map { it.problemId })

        val byStatusAndNumber = RoadmapSearchMatcher.filter(authenticProblems, "#42 done", progressMap)
        assertEquals(listOf(problem42.problemId), byStatusAndNumber.map { it.problemId })

        val byRevisitAndNote = RoadmapSearchMatcher.filter(authenticProblems, "revisit invariant", progressMap)
        assertEquals(listOf(problem42.problemId), byRevisitAndNote.map { it.problemId })

        // Blank query returns empty
        assertTrue(RoadmapSearchMatcher.filter(authenticProblems, "   ", progressMap).isEmpty())
    }

    @Test
    fun `phase detail and topic problems viewmodels support scoped search by number name and status`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepository(authenticProblems)
        val userRepo = TestActiveUserRepository(UserProfile(1L, "Test User", "test_user", "2001-01-01", 1_000L))
        val progressRepo = TestInMemoryProgressRepository()
        val phase1 = "PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES"
        val firstArrayProblem = authenticProblems.first { it.phase == phase1 && it.topic == "Arrays" }
        progressRepo.updateProblemStatus(1L, firstArrayProblem.problemId, ProblemStatus.DONE)

        // Phase-scoped search
        val phaseVm = PhaseDetailViewModel(phase1, repo, userRepo, progressRepo)
        val phaseJob = backgroundScope.launch { phaseVm.uiState.collect {} }
        advanceUntilIdle()

        phaseVm.onSearchQueryChanged("#${firstArrayProblem.serialNo}")
        advanceUntilIdle()
        val phaseSearchState = phaseVm.uiState.value as PhaseDetailUiState.Content
        assertTrue(phaseSearchState.isSearchActive)
        assertEquals(listOf(firstArrayProblem.problemId), phaseSearchState.searchResults.map { it.problemId })

        // Searching a problem from Phase 9 inside Phase 1 returns empty
        val phase9Problem = authenticProblems.first { it.phase.startsWith("PHASE 9") }
        phaseVm.onSearchQueryChanged("#${phase9Problem.serialNo}")
        advanceUntilIdle()
        assertTrue((phaseVm.uiState.value as PhaseDetailUiState.Content).searchResults.isEmpty())

        phaseVm.clearSearch()
        advanceUntilIdle()
        assertFalse((phaseVm.uiState.value as PhaseDetailUiState.Content).isSearchActive)

        // Topic-scoped search auto-expands collapsed subtopics and restores on clear
        val topicVm = TopicProblemsViewModel(
            phaseName = phase1,
            topicName = "Arrays",
            highlightedProblemId = null,
            roadmapRepository = repo,
            userRepository = userRepo,
            progressRepository = progressRepo,
        )
        val topicJob = backgroundScope.launch { topicVm.uiState.collect {} }
        advanceUntilIdle()

        topicVm.toggleExpandOrCollapseAll()
        advanceUntilIdle()
        assertTrue((topicVm.uiState.value as TopicProblemsUiState.Content).areAllCollapsed)

        topicVm.onSearchQueryChanged("done")
        advanceUntilIdle()
        val topicSearchState = topicVm.uiState.value as TopicProblemsUiState.Content
        assertTrue(topicSearchState.isSearchActive)
        assertEquals(1, topicSearchState.matchingProblemCount)
        assertTrue(topicSearchState.collapsedSubtopics.isEmpty())
        assertEquals(
            listOf(firstArrayProblem.problemId),
            topicSearchState.subtopics.flatMap { it.problems }.map { it.problemId },
        )

        topicVm.clearSearch()
        advanceUntilIdle()
        val restoredTopicState = topicVm.uiState.value as TopicProblemsUiState.Content
        assertFalse(restoredTopicState.isSearchActive)
        assertTrue(restoredTopicState.areAllCollapsed)

        phaseJob.cancel()
        topicJob.cancel()
    }

    @Test
    fun `overview viewmodel supports all problems list mode with status platform and search filters`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepository(authenticProblems)
        val userRepo = TestActiveUserRepository(UserProfile(1L, "Test User", "test_user", "2001-01-01", 1_000L))
        val progressRepo = TestInMemoryProgressRepository()
        val leetCodeProblem = authenticProblems.first { it.platform == "LeetCode" }
        val gfgProblem = authenticProblems.first { it.platform == "GeeksforGeeks" }
        progressRepo.updateProblemStatus(1L, leetCodeProblem.problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(1L, gfgProblem.problemId, ProblemStatus.DONE)

        val viewModel = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(RoadmapViewMode.PHASES, viewModel.uiState.value.viewMode)
        assertEquals(502, viewModel.uiState.value.filteredAllProblems.size)
        assertEquals("LeetCode", viewModel.uiState.value.availablePlatforms.first())
        assertEquals("Unknown", viewModel.uiState.value.availablePlatforms.last())

        // Switch to LeetCode-style All Problems list mode
        viewModel.selectViewMode(RoadmapViewMode.ALL_PROBLEMS)
        advanceUntilIdle()
        assertEquals(RoadmapViewMode.ALL_PROBLEMS, viewModel.uiState.value.viewMode)

        // Filter by Platform = LeetCode (341 authentic problems)
        viewModel.selectPlatformFilter("LeetCode")
        advanceUntilIdle()
        assertEquals(341, viewModel.uiState.value.filteredAllProblems.size)
        assertTrue(viewModel.uiState.value.filteredAllProblems.all { it.platform == "LeetCode" })

        // Combine Platform = LeetCode + Status = Done -> 1 matching problem
        viewModel.selectStatusFilter(ProblemStatus.DONE)
        advanceUntilIdle()
        assertEquals(listOf(leetCodeProblem.problemId), viewModel.uiState.value.filteredAllProblems.map { it.problemId })

        // Status = Not Attempted + Platform = LeetCode -> 340 remaining
        viewModel.selectStatusFilter(ProblemStatus.NOT_ATTEMPTED)
        advanceUntilIdle()
        assertEquals(340, viewModel.uiState.value.filteredAllProblems.size)

        // Reset all filters -> back to all 502 problems
        viewModel.clearAllListFilters()
        advanceUntilIdle()
        assertEquals(502, viewModel.uiState.value.filteredAllProblems.size)
        assertFalse(viewModel.uiState.value.hasActiveListFilters)

        collectJob.cancel()
    }

    private class InMemoryRoadmapRepository(
        problems: List<MasterProblem>,
    ) : RoadmapRepository {
        private val flow = MutableStateFlow(problems)

        override fun observeTotalProblemCount(): Flow<Int> = flow.map { it.size }
        override suspend fun getTotalProblemCount(): Int = flow.value.size
        override fun observeMasterProblems(): Flow<List<MasterProblem>> = flow
        override suspend fun getProblemById(problemId: Long): MasterProblem? =
            flow.value.firstOrNull { it.problemId == problemId }
        override fun observeProblemById(problemId: Long): Flow<MasterProblem?> =
            flow.map { list -> list.firstOrNull { it.problemId == problemId } }
        override fun observeDistinctTopics(): Flow<List<String>> =
            flow.map { list -> list.map { it.topic }.distinct() }
        override fun observeProblemsByTopic(topic: String): Flow<List<MasterProblem>> =
            flow.map { list -> list.filter { it.topic == topic } }
        override fun observeProblemsByPhase(phase: String): Flow<List<MasterProblem>> =
            flow.map { list -> list.filter { it.phase == phase } }
        override fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblem>> =
            flow.map { list -> list.filter { it.phase == phase && it.topic == topic } }
        override fun searchProblems(query: String): Flow<List<MasterProblem>> =
            flow.map { list ->
                val needle = query.trim().lowercase()
                if (needle.isEmpty()) emptyList() else list.filter {
                    it.problemName.lowercase().contains(needle) ||
                        it.topic.lowercase().contains(needle) ||
                        it.subtopic.lowercase().contains(needle)
                }
            }
        override suspend fun initializeRoadmapAssetIfNeeded() = Unit
    }

    private class TestActiveUserRepository(initialUser: UserProfile?) : UserRepository {
        private val activeUser = MutableStateFlow(initialUser)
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

    private class TestInMemoryProgressRepository : ProgressRepository {
        private val store = MutableStateFlow<Map<Pair<Long, Long>, UserProgress>>(emptyMap())

        override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> =
            store.map { map ->
                val done = map.values.count { it.userId == userId && it.status == ProblemStatus.DONE }
                DashboardSummary(502, done, (502 - done).coerceAtLeast(0), true)
            }

        override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> =
            store.map { map ->
                ProgressAnalyticsCalculator.compute(
                    masterProblems = emptyList(),
                    userProgress = map.values.filter { it.userId == userId },
                    expectedUserId = userId,
                )
            }

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgress>> =
            store.map { map -> map.values.filter { it.userId == userId } }

        override fun observeProgressMapForUser(userId: Long): Flow<Map<Long, UserProgress>> =
            store.map { map -> map.values.filter { it.userId == userId }.associateBy { it.problemId } }

        override fun observeProgressForProblem(userId: Long, problemId: Long): Flow<UserProgress?> =
            store.map { map -> map[userId to problemId] }

        override suspend fun updateProblemStatus(userId: Long, problemId: Long, status: ProblemStatus): Result<Unit> {
            val existing = store.value[userId to problemId]
            val updated = existing?.copy(status = status) ?: UserProgress(
                progressId = store.value.size + 1L,
                userId = userId,
                problemId = problemId,
                status = status,
                notes = "",
                revisit = RevisitStatus.NOT_ATTEMPTED,
                updatedAtMillis = 1_000L,
            )
            store.value = store.value + ((userId to problemId) to updated)
            return Result.success(Unit)
        }

        override suspend fun updateProblemRevisit(userId: Long, problemId: Long, revisit: RevisitStatus): Result<Unit> {
            val existing = store.value[userId to problemId]
            val updated = existing?.copy(revisit = revisit) ?: UserProgress(
                progressId = store.value.size + 1L,
                userId = userId,
                problemId = problemId,
                status = ProblemStatus.NOT_ATTEMPTED,
                notes = "",
                revisit = revisit,
                updatedAtMillis = 1_000L,
            )
            store.value = store.value + ((userId to problemId) to updated)
            return Result.success(Unit)
        }

        override suspend fun updateProblemNotes(userId: Long, problemId: Long, notes: String): Result<Unit> {
            val existing = store.value[userId to problemId]
            val updated = existing?.copy(notes = notes) ?: UserProgress(
                progressId = store.value.size + 1L,
                userId = userId,
                problemId = problemId,
                status = ProblemStatus.NOT_ATTEMPTED,
                notes = notes,
                revisit = RevisitStatus.NOT_ATTEMPTED,
                updatedAtMillis = 1_000L,
            )
            store.value = store.value + ((userId to problemId) to updated)
            return Result.success(Unit)
        }

        override suspend fun ensureInitialProgressForUser(userId: Long) = Unit
    }

    /**
     * Pure-JVM reader for app/src/main/assets/dsa_roadmap.json so unit tests validate
     * real ViewModels directly against all 502 authentic extracted entries.
     */
    private fun loadBundledRoadmapProblemsForTest(): List<MasterProblem> {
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
