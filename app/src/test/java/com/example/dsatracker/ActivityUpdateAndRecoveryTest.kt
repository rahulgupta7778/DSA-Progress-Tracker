package com.example.dsatracker

import com.example.dsatracker.data.remote.AppUpdateCheckResult
import com.example.dsatracker.data.remote.GitHubAppUpdateChecker
import com.example.dsatracker.data.remote.ReleaseVersionComparator
import com.example.dsatracker.domain.model.ActivityConsistencyCalculator
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.ui.screens.onboarding.AccountCreationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityUpdateAndRecoveryTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // -------------------------------------------------------------------------
    // 1. Real Daily Activity Heatmap & Consistency Tracker
    // -------------------------------------------------------------------------

    @Test
    fun activityHeatmap_returnsCleanZeroState_whenNoDoneRecordsExist() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = utcMillis(2026, 6, 15, 14, 0)
        val nonDoneEntries = listOf(
            progressEntry(1L, ProblemStatus.TRIED, utcMillis(2026, 6, 15, 10, 0)),
            progressEntry(2L, ProblemStatus.LOGIC_DONE, utcMillis(2026, 6, 14, 10, 0)),
            progressEntry(3L, ProblemStatus.NOT_ATTEMPTED, utcMillis(2026, 6, 13, 10, 0)),
        )

        val summary = ActivityConsistencyCalculator.compute(
            userProgress = nonDoneEntries,
            weeksToShow = 16,
            nowMillis = now,
            timeZone = utc,
        )

        assertFalse(summary.hasActivity)
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.longestStreakDays)
        assertEquals(0, summary.totalActiveDays)
        assertEquals(0, summary.solvedLast7Days)
        assertEquals(0, summary.solvedToday)
        assertNull(summary.bestDay)
        assertEquals(16, summary.weeks.size)
        assertTrue(summary.weeks.all { week -> week.days.all { it.count == 0 } })
    }

    @Test
    fun activityHeatmap_computesRealStreaksSevenDayPaceAndBestDay() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = utcMillis(2026, 6, 15, 18, 0)
        val entries = listOf(
            // Current 3-day streak: June 13, 14, 15 (2 problems on June 15)
            progressEntry(1L, ProblemStatus.DONE, utcMillis(2026, 6, 15, 9, 0)),
            progressEntry(2L, ProblemStatus.DONE, utcMillis(2026, 6, 15, 12, 0)),
            progressEntry(3L, ProblemStatus.DONE, utcMillis(2026, 6, 14, 11, 0)),
            progressEntry(4L, ProblemStatus.DONE, utcMillis(2026, 6, 13, 15, 0)),
            // Older 4-day longest streak: May 1..4 (3 problems on May 2 -> best day)
            progressEntry(5L, ProblemStatus.DONE, utcMillis(2026, 5, 1, 10, 0)),
            progressEntry(6L, ProblemStatus.DONE, utcMillis(2026, 5, 2, 10, 0)),
            progressEntry(7L, ProblemStatus.DONE, utcMillis(2026, 5, 2, 14, 0)),
            progressEntry(8L, ProblemStatus.DONE, utcMillis(2026, 5, 2, 16, 0)),
            progressEntry(9L, ProblemStatus.DONE, utcMillis(2026, 5, 3, 10, 0)),
            progressEntry(10L, ProblemStatus.DONE, utcMillis(2026, 5, 4, 10, 0)),
            // Non-Done entry must be ignored
            progressEntry(11L, ProblemStatus.TRIED, utcMillis(2026, 6, 15, 17, 0)),
        )

        val summary = ActivityConsistencyCalculator.compute(
            userProgress = entries,
            weeksToShow = 16,
            nowMillis = now,
            timeZone = utc,
        )

        assertTrue(summary.hasActivity)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(4, summary.longestStreakDays)
        assertEquals(7, summary.totalActiveDays)
        assertEquals(4, summary.solvedLast7Days)
        assertEquals(2, summary.solvedToday)
        assertEquals("2026-05-02", summary.bestDay?.dateKey)
        assertEquals(3, summary.bestDay?.count)
    }

    @Test
    fun activityHeatmap_preservesActiveStreakAnchoredAtYesterday() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = utcMillis(2026, 6, 15, 8, 0)
        val entries = listOf(
            progressEntry(1L, ProblemStatus.DONE, utcMillis(2026, 6, 14, 21, 0)),
            progressEntry(2L, ProblemStatus.DONE, utcMillis(2026, 6, 13, 20, 0)),
        )

        val summary = ActivityConsistencyCalculator.compute(
            userProgress = entries,
            weeksToShow = 12,
            nowMillis = now,
            timeZone = utc,
        )

        assertEquals(0, summary.solvedToday)
        assertEquals(2, summary.currentStreakDays)
        assertEquals(2, summary.longestStreakDays)
    }

    // -------------------------------------------------------------------------
    // 2. Android In-App Update Checker & Trusted GitHub Host Validation
    // -------------------------------------------------------------------------

    @Test
    fun versionComparator_comparesSemanticTagsAccurately() {
        assertTrue(ReleaseVersionComparator.isNewerVersion("v1.2.0", "1.0.0"))
        assertTrue(ReleaseVersionComparator.isNewerVersion("v1.10.0", "1.2.0"))
        assertTrue(ReleaseVersionComparator.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(ReleaseVersionComparator.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(ReleaseVersionComparator.isNewerVersion("v0.9.5", "1.0.0"))
    }

    @Test
    fun versionComparator_enforcesStrictGitHubHttpsAllowlist() {
        assertTrue(
            ReleaseVersionComparator.isTrustedGitHubHttpsUrl(
                "https://github.com/rahulgupta7778/DSA-Progress-Tracker/releases/download/v1.1.0/DSA-Tracker-v1.1.0.apk",
            ),
        )
        assertTrue(
            ReleaseVersionComparator.isTrustedGitHubHttpsUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/app.apk",
            ),
        )
        assertFalse(
            ReleaseVersionComparator.isTrustedGitHubHttpsUrl(
                "http://github.com/rahulgupta7778/DSA-Progress-Tracker/releases/tag/v1.1.0",
            ),
        )
        assertFalse(
            ReleaseVersionComparator.isTrustedGitHubHttpsUrl(
                "https://evil.example.com/DSA-Tracker-v1.1.0.apk",
            ),
        )
        assertFalse(ReleaseVersionComparator.isTrustedGitHubHttpsUrl("javascript:alert(1)"))
    }

    @Test
    fun updateChecker_parsesGitHubReleaseAndDetectsNewerApk() {
        val checker = GitHubAppUpdateChecker(installedVersion = "1.0.0")
        val payload = """
            {
              "tag_name": "v1.2.0",
              "name": "DSA Tracker Android v1.2.0",
              "body": "Added activity heatmap and forgot password flow.",
              "draft": false,
              "published_at": "2026-12-07T10:00:00Z",
              "html_url": "https://github.com/rahulgupta7778/DSA-Progress-Tracker/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "DSA-Tracker-v1.2.0.apk",
                  "browser_download_url": "https://github.com/rahulgupta7778/DSA-Progress-Tracker/releases/download/v1.2.0/DSA-Tracker-v1.2.0.apk",
                  "size": 12582912
                }
              ]
            }
        """.trimIndent()

        val dto = checker.parseSingleRelease(payload)
        val result = checker.evaluateReleaseDto(dto)

        assertTrue(result is AppUpdateCheckResult.UpdateAvailable)
        val available = result as AppUpdateCheckResult.UpdateAvailable
        assertEquals("v1.2.0", available.release.versionTag)
        assertEquals("DSA-Tracker-v1.2.0.apk", available.release.apkFileName)
        assertNotNull(available.release.apkDownloadUrl)
    }

    @Test
    fun updateChecker_rejectsUntrustedApkDownloadUrl() {
        val checker = GitHubAppUpdateChecker(installedVersion = "1.0.0")
        val payload = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/rahulgupta7778/DSA-Progress-Tracker/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "malicious.apk",
                  "browser_download_url": "https://attacker.example.org/malicious.apk",
                  "size": 5000
                }
              ]
            }
        """.trimIndent()

        val result = checker.evaluateReleaseDto(checker.parseSingleRelease(payload))
        assertTrue(result is AppUpdateCheckResult.UpdateAvailable)
        val available = result as AppUpdateCheckResult.UpdateAvailable
        assertNull(available.release.apkDownloadUrl)
        assertEquals(available.release.releasePageUrl, available.release.primaryOpenUrl)
    }

    // -------------------------------------------------------------------------
    // 3. Android Forgot Password & Recovery Flow
    // -------------------------------------------------------------------------

    @Test
    fun forgotPassword_validatesEmailAndShowsNonEnumeratingConfirmation() = runTest {
        val repo = FakeRecoveryUserRepository()
        val viewModel = AccountCreationViewModel(repo)
        advanceUntilIdle()

        viewModel.openForgotPassword()
        viewModel.onResetEmailChanged("not-an-email")
        viewModel.submitPasswordResetRequest()
        assertEquals(EmailValidationError.INVALID, viewModel.uiState.value.resetEmailError)

        viewModel.onResetEmailChanged("learner@example.com")
        viewModel.submitPasswordResetRequest()
        advanceUntilIdle()

        assertEquals("learner@example.com", repo.lastResetEmail)
        assertNotNull(viewModel.uiState.value.resetConfirmationMessage)
        assertTrue(viewModel.uiState.value.resetConfirmationMessage!!.contains("If an approved account exists"))
        assertNull(viewModel.uiState.value.resetErrorMessage)
    }

    @Test
    fun passwordRecovery_validatesPasswordAndCompletesWhenDeepLinkPending() = runTest {
        val repo = FakeRecoveryUserRepository()
        val viewModel = AccountCreationViewModel(repo)
        advanceUntilIdle()

        repo.recoveryPendingFlow.value = true
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isPasswordRecoveryMode)

        viewModel.onRecoveryNewPasswordChanged("123")
        viewModel.onRecoveryConfirmPasswordChanged("123")
        viewModel.submitPasswordRecovery()
        assertEquals(PasswordValidationError.TOO_SHORT, viewModel.uiState.value.recoveryPasswordError)

        viewModel.onRecoveryNewPasswordChanged("NewSecurePass1")
        viewModel.onRecoveryConfirmPasswordChanged("DifferentPass1")
        viewModel.submitPasswordRecovery()
        assertTrue(viewModel.uiState.value.recoveryConfirmMismatch)

        viewModel.onRecoveryConfirmPasswordChanged("NewSecurePass1")
        viewModel.submitPasswordRecovery()
        advanceUntilIdle()

        assertEquals("NewSecurePass1", repo.lastRecoveredPassword)
        assertFalse(viewModel.uiState.value.isPasswordRecoveryMode)
        assertNotNull(viewModel.uiState.value.infoMessage)
    }

    private fun progressEntry(problemId: Long, status: ProblemStatus, updatedAt: Long): UserProgress {
        return UserProgress(
            progressId = problemId,
            userId = 1L,
            problemId = problemId,
            status = status,
            notes = "",
            revisit = RevisitStatus.NOT_ATTEMPTED,
            updatedAtMillis = updatedAt,
        )
    }

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis
    }

    private class FakeRecoveryUserRepository : UserRepository {
        override val isCloudConfigured: Boolean = true
        val recoveryPendingFlow = MutableStateFlow(false)
        override val isPasswordRecoveryPending: Flow<Boolean> = recoveryPendingFlow
        var lastResetEmail: String? = null
        var lastRecoveredPassword: String? = null

        override fun observeActiveUser(): Flow<UserProfile?> = flowOf(null)
        override suspend fun getActiveUserOnce(): UserProfile? = null
        override suspend fun hasAnyLocalUsers(): Boolean = false
        override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = false
        override suspend fun restoreCloudSessionIfAvailable() = Unit
        override suspend fun requestPasswordReset(email: String): Result<Unit> {
            lastResetEmail = email
            return Result.success(Unit)
        }
        override suspend fun completePasswordRecovery(newPassword: String): Result<Unit> {
            lastRecoveredPassword = newPassword
            recoveryPendingFlow.value = false
            return Result.success(Unit)
        }
        override suspend fun cancelPasswordRecovery() {
            recoveryPendingFlow.value = false
        }
        override suspend fun registerCloudUser(
            name: String,
            username: String,
            email: String,
            password: String,
            dateOfBirthIso: String,
        ): Result<CloudAuthOutcome> = Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun loginCloudUser(email: String, password: String): Result<UserProfile> =
            Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun linkLocalUserToCloud(
            userId: Long,
            email: String,
            password: String,
        ): Result<CloudAuthOutcome> = Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun changeCloudPasswordWithDob(
            userId: Long,
            confirmedDateOfBirthIso: String,
            newPassword: String,
        ): Result<Unit> = Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun createLocalUser(
            name: String,
            username: String,
            dateOfBirthIso: String,
        ): Result<UserProfile> = Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun loginLocalUser(username: String, password: String): Result<UserProfile> =
            Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun signOutLocalUser() = Unit
        override suspend fun updateName(userId: Long, newName: String): Result<UserProfile> =
            Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile> =
            Result.failure(AccountException.SupabaseNotConfigured())
        override suspend fun changePassword(
            userId: Long,
            currentPassword: String,
            newPassword: String,
        ): Result<Unit> = Result.failure(AccountException.SupabaseNotConfigured())
        override fun observeAllUsers(): Flow<List<UserProfile>> = flowOf(emptyList())
    }
}
