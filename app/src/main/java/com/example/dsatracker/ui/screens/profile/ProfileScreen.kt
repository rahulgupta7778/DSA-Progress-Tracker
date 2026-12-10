package com.example.dsatracker.ui.screens.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.data.backup.SafBackupFileHelper
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.ui.components.SectionHeader
import com.example.dsatracker.ui.components.SyncStatusCard
import com.example.dsatracker.ui.components.openTrustedReleaseUrl
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onSignedOut: () -> Unit,
    onOpenPhase: (String) -> Unit = {},
    onOpenTopic: (phaseName: String, topicName: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentUser = uiState.user
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val nameUpdatedMessage = stringResource(R.string.profile_name_updated)
    val usernameUpdatedMessage = stringResource(R.string.profile_username_updated)
    val passwordUpdatedMessage = stringResource(R.string.profile_password_updated)
    val accountLinkedMessage = stringResource(R.string.profile_account_linked)

    // Keep SAF contract instances stable across recompositions so launchers are not re-registered.
    val createDocumentContract = remember {
        ActivityResultContracts.CreateDocument("application/json")
    }
    val openDocumentContract = remember {
        ActivityResultContracts.OpenDocument()
    }

    // Zero-permission SAF document creator for manual JSON backup export
    val createBackupDocumentLauncher = rememberLauncherForActivityResult(
        contract = createDocumentContract,
    ) { uri ->
        val prepared = uiState.pendingBackupExport
        if (uri == null || prepared == null) {
            viewModel.onBackupDestinationCancelled()
        } else {
            viewModel.onBackupWriteStarted()
            coroutineScope.launch {
                val writeResult = SafBackupFileHelper.writeAndVerifyBackup(
                    context = context,
                    uri = uri,
                    jsonContent = prepared.jsonContent,
                )
                viewModel.onBackupWriteCompleted(prepared = prepared, writeResult = writeResult)
            }
        }
    }

    // Zero-permission SAF document picker for manual JSON backup restore
    val openBackupDocumentLauncher = rememberLauncherForActivityResult(
        contract = openDocumentContract,
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val readResult = SafBackupFileHelper.readBackupText(context = context, uri = uri)
                readResult.fold(
                    onSuccess = { rawJson -> viewModel.validateSelectedBackupJson(rawJson) },
                    onFailure = { error ->
                        viewModel.onRestoreFileReadError(
                            error.message?.takeIf { it.isNotBlank() }
                                ?: "Unable to read the selected backup file.",
                        )
                    },
                )
            }
        }
    }

    LaunchedEffect(uiState.pendingBackupExport) {
        val prepared = uiState.pendingBackupExport
        if (prepared != null && !uiState.isWritingBackupFile) {
            runCatching {
                createBackupDocumentLauncher.launch(prepared.suggestedFileName)
            }.onFailure {
                viewModel.onBackupDestinationCancelled()
                viewModel.onRestoreFileReadError(
                    "Unable to open the device file picker to save the backup file.",
                )
            }
        }
    }

    LaunchedEffect(uiState.isSignedOut) {
        if (uiState.isSignedOut) {
            onSignedOut()
        }
    }

    LaunchedEffect(uiState.feedback) {
        when (uiState.feedback) {
            ProfileFeedback.NAME_UPDATED -> {
                snackbarHostState.showSnackbar(nameUpdatedMessage)
                viewModel.consumeFeedback()
            }

            ProfileFeedback.USERNAME_UPDATED -> {
                snackbarHostState.showSnackbar(usernameUpdatedMessage)
                viewModel.consumeFeedback()
            }

            ProfileFeedback.PASSWORD_UPDATED -> {
                snackbarHostState.showSnackbar(passwordUpdatedMessage)
                viewModel.consumeFeedback()
            }

            ProfileFeedback.ACCOUNT_LINKED -> {
                snackbarHostState.showSnackbar(accountLinkedMessage)
                viewModel.consumeFeedback()
            }

            null -> Unit
        }
    }

    ProfileDialogsHost(
        uiState = uiState,
        viewModel = viewModel,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("profile_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                ProfileHeaderSection()
            }

            uiState.cloudNoticeMessage?.let { notice ->
                item(key = "cloud_notice") {
                    ProfileCloudNoticeBanner(
                        notice = notice,
                        onDismiss = viewModel::dismissCloudNotice,
                    )
                }
            }

            item(key = "account_card") {
                ProfileAccountCard(
                    user = currentUser,
                    onEditName = { viewModel.openEditDialog(EditProfileField.NAME) },
                    onEditUsername = { viewModel.openEditDialog(EditProfileField.USERNAME) },
                    onChangePassword = viewModel::openChangePasswordDialog,
                    onSignOut = viewModel::signOut,
                )
            }

            if (currentUser != null) {
                item(key = "badges_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.profile_section_badges))
                }

                item(key = "badges_card") {
                    ProfileBadgesCard(
                        summary = uiState.badgeSummary,
                        onOpenPhase = onOpenPhase,
                        onOpenTopic = onOpenTopic,
                    )
                }
            }

            if (currentUser?.isCloudLinked == true && uiState.syncStatus.status != SyncStatus.LOCAL_ONLY) {
                item(key = "cloud_sync_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.sync_section_title))
                }

                item(key = "cloud_sync_card") {
                    SyncStatusCard(
                        snapshot = uiState.syncStatus,
                        onSyncNow = viewModel::triggerManualSync,
                        buttonTestTag = "profile_sync_now_button",
                        modifier = Modifier.testTag("profile_sync_card"),
                    )
                }
            }

            if (currentUser != null && !currentUser.isCloudLinked) {
                item(key = "cloud_link_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.profile_section_cloud))
                }

                item(key = "cloud_link_card") {
                    ProfileLinkCloudCard(
                        isCloudConfigured = uiState.isCloudConfigured,
                        onOpenLinkCloudDialog = viewModel::openLinkCloudDialog,
                    )
                }
            }

            if (currentUser != null) {
                item(key = "backup_restore_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.backup_section_title))
                }

                item(key = "backup_restore_card") {
                    ProfileBackupRestoreCard(
                        isPreparingBackup = uiState.isPreparingBackup,
                        isWritingBackupFile = uiState.isWritingBackupFile,
                        isValidatingBackupFile = uiState.isValidatingBackupFile,
                        isRestoringBackup = uiState.isRestoringBackup,
                        backupStatusBanner = uiState.backupStatusBanner,
                        onDismissStatusBanner = viewModel::dismissBackupStatusBanner,
                        onCreateBackupClick = viewModel::openCreateBackupDialog,
                        onRestoreBackupClick = {
                            runCatching {
                                openBackupDocumentLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*"),
                                )
                            }.onFailure {
                                viewModel.onRestoreFileReadError(
                                    "Unable to open the device file picker to select a backup file.",
                                )
                            }
                        },
                    )
                }
            }

            item(key = "appearance_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.profile_section_appearance))
            }

            item(key = "theme_card") {
                ProfileAppearanceCard(
                    themePreference = uiState.themePreference,
                    onSelectTheme = viewModel::onThemePreferenceSelected,
                )
            }

            item(key = "updates_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.profile_section_updates))
            }

            item(key = "updates_card") {
                ProfileAppUpdatesCard(
                    installedVersion = uiState.installedVersion,
                    updateState = uiState.appUpdateState,
                    onCheckForUpdates = viewModel::checkForAppUpdates,
                    onDownloadRelease = { release ->
                        openTrustedReleaseUrl(context, release.primaryOpenUrl)
                    },
                )
            }

            item(key = "about_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.profile_section_about))
            }

            item(key = "about_card") {
                ProfileAboutCard(
                    installedVersion = uiState.installedVersion,
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}

@Composable
private fun ProfileDialogsHost(
    uiState: ProfileUiState,
    viewModel: ProfileViewModel,
) {
    val currentUser = uiState.user

    uiState.editingField?.let { field ->
        EditProfileFieldDialog(
            field = field,
            draft = uiState.editDraft,
            error = uiState.editError,
            isSaving = uiState.isSavingEdit,
            onDraftChange = viewModel::onEditDraftChanged,
            onDismiss = viewModel::dismissEditDialog,
            onSave = viewModel::saveEditedField,
        )
    }

    if (uiState.isChangePasswordDialogOpen) {
        ChangePasswordDialog(
            isCloudLinked = currentUser?.isCloudLinked == true,
            currentPassword = uiState.currentPasswordDraft,
            confirmDobMillis = uiState.confirmDobMillis,
            confirmDobDisplay = uiState.confirmDobDisplay,
            newPassword = uiState.newPasswordDraft,
            confirmPassword = uiState.confirmPasswordDraft,
            error = uiState.changePasswordError,
            isSaving = uiState.isSavingPassword,
            onCurrentPasswordChange = viewModel::onCurrentPasswordChanged,
            onConfirmDobSelected = viewModel::onConfirmDobSelected,
            onNewPasswordChange = viewModel::onNewPasswordChanged,
            onConfirmPasswordChange = viewModel::onConfirmPasswordChanged,
            onDismiss = viewModel::dismissChangePasswordDialog,
            onSave = viewModel::saveChangedPassword,
        )
    }

    if (uiState.isLinkCloudDialogOpen && currentUser != null) {
        LinkCloudAccountDialog(
            username = currentUser.username,
            email = uiState.linkEmailDraft,
            password = uiState.linkPasswordDraft,
            confirmPassword = uiState.linkConfirmPasswordDraft,
            error = uiState.linkCloudError,
            errorDetail = uiState.linkCloudErrorDetail,
            isLinking = uiState.isLinkingCloud,
            onEmailChange = viewModel::onLinkEmailChanged,
            onPasswordChange = viewModel::onLinkPasswordChanged,
            onConfirmPasswordChange = viewModel::onLinkConfirmPasswordChanged,
            onDismiss = viewModel::dismissLinkCloudDialog,
            onConfirm = viewModel::submitLinkLocalAccountToCloud,
        )
    }

    if (uiState.isCreateBackupDialogOpen && currentUser != null) {
        CreateBackupConfirmDialog(
            includeDateOfBirth = uiState.includeDobInBackup,
            hasDateOfBirth = currentUser.dateOfBirthIso.isNotBlank(),
            isPreparing = uiState.isPreparingBackup,
            onToggleIncludeDob = viewModel::onIncludeDobInBackupChanged,
            onDismiss = viewModel::dismissCreateBackupDialog,
            onProceed = viewModel::prepareBackupForExport,
        )
    }

    val activeRestorePreview = uiState.restorePreview
    val pendingMode = uiState.pendingRestoreModeConfirmation
    if (activeRestorePreview != null && pendingMode == null) {
        RestorePreviewDialog(
            preview = activeRestorePreview,
            onDismiss = viewModel::dismissRestorePreview,
            onSelectMode = viewModel::selectRestoreModeForConfirmation,
        )
    }

    if (activeRestorePreview != null && pendingMode != null) {
        ConfirmRestoreModeDialog(
            preview = activeRestorePreview,
            mode = pendingMode,
            isRestoring = uiState.isRestoringBackup,
            onDismiss = viewModel::dismissRestoreModeConfirmation,
            onConfirm = viewModel::confirmAndExecuteRestore,
        )
    }
}
