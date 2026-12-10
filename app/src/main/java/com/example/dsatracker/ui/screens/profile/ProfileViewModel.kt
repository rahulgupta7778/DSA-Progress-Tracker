package com.example.dsatracker.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.data.remote.AppUpdateCheckResult
import com.example.dsatracker.data.remote.AppUpdateChecker
import com.example.dsatracker.domain.model.BackupRestoreOutcome
import com.example.dsatracker.domain.model.BackupRestorePreview
import com.example.dsatracker.domain.model.BackupSyncSnapshotState
import com.example.dsatracker.domain.model.BackupValidationResult
import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.DateFormatting
import com.example.dsatracker.domain.model.PreparedBackupExport
import com.example.dsatracker.domain.model.RestoreMode
import com.example.dsatracker.domain.model.SyncStatusSnapshot
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.BackupRepository
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EditProfileField {
    NAME,
    USERNAME,
}

enum class EditFieldError {
    EMPTY,
    TOO_SHORT,
    TOO_LONG,
    INVALID_CHARACTERS,
    DUPLICATE,
    SAVE_FAILED,
}

enum class ChangePasswordError {
    CURRENT_EMPTY,
    CURRENT_WRONG,
    DOB_EMPTY,
    DOB_MISMATCH,
    UNAUTHENTICATED_CLOUD,
    NETWORK_ERROR,
    SUPABASE_NOT_CONFIGURED,
    NEW_EMPTY,
    NEW_TOO_SHORT,
    NEW_TOO_LONG,
    NEW_EDGE_WHITESPACE,
    CONFIRM_MISMATCH,
    SAME_AS_CURRENT,
    SAVE_FAILED,
}

enum class LinkCloudError {
    EMAIL_EMPTY,
    EMAIL_INVALID,
    PASSWORD_EMPTY,
    PASSWORD_TOO_SHORT,
    PASSWORD_TOO_LONG,
    PASSWORD_EDGE_WHITESPACE,
    CONFIRM_MISMATCH,
    DUPLICATE_EMAIL,
    DUPLICATE_USERNAME,
    ALREADY_LINKED,
    NETWORK_ERROR,
    SUPABASE_NOT_CONFIGURED,
    LINK_FAILED,
}

enum class ProfileFeedback {
    NAME_UPDATED,
    USERNAME_UPDATED,
    PASSWORD_UPDATED,
    ACCOUNT_LINKED,
}

data class BackupStatusBanner(
    val message: String,
    val isError: Boolean = false,
    val isWarning: Boolean = false,
)

sealed interface ProfileAppUpdateState {
    data object Idle : ProfileAppUpdateState
    data object Checking : ProfileAppUpdateState
    data class UpdateAvailable(val release: AppReleaseInfo) : ProfileAppUpdateState
    data class UpToDate(val latestVersion: String) : ProfileAppUpdateState
    data object NoReleaseYet : ProfileAppUpdateState
    data class Error(val message: String) : ProfileAppUpdateState
}

private data class ProfileInteractionState(
    val editingField: EditProfileField? = null,
    val draft: String = "",
    val error: EditFieldError? = null,
    val isSaving: Boolean = false,
    val isChangePasswordDialogOpen: Boolean = false,
    val currentPasswordDraft: String = "",
    val confirmDobMillis: Long? = null,
    val confirmDobIso: String = "",
    val confirmDobDisplay: String = "",
    val newPasswordDraft: String = "",
    val confirmPasswordDraft: String = "",
    val changePasswordError: ChangePasswordError? = null,
    val isSavingPassword: Boolean = false,
    val isLinkCloudDialogOpen: Boolean = false,
    val linkEmailDraft: String = "",
    val linkPasswordDraft: String = "",
    val linkConfirmPasswordDraft: String = "",
    val linkCloudError: LinkCloudError? = null,
    val linkCloudErrorDetail: String? = null,
    val isLinkingCloud: Boolean = false,
    val cloudNoticeMessage: String? = null,
    val feedback: ProfileFeedback? = null,
    val isSignedOut: Boolean = false,
    // Phase 10: Manual Backup & Restore
    val isCreateBackupDialogOpen: Boolean = false,
    val includeDobInBackup: Boolean = false,
    val isPreparingBackup: Boolean = false,
    val isWritingBackupFile: Boolean = false,
    val pendingBackupExport: PreparedBackupExport? = null,
    val isValidatingBackupFile: Boolean = false,
    val restorePreview: BackupRestorePreview? = null,
    val pendingRestoreModeConfirmation: RestoreMode? = null,
    val isRestoringBackup: Boolean = false,
    val backupStatusBanner: BackupStatusBanner? = null,
    val appUpdateState: ProfileAppUpdateState = ProfileAppUpdateState.Idle,
)

data class ProfileUiState(
    val user: UserProfile? = null,
    val isCloudConfigured: Boolean = false,
    val syncStatus: SyncStatusSnapshot = SyncStatusSnapshot(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val seededRoadmapVersion: Int = 0,
    val editingField: EditProfileField? = null,
    val editDraft: String = "",
    val editError: EditFieldError? = null,
    val isSavingEdit: Boolean = false,
    val isChangePasswordDialogOpen: Boolean = false,
    val currentPasswordDraft: String = "",
    val confirmDobMillis: Long? = null,
    val confirmDobIso: String = "",
    val confirmDobDisplay: String = "",
    val newPasswordDraft: String = "",
    val confirmPasswordDraft: String = "",
    val changePasswordError: ChangePasswordError? = null,
    val isSavingPassword: Boolean = false,
    val isLinkCloudDialogOpen: Boolean = false,
    val linkEmailDraft: String = "",
    val linkPasswordDraft: String = "",
    val linkConfirmPasswordDraft: String = "",
    val linkCloudError: LinkCloudError? = null,
    val linkCloudErrorDetail: String? = null,
    val isLinkingCloud: Boolean = false,
    val cloudNoticeMessage: String? = null,
    val feedback: ProfileFeedback? = null,
    val isSignedOut: Boolean = false,
    val isCreateBackupDialogOpen: Boolean = false,
    val includeDobInBackup: Boolean = false,
    val isPreparingBackup: Boolean = false,
    val isWritingBackupFile: Boolean = false,
    val pendingBackupExport: PreparedBackupExport? = null,
    val isValidatingBackupFile: Boolean = false,
    val restorePreview: BackupRestorePreview? = null,
    val pendingRestoreModeConfirmation: RestoreMode? = null,
    val isRestoringBackup: Boolean = false,
    val backupStatusBanner: BackupStatusBanner? = null,
    val installedVersion: String = BuildConfig.VERSION_NAME,
    val appUpdateState: ProfileAppUpdateState = ProfileAppUpdateState.Idle,
    val badgeSummary: BadgeCollectionSummary = BadgeCollectionSummary.EMPTY,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(
    private val userRepository: UserRepository,
    private val preferencesRepository: PreferencesRepository,
    private val syncRepository: SyncRepository? = null,
    private val backupRepository: BackupRepository? = null,
    private val appUpdateChecker: AppUpdateChecker? = null,
    private val progressRepository: ProgressRepository? = null,
) : ViewModel() {

    private val installedVersion: String = appUpdateChecker?.installedVersion ?: BuildConfig.VERSION_NAME

    private val interactionState = MutableStateFlow(ProfileInteractionState())
    private val syncStatusFlow = syncRepository?.observeSyncStatus() ?: flowOf(SyncStatusSnapshot())
    private val activeUserFlow = userRepository.observeActiveUser()
    private val badgeSummaryFlow = activeUserFlow.flatMapLatest { user ->
        if (user == null || progressRepository == null) {
            flowOf(BadgeCollectionSummary.EMPTY)
        } else {
            progressRepository.observeBadgeSummary(user.userId)
        }
    }

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(
            activeUserFlow,
            preferencesRepository.themePreference,
            preferencesRepository.seededRoadmapVersion,
            interactionState,
            syncStatusFlow,
        ) { user, theme, roadmapVersion, interaction, syncStatus ->
            ProfileUiState(
                user = user,
                isCloudConfigured = userRepository.isCloudConfigured,
                syncStatus = syncStatus,
                themePreference = theme,
                seededRoadmapVersion = roadmapVersion,
                editingField = interaction.editingField,
                editDraft = interaction.draft,
                editError = interaction.error,
                isSavingEdit = interaction.isSaving,
                isChangePasswordDialogOpen = interaction.isChangePasswordDialogOpen,
                currentPasswordDraft = interaction.currentPasswordDraft,
                confirmDobMillis = interaction.confirmDobMillis,
                confirmDobIso = interaction.confirmDobIso,
                confirmDobDisplay = interaction.confirmDobDisplay,
                newPasswordDraft = interaction.newPasswordDraft,
                confirmPasswordDraft = interaction.confirmPasswordDraft,
                changePasswordError = interaction.changePasswordError,
                isSavingPassword = interaction.isSavingPassword,
                isLinkCloudDialogOpen = interaction.isLinkCloudDialogOpen,
                linkEmailDraft = interaction.linkEmailDraft,
                linkPasswordDraft = interaction.linkPasswordDraft,
                linkConfirmPasswordDraft = interaction.linkConfirmPasswordDraft,
                linkCloudError = interaction.linkCloudError,
                linkCloudErrorDetail = interaction.linkCloudErrorDetail,
                isLinkingCloud = interaction.isLinkingCloud,
                cloudNoticeMessage = interaction.cloudNoticeMessage,
                feedback = interaction.feedback,
                isSignedOut = interaction.isSignedOut,
                isCreateBackupDialogOpen = interaction.isCreateBackupDialogOpen,
                includeDobInBackup = interaction.includeDobInBackup,
                isPreparingBackup = interaction.isPreparingBackup,
                isWritingBackupFile = interaction.isWritingBackupFile,
                pendingBackupExport = interaction.pendingBackupExport,
                isValidatingBackupFile = interaction.isValidatingBackupFile,
                restorePreview = interaction.restorePreview,
                pendingRestoreModeConfirmation = interaction.pendingRestoreModeConfirmation,
                isRestoringBackup = interaction.isRestoringBackup,
                backupStatusBanner = interaction.backupStatusBanner,
                installedVersion = installedVersion,
                appUpdateState = interaction.appUpdateState,
            )
        },
        badgeSummaryFlow,
    ) { baseState, badgeSummary ->
        baseState.copy(badgeSummary = badgeSummary)
    }.catch {
        emit(
            ProfileUiState(
                isCloudConfigured = userRepository.isCloudConfigured,
                installedVersion = installedVersion,
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProfileUiState(
            isCloudConfigured = userRepository.isCloudConfigured,
            installedVersion = installedVersion,
        ),
    )

    fun checkForAppUpdates() {
        val checker = appUpdateChecker ?: return
        if (interactionState.value.appUpdateState is ProfileAppUpdateState.Checking) return
        viewModelScope.launch {
            interactionState.update { it.copy(appUpdateState = ProfileAppUpdateState.Checking) }
            val nextState = when (val result = checker.checkForUpdates()) {
                is AppUpdateCheckResult.UpdateAvailable ->
                    ProfileAppUpdateState.UpdateAvailable(result.release)
                is AppUpdateCheckResult.UpToDate ->
                    ProfileAppUpdateState.UpToDate(result.latestVersion)
                is AppUpdateCheckResult.NoReleaseYet ->
                    ProfileAppUpdateState.NoReleaseYet
                is AppUpdateCheckResult.Error ->
                    ProfileAppUpdateState.Error(result.message)
            }
            interactionState.update { it.copy(appUpdateState = nextState) }
        }
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            syncRepository?.syncNow(
                trigger = SyncTrigger.MANUAL,
                forceRetry = true,
                fullPull = true,
            )
        }
    }

    // -------------------------------------------------------------------------
    // Phase 10: Manual Backup & Restore Actions
    // -------------------------------------------------------------------------

    fun openCreateBackupDialog() {
        if (uiState.value.user == null) return
        interactionState.update {
            it.copy(
                isCreateBackupDialogOpen = true,
                includeDobInBackup = false,
                isPreparingBackup = false,
            )
        }
    }

    fun dismissCreateBackupDialog() {
        if (interactionState.value.isPreparingBackup) return
        interactionState.update {
            it.copy(
                isCreateBackupDialogOpen = false,
                isPreparingBackup = false,
            )
        }
    }

    fun onIncludeDobInBackupChanged(include: Boolean) {
        interactionState.update { it.copy(includeDobInBackup = include) }
    }

    fun prepareBackupForExport() {
        val repo = backupRepository ?: return
        val current = interactionState.value
        if (current.isPreparingBackup) return

        viewModelScope.launch {
            interactionState.update {
                it.copy(
                    isPreparingBackup = true,
                    backupStatusBanner = null,
                )
            }
            val result = repo.prepareBackupExport(includeDateOfBirth = current.includeDobInBackup)
            result.fold(
                onSuccess = { prepared ->
                    interactionState.update {
                        it.copy(
                            isCreateBackupDialogOpen = false,
                            isPreparingBackup = false,
                            pendingBackupExport = prepared,
                        )
                    }
                },
                onFailure = { error ->
                    interactionState.update {
                        it.copy(
                            isCreateBackupDialogOpen = false,
                            isPreparingBackup = false,
                            backupStatusBanner = BackupStatusBanner(
                                message = error.message?.takeIf { msg -> msg.isNotBlank() }
                                    ?: "Unable to prepare backup snapshot. Please try again.",
                                isError = true,
                            ),
                        )
                    }
                },
            )
        }
    }

    fun onBackupDestinationCancelled() {
        interactionState.update {
            it.copy(
                pendingBackupExport = null,
                isWritingBackupFile = false,
            )
        }
    }

    fun onBackupWriteStarted() {
        interactionState.update { it.copy(isWritingBackupFile = true) }
    }

    fun onBackupWriteCompleted(
        prepared: PreparedBackupExport,
        writeResult: Result<Long>,
    ) {
        writeResult.fold(
            onSuccess = { bytesWritten ->
                val stateNote = when (prepared.syncSnapshotState) {
                    BackupSyncSnapshotState.CLOUD_CONFIRMED -> "Cloud-confirmed snapshot"
                    BackupSyncSnapshotState.COMBINED_CLOUD_AND_LOCAL_PENDING ->
                        "Includes ${prepared.pendingLocalChangesCount} unsynchronized local change(s)"
                    BackupSyncSnapshotState.LOCAL_PENDING ->
                        "Includes unsynchronized local progress"
                    BackupSyncSnapshotState.LOCAL_ONLY -> "Local profile snapshot"
                }
                val base = "Backup saved and verified (${prepared.recordCount} progress record(s), $bytesWritten bytes). $stateNote."
                val fullMessage = if (!prepared.syncWarningMessage.isNullOrBlank()) {
                    "$base ${prepared.syncWarningMessage}"
                } else {
                    base
                }
                interactionState.update {
                    it.copy(
                        pendingBackupExport = null,
                        isWritingBackupFile = false,
                        backupStatusBanner = BackupStatusBanner(
                            message = fullMessage,
                            isError = false,
                            isWarning = prepared.pendingLocalChangesCount > 0 || !prepared.syncWarningMessage.isNullOrBlank(),
                        ),
                    )
                }
            },
            onFailure = { error ->
                interactionState.update {
                    it.copy(
                        pendingBackupExport = null,
                        isWritingBackupFile = false,
                        backupStatusBanner = BackupStatusBanner(
                            message = error.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Failed to save backup file.",
                            isError = true,
                        ),
                    )
                }
            },
        )
    }

    fun onRestoreFileReadError(message: String) {
        interactionState.update {
            it.copy(
                isValidatingBackupFile = false,
                backupStatusBanner = BackupStatusBanner(message = message, isError = true),
            )
        }
    }

    fun validateSelectedBackupJson(rawJson: String) {
        val repo = backupRepository ?: return
        viewModelScope.launch {
            interactionState.update {
                it.copy(
                    isValidatingBackupFile = true,
                    restorePreview = null,
                    pendingRestoreModeConfirmation = null,
                    backupStatusBanner = null,
                )
            }
            when (val validation = repo.validateBackupJson(rawJson)) {
                is BackupValidationResult.Valid -> {
                    interactionState.update {
                        it.copy(
                            isValidatingBackupFile = false,
                            restorePreview = validation.preview,
                        )
                    }
                }

                is BackupValidationResult.Invalid -> {
                    interactionState.update {
                        it.copy(
                            isValidatingBackupFile = false,
                            restorePreview = null,
                            backupStatusBanner = BackupStatusBanner(
                                message = validation.errorMessage,
                                isError = true,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun dismissRestorePreview() {
        if (interactionState.value.isRestoringBackup) return
        interactionState.update {
            it.copy(
                restorePreview = null,
                pendingRestoreModeConfirmation = null,
            )
        }
    }

    fun selectRestoreModeForConfirmation(mode: RestoreMode) {
        val preview = interactionState.value.restorePreview ?: return
        if (!preview.canProceedWithRestore) return
        interactionState.update { it.copy(pendingRestoreModeConfirmation = mode) }
    }

    fun dismissRestoreModeConfirmation() {
        if (interactionState.value.isRestoringBackup) return
        interactionState.update { it.copy(pendingRestoreModeConfirmation = null) }
    }

    fun confirmAndExecuteRestore() {
        val repo = backupRepository ?: return
        val current = interactionState.value
        val preview = current.restorePreview ?: return
        val mode = current.pendingRestoreModeConfirmation ?: return
        if (current.isRestoringBackup) return

        viewModelScope.launch {
            interactionState.update { it.copy(isRestoringBackup = true) }
            when (val outcome = repo.restoreFromPreview(preview = preview, mode = mode)) {
                is BackupRestoreOutcome.Success -> {
                    val modeLabel = if (outcome.mode == RestoreMode.MERGE) "Merge" else "Replace"
                    val storeLabel = if (outcome.cloudConfirmed) {
                        "synced"
                    } else {
                        "saved locally"
                    }
                    val detailParts = buildList {
                        if (outcome.mode == RestoreMode.MERGE) {
                            add("${outcome.addedCount} added, ${outcome.updatedCount} updated")
                            if (outcome.skippedOlderOrIdenticalCount > 0) {
                                add("${outcome.skippedOlderOrIdenticalCount} newer/identical kept")
                            }
                        } else {
                            add("${outcome.appliedCount} progress record(s) restored")
                        }
                        if (outcome.skippedInvalidOrUnmatchedCount > 0) {
                            add("${outcome.skippedInvalidOrUnmatchedCount} invalid/unmatched skipped")
                        }
                    }.joinToString(", ")

                    interactionState.update {
                        it.copy(
                            isRestoringBackup = false,
                            restorePreview = null,
                            pendingRestoreModeConfirmation = null,
                            backupStatusBanner = BackupStatusBanner(
                                message = "$modeLabel complete ($storeLabel): $detailParts.",
                                isError = false,
                                isWarning = outcome.skippedInvalidOrUnmatchedCount > 0,
                            ),
                        )
                    }
                }

                is BackupRestoreOutcome.InterruptedAfterCloudCommit -> {
                    interactionState.update {
                        it.copy(
                            isRestoringBackup = false,
                            restorePreview = null,
                            pendingRestoreModeConfirmation = null,
                            backupStatusBanner = BackupStatusBanner(
                                message = outcome.message,
                                isError = false,
                                isWarning = true,
                            ),
                        )
                    }
                }

                is BackupRestoreOutcome.Failure -> {
                    interactionState.update {
                        it.copy(
                            isRestoringBackup = false,
                            pendingRestoreModeConfirmation = null,
                            restorePreview = null,
                            backupStatusBanner = BackupStatusBanner(
                                message = outcome.message,
                                isError = true,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun dismissBackupStatusBanner() {
        interactionState.update { it.copy(backupStatusBanner = null) }
    }

    fun onThemePreferenceSelected(preference: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.updateThemePreference(preference)
        }
    }

    fun openEditDialog(field: EditProfileField) {
        val currentUser = uiState.value.user ?: return
        val initialText = when (field) {
            EditProfileField.NAME -> currentUser.name
            EditProfileField.USERNAME -> currentUser.username
        }
        interactionState.update {
            it.copy(
                editingField = field,
                draft = initialText,
                error = null,
                isSaving = false,
            )
        }
    }

    fun dismissEditDialog() {
        if (interactionState.value.isSaving) return
        interactionState.update { it.copy(editingField = null, error = null) }
    }

    fun onEditDraftChanged(value: String) {
        interactionState.update { it.copy(draft = value, error = null) }
    }

    fun saveEditedField() {
        val activeUser = uiState.value.user ?: return
        val current = interactionState.value
        val field = current.editingField ?: return
        if (current.isSaving) return

        when (field) {
            EditProfileField.NAME -> saveName(activeUser, current.draft)
            EditProfileField.USERNAME -> saveUsername(activeUser, current.draft)
        }
    }

    fun openChangePasswordDialog() {
        if (uiState.value.user == null) return
        interactionState.update {
            it.copy(
                isChangePasswordDialogOpen = true,
                currentPasswordDraft = "",
                confirmDobMillis = null,
                confirmDobIso = "",
                confirmDobDisplay = "",
                newPasswordDraft = "",
                confirmPasswordDraft = "",
                changePasswordError = null,
                isSavingPassword = false,
            )
        }
    }

    fun dismissChangePasswordDialog() {
        if (interactionState.value.isSavingPassword) return
        interactionState.update {
            it.copy(
                isChangePasswordDialogOpen = false,
                currentPasswordDraft = "",
                confirmDobMillis = null,
                confirmDobIso = "",
                confirmDobDisplay = "",
                newPasswordDraft = "",
                confirmPasswordDraft = "",
                changePasswordError = null,
            )
        }
    }

    fun onCurrentPasswordChanged(value: String) {
        interactionState.update {
            it.copy(currentPasswordDraft = value, changePasswordError = null)
        }
    }

    fun onConfirmDobSelected(utcMillis: Long) {
        val iso = DateFormatting.utcMillisToIsoDate(utcMillis)
        val display = DateFormatting.formatIsoDateForDisplay(iso)
        interactionState.update {
            it.copy(
                confirmDobMillis = utcMillis,
                confirmDobIso = iso,
                confirmDobDisplay = display,
                changePasswordError = null,
            )
        }
    }

    fun onNewPasswordChanged(value: String) {
        interactionState.update {
            it.copy(newPasswordDraft = value, changePasswordError = null)
        }
    }

    fun onConfirmPasswordChanged(value: String) {
        interactionState.update {
            it.copy(confirmPasswordDraft = value, changePasswordError = null)
        }
    }

    fun saveChangedPassword() {
        val activeUser = uiState.value.user ?: return
        val current = interactionState.value
        if (current.isSavingPassword) return

        if (activeUser.isCloudLinked) {
            saveCloudPasswordWithDob(activeUser, current)
        } else {
            saveLocalPassword(activeUser, current)
        }
    }

    private fun saveCloudPasswordWithDob(
        activeUser: UserProfile,
        current: ProfileInteractionState,
    ) {
        if (current.confirmDobIso.isBlank()) {
            interactionState.update { it.copy(changePasswordError = ChangePasswordError.DOB_EMPTY) }
            return
        }

        val validation = AccountValidator.validateCloudPassword(current.newPasswordDraft)
        if (validation != null) {
            interactionState.update { it.copy(changePasswordError = mapPasswordValidation(validation)) }
            return
        }

        if (current.newPasswordDraft != current.confirmPasswordDraft) {
            interactionState.update { it.copy(changePasswordError = ChangePasswordError.CONFIRM_MISMATCH) }
            return
        }

        viewModelScope.launch {
            interactionState.update { it.copy(isSavingPassword = true, changePasswordError = null) }
            val result = userRepository.changeCloudPasswordWithDob(
                userId = activeUser.userId,
                confirmedDateOfBirthIso = current.confirmDobIso,
                newPassword = current.newPasswordDraft,
            )
            result.fold(
                onSuccess = {
                    interactionState.update {
                        it.copy(
                            isChangePasswordDialogOpen = false,
                            confirmDobMillis = null,
                            confirmDobIso = "",
                            confirmDobDisplay = "",
                            newPasswordDraft = "",
                            confirmPasswordDraft = "",
                            changePasswordError = null,
                            isSavingPassword = false,
                            feedback = ProfileFeedback.PASSWORD_UPDATED,
                        )
                    }
                },
                onFailure = { error ->
                    val mapped = when (error) {
                        is AccountException.DobVerificationFailed -> ChangePasswordError.DOB_MISMATCH
                        is AccountException.UnauthenticatedCloudSession -> ChangePasswordError.UNAUTHENTICATED_CLOUD
                        is AccountException.NetworkError -> ChangePasswordError.NETWORK_ERROR
                        is AccountException.SupabaseNotConfigured -> ChangePasswordError.SUPABASE_NOT_CONFIGURED
                        else -> ChangePasswordError.SAVE_FAILED
                    }
                    interactionState.update {
                        it.copy(isSavingPassword = false, changePasswordError = mapped)
                    }
                },
            )
        }
    }

    private fun saveLocalPassword(
        activeUser: UserProfile,
        current: ProfileInteractionState,
    ) {
        if (current.currentPasswordDraft.isEmpty()) {
            interactionState.update { it.copy(changePasswordError = ChangePasswordError.CURRENT_EMPTY) }
            return
        }

        val validation = AccountValidator.validatePassword(current.newPasswordDraft)
        if (validation != null) {
            interactionState.update { it.copy(changePasswordError = mapPasswordValidation(validation)) }
            return
        }

        if (current.newPasswordDraft != current.confirmPasswordDraft) {
            interactionState.update { it.copy(changePasswordError = ChangePasswordError.CONFIRM_MISMATCH) }
            return
        }

        if (current.newPasswordDraft == current.currentPasswordDraft) {
            interactionState.update { it.copy(changePasswordError = ChangePasswordError.SAME_AS_CURRENT) }
            return
        }

        viewModelScope.launch {
            interactionState.update { it.copy(isSavingPassword = true, changePasswordError = null) }
            val result = userRepository.changePassword(
                userId = activeUser.userId,
                currentPassword = current.currentPasswordDraft,
                newPassword = current.newPasswordDraft,
            )
            result.fold(
                onSuccess = {
                    interactionState.update {
                        it.copy(
                            isChangePasswordDialogOpen = false,
                            currentPasswordDraft = "",
                            newPasswordDraft = "",
                            confirmPasswordDraft = "",
                            changePasswordError = null,
                            isSavingPassword = false,
                            feedback = ProfileFeedback.PASSWORD_UPDATED,
                        )
                    }
                },
                onFailure = { error ->
                    val mapped = when (error) {
                        is AccountException.WrongCurrentPassword -> ChangePasswordError.CURRENT_WRONG
                        else -> ChangePasswordError.SAVE_FAILED
                    }
                    interactionState.update {
                        it.copy(isSavingPassword = false, changePasswordError = mapped)
                    }
                },
            )
        }
    }

    fun openLinkCloudDialog() {
        val currentUser = uiState.value.user ?: return
        if (currentUser.isCloudLinked) return
        interactionState.update {
            it.copy(
                isLinkCloudDialogOpen = true,
                linkEmailDraft = "",
                linkPasswordDraft = "",
                linkConfirmPasswordDraft = "",
                linkCloudError = null,
                linkCloudErrorDetail = null,
                isLinkingCloud = false,
            )
        }
    }

    fun dismissLinkCloudDialog() {
        if (interactionState.value.isLinkingCloud) return
        interactionState.update {
            it.copy(
                isLinkCloudDialogOpen = false,
                linkPasswordDraft = "",
                linkConfirmPasswordDraft = "",
                linkCloudError = null,
                linkCloudErrorDetail = null,
            )
        }
    }

    fun onLinkEmailChanged(value: String) {
        interactionState.update {
            it.copy(linkEmailDraft = value, linkCloudError = null, linkCloudErrorDetail = null)
        }
    }

    fun onLinkPasswordChanged(value: String) {
        interactionState.update {
            it.copy(linkPasswordDraft = value, linkCloudError = null, linkCloudErrorDetail = null)
        }
    }

    fun onLinkConfirmPasswordChanged(value: String) {
        interactionState.update {
            it.copy(linkConfirmPasswordDraft = value, linkCloudError = null, linkCloudErrorDetail = null)
        }
    }

    fun submitLinkLocalAccountToCloud() {
        val activeUser = uiState.value.user ?: return
        val current = interactionState.value
        if (current.isLinkingCloud) return

        val normalizedEmail = AccountValidator.normalizeEmail(current.linkEmailDraft)
        val emailValidation = AccountValidator.validateEmail(normalizedEmail)
        if (emailValidation != null) {
            val mapped = when (emailValidation) {
                EmailValidationError.EMPTY -> LinkCloudError.EMAIL_EMPTY
                EmailValidationError.INVALID -> LinkCloudError.EMAIL_INVALID
            }
            interactionState.update { it.copy(linkCloudError = mapped) }
            return
        }

        val passwordValidation = AccountValidator.validateCloudPassword(current.linkPasswordDraft)
        if (passwordValidation != null) {
            val mapped = when (passwordValidation) {
                PasswordValidationError.EMPTY -> LinkCloudError.PASSWORD_EMPTY
                PasswordValidationError.TOO_SHORT -> LinkCloudError.PASSWORD_TOO_SHORT
                PasswordValidationError.TOO_LONG -> LinkCloudError.PASSWORD_TOO_LONG
                PasswordValidationError.HAS_EDGE_WHITESPACE -> LinkCloudError.PASSWORD_EDGE_WHITESPACE
            }
            interactionState.update { it.copy(linkCloudError = mapped) }
            return
        }

        if (current.linkPasswordDraft != current.linkConfirmPasswordDraft) {
            interactionState.update { it.copy(linkCloudError = LinkCloudError.CONFIRM_MISMATCH) }
            return
        }

        viewModelScope.launch {
            interactionState.update {
                it.copy(isLinkingCloud = true, linkCloudError = null, linkCloudErrorDetail = null)
            }
            val result = userRepository.linkLocalUserToCloud(
                userId = activeUser.userId,
                email = normalizedEmail,
                password = current.linkPasswordDraft,
            )
            result.fold(
                onSuccess = { outcome ->
                    when (outcome) {
                        is CloudAuthOutcome.Authenticated -> {
                            interactionState.update {
                                it.copy(
                                    isLinkCloudDialogOpen = false,
                                    linkEmailDraft = "",
                                    linkPasswordDraft = "",
                                    linkConfirmPasswordDraft = "",
                                    linkCloudError = null,
                                    linkCloudErrorDetail = null,
                                    isLinkingCloud = false,
                                    cloudNoticeMessage = null,
                                    feedback = ProfileFeedback.ACCOUNT_LINKED,
                                )
                            }
                        }

                        is CloudAuthOutcome.EmailVerificationRequired -> {
                            interactionState.update {
                                it.copy(
                                    isLinkCloudDialogOpen = false,
                                    linkEmailDraft = "",
                                    linkPasswordDraft = "",
                                    linkConfirmPasswordDraft = "",
                                    linkCloudError = null,
                                    linkCloudErrorDetail = null,
                                    isLinkingCloud = false,
                                    cloudNoticeMessage = outcome.message,
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    val mapped = when (error) {
                        is AccountException.DuplicateEmail -> LinkCloudError.DUPLICATE_EMAIL
                        is AccountException.DuplicateAccount -> LinkCloudError.DUPLICATE_USERNAME
                        is AccountException.AlreadyLinkedToCloud -> LinkCloudError.ALREADY_LINKED
                        is AccountException.NetworkError -> LinkCloudError.NETWORK_ERROR
                        is AccountException.SupabaseNotConfigured -> LinkCloudError.SUPABASE_NOT_CONFIGURED
                        else -> LinkCloudError.LINK_FAILED
                    }
                    val detail = when (error) {
                        is AccountException.StorageFailure,
                        is AccountException.InvalidInput,
                        is AccountException.UnauthenticatedCloudSession,
                        is AccountException.NetworkError -> error.message?.trim()?.takeIf { it.isNotEmpty() }
                        else -> null
                    }
                    interactionState.update {
                        it.copy(
                            isLinkingCloud = false,
                            linkCloudError = mapped,
                            linkCloudErrorDetail = detail,
                        )
                    }
                },
            )
        }
    }

    fun dismissCloudNotice() {
        interactionState.update { it.copy(cloudNoticeMessage = null) }
    }

    private fun saveName(activeUser: UserProfile, rawDraft: String) {
        val normalized = AccountValidator.normalizeName(rawDraft)
        val validationError = AccountValidator.validateName(normalized)
        if (validationError != null) {
            val mapped = when (validationError) {
                NameValidationError.EMPTY -> EditFieldError.EMPTY
                NameValidationError.TOO_SHORT -> EditFieldError.TOO_SHORT
                NameValidationError.TOO_LONG -> EditFieldError.TOO_LONG
            }
            interactionState.update { it.copy(error = mapped) }
            return
        }

        if (normalized == activeUser.name) {
            interactionState.update { it.copy(editingField = null, error = null) }
            return
        }

        viewModelScope.launch {
            interactionState.update { it.copy(isSaving = true, error = null) }
            val result = userRepository.updateName(userId = activeUser.userId, newName = normalized)
            result.fold(
                onSuccess = {
                    interactionState.update {
                        it.copy(
                            editingField = null,
                            isSaving = false,
                            error = null,
                            feedback = ProfileFeedback.NAME_UPDATED,
                        )
                    }
                },
                onFailure = {
                    interactionState.update { it.copy(isSaving = false, error = EditFieldError.SAVE_FAILED) }
                },
            )
        }
    }

    private fun saveUsername(activeUser: UserProfile, rawDraft: String) {
        val normalized = AccountValidator.normalizeUsername(rawDraft)
        val validationError = AccountValidator.validateUsername(normalized)
        if (validationError != null) {
            val mapped = when (validationError) {
                UsernameValidationError.EMPTY -> EditFieldError.EMPTY
                UsernameValidationError.TOO_SHORT -> EditFieldError.TOO_SHORT
                UsernameValidationError.TOO_LONG -> EditFieldError.TOO_LONG
                UsernameValidationError.INVALID_CHARACTERS -> EditFieldError.INVALID_CHARACTERS
            }
            interactionState.update { it.copy(error = mapped) }
            return
        }

        if (normalized == activeUser.username) {
            interactionState.update { it.copy(editingField = null, error = null) }
            return
        }

        viewModelScope.launch {
            interactionState.update { it.copy(isSaving = true, error = null) }
            val result = userRepository.updateUsername(userId = activeUser.userId, newUsername = normalized)
            result.fold(
                onSuccess = {
                    interactionState.update {
                        it.copy(
                            editingField = null,
                            isSaving = false,
                            error = null,
                            feedback = ProfileFeedback.USERNAME_UPDATED,
                        )
                    }
                },
                onFailure = { error ->
                    val mapped = when (error) {
                        is AccountException.DuplicateAccount -> EditFieldError.DUPLICATE
                        else -> EditFieldError.SAVE_FAILED
                    }
                    interactionState.update { it.copy(isSaving = false, error = mapped) }
                },
            )
        }
    }

    private fun mapPasswordValidation(error: PasswordValidationError): ChangePasswordError {
        return when (error) {
            PasswordValidationError.EMPTY -> ChangePasswordError.NEW_EMPTY
            PasswordValidationError.TOO_SHORT -> ChangePasswordError.NEW_TOO_SHORT
            PasswordValidationError.TOO_LONG -> ChangePasswordError.NEW_TOO_LONG
            PasswordValidationError.HAS_EDGE_WHITESPACE -> ChangePasswordError.NEW_EDGE_WHITESPACE
        }
    }

    fun signOut() {
        viewModelScope.launch {
            userRepository.signOutLocalUser()
            interactionState.update { it.copy(isSignedOut = true) }
        }
    }

    fun consumeFeedback() {
        interactionState.update { it.copy(feedback = null) }
    }

    companion object {
        fun factory(
            userRepository: UserRepository,
            preferencesRepository: PreferencesRepository,
            syncRepository: SyncRepository? = null,
            backupRepository: BackupRepository? = null,
            appUpdateChecker: AppUpdateChecker? = null,
            progressRepository: ProgressRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProfileViewModel(
                    userRepository = userRepository,
                    preferencesRepository = preferencesRepository,
                    syncRepository = syncRepository,
                    backupRepository = backupRepository,
                    appUpdateChecker = appUpdateChecker,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
