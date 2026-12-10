package com.example.dsatracker.domain.repository

import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.model.BadgeUnlockEvent
import com.example.dsatracker.domain.model.DashboardSummary
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.ProgressDashboardAnalytics
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.model.UserProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

interface UserRepository {
    val isCloudConfigured: Boolean
    fun observeActiveUser(): Flow<UserProfile?>
    suspend fun getActiveUserOnce(): UserProfile?
    suspend fun hasAnyLocalUsers(): Boolean
    suspend fun hasAnyUnlinkedLocalUsers(): Boolean
    suspend fun restoreCloudSessionIfAvailable()
    suspend fun onCloudAuthCallbackReceived(isPasswordRecovery: Boolean = false) {
        restoreCloudSessionIfAvailable()
    }
    val isPasswordRecoveryPending: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)
    suspend fun requestPasswordReset(email: String): Result<Unit> =
        Result.failure(com.example.dsatracker.domain.validation.AccountException.SupabaseNotConfigured())
    suspend fun completePasswordRecovery(newPassword: String): Result<Unit> =
        Result.failure(com.example.dsatracker.domain.validation.AccountException.SupabaseNotConfigured())
    suspend fun cancelPasswordRecovery() {}
    suspend fun registerCloudUser(
        name: String,
        username: String,
        email: String,
        password: String,
        dateOfBirthIso: String,
    ): Result<com.example.dsatracker.domain.model.CloudAuthOutcome>
    suspend fun loginCloudUser(
        email: String,
        password: String,
    ): Result<UserProfile>
    suspend fun linkLocalUserToCloud(
        userId: Long,
        email: String,
        password: String,
    ): Result<com.example.dsatracker.domain.model.CloudAuthOutcome>
    suspend fun changeCloudPasswordWithDob(
        userId: Long,
        confirmedDateOfBirthIso: String,
        newPassword: String,
    ): Result<Unit>
    suspend fun createLocalUser(
        name: String,
        username: String,
        dateOfBirthIso: String,
    ): Result<UserProfile>
    suspend fun loginLocalUser(
        username: String,
        password: String,
    ): Result<UserProfile>
    suspend fun signOutLocalUser()
    val accessRevokedNotice: Flow<String?>
        get() = kotlinx.coroutines.flow.flowOf(null)
    suspend fun clearAccessRevokedNotice() {}
    suspend fun revokeAndPurgeLocalUser(userId: Long, reason: String) {}
    suspend fun updateName(userId: Long, newName: String): Result<UserProfile>
    suspend fun updateUsername(userId: Long, newUsername: String): Result<UserProfile>
    suspend fun changePassword(
        userId: Long,
        currentPassword: String,
        newPassword: String,
    ): Result<Unit>
    fun observeAllUsers(): Flow<List<UserProfile>>
}

interface RoadmapRepository {
    fun observeTotalProblemCount(): Flow<Int>
    suspend fun getTotalProblemCount(): Int
    fun observeMasterProblems(): Flow<List<MasterProblem>>
    suspend fun getProblemById(problemId: Long): MasterProblem?
    fun observeProblemById(problemId: Long): Flow<MasterProblem?>
    fun observeDistinctTopics(): Flow<List<String>>
    fun observeProblemsByTopic(topic: String): Flow<List<MasterProblem>>
    fun observeProblemsByPhase(phase: String): Flow<List<MasterProblem>>
    fun observeProblemsByPhaseAndTopic(phase: String, topic: String): Flow<List<MasterProblem>>
    fun searchProblems(query: String): Flow<List<MasterProblem>>
    suspend fun initializeRoadmapAssetIfNeeded()
}

interface ProgressRepository {
    fun observeDashboardSummary(userId: Long): Flow<DashboardSummary>
    fun observeProgressAnalytics(userId: Long): Flow<ProgressDashboardAnalytics>
    fun observeProgressForUser(userId: Long): Flow<List<UserProgress>>
    fun observeProgressMapForUser(userId: Long): Flow<Map<Long, UserProgress>>
    fun observeProgressForProblem(userId: Long, problemId: Long): Flow<UserProgress?>
    fun observeBadgeSummary(userId: Long): Flow<BadgeCollectionSummary> = flowOf(BadgeCollectionSummary.EMPTY)
    val badgeUnlocks: Flow<BadgeUnlockEvent>
        get() = emptyFlow()
    suspend fun updateProblemStatus(
        userId: Long,
        problemId: Long,
        status: ProblemStatus,
    ): Result<Unit>
    suspend fun updateProblemRevisit(
        userId: Long,
        problemId: Long,
        revisit: RevisitStatus,
    ): Result<Unit>
    suspend fun updateProblemNotes(
        userId: Long,
        problemId: Long,
        notes: String,
    ): Result<Unit>
    suspend fun ensureInitialProgressForUser(userId: Long)
}

interface PreferencesRepository {
    val themePreference: Flow<ThemePreference>
    val seededRoadmapVersion: Flow<Int>
    val dismissedUpdateVersion: Flow<String?>
        get() = kotlinx.coroutines.flow.flowOf(null)
    suspend fun updateThemePreference(preference: ThemePreference)
    suspend fun setDismissedUpdateVersion(version: String?) {}
}

interface SyncRepository {
    fun observeSyncStatus(): Flow<com.example.dsatracker.domain.model.SyncStatusSnapshot>
    suspend fun syncNow(
        trigger: com.example.dsatracker.domain.model.SyncTrigger = com.example.dsatracker.domain.model.SyncTrigger.MANUAL,
        forceRetry: Boolean = true,
        fullPull: Boolean = false,
    ): com.example.dsatracker.domain.model.SyncRunResult
    fun requestBackgroundSync(trigger: com.example.dsatracker.domain.model.SyncTrigger)
    fun onLocalProgressUpdated(userId: Long)
    fun onLocalProfileUpdated(userId: Long) {}
    fun onAppForegrounded() {}
    fun onAppBackgrounded() {}
    fun onSessionAuthenticated()
    fun onUserSignedOut()
    suspend fun reapplySupersededOfflineEdits(): Int = 0
    suspend fun discardSupersededOfflineEdits() {}
}

interface BackupRepository {
    suspend fun prepareBackupExport(
        includeDateOfBirth: Boolean,
    ): Result<com.example.dsatracker.domain.model.PreparedBackupExport>

    suspend fun validateBackupJson(
        rawJson: String,
    ): com.example.dsatracker.domain.model.BackupValidationResult

    suspend fun restoreFromPreview(
        preview: com.example.dsatracker.domain.model.BackupRestorePreview,
        mode: com.example.dsatracker.domain.model.RestoreMode,
    ): com.example.dsatracker.domain.model.BackupRestoreOutcome
}
