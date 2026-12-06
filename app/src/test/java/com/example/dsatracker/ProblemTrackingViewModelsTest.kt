package com.example.dsatracker

import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressAnalyticsCalculator
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.ui.screens.roadmap.ProblemDetailFeedback
import com.example.dsatracker.ui.screens.roadmap.ProblemDetailUiState
import com.example.dsatracker.ui.screens.roadmap.ProblemDetailViewModel
import com.example.dsatracker.ui.screens.roadmap.RoadmapOverviewViewModel
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsUiState
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class ProblemTrackingViewModelsTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var authenticProblems: List<MasterProblem>

    private val userA = UserProfile(
        userId = 10L,
        name = "Ananya Verma",
        username = "ananya_v",
        dateOfBirthIso = "2001-04-12",
        createdAtMillis = 1_700_000_000_000L,
    )
    private val userB = UserProfile(
        userId = 20L,
        name = "Rohan Kulkarni",
        username = "rohan_k",
        dateOfBirthIso = "2000-09-23",
        createdAtMillis = 1_700_000_100_000L,
    )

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
    fun `problem detail defaults to Not Attempted and supports all five statuses and four revisit values without duplicates`() = runTest(testDispatcher) {
        val targetProblem = authenticProblems.first()
        val roadmapRepo = FakeRoadmapRepository(authenticProblems)
        val userRepo = SwitchableUserRepository(userA)
        val progressRepo = UniqueKeyProgressRepository()

        val viewModel = ProblemDetailViewModel(
            problemId = targetProblem.problemId,
            roadmapRepository = roadmapRepo,
            userRepository = userRepo,
            progressRepository = progressRepo,
        )
        val job = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        // Defaults when no progress record exists
        val initial = viewModel.uiState.value as ProblemDetailUiState.Content
        assertEquals(targetProblem.problemName, initial.problem.problemName)
        assertEquals(ProblemStatus.NOT_ATTEMPTED, initial.status)
        assertEquals(RevisitStatus.NOT_ATTEMPTED, initial.revisit)
        assertEquals("", initial.savedNotes)
        assertEquals("", initial.notesDraft)
        assertEquals(0, progressRepo.recordCount())

        // Cycle through all 5 exact statuses
        for (status in ProblemStatus.entries) {
            viewModel.selectStatus(status)
            advanceUntilIdle()
            val state = viewModel.uiState.value as ProblemDetailUiState.Content
            assertEquals(status, state.status)
            assertEquals("Must maintain a single unique row per user+problem", 1, progressRepo.recordCount())
        }

        // Cycle through all 4 exact revisit values without altering status (currently DONE)
        for (revisit in RevisitStatus.entries) {
            viewModel.selectRevisit(revisit)
            advanceUntilIdle()
            val state = viewModel.uiState.value as ProblemDetailUiState.Content
            assertEquals(revisit, state.revisit)
            assertEquals(ProblemStatus.DONE, state.status)
            assertEquals(1, progressRepo.recordCount())
        }

        // Master roadmap remains completely unchanged
        assertEquals(502, roadmapRepo.getTotalProblemCount())
        assertEquals(targetProblem, roadmapRepo.getProblemById(targetProblem.problemId))

        job.cancel()
    }

    @Test
    fun `notes preserve line breaks survive restart are not overwritten by status changes and can be cleared`() = runTest(testDispatcher) {
        val targetProblem = authenticProblems[10]
        val roadmapRepo = FakeRoadmapRepository(authenticProblems)
        val userRepo = SwitchableUserRepository(userA)
        val progressRepo = UniqueKeyProgressRepository()

        val firstVm = ProblemDetailViewModel(targetProblem.problemId, roadmapRepo, userRepo, progressRepo)
        val feedbacks = mutableListOf<ProblemDetailFeedback>()
        val stateJob = backgroundScope.launch { firstVm.uiState.collect {} }
        val feedbackJob = backgroundScope.launch { firstVm.feedback.collect { feedbacks += it } }
        advanceUntilIdle()

        val multilineNote = "Approach:\n1. Sort input array\n2. Apply two pointers\n\nEdge case: empty input"
        firstVm.onNotesDraftChanged(multilineNote)
        advanceUntilIdle()
        assertTrue((firstVm.uiState.value as ProblemDetailUiState.Content).hasUnsavedNotes)

        // Updating status while editing must NOT overwrite unsaved note draft
        firstVm.selectStatus(ProblemStatus.LOGIC_DONE)
        advanceUntilIdle()
        val midEditState = firstVm.uiState.value as ProblemDetailUiState.Content
        assertEquals(ProblemStatus.LOGIC_DONE, midEditState.status)
        assertEquals(multilineNote, midEditState.notesDraft)
        assertTrue(midEditState.hasUnsavedNotes)

        // Save notes
        firstVm.saveNotes()
        advanceUntilIdle()
        val afterSave = firstVm.uiState.value as ProblemDetailUiState.Content
        assertEquals(multilineNote, afterSave.savedNotes)
        assertEquals(multilineNote, afterSave.notesDraft)
        assertFalse(afterSave.hasUnsavedNotes)
        assertTrue(feedbacks.contains(ProblemDetailFeedback.NotesSaved))

        stateJob.cancel()
        feedbackJob.cancel()

        // Simulate app reopen with a brand-new ViewModel reading from the same persistent repository
        val reopenedVm = ProblemDetailViewModel(targetProblem.problemId, roadmapRepo, userRepo, progressRepo)
        val reopenedJob = backgroundScope.launch { reopenedVm.uiState.collect {} }
        advanceUntilIdle()

        val reopenedState = reopenedVm.uiState.value as ProblemDetailUiState.Content
        assertEquals(ProblemStatus.LOGIC_DONE, reopenedState.status)
        assertEquals(multilineNote, reopenedState.savedNotes)
        assertEquals(multilineNote, reopenedState.notesDraft)

        // Clear notes persists empty string without affecting status
        reopenedVm.clearNotes()
        advanceUntilIdle()
        val clearedState = reopenedVm.uiState.value as ProblemDetailUiState.Content
        assertEquals("", clearedState.savedNotes)
        assertEquals("", clearedState.notesDraft)
        assertEquals(ProblemStatus.LOGIC_DONE, clearedState.status)
        assertEquals(1, progressRepo.recordCount())

        reopenedJob.cancel()
    }

    @Test
    fun `user progress is strictly isolated across different local accounts on detail and roadmap lists`() = runTest(testDispatcher) {
        val targetProblem = authenticProblems.first { it.topic == "Arrays" }
        val roadmapRepo = FakeRoadmapRepository(authenticProblems)
        val userRepo = SwitchableUserRepository(userA)
        val progressRepo = UniqueKeyProgressRepository()

        val detailVm = ProblemDetailViewModel(targetProblem.problemId, roadmapRepo, userRepo, progressRepo)
        val topicVm = TopicProblemsViewModel(
            phaseName = targetProblem.phase,
            topicName = targetProblem.topic,
            highlightedProblemId = null,
            roadmapRepository = roadmapRepo,
            userRepository = userRepo,
            progressRepository = progressRepo,
        )
        val overviewVm = RoadmapOverviewViewModel(roadmapRepo, userRepo, progressRepo)

        val detailJob = backgroundScope.launch { detailVm.uiState.collect {} }
        val topicJob = backgroundScope.launch { topicVm.uiState.collect {} }
        val overviewJob = backgroundScope.launch { overviewVm.uiState.collect {} }
        advanceUntilIdle()

        // User A marks problem Done + Revisit + personal note
        detailVm.selectStatus(ProblemStatus.DONE)
        detailVm.selectRevisit(RevisitStatus.REVISIT)
        detailVm.onNotesDraftChanged("User A private note")
        detailVm.saveNotes()
        advanceUntilIdle()

        assertEquals(ProblemStatus.DONE, (topicVm.uiState.value as TopicProblemsUiState.Content).statusForProblem(targetProblem.problemId))
        assertEquals(ProblemStatus.DONE, overviewVm.uiState.value.statusForProblem(targetProblem.problemId))

        // Switch active profile to User B
        userRepo.switchUser(userB)
        advanceUntilIdle()

        val userBDetail = detailVm.uiState.value as ProblemDetailUiState.Content
        assertEquals(ProblemStatus.NOT_ATTEMPTED, userBDetail.status)
        assertEquals(RevisitStatus.NOT_ATTEMPTED, userBDetail.revisit)
        assertEquals("", userBDetail.savedNotes)
        assertEquals("", userBDetail.notesDraft)
        assertEquals(
            ProblemStatus.NOT_ATTEMPTED,
            (topicVm.uiState.value as TopicProblemsUiState.Content).statusForProblem(targetProblem.problemId),
        )
        assertEquals(ProblemStatus.NOT_ATTEMPTED, overviewVm.uiState.value.statusForProblem(targetProblem.problemId))

        // User B updates status via Topic list quick update
        topicVm.updateProblemStatus(targetProblem.problemId, ProblemStatus.CODE_DONE)
        advanceUntilIdle()

        assertEquals(ProblemStatus.CODE_DONE, (detailVm.uiState.value as ProblemDetailUiState.Content).status)
        assertEquals(2, progressRepo.recordCount())

        // Switch back to User A -> User A's progress is completely untouched
        userRepo.switchUser(userA)
        advanceUntilIdle()

        val userARestored = detailVm.uiState.value as ProblemDetailUiState.Content
        assertEquals(ProblemStatus.DONE, userARestored.status)
        assertEquals(RevisitStatus.REVISIT, userARestored.revisit)
        assertEquals("User A private note", userARestored.savedNotes)
        assertEquals(
            ProblemStatus.DONE,
            (topicVm.uiState.value as TopicProblemsUiState.Content).statusForProblem(targetProblem.problemId),
        )

        detailJob.cancel()
        topicJob.cancel()
        overviewJob.cancel()
    }

    @Test
    fun `problem detail handles missing problem id and repository write failure safely`() = runTest(testDispatcher) {
        val roadmapRepo = FakeRoadmapRepository(authenticProblems)
        val userRepo = SwitchableUserRepository(userA)
        val failingProgressRepo = UniqueKeyProgressRepository(failWrites = true)

        val missingVm = ProblemDetailViewModel(999_999L, roadmapRepo, userRepo, failingProgressRepo)
        val missingJob = backgroundScope.launch { missingVm.uiState.collect {} }
        advanceUntilIdle()
        assertTrue(missingVm.uiState.value is ProblemDetailUiState.NotFound)
        missingJob.cancel()

        val validProblem = authenticProblems.first()
        val validVm = ProblemDetailViewModel(validProblem.problemId, roadmapRepo, userRepo, failingProgressRepo)
        val feedbacks = mutableListOf<ProblemDetailFeedback>()
        val validJob = backgroundScope.launch { validVm.uiState.collect {} }
        val fbJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            validVm.feedback.collect { feedbacks += it }
        }
        advanceUntilIdle()

        assertTrue("Expected Content before selectStatus, got ${validVm.uiState.value}", validVm.uiState.value is ProblemDetailUiState.Content)
        validVm.selectStatus(ProblemStatus.TRIED)
        advanceUntilIdle()
        assertEquals(1, failingProgressRepo.writeAttempts)
        assertTrue("Expected SaveError in feedbacks=$feedbacks, uiState=${validVm.uiState.value}", feedbacks.any { it is ProblemDetailFeedback.SaveError })
        assertEquals(ProblemStatus.NOT_ATTEMPTED, (validVm.uiState.value as ProblemDetailUiState.Content).status)

        validJob.cancel()
        fbJob.cancel()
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

    private class UniqueKeyProgressRepository(
        private val failWrites: Boolean = false,
    ) : ProgressRepository {
        private val rows = MutableStateFlow<Map<Pair<Long, Long>, UserProgress>>(emptyMap())
        private var nextId = 1L
        var writeAttempts: Int = 0
            private set

        fun recordCount(): Int = rows.value.size

        override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> =
            rows.map { map ->
                val done = map.values.count { it.userId == userId && it.status == ProblemStatus.DONE }
                DashboardSummary(502, done, (502 - done).coerceAtLeast(0), true)
            }

        override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> =
            rows.map { map ->
                ProgressAnalyticsCalculator.compute(
                    masterProblems = emptyList(),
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
            writeAttempts++
            if (failWrites) return Result.failure(IllegalStateException("Disk full"))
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
            if (failWrites) return Result.failure(IllegalStateException("Disk full"))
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
            if (failWrites) return Result.failure(IllegalStateException("Disk full"))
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

        override suspend fun ensureInitialProgressForUser(userId: Long) = Unit
    }

    private class FakeRoadmapRepository(problems: List<MasterProblem>) : RoadmapRepository {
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
