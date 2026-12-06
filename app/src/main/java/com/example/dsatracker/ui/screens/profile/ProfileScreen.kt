package com.example.dsatracker.ui.screens.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.data.backup.SafBackupFileHelper
import com.example.dsatracker.domain.model.DateFormatting
import com.example.dsatracker.domain.model.SyncStatus
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.KeyValueRow
import com.example.dsatracker.ui.components.SectionHeader
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.SyncStatusCard
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val nameUpdatedMessage = stringResource(R.string.profile_name_updated)
    val usernameUpdatedMessage = stringResource(R.string.profile_username_updated)
    val passwordUpdatedMessage = stringResource(R.string.profile_password_updated)
    val accountLinkedMessage = stringResource(R.string.profile_account_linked)

    // Zero-permission SAF document creator for manual JSON backup export
    val createBackupDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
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
        contract = ActivityResultContracts.OpenDocument(),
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
            createBackupDocumentLauncher.launch(prepared.suggestedFileName)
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
            isCloudLinked = uiState.user?.isCloudLinked == true,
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

    if (uiState.isLinkCloudDialogOpen && uiState.user != null) {
        LinkCloudAccountDialog(
            username = uiState.user!!.username,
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

    if (uiState.isCreateBackupDialogOpen && uiState.user != null) {
        CreateBackupConfirmDialog(
            includeDateOfBirth = uiState.includeDobInBackup,
            hasDateOfBirth = uiState.user!!.dateOfBirthIso.isNotBlank(),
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
                Column {
                    Text(
                        text = stringResource(R.string.profile_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.profile_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            uiState.cloudNoticeMessage?.let { notice ->
                item(key = "cloud_notice") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_cloud_notice"),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(
                                onClick = viewModel::dismissCloudNotice,
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(stringResource(R.string.action_confirm))
                            }
                        }
                    }
                }
            }

            item(key = "account_card") {
                val user = uiState.user
                val initial = user?.name?.trim()?.firstOrNull()?.uppercaseChar()?.toString() ?: "U"

                DsaCard(contentPadding = 16.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user?.name ?: stringResource(R.string.metric_placeholder_value),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("profile_name_header"),
                            )
                            if (user != null) {
                                Text(
                                    text = "@${user.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("profile_username_subtitle"),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            text = stringResource(
                                if (user?.isCloudLinked == true) R.string.profile_cloud_badge
                                else R.string.profile_local_badge,
                            ),
                            isAccent = true,
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )

                    EditableProfileRow(
                        label = stringResource(R.string.label_name),
                        value = user?.name ?: stringResource(R.string.metric_placeholder_value),
                        editContentDescription = stringResource(R.string.cd_edit_name),
                        enabled = user != null,
                        onEditClick = { viewModel.openEditDialog(EditProfileField.NAME) },
                        rowTestTag = "profile_name_row",
                        buttonTestTag = "edit_name_button",
                        showDivider = true,
                    )
                    EditableProfileRow(
                        label = stringResource(R.string.label_username),
                        value = user?.username ?: stringResource(R.string.metric_placeholder_value),
                        editContentDescription = stringResource(R.string.cd_edit_username),
                        enabled = user != null,
                        onEditClick = { viewModel.openEditDialog(EditProfileField.USERNAME) },
                        rowTestTag = "profile_username_row",
                        buttonTestTag = "edit_username_button",
                        showDivider = true,
                    )
                    if (!user?.email.isNullOrBlank()) {
                        KeyValueRow(
                            label = stringResource(R.string.label_email),
                            value = user?.email.orEmpty(),
                            modifier = Modifier.testTag("profile_email_row"),
                            showDivider = true,
                        )
                    }
                    KeyValueRow(
                        label = stringResource(R.string.label_dob),
                        value = user?.let { DateFormatting.formatIsoDateForDisplay(it.dateOfBirthIso) }
                            ?: stringResource(R.string.metric_placeholder_value),
                        modifier = Modifier.testTag("profile_dob_row"),
                        showDivider = true,
                    )
                    EditableProfileRow(
                        label = stringResource(R.string.label_password),
                        value = if (user != null) {
                            stringResource(R.string.profile_password_masked)
                        } else {
                            stringResource(R.string.metric_placeholder_value)
                        },
                        editContentDescription = stringResource(R.string.cd_change_password),
                        enabled = user != null,
                        onEditClick = viewModel::openChangePasswordDialog,
                        rowTestTag = "profile_password_row",
                        buttonTestTag = "change_password_button",
                        showDivider = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.profile_created_at),
                        value = user?.let { DateFormatting.formatTimestampForDisplay(it.createdAtMillis) }
                            ?: stringResource(R.string.metric_placeholder_value),
                        showDivider = user != null,
                    )

                    if (user != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = viewModel::signOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("sign_out_button"),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_sign_out),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            if (uiState.user?.isCloudLinked == true && uiState.syncStatus.status != SyncStatus.LOCAL_ONLY) {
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

            if (uiState.user != null && !uiState.user!!.isCloudLinked) {
                item(key = "cloud_link_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.profile_section_cloud))
                }

                item(key = "cloud_link_card") {
                    DsaCard(
                        modifier = Modifier.testTag("link_cloud_card"),
                        contentPadding = 16.dp,
                    ) {
                        Text(
                            text = stringResource(R.string.profile_link_cloud_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.profile_link_cloud_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!uiState.isCloudConfigured) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.profile_link_cloud_unconfigured),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = viewModel::openLinkCloudDialog,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_link_cloud_button"),
                            shape = MaterialTheme.shapes.small,
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 0.dp,
                                pressedElevation = 0.dp,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudUpload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.profile_link_cloud_action),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            if (uiState.user != null) {
                item(key = "backup_restore_header") {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.backup_section_title))
                }

                item(key = "backup_restore_card") {
                    val isBusy = uiState.isPreparingBackup ||
                        uiState.isWritingBackupFile ||
                        uiState.isValidatingBackupFile ||
                        uiState.isRestoringBackup

                    DsaCard(
                        modifier = Modifier.testTag("backup_restore_card"),
                        contentPadding = 16.dp,
                    ) {
                        Text(
                            text = stringResource(R.string.backup_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.backup_card_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.backup_unencrypted_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        uiState.backupStatusBanner?.let { banner ->
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = when {
                                    banner.isError -> MaterialTheme.colorScheme.errorContainer
                                    banner.isWarning -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> MaterialTheme.colorScheme.primaryContainer
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        banner.isError -> MaterialTheme.colorScheme.error
                                        banner.isWarning -> MaterialTheme.colorScheme.outlineVariant
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("backup_status_banner"),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = banner.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when {
                                            banner.isError -> MaterialTheme.colorScheme.onErrorContainer
                                            banner.isWarning -> MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                    )
                                    TextButton(
                                        onClick = viewModel::dismissBackupStatusBanner,
                                        modifier = Modifier.align(Alignment.End),
                                    ) {
                                        Text(stringResource(R.string.backup_dismiss_status))
                                    }
                                }
                            }
                        }

                        if (uiState.isWritingBackupFile || uiState.isValidatingBackupFile) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = stringResource(
                                        if (uiState.isWritingBackupFile) R.string.backup_dialog_writing
                                        else R.string.backup_dialog_validating,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = viewModel::openCreateBackupDialog,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("profile_create_backup_button"),
                                shape = MaterialTheme.shapes.small,
                                elevation = ButtonDefaults.buttonElevation(
                                    defaultElevation = 0.dp,
                                    pressedElevation = 0.dp,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.backup_action_create),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    openBackupDocumentLauncher.launch(
                                        arrayOf("application/json", "text/plain", "*/*"),
                                    )
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("profile_restore_backup_button"),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.backup_action_restore),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "appearance_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.profile_section_appearance))
            }

            item(key = "theme_card") {
                DsaCard(contentPadding = 16.dp) {
                    Text(
                        text = stringResource(R.string.profile_theme_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeOptionTile(
                            label = stringResource(R.string.theme_system),
                            icon = Icons.Outlined.BrightnessAuto,
                            selected = uiState.themePreference == ThemePreference.SYSTEM,
                            onClick = { viewModel.onThemePreferenceSelected(ThemePreference.SYSTEM) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("theme_option_system"),
                        )
                        ThemeOptionTile(
                            label = stringResource(R.string.theme_light),
                            icon = Icons.Outlined.LightMode,
                            selected = uiState.themePreference == ThemePreference.LIGHT,
                            onClick = { viewModel.onThemePreferenceSelected(ThemePreference.LIGHT) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("theme_option_light"),
                        )
                        ThemeOptionTile(
                            label = stringResource(R.string.theme_dark),
                            icon = Icons.Outlined.DarkMode,
                            selected = uiState.themePreference == ThemePreference.DARK,
                            onClick = { viewModel.onThemePreferenceSelected(ThemePreference.DARK) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("theme_option_dark"),
                        )
                    }
                }
            }

            item(key = "about_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = stringResource(R.string.profile_section_about))
            }

            item(key = "about_card") {
                DsaCard(
                    modifier = Modifier.testTag("about_application_card"),
                    contentPadding = 16.dp,
                ) {
                    KeyValueRow(
                        label = stringResource(R.string.about_app_name_label),
                        value = stringResource(R.string.app_name),
                        showDivider = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.about_version_label),
                        value = stringResource(R.string.about_version_value),
                        showDivider = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.about_storage_label),
                        value = stringResource(R.string.about_storage_value),
                        showDivider = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.about_roadmap_label),
                        value = if (uiState.seededRoadmapVersion > 0) {
                            "502 problems · 9 phases · Dataset v${uiState.seededRoadmapVersion}"
                        } else {
                            stringResource(R.string.about_roadmap_value)
                        },
                        showDivider = true,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.about_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
private fun EditableProfileRow(
    label: String,
    value: String,
    editContentDescription: String,
    enabled: Boolean,
    onEditClick: () -> Unit,
    rowTestTag: String,
    buttonTestTag: String,
    showDivider: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTestTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = onEditClick,
                    enabled = enabled,
                    modifier = Modifier.testTag(buttonTestTag),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = editContentDescription,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun ThemeOptionTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.small)
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
