package com.example.dsatracker.ui.screens.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dsatracker.data.remote.AppReleaseInfo
import com.example.dsatracker.domain.model.DateFormatting
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.ui.components.DsaCard
import com.example.dsatracker.ui.components.KeyValueRow
import com.example.dsatracker.ui.components.StatusPill
import com.example.dsatracker.ui.components.formatApkSize

@Composable
internal fun ProfileHeaderSection() {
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

@Composable
internal fun ProfileCloudNoticeBanner(
    notice: String,
    onDismiss: () -> Unit,
) {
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
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        }
    }
}

@Composable
internal fun ProfileAccountCard(
    user: UserProfile?,
    onEditName: () -> Unit,
    onEditUsername: () -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
) {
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
            onEditClick = onEditName,
            rowTestTag = "profile_name_row",
            buttonTestTag = "edit_name_button",
            showDivider = true,
        )
        EditableProfileRow(
            label = stringResource(R.string.label_username),
            value = user?.username ?: stringResource(R.string.metric_placeholder_value),
            editContentDescription = stringResource(R.string.cd_edit_username),
            enabled = user != null,
            onEditClick = onEditUsername,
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
            onEditClick = onChangePassword,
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
                onClick = onSignOut,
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

@Composable
internal fun ProfileLinkCloudCard(
    isCloudConfigured: Boolean,
    onOpenLinkCloudDialog: () -> Unit,
) {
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
        if (!isCloudConfigured) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.profile_link_cloud_unconfigured),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onOpenLinkCloudDialog,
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

@Composable
internal fun ProfileBackupRestoreCard(
    isPreparingBackup: Boolean,
    isWritingBackupFile: Boolean,
    isValidatingBackupFile: Boolean,
    isRestoringBackup: Boolean,
    backupStatusBanner: BackupStatusBanner?,
    onDismissStatusBanner: () -> Unit,
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
) {
    val isBusy = isPreparingBackup ||
        isWritingBackupFile ||
        isValidatingBackupFile ||
        isRestoringBackup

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

        backupStatusBanner?.let { banner ->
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
                        onClick = onDismissStatusBanner,
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text(stringResource(R.string.backup_dismiss_status))
                    }
                }
            }
        }

        if (isWritingBackupFile || isValidatingBackupFile) {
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
                        if (isWritingBackupFile) R.string.backup_dialog_writing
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
                onClick = onCreateBackupClick,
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
                onClick = onRestoreBackupClick,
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

@Composable
internal fun ProfileAppearanceCard(
    themePreference: ThemePreference,
    onSelectTheme: (ThemePreference) -> Unit,
) {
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
                selected = themePreference == ThemePreference.SYSTEM,
                onClick = { onSelectTheme(ThemePreference.SYSTEM) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_option_system"),
            )
            ThemeOptionTile(
                label = stringResource(R.string.theme_light),
                icon = Icons.Outlined.LightMode,
                selected = themePreference == ThemePreference.LIGHT,
                onClick = { onSelectTheme(ThemePreference.LIGHT) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_option_light"),
            )
            ThemeOptionTile(
                label = stringResource(R.string.theme_dark),
                icon = Icons.Outlined.DarkMode,
                selected = themePreference == ThemePreference.DARK,
                onClick = { onSelectTheme(ThemePreference.DARK) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("theme_option_dark"),
            )
        }
    }
}

@Composable
internal fun ProfileAppUpdatesCard(
    installedVersion: String,
    updateState: ProfileAppUpdateState,
    onCheckForUpdates: () -> Unit,
    onDownloadRelease: (AppReleaseInfo) -> Unit,
) {
    val isChecking = updateState is ProfileAppUpdateState.Checking

    DsaCard(
        modifier = Modifier.testTag("profile_app_updates_card"),
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.update_profile_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.update_profile_installed_version, installedVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (updateState is ProfileAppUpdateState.UpdateAvailable) {
                StatusPill(
                    text = updateState.release.versionTag,
                    isAccent = true,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (updateState) {
            ProfileAppUpdateState.Idle -> {
                Text(
                    text = stringResource(R.string.update_profile_idle_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ProfileAppUpdateState.Checking -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(R.string.update_profile_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is ProfileAppUpdateState.UpToDate -> {
                Text(
                    text = stringResource(R.string.update_profile_up_to_date, updateState.latestVersion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("profile_update_status_text"),
                )
            }

            ProfileAppUpdateState.NoReleaseYet -> {
                Text(
                    text = stringResource(R.string.update_profile_no_releases),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("profile_update_status_text"),
                )
            }

            is ProfileAppUpdateState.Error -> {
                Text(
                    text = updateState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("profile_update_status_text"),
                )
            }

            is ProfileAppUpdateState.UpdateAvailable -> {
                val sizeLabel = formatApkSize(updateState.release.apkSizeBytes)
                Text(
                    text = if (sizeLabel != null) {
                        stringResource(
                            R.string.update_profile_available_with_size,
                            updateState.release.versionTag,
                            sizeLabel,
                        )
                    } else {
                        stringResource(
                            R.string.update_profile_available,
                            updateState.release.versionTag,
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("profile_update_status_text"),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { onDownloadRelease(updateState.release) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("profile_download_update_button"),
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
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (updateState.release.apkDownloadUrl != null) {
                            stringResource(R.string.update_action_download_apk)
                        } else {
                            stringResource(R.string.update_action_view_release)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onCheckForUpdates,
            enabled = !isChecking,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("profile_check_updates_button"),
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isChecking) {
                    stringResource(R.string.update_profile_checking_button)
                } else {
                    stringResource(R.string.update_profile_check_button)
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
internal fun ProfileAboutCard(
    installedVersion: String,
    seededRoadmapVersion: Int,
) {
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
            value = installedVersion,
            showDivider = true,
        )
        KeyValueRow(
            label = stringResource(R.string.about_storage_label),
            value = stringResource(R.string.about_storage_value),
            showDivider = true,
        )
        KeyValueRow(
            label = stringResource(R.string.about_roadmap_label),
            value = if (seededRoadmapVersion > 0) {
                "502 problems · 9 phases · Dataset v$seededRoadmapVersion"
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
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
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
