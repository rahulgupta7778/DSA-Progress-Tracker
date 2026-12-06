package com.example.dsatracker

import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.PlatformIdentifier
import com.example.dsatracker.domain.model.ProblemFilterCriteria
import com.example.dsatracker.domain.model.ProblemSortOption
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.RoadmapFilterEngine
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.ui.screens.roadmap.RoadmapOverviewViewModel
import com.example.dsatracker.ui.screens.roadmap.RoadmapViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class Phase7SearchAndFilterTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var authenticProblems: List<MasterProblem>

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        authenticProblems = loadAuthentic502Problems()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `search supports name topic subtopic serial number partial case-insensitive and whitespace trimming`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // 1. Problem name (partial, mixed case, leading/trailing spaces)
        vm.onSearchQueryChanged("   fIbOnAcCi   ")
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.problemName.contains("Fibonacci", ignoreCase = true) })

        // 2. Topic (partial + case-insensitive)
        vm.onSearchQueryChanged("  priority queues ")
        advanceUntilIdle()
        assertEquals(15, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.topic == "Heaps / Priority Queues" })

        // 3. Subtopic
        vm.onSearchQueryChanged("design patterns")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.filteredProblems.isNotEmpty())
        assertTrue(vm.uiState.value.filteredProblems.all { it.subtopic.contains("Design Patterns", ignoreCase = true) })

        // 4. Serial number ("#42", "# 42", "42")
        vm.onSearchQueryChanged(" #42 ")
        advanceUntilIdle()
        assertEquals(listOf(42), vm.uiState.value.filteredProblems.map { it.serialNo })

        vm.onSearchQueryChanged("# 42")
        advanceUntilIdle()
        assertEquals(listOf(42), vm.uiState.value.filteredProblems.map { it.serialNo })

        vm.onSearchQueryChanged("42")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.filteredProblems.size > 1)
        assertEquals(42, vm.uiState.value.filteredProblems.first().serialNo)

        // Clear search restores full roadmap immediately
        vm.clearSearch()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isSearchActive)
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        job.cancel()
    }

    @Test
    fun `platform filter derives authentic options only and filters accurately`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val platforms = vm.uiState.value.availableFilters.platforms
        // Authentic 502 dataset contains 6 platforms (no "Other" records -> must not be displayed)
        assertEquals(
            listOf(
                PlatformIdentifier.PLATFORM_LEETCODE,
                PlatformIdentifier.PLATFORM_GEEKSFORGEEKS,
                PlatformIdentifier.PLATFORM_CSES,
                PlatformIdentifier.PLATFORM_HACKERRANK,
                PlatformIdentifier.PLATFORM_NAUKRI,
                PlatformIdentifier.PLATFORM_UNKNOWN,
            ),
            platforms,
        )
        assertFalse(PlatformIdentifier.PLATFORM_OTHER in platforms)

        vm.selectPlatformFilter(PlatformIdentifier.PLATFORM_LEETCODE)
        advanceUntilIdle()
        assertEquals(341, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.platform == PlatformIdentifier.PLATFORM_LEETCODE })

        vm.selectPlatformFilter(PlatformIdentifier.PLATFORM_GEEKSFORGEEKS)
        advanceUntilIdle()
        assertEquals(147, vm.uiState.value.filteredProblems.size)

        vm.selectPlatformFilter(PlatformIdentifier.PLATFORM_UNKNOWN)
        advanceUntilIdle()
        assertEquals(11, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.problemUrl == null })

        vm.selectPlatformFilter(null)
        advanceUntilIdle()
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        job.cancel()
    }

    @Test
    fun `difficulty filter uses exact numeric values 1 to 5 and supports multi-select and clear`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(listOf("1", "2", "3", "4", "5"), vm.uiState.value.availableFilters.difficulties)

        // Single numeric difficulty 1 -> 42 authentic problems
        vm.toggleDifficultyFilter("1")
        advanceUntilIdle()
        assertEquals(42, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.difficulty == "1" })

        // Add difficulty 5 (multi-select {1, 5}) -> 42 + 50 = 92 authentic problems
        vm.toggleDifficultyFilter("5")
        advanceUntilIdle()
        assertEquals(setOf("1", "5"), vm.uiState.value.filterCriteria.selectedDifficulties)
        assertEquals(92, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.difficulty == "1" || it.difficulty == "5" })

        // Deselect 1 -> only 5 remains (50)
        vm.toggleDifficultyFilter("1")
        advanceUntilIdle()
        assertEquals(50, vm.uiState.value.filteredProblems.size)

        // Clear difficulty filter -> 502
        vm.clearDifficultyFilter()
        advanceUntilIdle()
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        job.cancel()
    }

    @Test
    fun `status and revisit filters treat missing records as Not Attempted refresh live and isolate users`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userA = UserProfile(10L, "User A", "user_a", "2000-05-05", 1_000L)
        val userB = UserProfile(20L, "User B", "user_b", "2001-06-06", 2_000L)
        val userRepo = SwitchableUserRepo(userA)
        val progressRepo = InMemoryProgressRepo()

        val p1 = authenticProblems[0]
        val p2 = authenticProblems[1]
        val p3 = authenticProblems[2]

        // User B marks p1, p2, p3 as Done + Revisit; User A has NO progress records yet
        progressRepo.updateProblemStatus(userB.userId, p1.problemId, ProblemStatus.DONE)
        progressRepo.updateProblemStatus(userB.userId, p2.problemId, ProblemStatus.DONE)
        progressRepo.updateProblemRevisit(userB.userId, p1.problemId, RevisitStatus.REVISIT)
        progressRepo.updateProblemRevisit(userB.userId, p3.problemId, RevisitStatus.CAN_REVISIT)

        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // User A: all 502 missing records must be treated as Not Attempted (status & revisit)
        vm.selectStatusFilter(ProblemStatus.NOT_ATTEMPTED)
        advanceUntilIdle()
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        vm.selectStatusFilter(ProblemStatus.DONE)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.filteredProblems.isEmpty())

        // Live status update for User A immediately updates active status filter results
        vm.updateProblemStatus(p1.problemId, ProblemStatus.DONE)
        advanceUntilIdle()
        assertEquals(listOf(p1.problemId), vm.uiState.value.filteredProblems.map { it.problemId })

        // Verify Not Attempted now drops to 501 for User A
        vm.selectStatusFilter(ProblemStatus.NOT_ATTEMPTED)
        advanceUntilIdle()
        assertEquals(501, vm.uiState.value.filteredProblems.size)

        // Revisit filter for User A
        vm.selectStatusFilter(null)
        vm.selectRevisitFilter(RevisitStatus.REVISIT)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.filteredProblems.isEmpty())

        progressRepo.updateProblemRevisit(userA.userId, p2.problemId, RevisitStatus.REVISIT)
        advanceUntilIdle()
        assertEquals(listOf(p2.problemId), vm.uiState.value.filteredProblems.map { it.problemId })

        // Switching to User B immediately reflects ONLY User B's revisit records (p1, NOT p2)
        userRepo.switchUser(userB)
        advanceUntilIdle()
        assertEquals(listOf(p1.problemId), vm.uiState.value.filteredProblems.map { it.problemId })

        // Defensive engine check: stray foreign user entries in map are ignored when expectedUserId is supplied
        val mixedMap = mapOf(
            p1.problemId to UserProgress(1L, userB.userId, p1.problemId, ProblemStatus.DONE, "", RevisitStatus.REVISIT, 1L),
            p2.problemId to UserProgress(2L, userA.userId, p2.problemId, ProblemStatus.DONE, "", RevisitStatus.REVISIT, 1L),
        )
        val userAOnly = RoadmapFilterEngine.applyFiltersAndSort(
            allProblems = authenticProblems,
            criteria = ProblemFilterCriteria(selectedStatus = ProblemStatus.DONE),
            progressByProblemId = mixedMap,
            expectedUserId = userA.userId,
        )
        assertEquals(listOf(p2.problemId), userAOnly.map { it.problemId })

        job.cancel()
    }

    @Test
    fun `cascading phase topic and subtopic filters narrow child options and reset on parent change or clear`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(9, vm.uiState.value.availableFilters.phases.size)
        assertEquals(23, vm.uiState.value.availableFilters.topics.size)

        val phase1 = "PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES"
        vm.selectPhaseFilter(phase1)
        advanceUntilIdle()
        assertEquals(64, vm.uiState.value.filteredProblems.size)
        val phase1Topics = vm.uiState.value.availableFilters.topics
        assertTrue(phase1Topics.contains("Arrays"))
        assertFalse(phase1Topics.contains("Dynamic Programming"))

        vm.selectTopicFilter("Arrays")
        advanceUntilIdle()
        assertEquals(29, vm.uiState.value.filteredProblems.size)
        val arraySubtopics = vm.uiState.value.availableFilters.subtopics
        assertTrue(arraySubtopics.contains("Array Basics"))
        assertFalse(arraySubtopics.contains("Design Patterns"))

        vm.selectSubtopicFilter("Array Basics")
        advanceUntilIdle()
        assertEquals(6, vm.uiState.value.filteredProblems.size)
        assertTrue(vm.uiState.value.filteredProblems.all { it.subtopic == "Array Basics" })

        // Clearing Topic resets Subtopic
        vm.selectTopicFilter(null)
        advanceUntilIdle()
        assertNull(vm.uiState.value.filterCriteria.selectedTopic)
        assertNull(vm.uiState.value.filterCriteria.selectedSubtopic)
        assertEquals(64, vm.uiState.value.filteredProblems.size)

        // Re-select Topic + Subtopic, then clearing Phase resets both Topic and Subtopic
        vm.selectTopicFilter("Arrays")
        vm.selectSubtopicFilter("Array Basics")
        advanceUntilIdle()
        assertEquals(6, vm.uiState.value.filteredProblems.size)

        vm.selectPhaseFilter(null)
        advanceUntilIdle()
        assertNull(vm.uiState.value.filterCriteria.selectedPhase)
        assertNull(vm.uiState.value.filterCriteria.selectedTopic)
        assertNull(vm.uiState.value.filterCriteria.selectedSubtopic)
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        job.cancel()
    }

    @Test
    fun `combined multi-filter query applies all conditions simultaneously and clearAll resets everything`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val target = authenticProblems.first {
            it.platform == PlatformIdentifier.PLATFORM_LEETCODE && it.difficulty == "3"
        }
        progressRepo.updateProblemStatus(1L, target.problemId, ProblemStatus.TRIED)
        progressRepo.updateProblemRevisit(1L, target.problemId, RevisitStatus.REVISIT)

        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onSearchQueryChanged(target.problemName.take(6))
        vm.selectPhaseFilter(target.phase)
        vm.selectTopicFilter(target.topic)
        if (target.subtopic.isNotBlank()) {
            vm.selectSubtopicFilter(target.subtopic)
        }
        vm.selectPlatformFilter(PlatformIdentifier.PLATFORM_LEETCODE)
        vm.toggleDifficultyFilter("3")
        vm.selectStatusFilter(ProblemStatus.TRIED)
        vm.selectRevisitFilter(RevisitStatus.REVISIT)
        vm.selectSortOption(ProblemSortOption.NAME_ASC)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.isResultsModeActive)
        assertTrue(state.activeFilterCount >= 6)
        assertEquals(listOf(target.problemId), state.filteredProblems.map { it.problemId })

        // Clear All resets search, every filter, and sort order
        vm.clearAllFilters()
        advanceUntilIdle()
        val cleared = vm.uiState.value
        assertEquals("", cleared.searchQuery)
        assertEquals(0, cleared.activeFilterCount)
        assertEquals(ProblemSortOption.ORIGINAL_ORDER, cleared.filterCriteria.sortOption)
        assertFalse(cleared.isResultsModeActive)
        assertEquals(502, cleared.filteredProblems.size)
        assertEquals((1..502).toList(), cleared.filteredProblems.map { it.orderIndex })

        job.cancel()
    }

    @Test
    fun `sorting supports original order name A-Z difficulty ascending and descending without mutating data`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Default is original roadmap order
        assertEquals(ProblemSortOption.ORIGINAL_ORDER, vm.uiState.value.filterCriteria.sortOption)
        assertEquals((1..502).toList(), vm.uiState.value.filteredProblems.map { it.orderIndex })

        // Combine sorting with an active Platform filter (GeeksforGeeks: 147 problems)
        vm.selectViewMode(RoadmapViewMode.ALL_PROBLEMS)
        vm.selectPlatformFilter(PlatformIdentifier.PLATFORM_GEEKSFORGEEKS)
        advanceUntilIdle()
        assertEquals(147, vm.uiState.value.filteredProblems.size)

        // Name A-Z
        vm.selectSortOption(ProblemSortOption.NAME_ASC)
        advanceUntilIdle()
        val names = vm.uiState.value.filteredProblems.map { it.problemName.trim().lowercase(Locale.US) }
        assertEquals(names.sorted(), names)

        // Difficulty Lowest to Highest (1 -> 5)
        vm.selectSortOption(ProblemSortOption.DIFFICULTY_ASC)
        advanceUntilIdle()
        val diffsAsc = vm.uiState.value.filteredProblems.map { it.difficulty.toInt() }
        assertEquals(diffsAsc.sorted(), diffsAsc)
        assertEquals(1, diffsAsc.first())
        assertEquals(5, diffsAsc.last())

        // Difficulty Highest to Lowest (5 -> 1)
        vm.selectSortOption(ProblemSortOption.DIFFICULTY_DESC)
        advanceUntilIdle()
        val diffsDesc = vm.uiState.value.filteredProblems.map { it.difficulty.toInt() }
        assertEquals(diffsDesc.sortedDescending(), diffsDesc)
        assertEquals(5, diffsDesc.first())
        assertEquals(1, diffsDesc.last())

        // Restore original order
        vm.resetSortOption()
        advanceUntilIdle()
        val restoredOrder = vm.uiState.value.filteredProblems.map { it.orderIndex }
        assertEquals(restoredOrder.sorted(), restoredOrder)
        // Underlying master dataset remains strictly untouched
        assertEquals((1..502).toList(), authenticProblems.map { it.orderIndex })

        job.cancel()
    }

    @Test
    fun `search debounces rapid typing while updating raw text immediately and clearing instantaneously`() = runTest(testDispatcher) {
        val repo = InMemoryRoadmapRepo(authenticProblems)
        val userRepo = SwitchableUserRepo(UserProfile(1L, "Aarav", "aarav", "2001-01-01", 1_000L))
        val progressRepo = InMemoryProgressRepo()
        val vm = RoadmapOverviewViewModel(repo, userRepo, progressRepo, searchDebounceMs = 180L)
        val job = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        vm.onSearchQueryChanged("Fib")
        advanceTimeBy(50L)
        // Raw query updates immediately so TextField never lags
        assertEquals("Fib", vm.uiState.value.searchQuery)
        // Filter has not fired prematurely before debounce window
        assertFalse(vm.uiState.value.isSearchActive)

        vm.onSearchQueryChanged("Fibonacci")
        advanceTimeBy(181L)
        assertTrue(vm.uiState.value.isSearchActive)
        assertEquals(2, vm.uiState.value.filteredProblems.size)

        // Clearing emits immediately without waiting for debounce delay
        vm.clearSearch()
        advanceTimeBy(1L)
        assertFalse(vm.uiState.value.isSearchActive)
        assertEquals(502, vm.uiState.value.filteredProblems.size)

        job.cancel()
    }

    private class InMemoryRoadmapRepo(problems: List<MasterProblem>) : RoadmapRepository {
        private val flow = MutableStateFlow(problems)
        override fun observeTotalProblemCount(): Flow<Int> = flow.map { it.size }
        override suspend fun getTotalProblemCount(): Int = flow.value.size
        override fun observeMasterProblems(): Flow<List<MasterProblem>> = flow
        override suspend fun getProblemById(problemId: Long): MasterProblem? = flow.value.firstOrNull { it.problemId == problemId }
        override fun observeProblemById(problemId: Long): Flow<MasterProblem?> = flow.map { it.firstOrNull { p -> p.problemId == problemId } }
        override fun observeDistinctTopics(): Flow<List<String>> = flow.map { list -> list.map { it.topic }.distinct() }
        override fun observeProblemsByTopic(topic: String): Flow<List<MasterProblem>> = flow.map { list -> list.filter { it.topic == topic } }
        override fun observeProblemsByPhase(phase: String): Flow<List<MasterProblem>> = flow.map { list -> list.filter { it.phase == phase } }
        override fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblem>> =
            flow.map { list -> list.filter { it.phase == phase && it.topic == topic } }
        override fun searchProblems(query: String): Flow<List<MasterProblem>> = flow.map { emptyList() }
        override suspend fun initializeRoadmapAssetIfNeeded() = Unit
    }

    private class SwitchableUserRepo(initialUser: UserProfile?) : UserRepository {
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
        override suspend fun signOutLocalUser() { activeUser.value = null }
        override suspend fun updateName(userId: Long, newName: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun updateUsername(userId: Long, newUsername: String) =
            Result.failure<UserProfile>(UnsupportedOperationException())
        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String) =
            Result.failure<Unit>(UnsupportedOperationException())
        override fun observeAllUsers(): Flow<List<UserProfile>> = MutableStateFlow(listOfNotNull(activeUser.value))
    }

    private class InMemoryProgressRepo : ProgressRepository {
        private val store = MutableStateFlow<Map<Pair<Long, Long>, UserProgress>>(emptyMap())

        override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> =
            store.map { DashboardSummary(502, 0, 502, true) }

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

        override suspend fun updateProblemNotes(userId: Long, problemId: Long, notes: String): Result<Unit> =
            Result.success(Unit)

        override suspend fun ensureInitialProgressForUser(userId: Long) = Unit
    }

    private fun loadAuthentic502Problems(): List<MasterProblem> {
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
