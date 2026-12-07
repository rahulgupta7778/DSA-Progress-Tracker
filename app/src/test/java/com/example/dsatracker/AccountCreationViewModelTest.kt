package com.example.dsatracker

import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import com.example.dsatracker.ui.screens.onboarding.AccountCreationViewModel
import com.example.dsatracker.ui.screens.onboarding.AccountSubmissionError
import com.example.dsatracker.ui.screens.onboarding.AuthBackendMode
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
        fakeUserRepository = FakeUserRepository(isCloudConfigured = true)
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
    fun `onboarding enforces cloud-only mode and ignores local backend switch`() = runTest {
        val unconfiguredRepo = FakeUserRepository(isCloudConfigured = false)
        val unconfiguredVm = AccountCreationViewModel(
            userRepository = unconfiguredRepo,
            currentTimeProvider = { 1_750_000_000_000L },
        )
        advanceUntilIdle()

        assertEquals(AuthBackendMode.CLOUD, unconfiguredVm.uiState.value.backendMode)
        unconfiguredVm.onBackendModeChanged(AuthBackendMode.LOCAL)
        assertEquals(AuthBackendMode.CLOUD, unconfiguredVm.uiState.value.backendMode)
    }

    @Test
    fun `register with empty fields sets username email password and dob validation errors`() = runTest {
        advanceUntilIdle()
        viewModel.submitAccount()

        val state = viewModel.uiState.value
        assertEquals(AuthMode.REGISTER, state.mode)
        assertEquals(UsernameValidationError.EMPTY, state.usernameError)
        assertEquals(EmailValidationError.EMPTY, state.emailError)
        assertEquals(PasswordValidationError.EMPTY, state.passwordError)
        assertEquals(DobValidationError.EMPTY, state.dobError)
        assertFalse(state.isAuthenticated)
    }

    @Test
    fun `register rejects username with spaces invalid email short password and future dob`() = runTest {
        advanceUntilIdle()
        viewModel.onUsernameChanged("riya verma")
        viewModel.onEmailChanged("not-an-email")
        viewModel.onPasswordChanged("123")
        viewModel.onDateOfBirthSelected(1_900_000_000_000L)

        viewModel.submitAccount()

        val state = viewModel.uiState.value
        assertEquals(UsernameValidationError.INVALID_CHARACTERS, state.usernameError)
        assertEquals(EmailValidationError.INVALID, state.emailError)
        assertEquals(PasswordValidationError.TOO_SHORT, state.passwordError)
        assertEquals(DobValidationError.IN_FUTURE, state.dobError)
        assertFalse(state.isAuthenticated)
    }

    @Test
    fun `register normalizes email and username and prevents duplicate submit`() = runTest {
        advanceUntilIdle()
        viewModel.onUsernameChanged("  riya_dev  ")
        viewModel.onEmailChanged("  Riya.Dev@Example.COM  ")
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L) // 2002-05-14 UTC

        viewModel.submitAccount()
        advanceUntilIdle()
        viewModel.submitAccount()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isAuthenticated)
        assertEquals(1, fakeUserRepository.registerCallCount)
        assertEquals("riya_dev", fakeUserRepository.lastRegisteredUser?.username)
        assertEquals("riya.dev@example.com", fakeUserRepository.lastRegisteredUser?.email)
        assertEquals("2002-05-14", fakeUserRepository.lastRegisteredUser?.dateOfBirthIso)
        assertEquals("", state.password)
    }

    @Test
    fun `login mode authenticates using email and password`() = runTest {
        val existing = UserProfile(
            userId = 2L,
            name = "Aarav Sharma",
            username = "aarav_dev",
            dateOfBirthIso = "2002-05-14",
            createdAtMillis = 1_740_000_000_000L,
            email = "aarav@example.com",
            supabaseUserId = "uuid-aarav",
        )
        fakeUserRepository.seedCloudUser(existing, "CloudPass123")

        val loginVm = AccountCreationViewModel(
            userRepository = fakeUserRepository,
            currentTimeProvider = { 1_750_000_000_000L },
        )
        advanceUntilIdle()
        assertEquals(AuthMode.LOGIN, loginVm.uiState.value.mode)

        // Empty password fails client validation
        loginVm.onEmailChanged("aarav@example.com")
        loginVm.submitAccount()
        assertEquals(PasswordValidationError.EMPTY, loginVm.uiState.value.passwordError)
        assertFalse(loginVm.uiState.value.isAuthenticated)

        // Wrong password fails with invalid credentials
        loginVm.onPasswordChanged("WrongPass1")
        loginVm.submitAccount()
        advanceUntilIdle()
        assertFalse(loginVm.uiState.value.isAuthenticated)
        assertEquals(AccountSubmissionError.INVALID_CREDENTIALS, loginVm.uiState.value.submissionError)

        // Matching email + password succeeds and clears transient password
        loginVm.onPasswordChanged("CloudPass123")
        loginVm.submitAccount()
        advanceUntilIdle()
        assertTrue(loginVm.uiState.value.isAuthenticated)
        assertNull(loginVm.uiState.value.submissionError)
        assertEquals("", loginVm.uiState.value.password)
    }

    @Test
    fun `duplicate username and unauthorized email errors surface cleanly`() = runTest {
        advanceUntilIdle()
        fakeUserRepository.nextRegisterError = AccountException.DuplicateAccount()
        viewModel.onUsernameChanged("riya_dev")
        viewModel.onEmailChanged("riya@example.com")
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L)

        viewModel.submitAccount()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertEquals(AccountSubmissionError.DUPLICATE_ACCOUNT, viewModel.uiState.value.submissionError)

        // Unauthorized email surfaces EMAIL_NOT_AUTHORIZED with detailed message
        fakeUserRepository.nextRegisterError = AccountException.EmailNotAuthorized()
        viewModel.onEmailChanged("unapproved@example.com")
        viewModel.submitAccount()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertEquals(AccountSubmissionError.EMAIL_NOT_AUTHORIZED, viewModel.uiState.value.submissionError)
        assertTrue(viewModel.uiState.value.submissionErrorDetail.orEmpty().contains("not authorized", ignoreCase = true))
    }

    @Test
    fun `persisted access revoked notice switches to login mode and clears on input edit`() = runTest {
        val revokedMessage = "Your access has been revoked and your account data has been permanently removed."
        fakeUserRepository.emitRevokedNotice(revokedMessage)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AuthMode.LOGIN, state.mode)
        assertEquals(AccountSubmissionError.ACCESS_REVOKED, state.submissionError)
        assertEquals(revokedMessage, state.submissionErrorDetail)

        viewModel.onEmailChanged("other@example.com")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.submissionError)
        assertEquals(1, fakeUserRepository.clearRevokedNoticeCount)
    }

    private class FakeUserRepository(
        override val isCloudConfigured: Boolean,
    ) : UserRepository {
        private val storedUsers = mutableListOf<UserProfile>()
        private val passwordsByEmail = mutableMapOf<String, String>()
        private val activeUser = MutableStateFlow<UserProfile?>(null)
        private val revokedNoticeFlow = MutableStateFlow<String?>(null)
        var lastRegisteredUser: UserProfile? = null
        var registerCallCount: Int = 0
        var clearRevokedNoticeCount: Int = 0
        var nextRegisterError: AccountException? = null

        fun seedCloudUser(profile: UserProfile, password: String) {
            storedUsers.add(profile)
            passwordsByEmail[profile.email.orEmpty().lowercase()] = password
        }

        fun emitRevokedNotice(message: String?) {
            revokedNoticeFlow.value = message
        }

        override val accessRevokedNotice: Flow<String?> = revokedNoticeFlow

        override suspend fun clearAccessRevokedNotice() {
            clearRevokedNoticeCount++
            revokedNoticeFlow.value = null
        }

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
        ): Result<CloudAuthOutcome> {
            registerCallCount++
            nextRegisterError?.let { err ->
                nextRegisterError = null
                return Result.failure(err)
            }
            if (!isCloudConfigured) {
                return Result.failure(AccountException.SupabaseNotConfigured())
            }
            val profile = UserProfile(
                userId = (storedUsers.size + 1).toLong(),
                name = name,
                username = username,
                dateOfBirthIso = dateOfBirthIso,
                createdAtMillis = 1_750_000_000_000L,
                email = email,
                supabaseUserId = "uuid-${storedUsers.size + 1}",
            )
            storedUsers.add(profile)
            passwordsByEmail[email.lowercase()] = password
            lastRegisteredUser = profile
            activeUser.value = profile
            return Result.success(CloudAuthOutcome.Authenticated(profile))
        }

        override suspend fun loginCloudUser(email: String, password: String): Result<UserProfile> {
            if (!isCloudConfigured) {
                return Result.failure(AccountException.SupabaseNotConfigured())
            }
            val match = storedUsers.firstOrNull {
                it.email.equals(email, ignoreCase = true) && passwordsByEmail[email.lowercase()] == password
            } ?: return Result.failure(AccountException.InvalidCredentials())
            activeUser.value = match
            return Result.success(match)
        }

        override suspend fun linkLocalUserToCloud(userId: Long, email: String, password: String) =
            Result.failure<CloudAuthOutcome>(AccountException.SupabaseNotConfigured())

        override suspend fun changeCloudPasswordWithDob(
            userId: Long,
            confirmedDateOfBirthIso: String,
            newPassword: String,
        ) = Result.failure<Unit>(AccountException.SupabaseNotConfigured())

        override suspend fun createLocalUser(name: String, username: String, dateOfBirthIso: String) =
            Result.failure<UserProfile>(UnsupportedOperationException("Offline local accounts disabled"))

        override suspend fun loginLocalUser(username: String, password: String) =
            Result.failure<UserProfile>(UnsupportedOperationException("Offline local accounts disabled"))

        override suspend fun signOutLocalUser() {
            activeUser.value = null
        }

        override suspend fun updateName(userId: Long, newName: String) =
            Result.failure<UserProfile>(AccountException.UserNotFound())

        override suspend fun updateUsername(userId: Long, newUsername: String) =
            Result.failure<UserProfile>(AccountException.UserNotFound())

        override suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String) =
            Result.failure<Unit>(AccountException.UserNotFound())

        override fun observeAllUsers(): Flow<List<UserProfile>> = MutableStateFlow(storedUsers.toList())
    }
}
