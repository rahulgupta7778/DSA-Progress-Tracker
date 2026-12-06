package com.example.dsatracker

import com.example.dsatracker.data.security.PasswordHasher
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.ui.MainAppViewModel
import com.example.dsatracker.ui.StartupDestination
import com.example.dsatracker.ui.screens.profile.ChangePasswordError
import com.example.dsatracker.ui.screens.profile.EditFieldError
import com.example.dsatracker.ui.screens.profile.EditProfileField
import com.example.dsatracker.ui.screens.profile.ProfileFeedback
import com.example.dsatracker.ui.screens.profile.ProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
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

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileAndSessionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `profile edits name and username separately with validation and persistence`() = runTest {
        val initialUser = UserProfile(
            userId = 7L,
            name = "Kabir Patel",
            username = "kabir_dev",
            dateOfBirthIso = "2001-11-04",
            createdAtMillis = 1_740_000_000_000L,
        )
        val userRepo = InMemoryUserRepository(initialUser)
        val prefsRepo = InMemoryPreferencesRepository()
        val viewModel = ProfileViewModel(userRepo, prefsRepo)

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals("Kabir Patel", viewModel.uiState.value.user?.name)
        assertEquals("kabir_dev", viewModel.uiState.value.user?.username)

        // Edit Name
        viewModel.openEditDialog(EditProfileField.NAME)
        advanceUntilIdle()
        assertEquals(EditProfileField.NAME, viewModel.uiState.value.editingField)

        viewModel.onEditDraftChanged("   ")
        viewModel.saveEditedField()
        advanceUntilIdle()
        assertEquals(EditFieldError.EMPTY, viewModel.uiState.value.editError)

        viewModel.onEditDraftChanged("  Kabir   M. Patel  ")
        viewModel.saveEditedField()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.editingField)
        assertEquals(ProfileFeedback.NAME_UPDATED, viewModel.uiState.value.feedback)
        assertEquals("Kabir M. Patel", viewModel.uiState.value.user?.name)
        assertEquals("kabir_dev", viewModel.uiState.value.user?.username)

        // Edit Username
        viewModel.openEditDialog(EditProfileField.USERNAME)
        advanceUntilIdle()
        viewModel.onEditDraftChanged("bad username")
        viewModel.saveEditedField()
        advanceUntilIdle()
        assertEquals(EditFieldError.INVALID_CHARACTERS, viewModel.uiState.value.editError)

        viewModel.onEditDraftChanged("kabir.dsa")
        viewModel.saveEditedField()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.editingField)
        assertEquals(ProfileFeedback.USERNAME_UPDATED, viewModel.uiState.value.feedback)
        assertEquals("kabir.dsa", viewModel.uiState.value.user?.username)
        assertEquals("Kabir M. Patel", userRepo.getActiveUserOnce()?.name)

        // Sign out clears session
        viewModel.signOut()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSignedOut)
        assertNull(userRepo.getActiveUserOnce())

        collectJob.cancel()
    }

    @Test
    fun `profile change password validates input verifies current password and persists update`() = runTest {
        val initialUser = UserProfile(
            userId = 7L,
            name = "Kabir Patel",
            username = "kabir_dev",
            dateOfBirthIso = "2001-11-04", // default password: 04112001
            createdAtMillis = 1_740_000_000_000L,
        )
        val userRepo = InMemoryUserRepository(initialUser)
        val prefsRepo = InMemoryPreferencesRepository()
        val viewModel = ProfileViewModel(userRepo, prefsRepo)

        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.openChangePasswordDialog()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isChangePasswordDialogOpen)

        // Confirm mismatch
        viewModel.onCurrentPasswordChanged("04112001")
        viewModel.onNewPasswordChanged("newPass2025")
        viewModel.onConfirmPasswordChanged("differentPass")
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.CONFIRM_MISMATCH, viewModel.uiState.value.changePasswordError)

        // Same as current
        viewModel.onNewPasswordChanged("04112001")
        viewModel.onConfirmPasswordChanged("04112001")
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.SAME_AS_CURRENT, viewModel.uiState.value.changePasswordError)

        // Wrong current password
        viewModel.onCurrentPasswordChanged("99999999")
        viewModel.onNewPasswordChanged("newPass2025")
        viewModel.onConfirmPasswordChanged("newPass2025")
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.CURRENT_WRONG, viewModel.uiState.value.changePasswordError)

        // Valid change succeeds, closes dialog, clears drafts, and updates login credential
        viewModel.onCurrentPasswordChanged("04112001")
        viewModel.saveChangedPassword()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isChangePasswordDialogOpen)
        assertEquals("", state.currentPasswordDraft)
        assertEquals("", state.newPasswordDraft)
        assertEquals("", state.confirmPasswordDraft)
        assertNull(state.changePasswordError)
        assertEquals(ProfileFeedback.PASSWORD_UPDATED, state.feedback)

        // Old DOB password fails, new custom password succeeds
        assertTrue(userRepo.loginLocalUser("kabir_dev", "04112001").isFailure)
        assertTrue(userRepo.loginLocalUser("kabir_dev", "newPass2025").isSuccess)

        collectJob.cancel()
    }

    @Test
    fun `main app routes to onboarding when no local account exists`() = runTest {
        val userRepo = InMemoryUserRepository(initialUser = null)
        val roadmapRepo = StubRoadmapRepository()
        val progressRepo = StubProgressRepository()
        val prefsRepo = InMemoryPreferencesRepository()

        val viewModel = MainAppViewModel(userRepo, roadmapRepo, progressRepo, prefsRepo)
        advanceTimeBy(1_500L)
        advanceUntilIdle()

        assertEquals(StartupDestination.Onboarding, viewModel.startupDestination.value)
        assertTrue(progressRepo.initializedUserIds.isEmpty())
    }

    @Test
    fun `main app routes directly to main dashboard when local account exists`() = runTest {
        val savedUser = UserProfile(
            userId = 1L,
            name = "Meera Nair",
            username = "meera_nair",
            dateOfBirthIso = "2000-03-19",
            createdAtMillis = 1_740_000_000_000L,
        )
        val userRepo = InMemoryUserRepository(initialUser = savedUser)
        val roadmapRepo = StubRoadmapRepository()
        val progressRepo = StubProgressRepository()
        val prefsRepo = InMemoryPreferencesRepository()

        val viewModel = MainAppViewModel(userRepo, roadmapRepo, progressRepo, prefsRepo)
        advanceTimeBy(1_500L)
        advanceUntilIdle()

        assertEquals(StartupDestination.MainApp, viewModel.startupDestination.value)
        assertEquals(listOf(1L), progressRepo.initializedUserIds)
    }

    private class InMemoryUserRepository(initialUser: UserProfile?) : UserRepository {
        private val activeUser = MutableStateFlow(initialUser)
        private var storedUser: UserProfile? = initialUser
        private var password: String? = initialUser?.let {
            PasswordHasher.defaultPasswordFromDobIso(it.dateOfBirthIso)
        }

        override val isCloudConfigured: Boolean = false

        override fun observeActiveUser(): Flow<UserProfile?> = activeUser

        override suspend fun getActiveUserOnce(): UserProfile? = activeUser.value

        override suspend fun hasAnyLocalUsers(): Boolean = storedUser != null

        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = storedUser?.isCloudLinked == false

        override suspend fun restoreCloudSessionIfAvailable() = Unit

        override suspend fun registerCloudUser(
            name: String,
            username: String,
            email: String,
            password: String,
            dateOfBirthIso: String,
        ) = Result.failure<com.example.dsatracker.domain.model.CloudAuthOutcome>(AccountException.SupabaseNotConfigured())

        override suspend fun loginCloudUser(email: String, password: String) =
            Result.failure<UserProfile>(AccountException.SupabaseNotConfigured())

        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String) =
            Result.failure<com.example.dsatracker.domain.model.CloudAuthOutcome>(AccountException.SupabaseNotConfigured())

        override suspend fun changeCloudPasswordWithDob(
            userId: Long,
            confirmedDateOfBirthIso: String,
            newPassword: String,
        ) = Result.failure<Unit>(AccountException.SupabaseNotConfigured())

        override suspend fun createLocalUser(
            name: String,
            username: String,
            dateOfBirthIso: String,
        ): Result<UserProfile> {
            val created = UserProfile(1L, name, username, dateOfBirthIso, 1_740_000_000_000L)
            storedUser = created
            password = PasswordHasher.defaultPasswordFromDobIso(dateOfBirthIso)
            activeUser.value = created
            return Result.success(created)
        }

        override suspend fun loginLocalUser(
            username: String,
            password: String,
        ): Result<UserProfile> {
            val current = storedUser
                ?: return Result.failure(AccountException.InvalidCredentials())
            return if (current.username.equals(username, ignoreCase = true) &&
                this.password == password
            ) {
                activeUser.value = current
                Result.success(current)
            } else {
                Result.failure(AccountException.InvalidCredentials())
            }
        }

        override suspend fun signOutLocalUser() {
            activeUser.value = null
        }

        override suspend fun updateName(userId: Long, newName: String): Result<UserProfile> {
            val current = activeUser.value
                ?: return Result.failure(AccountException.UserNotFound())
            val updated = current.copy(name = newName)
            storedUser = updated
            activeUser.value = updated
            return Result.success(updated)
        }

        override suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile> {
            val current = activeUser.value
                ?: return Result.failure(AccountException.UserNotFound())
            val updated = current.copy(username = newUsername)
            storedUser = updated
            activeUser.value = updated
            return Result.success(updated)
        }

        override suspend fun changePassword(
            userId: Long,
            currentPassword: String,
            newPassword: String,
        ): Result<Unit> {
            if (storedUser?.userId != userId) {
                return Result.failure(AccountException.UserNotFound())
            }
            if (password != currentPassword) {
                return Result.failure(AccountException.WrongCurrentPassword())
            }
            password = newPassword
            return Result.success(Unit)
        }

        override fun observeAllUsers(): Flow<List<UserProfile>> =
            MutableStateFlow(listOfNotNull(storedUser))
    }

    private class InMemoryPreferencesRepository : PreferencesRepository {
        private val theme = MutableStateFlow(ThemePreference.SYSTEM)
        override val themePreference: Flow<ThemePreference> = theme
        override val seededRoadmapVersion: Flow<Int> = flowOf(0)
        override suspend fun updateThemePreference(preference: ThemePreference) {
            theme.value = preference
        }
    }

    private class StubRoadmapRepository : RoadmapRepository {
        override fun observeTotalProblemCount(): Flow<Int> = flowOf(0)
        override suspend fun getTotalProblemCount(): Int = 0
        override fun observeMasterProblems() =
            flowOf(emptyList<com.example.dsatracker.domain.model.MasterProblem>())
        override suspend fun getProblemById(problemId: Long) = null
        override fun observeProblemById(problemId: Long) =
            flowOf<com.example.dsatracker.domain.model.MasterProblem?>(null)
        override fun observeDistinctTopics(): Flow<List<String>> = flowOf(emptyList())
        override fun observeProblemsByTopic(topic: String) =
            flowOf(emptyList<com.example.dsatracker.domain.model.MasterProblem>())
        override fun observeProblemsByPhase(phase: String) =
            flowOf(emptyList<com.example.dsatracker.domain.model.MasterProblem>())
        override fun observeProblemsByPhaseAndTopic(phase: String, topic: String) =
            flowOf(emptyList<com.example.dsatracker.domain.model.MasterProblem>())
        override fun searchProblems(query: String) =
            flowOf(emptyList<com.example.dsatracker.domain.model.MasterProblem>())
        override suspend fun initializeRoadmapAssetIfNeeded() = Unit
    }

    private class StubProgressRepository : ProgressRepository {
        val initializedUserIds = mutableListOf<Long>()

        override fun observeDashboardSummary(userId: Long): Flow<DashboardSummary> =
            emptyFlow()

        override fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics> =
            emptyFlow()

        override fun observeProgressForUser(userId: Long): Flow<List<UserProgress>> =
            flowOf(emptyList())

        override fun observeProgressMapForUser(userId: Long): Flow<Map<Long, UserProgress>> =
            flowOf(emptyMap())

        override fun observeProgressForProblem(
            userId: Long,
            problemId: Long,
        ): Flow<UserProgress?> = flowOf(null)

        override suspend fun updateProblemStatus(
            userId: Long,
            problemId: Long,
            status: ProblemStatus,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updateProblemRevisit(
            userId: Long,
            problemId: Long,
            revisit: RevisitStatus,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun updateProblemNotes(
            userId: Long,
            problemId: Long,
            notes: String,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun ensureInitialProgressForUser(userId: Long) {
            initializedUserIds += userId
        }
    }
}
