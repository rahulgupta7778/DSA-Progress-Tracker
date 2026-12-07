package com.example.dsatracker

import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.remote.CloudSignUpResult
import com.example.dsatracker.data.remote.CloudUserRecord
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.data.remote.SupabaseClientProvider
import com.example.dsatracker.data.remote.SupabaseConfig
import com.example.dsatracker.data.remote.SupabaseErrorMapper
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.ui.screens.onboarding.AccountCreationViewModel
import com.example.dsatracker.ui.screens.onboarding.AccountSubmissionError
import com.example.dsatracker.ui.screens.onboarding.AuthBackendMode
import com.example.dsatracker.ui.screens.onboarding.AuthMode
import com.example.dsatracker.ui.screens.profile.ChangePasswordError
import com.example.dsatracker.ui.screens.profile.LinkCloudError
import com.example.dsatracker.ui.screens.profile.ProfileFeedback
import com.example.dsatracker.ui.screens.profile.ProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class Phase8SupabaseFoundationTest {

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
    fun `supabase config rejects placeholders http urls and service role keys`() {
        assertFalse(
            SupabaseConfig(
                url = "https://YOUR_PROJECT_REF.supabase.co",
                publishableKey = "YOUR_SUPABASE_PUBLISHABLE_KEY",
            ).isConfigured,
        )
        assertFalse(
            SupabaseConfig(
                url = "http://insecure.supabase.co",
                publishableKey = "sb_publishable_valid_key_1234567890",
            ).isConfigured,
        )
        assertFalse(
            SupabaseConfig(
                url = "https://abc123.supabase.co",
                publishableKey = "eyJ_service_role_secret_should_be_rejected",
            ).isConfigured,
        )
        assertTrue(
            SupabaseConfig(
                url = "https://abc123.supabase.co",
                publishableKey = "sb_publishable_abc1234567890xyz",
            ).isConfigured,
        )
    }

    @Test
    fun `supabase config strips rest v1 and other endpoint paths to base origin`() {
        val withRestPath = SupabaseConfig(
            url = "https://abc123.supabase.co/rest/v1/",
            publishableKey = "sb_publishable_abc1234567890xyz",
        )
        assertTrue(withRestPath.isConfigured)
        assertEquals("https://abc123.supabase.co", withRestPath.normalizedUrl)
        assertEquals(
            "https://abc123.supabase.co",
            SupabaseConfig.normalizeBaseUrl("  https://abc123.supabase.co/auth/v1/token "),
        )

        // Verify the real SupabaseClientBuilder accepts the normalized URL cleanly without throwing.
        val client = io.github.jan.supabase.createSupabaseClient(
            supabaseUrl = withRestPath.normalizedUrl,
            supabaseKey = withRestPath.publishableKey,
        ) {
            httpEngine = io.ktor.client.engine.okhttp.OkHttp.create()
        }
        assertNotNull(client)
        assertEquals("abc123.supabase.co", client.supabaseUrl)
    }

    @Test
    fun `supabase client provider returns null safely when unconfigured`() {
        val provider = SupabaseClientProvider(
            config = SupabaseConfig(
                url = "https://YOUR_PROJECT_REF.supabase.co",
                publishableKey = "YOUR_SUPABASE_PUBLISHABLE_KEY",
            ),
        )
        assertFalse(provider.isConfigured)
        assertNull(provider.getClientOrNull())
    }

    @Test
    fun `supabase error mapper maps duplicate email invalid credentials verification and network errors`() {
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("User already registered"))
                is AccountException.DuplicateEmail,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("duplicate key value violates unique constraint idx_profiles_username_lower"))
                is AccountException.DuplicateAccount,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("Invalid login credentials"))
                is AccountException.InvalidCredentials,
        )
        assertTrue(
            SupabaseErrorMapper.map(IllegalStateException("Email not confirmed"))
                is AccountException.EmailVerificationRequired,
        )
        assertTrue(
            SupabaseErrorMapper.map(UnknownHostException("Unable to resolve host"))
                is AccountException.NetworkError,
        )

        val missingTable = SupabaseErrorMapper.map(
            IllegalStateException("PGRST205: Could not find the table 'public.profiles' in the schema cache"),
        )
        assertTrue(missingTable is AccountException.StorageFailure)
        assertTrue(missingTable.message.orEmpty().contains("001_initial_schema.sql"))

        val rlsBlocked = SupabaseErrorMapper.map(
            IllegalStateException("42501: new row violates row-level security policy for table \"profiles\""),
        )
        assertTrue(rlsBlocked is AccountException.StorageFailure)
        assertTrue(rlsBlocked.message.orEmpty().contains("002_rls_policies.sql"))

        val smtpFailed = SupabaseErrorMapper.map(
            IllegalStateException("Error sending confirmation email"),
        )
        assertTrue(smtpFailed is AccountException.StorageFailure)
        assertTrue(smtpFailed.message.orEmpty().contains("confirmation email"))

        val constraintFailed = SupabaseErrorMapper.map(
            IllegalStateException("23514: new row violates check constraint chk_profiles_dob_bounds"),
        )
        assertTrue(constraintFailed is AccountException.InvalidInput)
    }

    @Test
    fun `account validator validates email and cloud minimum password rules`() {
        assertEquals(EmailValidationError.EMPTY, AccountValidator.validateEmail("  "))
        assertEquals(EmailValidationError.INVALID, AccountValidator.validateEmail("not-an-email"))
        assertNull(AccountValidator.validateEmail("  User.Name+dsa@Example.COM "))
        assertEquals("user.name+dsa@example.com", AccountValidator.normalizeEmail("  User.Name+dsa@Example.COM "))

        assertEquals(PasswordValidationError.TOO_SHORT, AccountValidator.validateCloudPassword("12345"))
        assertEquals(PasswordValidationError.HAS_EDGE_WHITESPACE, AccountValidator.validateCloudPassword(" 123456"))
        assertNull(AccountValidator.validateCloudPassword("StrongPass1"))
    }

    @Test
    fun `cloud onboarding registration login verification and error states work cleanly`() = runTest {
        val repo = FakeCloudCapableUserRepository(isCloudConfigured = true)
        val viewModel = AccountCreationViewModel(
            userRepository = repo,
            currentTimeProvider = { 1_750_000_000_000L },
        )
        advanceUntilIdle()

        assertEquals(AuthBackendMode.CLOUD, viewModel.uiState.value.backendMode)
        assertEquals(AuthMode.REGISTER, viewModel.uiState.value.mode)

        // Email verification required flow switches cleanly to LOGIN with info banner and clears password
        repo.requireEmailVerificationOnSignUp = true
        viewModel.onUsernameChanged("ananya_dsa")
        viewModel.onEmailChanged("ananya@example.com")
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L) // 2002-05-14
        viewModel.submitAccount()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertEquals(AuthMode.LOGIN, viewModel.uiState.value.mode)
        assertEquals("", viewModel.uiState.value.password)
        assertNotNull(viewModel.uiState.value.infoMessage)

        // Login with wrong password shows invalid credentials
        viewModel.onPasswordChanged("WrongPass1")
        viewModel.submitAccount()
        advanceUntilIdle()
        assertEquals(AccountSubmissionError.INVALID_CREDENTIALS, viewModel.uiState.value.submissionError)

        // Login before verification shows email verification required
        repo.emailVerified = false
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.submitAccount()
        advanceUntilIdle()
        assertEquals(AccountSubmissionError.EMAIL_VERIFICATION_REQUIRED, viewModel.uiState.value.submissionError)

        // Login after verification succeeds and never stores password in profile
        repo.emailVerified = true
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.submitAccount()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isAuthenticated)
        assertEquals("", viewModel.uiState.value.password)
        assertTrue(repo.getActiveUserOnce()?.isCloudLinked == true)
        assertEquals("ananya@example.com", repo.getActiveUserOnce()?.email)
    }

    @Test
    fun `cloud registration surfaces specific sanitized error detail and clears on input edit`() = runTest {
        val repo = FakeCloudCapableUserRepository(isCloudConfigured = true)
        repo.nextRegisterFailure = AccountException.StorageFailure(
            "Supabase 'profiles' table is missing. Run supabase/migrations/001_initial_schema.sql and 002_rls_policies.sql in Supabase SQL Editor, then Sign In.",
        )
        val viewModel = AccountCreationViewModel(
            userRepository = repo,
            currentTimeProvider = { 1_750_000_000_000L },
        )
        advanceUntilIdle()

        viewModel.onUsernameChanged("dev_dsa")
        viewModel.onEmailChanged("dev@example.com")
        viewModel.onPasswordChanged("SecretPass9")
        viewModel.onDateOfBirthSelected(1_021_334_400_000L)
        viewModel.submitAccount()
        advanceUntilIdle()

        assertEquals(AccountSubmissionError.STORAGE_FAILURE, viewModel.uiState.value.submissionError)
        assertTrue(
            viewModel.uiState.value.submissionErrorDetail.orEmpty().contains("001_initial_schema.sql"),
        )

        viewModel.onEmailChanged("dev2@example.com")
        assertNull(viewModel.uiState.value.submissionError)
        assertNull(viewModel.uiState.value.submissionErrorDetail)
    }

    @Test
    fun `existing local user can safely link to cloud once and preserve username dob and userId`() = runTest {
        val localUser = UserProfile(
            userId = 42L,
            name = "Rohan Das",
            username = "rohan_local",
            dateOfBirthIso = "2001-08-20",
            createdAtMillis = 1_740_000_000_000L,
            email = null,
            supabaseUserId = null,
        )
        val repo = FakeCloudCapableUserRepository(isCloudConfigured = true, initialUser = localUser)
        val prefs = StubPreferencesRepo()
        val viewModel = ProfileViewModel(repo, prefs)
        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.user!!.isCloudLinked)

        viewModel.openLinkCloudDialog()
        viewModel.onLinkEmailChanged("invalid-email")
        viewModel.onLinkPasswordChanged("123456")
        viewModel.onLinkConfirmPasswordChanged("123456")
        viewModel.submitLinkLocalAccountToCloud()
        advanceUntilIdle()
        assertEquals(LinkCloudError.EMAIL_INVALID, viewModel.uiState.value.linkCloudError)

        // Valid linking preserves userId, username, and DOB
        viewModel.onLinkEmailChanged("rohan@example.com")
        viewModel.onLinkPasswordChanged("CloudPass99")
        viewModel.onLinkConfirmPasswordChanged("CloudPass99")
        viewModel.submitLinkLocalAccountToCloud()
        advanceUntilIdle()

        val linkedUser = viewModel.uiState.value.user!!
        assertEquals(ProfileFeedback.ACCOUNT_LINKED, viewModel.uiState.value.feedback)
        assertFalse(viewModel.uiState.value.isLinkCloudDialogOpen)
        assertTrue(linkedUser.isCloudLinked)
        assertEquals(42L, linkedUser.userId)
        assertEquals("rohan_local", linkedUser.username)
        assertEquals("2001-08-20", linkedUser.dateOfBirthIso)
        assertEquals("rohan@example.com", linkedUser.email)

        // Attempting to link an already-linked local account fails cleanly
        val secondLink = repo.linkLocalUserToCloud(42L, "second@example.com", "AnotherPass1")
        assertTrue(secondLink.exceptionOrNull() is AccountException.AlreadyLinkedToCloud)

        collectJob.cancel()
    }

    @Test
    fun `cloud password change requires dob verification and authenticated session`() = runTest {
        val cloudUser = UserProfile(
            userId = 10L,
            name = "Priya Nair",
            username = "priya_dsa",
            dateOfBirthIso = "2002-05-14",
            createdAtMillis = 1_740_000_000_000L,
            email = "priya@example.com",
            supabaseUserId = "uuid-priya-001",
        )
        val repo = FakeCloudCapableUserRepository(isCloudConfigured = true, initialUser = cloudUser)
        val prefs = StubPreferencesRepo()
        val viewModel = ProfileViewModel(repo, prefs)
        val collectJob = backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.openChangePasswordDialog()
        viewModel.onNewPasswordChanged("NewCloudPass2")
        viewModel.onConfirmPasswordChanged("NewCloudPass2")

        // Missing DOB fails
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.DOB_EMPTY, viewModel.uiState.value.changePasswordError)

        // Wrong DOB fails before updating Supabase password
        viewModel.onConfirmDobSelected(946_684_800_000L) // 2000-01-01
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.DOB_MISMATCH, viewModel.uiState.value.changePasswordError)
        assertEquals(0, repo.cloudPasswordUpdateCount)

        // Matching DOB without authenticated session fails
        repo.hasAuthenticatedCloudSession = false
        viewModel.onConfirmDobSelected(1_021_334_400_000L) // 2002-05-14
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertEquals(ChangePasswordError.UNAUTHENTICATED_CLOUD, viewModel.uiState.value.changePasswordError)
        assertEquals(0, repo.cloudPasswordUpdateCount)

        // Matching DOB + authenticated session succeeds
        repo.hasAuthenticatedCloudSession = true
        viewModel.saveChangedPassword()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isChangePasswordDialogOpen)
        assertEquals(ProfileFeedback.PASSWORD_UPDATED, viewModel.uiState.value.feedback)
        assertEquals(1, repo.cloudPasswordUpdateCount)

        collectJob.cancel()
    }

    @Test
    fun `supabase migrations rls policies and 502 authentic problem seed sql match bundled dataset`() {
        val projectRoot = locateProjectRoot()
        val schemaSql = File(projectRoot, "supabase/migrations/001_initial_schema.sql").readText()
        val rlsSql = File(projectRoot, "supabase/migrations/002_rls_policies.sql").readText()
        val seedSql = File(projectRoot, "supabase/migrations/003_seed_master_problems.sql").readText()
        val assetJson = File(projectRoot, "app/src/main/assets/dsa_roadmap.json").readText()

        // 1. Schema tables & constraints
        assertTrue(schemaSql.contains("CREATE TABLE IF NOT EXISTS public.profiles"))
        assertTrue(schemaSql.contains("CREATE TABLE IF NOT EXISTS public.master_problems"))
        assertTrue(schemaSql.contains("CREATE TABLE IF NOT EXISTS public.user_progress"))
        assertTrue(schemaSql.contains("UNIQUE (user_id, problem_id)"))
        assertTrue(schemaSql.contains("idx_profiles_username_lower"))
        assertTrue(schemaSql.contains("'Not Attempted'"))
        assertTrue(schemaSql.contains("'Tried (couldn''t think of logic)'"))
        assertTrue(schemaSql.contains("'Logic Done (couldn''t code)'"))
        assertTrue(schemaSql.contains("'Code Done (but has error)'"))
        assertTrue(schemaSql.contains("'Done'"))
        assertTrue(schemaSql.contains("'Revisit'"))
        assertTrue(schemaSql.contains("'Can Revisit'"))
        assertTrue(schemaSql.contains("'No Revisit Required'"))
        assertFalse("profiles must never store password columns", schemaSql.contains("password_hash"))

        // 2. RLS enabled & forced on all tables, auth.uid() ownership, read-only master_problems
        assertTrue(rlsSql.contains("ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY"))
        assertTrue(rlsSql.contains("ALTER TABLE public.master_problems ENABLE ROW LEVEL SECURITY"))
        assertTrue(rlsSql.contains("ALTER TABLE public.user_progress ENABLE ROW LEVEL SECURITY"))
        assertTrue(rlsSql.contains("USING (auth.uid() = id)"))
        assertTrue(rlsSql.contains("USING (auth.uid() = user_id)"))
        assertTrue(rlsSql.contains("master_problems_select_read_only"))
        assertTrue(rlsSql.contains("verify_current_user_dob"))
        assertFalse("master_problems must not grant INSERT/UPDATE/DELETE to clients", rlsSql.contains("GRANT INSERT ON public.master_problems"))
        assertFalse("master_problems must not grant UPDATE to clients", rlsSql.contains("GRANT UPDATE ON public.master_problems"))

        // 3. Seed SQL contains all 502 authentic problem IDs & preserves all NULL URLs idempotently
        val parsed = Json.parseToJsonElement(assetJson).jsonObject
        val problems = parsed["problems"]!!.jsonArray
        assertEquals(502, problems.size)

        val expectedIds = problems.map { it.jsonObject["problemId"]!!.jsonPrimitive.content.toLong() }
        val expectedNullUrls = problems.count {
            val urlElement = it.jsonObject["problemUrl"]
            urlElement == null || urlElement.jsonPrimitive.isString.not()
        }
        assertEquals(11, expectedNullUrls)

        val tupleRegex = Regex("^\\s+\\((\\d+),\\s+(\\d+),\\s+(\\d+),", RegexOption.MULTILINE)
        val matchedIds = tupleRegex.findAll(seedSql).map { it.groupValues[1].toLong() }.toList()
        assertEquals(502, matchedIds.size)
        assertEquals(expectedIds, matchedIds)

        val nullUrlCountInSql = Regex(", NULL, '").findAll(seedSql).count()
        assertEquals(expectedNullUrls, nullUrlCountInSql)
        val nonCommentSeedSql = seedSql.lineSequence()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")
        assertTrue(nonCommentSeedSql.contains("ON CONFLICT (problem_id) DO UPDATE SET"))
        assertFalse("Seed SQL must never modify user_progress", nonCommentSeedSql.contains("user_progress"))
    }

    @Test
    fun `in memory user dao linkUserToSupabase guards single cloud link and clears local password hash`() = runTest {
        val dao = InMemoryUserDao()
        val id = dao.insertUser(
            UserEntity(
                fullName = "Legacy User",
                username = "legacy_user",
                dateOfBirth = "2000-07-10",
                passwordHash = "old_hash",
                passwordSalt = "old_salt",
                createdAt = 1_700_000_000_000L,
            ),
        )
        assertEquals(1, dao.getUnlinkedLocalUserCount())

        val linkedFirst = dao.linkUserToSupabase(id, "uuid-1", "legacy@example.com")
        assertEquals(1, linkedFirst)
        assertEquals(0, dao.getUnlinkedLocalUserCount())

        val stored = dao.getUserById(id)!!
        assertEquals("uuid-1", stored.supabaseUserId)
        assertEquals("legacy@example.com", stored.email)
        assertEquals("", stored.passwordHash)
        assertEquals("", stored.passwordSalt)

        // Second link attempt is rejected by WHERE supabase_user_id IS NULL guard
        val linkedSecond = dao.linkUserToSupabase(id, "uuid-2", "other@example.com")
        assertEquals(0, linkedSecond)
        assertEquals("uuid-1", dao.getUserById(id)!!.supabaseUserId)
    }

    private fun locateProjectRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(4) {
            val candidate = dir
            if (candidate != null && File(candidate, "supabase/migrations/001_initial_schema.sql").exists()) {
                return candidate
            }
            dir = candidate?.parentFile
        }
        return File(".")
    }

    private class StubPreferencesRepo : PreferencesRepository {
        override val themePreference: Flow<ThemePreference> = flowOf(ThemePreference.SYSTEM)
        override val seededRoadmapVersion: Flow<Int> = flowOf(1)
        override suspend fun updateThemePreference(preference: ThemePreference) = Unit
    }

    private class FakeCloudCapableUserRepository(
        override val isCloudConfigured: Boolean,
        initialUser: UserProfile? = null,
    ) : UserRepository {
        private val activeUser = MutableStateFlow(initialUser)
        private val users = mutableListOf<UserProfile>().apply { if (initialUser != null) add(initialUser) }
        private val cloudCredentials = mutableMapOf<String, String>()
        var requireEmailVerificationOnSignUp = false
        var emailVerified = true
        var hasAuthenticatedCloudSession = true
        var cloudPasswordUpdateCount = 0
        var nextRegisterFailure: AccountException? = null

        override fun observeActiveUser(): Flow<UserProfile?> = activeUser
        override suspend fun getActiveUserOnce(): UserProfile? = activeUser.value
        override suspend fun hasAnyLocalUsers(): Boolean = users.isNotEmpty()
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = users.any { !it.isCloudLinked }
        override suspend fun restoreCloudSessionIfAvailable() = Unit

        override suspend fun registerCloudUser(
            name: String,
            username: String,
            email: String,
            password: String,
            dateOfBirthIso: String,
        ): Result<CloudAuthOutcome> {
            nextRegisterFailure?.let { failure ->
                nextRegisterFailure = null
                return Result.failure(failure)
            }
            if (!isCloudConfigured) return Result.failure(AccountException.SupabaseNotConfigured())
            if (cloudCredentials.containsKey(email)) return Result.failure(AccountException.DuplicateEmail())
            if (users.any { it.username.equals(username, ignoreCase = true) }) {
                return Result.failure(AccountException.DuplicateAccount())
            }
            cloudCredentials[email] = password
            val profile = UserProfile(
                userId = (users.size + 1).toLong(),
                name = name,
                username = username,
                dateOfBirthIso = dateOfBirthIso,
                createdAtMillis = 1_750_000_000_000L,
                email = email,
                supabaseUserId = "uuid-${users.size + 1}",
            )
            users.add(profile)
            return if (requireEmailVerificationOnSignUp) {
                Result.success(
                    CloudAuthOutcome.EmailVerificationRequired(
                        email = email,
                        message = "Verify $email to complete registration.",
                    ),
                )
            } else {
                activeUser.value = profile
                Result.success(CloudAuthOutcome.Authenticated(profile))
            }
        }

        override suspend fun loginCloudUser(email: String, password: String): Result<UserProfile> {
            if (!isCloudConfigured) return Result.failure(AccountException.SupabaseNotConfigured())
            if (cloudCredentials[email] != password) return Result.failure(AccountException.InvalidCredentials())
            if (!emailVerified) return Result.failure(AccountException.EmailVerificationRequired())
            val user = users.first { it.email == email }
            activeUser.value = user
            return Result.success(user)
        }

        override suspend fun linkLocalUserToCloud(
            userId: Long,
            email: String,
            password: String,
        ): Result<CloudAuthOutcome> {
            if (!isCloudConfigured) return Result.failure(AccountException.SupabaseNotConfigured())
            val idx = users.indexOfFirst { it.userId == userId }
            if (idx < 0) return Result.failure(AccountException.UserNotFound())
            val current = users[idx]
            if (current.isCloudLinked) return Result.failure(AccountException.AlreadyLinkedToCloud())
            if (cloudCredentials.containsKey(email)) return Result.failure(AccountException.DuplicateEmail())
            cloudCredentials[email] = password
            val linked = current.copy(email = email, supabaseUserId = "uuid-linked-$userId")
            users[idx] = linked
            activeUser.value = linked
            return Result.success(CloudAuthOutcome.Authenticated(linked))
        }

        override suspend fun changeCloudPasswordWithDob(
            userId: Long,
            confirmedDateOfBirthIso: String,
            newPassword: String,
        ): Result<Unit> {
            val user = users.firstOrNull { it.userId == userId }
                ?: return Result.failure(AccountException.UserNotFound())
            if (user.dateOfBirthIso != confirmedDateOfBirthIso) {
                return Result.failure(AccountException.DobVerificationFailed())
            }
            if (!hasAuthenticatedCloudSession) {
                return Result.failure(AccountException.UnauthenticatedCloudSession())
            }
            cloudCredentials[user.email.orEmpty()] = newPassword
            cloudPasswordUpdateCount++
            return Result.success(Unit)
        }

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

        override fun observeAllUsers(): Flow<List<UserProfile>> = MutableStateFlow(users.toList())
    }

    private class InMemoryUserDao : UserDao {
        private val rows = MutableStateFlow<List<UserEntity>>(emptyList())
        private var nextId = 1L

        override suspend fun insertUser(user: UserEntity): Long {
            val id = if (user.userId > 0) user.userId else nextId++
            rows.value = rows.value + user.copy(userId = id)
            return id
        }

        override fun observeUserById(userId: Long): Flow<UserEntity?> =
            rows.map { list -> list.firstOrNull { it.userId == userId } }

        override suspend fun getUserById(userId: Long): UserEntity? =
            rows.value.firstOrNull { it.userId == userId }

        override suspend fun getLatestUser(): UserEntity? =
            rows.value.maxByOrNull { it.createdAt }

        override suspend fun findUserByUsernameIgnoreCase(username: String): UserEntity? =
            rows.value.firstOrNull { it.username.equals(username, ignoreCase = true) }

        override suspend fun findUserByUsernameIgnoreCaseAndDob(username: String, dateOfBirth: String): UserEntity? =
            rows.value.firstOrNull {
                it.username.equals(username, ignoreCase = true) && it.dateOfBirth == dateOfBirth
            }

        override suspend fun updateFullName(userId: Long, fullName: String): Int {
            var count = 0
            rows.value = rows.value.map {
                if (it.userId == userId) {
                    count++
                    it.copy(fullName = fullName)
                } else {
                    it
                }
            }
            return count
        }

        override suspend fun updateUsername(userId: Long, username: String): Int {
            var count = 0
            rows.value = rows.value.map {
                if (it.userId == userId) {
                    count++
                    it.copy(username = username)
                } else {
                    it
                }
            }
            return count
        }

        override suspend fun updatePasswordHash(userId: Long, passwordHash: String, passwordSalt: String): Int {
            var count = 0
            rows.value = rows.value.map {
                if (it.userId == userId) {
                    count++
                    it.copy(passwordHash = passwordHash, passwordSalt = passwordSalt)
                } else {
                    it
                }
            }
            return count
        }

        override suspend fun findUserBySupabaseUserId(supabaseUserId: String): UserEntity? =
            rows.value.firstOrNull { it.supabaseUserId == supabaseUserId }

        override suspend fun findUserByEmailIgnoreCase(email: String): UserEntity? =
            rows.value.firstOrNull { it.email.equals(email, ignoreCase = true) }

        override suspend fun linkUserToSupabase(userId: Long, supabaseUserId: String, email: String): Int {
            var count = 0
            rows.value = rows.value.map {
                if (it.userId == userId && it.supabaseUserId == null) {
                    count++
                    it.copy(
                        supabaseUserId = supabaseUserId,
                        email = email,
                        passwordHash = "",
                        passwordSalt = "",
                    )
                } else {
                    it
                }
            }
            return count
        }

        override suspend fun updateCloudProfileFields(
            userId: Long,
            fullName: String,
            username: String,
            dateOfBirth: String,
            email: String?,
        ): Int {
            var count = 0
            rows.value = rows.value.map {
                if (it.userId == userId) {
                    count++
                    it.copy(fullName = fullName, username = username, dateOfBirth = dateOfBirth, email = email)
                } else {
                    it
                }
            }
            return count
        }

        override fun observeAllUsers(): Flow<List<UserEntity>> = rows
        override suspend fun getUserCount(): Int = rows.value.size
        override suspend fun getUnlinkedLocalUserCount(): Int =
            rows.value.count { it.supabaseUserId.isNullOrBlank() }
        override suspend fun deleteUserById(userId: Long): Int {
            val before = rows.value.size
            rows.value = rows.value.filterNot { it.userId == userId }
            return before - rows.value.size
        }
    }
}
