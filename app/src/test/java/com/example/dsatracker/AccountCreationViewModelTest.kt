package com.example.dsatracker

import com.example.dsatracker.data.security.PasswordHasher
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import com.example.dsatracker.ui.screens.onboarding.AccountCreationViewModel
import com.example.dsatracker.ui.screens.onboarding.AccountSubmissionError
import com.example.dsatracker.ui.screens.onboarding.AuthMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class AccountCreationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeUserRepository: FakeUserRepository
    private lateinit var viewModel: AccountCreationViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeUserRepository = FakeUserRepository()
        viewModel = AccountCreationViewModel(
            userRepository = fakeUserRepository,
            currentTimeProvider = { 1_750_000_000_000L },
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `register with empty fields sets name username and dob validation errors`() = runTest {
        advanceUntilIdle()
        viewModel.submitAccount()

        val state = viewModel.uiState.value
        assertEquals(AuthMode.REGISTER, state.mode)
        assertEquals(NameValidationError.EMPTY, state.nameError)
        assertEquals(UsernameValidationError.EMPTY, state.usernameError)
        assertEquals(DobValidationError.EMPTY, state.dobError)
        assertNull(state.passwordError)
        assertFalse(state.isAuthenticated)
    }

    @Test
    fun `register rejects username with spaces and future dob`() = runTest {
        advanceUntilIdle()
        viewModel.onNameChanged("Riya Verma")
        viewModel.onUsernameChanged("riya verma")
        viewModel.onDateOfBirthSelected(1_900_000_000_000L)

        viewModel.submitAccount()

        val state = viewModel.uiState.value
        assertNull(state.nameError)
        assertEquals(UsernameValidationError.INVALID_CHARACTERS, state.usernameError)
        assertEquals(DobValidationError.IN_FUTURE, state.dobError)
        assertFalse(state.isAuthenticated)
    }

    @Test
    fun `register normalizes name and username initializes dob password and prevents duplicate submit`() = runTest {
        advanceUntilIdle()
        viewModel.onNameChanged("   Riya   Verma   ")
        viewModel.onUsernameChanged("  riya_dev  ")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L) // 2002-05-14 UTC

        viewModel.submitAccount()
        advanceUntilIdle()
        viewModel.submitAccount()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isAuthenticated)
        assertEquals(1, fakeUserRepository.createCallCount)
        assertEquals("Riya Verma", fakeUserRepository.lastCreatedUser?.name)
        assertEquals("riya_dev", fakeUserRepository.lastCreatedUser?.username)
        assertEquals("2002-05-14", fakeUserRepository.lastCreatedUser?.dateOfBirthIso)
        assertEquals("14052002", fakeUserRepository.passwordFor("riya_dev"))
    }

    @Test
    fun `login mode authenticates using username and dob default password`() = runTest {
        val existing = UserProfile(
            userId = 2L,
            name = "Aarav Sharma",
            username = "aarav_dev",
            dateOfBirthIso = "2002-05-14",
            createdAtMillis = 1_740_000_000_000L,
        )
        fakeUserRepository.seedUser(existing)

        val loginVm = AccountCreationViewModel(
            userRepository = fakeUserRepository,
            currentTimeProvider = { 1_750_000_000_000L },
        )
        advanceUntilIdle()
        assertEquals(AuthMode.LOGIN, loginVm.uiState.value.mode)

        // Empty password fails client validation
        loginVm.onUsernameChanged("aarav_dev")
        loginVm.submitAccount()
        assertEquals(PasswordValidationError.EMPTY, loginVm.uiState.value.passwordError)
        assertFalse(loginVm.uiState.value.isAuthenticated)

        // Wrong password fails with invalid credentials
        loginVm.onPasswordChanged("01012000")
        loginVm.submitAccount()
        advanceUntilIdle()
        assertFalse(loginVm.uiState.value.isAuthenticated)
        assertEquals(AccountSubmissionError.INVALID_CREDENTIALS, loginVm.uiState.value.submissionError)

        // Matching username + default DOB password (DDMMYYYY) succeeds and clears transient password
        loginVm.onPasswordChanged("14052002")
        loginVm.submitAccount()
        advanceUntilIdle()
        assertTrue(loginVm.uiState.value.isAuthenticated)
        assertNull(loginVm.uiState.value.submissionError)
        assertEquals("", loginVm.uiState.value.password)
    }

    @Test
    fun `duplicate username error is surfaced cleanly`() = runTest {
        advanceUntilIdle()
        fakeUserRepository.failWithDuplicate = true
        viewModel.onNameChanged("Riya Verma")
        viewModel.onUsernameChanged("riya_dev")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L)

        viewModel.submitAccount()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isAuthenticated)
        assertEquals(AccountSubmissionError.DUPLICATE_ACCOUNT, state.submissionError)
    }

    private class FakeUserRepository : UserRepository {
        private val storedUsers = mutableListOf<UserProfile>()
        private val passwordsByUserId = mutableMapOf<Long, String>()
        private val activeUser = MutableStateFlow<UserProfile?>(null)
        var lastCreatedUser: UserProfile? = null
        var createCallCount: Int = 0
        var failWithDuplicate: Boolean = false

        fun seedUser(profile: UserProfile, password: String = PasswordHasher.defaultPasswordFromDobIso(profile.dateOfBirthIso)) {
            storedUsers.add(profile)
            passwordsByUserId[profile.userId] = password
        }

        fun passwordFor(username: String): String? {
            val user = storedUsers.firstOrNull { it.username.equals(username, ignoreCase = true) } ?: return null
            return passwordsByUserId[user.userId]
        }

        override val isCloudConfigured: Boolean = false

        override fun observeActiveUser(): Flow<UserProfile?> = activeUser

        override suspend fun getActiveUserOnce(): UserProfile? = activeUser.value

        override suspend fun hasAnyLocalUsers(): Boolean = storedUsers.isNotEmpty()

        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = storedUsers.any { !it.isCloudLinked }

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
            createCallCount++
            if (failWithDuplicate) {
                return Result.failure(AccountException.DuplicateAccount())
            }
            val profile = UserProfile(
                userId = (storedUsers.size + 1).toLong(),
                name = name,
                username = username,
                dateOfBirthIso = dateOfBirthIso,
                createdAtMillis = 1_750_000_000_000L,
            )
            storedUsers.add(profile)
            passwordsByUserId[profile.userId] = PasswordHasher.defaultPasswordFromDobIso(dateOfBirthIso)
            lastCreatedUser = profile
            activeUser.value = profile
            return Result.success(profile)
        }

        override suspend fun loginLocalUser(
            username: String,
            password: String,
        ): Result<UserProfile> {
            val match = storedUsers.firstOrNull {
                it.username.equals(username, ignoreCase = true) && passwordsByUserId[it.userId] == password
            } ?: return Result.failure(AccountException.InvalidCredentials())
            activeUser.value = match
            return Result.success(match)
        }

        override suspend fun signOutLocalUser() {
            activeUser.value = null
        }

        override suspend fun updateName(userId: Long, newName: String): Result<UserProfile> {
            val updated = (activeUser.value ?: return Result.failure(AccountException.UserNotFound()))
                .copy(name = newName)
            activeUser.value = updated
            return Result.success(updated)
        }

        override suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile> {
            val updated = (activeUser.value ?: return Result.failure(AccountException.UserNotFound()))
                .copy(username = newUsername)
            activeUser.value = updated
            return Result.success(updated)
        }

        override suspend fun changePassword(
            userId: Long,
            currentPassword: String,
            newPassword: String,
        ): Result<Unit> {
            if (passwordsByUserId[userId] != currentPassword) {
                return Result.failure(AccountException.WrongCurrentPassword())
            }
            passwordsByUserId[userId] = newPassword
            return Result.success(Unit)
        }

        override fun observeAllUsers(): Flow<List<UserProfile>> = MutableStateFlow(storedUsers.toList())
    }
}
