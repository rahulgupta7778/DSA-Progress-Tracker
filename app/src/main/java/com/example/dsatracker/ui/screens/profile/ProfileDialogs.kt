package com.example.dsatracker.ui.screens.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import java.util.Calendar
import java.util.TimeZone

@Composable
internal fun EditProfileFieldDialog(
    field: EditProfileField,
    draft: String,
    error: EditFieldError?,
    isSaving: Boolean,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val isName = field == EditProfileField.NAME

    val errorText = when (error) {
        EditFieldError.EMPTY -> stringResource(
            if (isName) R.string.error_name_empty else R.string.error_username_empty,
        )
        EditFieldError.TOO_SHORT -> stringResource(
            if (isName) R.string.error_name_short else R.string.error_username_short,
        )
        EditFieldError.TOO_LONG -> stringResource(
            if (isName) R.string.error_name_long else R.string.error_username_long,
        )
        EditFieldError.INVALID_CHARACTERS -> stringResource(R.string.error_username_invalid_chars)
        EditFieldError.DUPLICATE -> stringResource(R.string.error_duplicate_account)
        EditFieldError.SAVE_FAILED -> stringResource(
            if (isName) R.string.error_update_name_failed else R.string.error_update_username_failed,
        )
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("edit_profile_field_dialog"),
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(
                    if (isName) R.string.dialog_edit_name_title else R.string.dialog_edit_username_title,
                ),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(
                        if (isName) R.string.dialog_edit_name_subtitle
                        else R.string.dialog_edit_username_subtitle,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_profile_field_input"),
                    label = {
                        Text(stringResource(if (isName) R.string.label_name else R.string.label_username))
                    },
                    placeholder = {
                        Text(stringResource(if (isName) R.string.placeholder_name else R.string.placeholder_username))
                    },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = errorText != null,
                    supportingText = errorText?.let { msg ->
                        { Text(text = msg, style = MaterialTheme.typography.bodySmall) }
                    },
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        capitalization = if (isName) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                        autoCorrectEnabled = isName,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSave() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("cancel_edit_field_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = !isSaving,
                shape = MaterialTheme.shapes.small,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                modifier = Modifier.testTag("save_edit_field_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.action_save))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChangePasswordDialog(
    isCloudLinked: Boolean,
    currentPassword: String,
    confirmDobMillis: Long?,
    confirmDobDisplay: String,
    newPassword: String,
    confirmPassword: String,
    error: ChangePasswordError?,
    isSaving: Boolean,
    onCurrentPasswordChange: (String) -> Unit,
    onConfirmDobSelected: (Long) -> Unit,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var showCurrent by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var showDobPicker by remember { mutableStateOf(false) }

    if (showDobPicker) {
        val todayEndUtcMillis = remember {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 59)
                set(Calendar.MILLISECOND, 999)
            }.timeInMillis
        }
        val currentYear = remember {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).get(Calendar.YEAR)
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = confirmDobMillis,
            yearRange = 1920..currentYear,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayEndUtcMillis
                override fun isSelectableYear(year: Int): Boolean = year in 1920..currentYear
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDobPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let(onConfirmDobSelected)
                        showDobPicker = false
                    },
                    enabled = pickerState.selectedDateMillis != null,
                    modifier = Modifier.testTag("confirm_dob_picker_ok"),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDobPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    val errorMessage = when (error) {
        ChangePasswordError.CURRENT_EMPTY -> stringResource(R.string.error_current_password_empty)
        ChangePasswordError.CURRENT_WRONG -> stringResource(R.string.error_current_password_wrong)
        ChangePasswordError.DOB_EMPTY -> stringResource(R.string.error_dob_empty)
        ChangePasswordError.DOB_MISMATCH -> stringResource(R.string.error_dob_verification_failed)
        ChangePasswordError.UNAUTHENTICATED_CLOUD -> stringResource(R.string.error_unauthenticated_cloud)
        ChangePasswordError.NETWORK_ERROR -> stringResource(R.string.error_network_supabase)
        ChangePasswordError.SUPABASE_NOT_CONFIGURED -> stringResource(R.string.error_supabase_not_configured)
        ChangePasswordError.NEW_EMPTY -> stringResource(R.string.error_password_empty)
        ChangePasswordError.NEW_TOO_SHORT -> stringResource(
            if (isCloudLinked) R.string.error_cloud_password_short else R.string.error_password_short,
        )
        ChangePasswordError.NEW_TOO_LONG -> stringResource(R.string.error_password_long)
        ChangePasswordError.NEW_EDGE_WHITESPACE -> stringResource(R.string.error_password_edge_whitespace)
        ChangePasswordError.CONFIRM_MISMATCH -> stringResource(R.string.error_password_mismatch)
        ChangePasswordError.SAME_AS_CURRENT -> stringResource(R.string.error_password_same_as_current)
        ChangePasswordError.SAVE_FAILED -> stringResource(R.string.error_update_password_failed)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("change_password_dialog"),
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_change_password_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isCloudLinked) R.string.dialog_cloud_change_password_subtitle
                        else R.string.dialog_change_password_subtitle,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (isCloudLinked) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = confirmDobDisplay,
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_dob_input"),
                            label = { Text(stringResource(R.string.label_confirm_dob)) },
                            placeholder = { Text(stringResource(R.string.placeholder_dob)) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { if (!isSaving) showDobPicker = true },
                                    modifier = Modifier.testTag("confirm_dob_picker_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarMonth,
                                        contentDescription = stringResource(R.string.cd_pick_date),
                                    )
                                }
                            },
                            singleLine = true,
                            isError = error == ChangePasswordError.DOB_EMPTY ||
                                error == ChangePasswordError.DOB_MISMATCH,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            ),
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(
                                    role = Role.Button,
                                    enabled = !isSaving,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { showDobPicker = true },
                                )
                                .testTag("confirm_dob_trigger"),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = onCurrentPasswordChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("current_password_input"),
                        label = { Text(stringResource(R.string.label_current_password)) },
                        singleLine = true,
                        enabled = !isSaving,
                        isError = error == ChangePasswordError.CURRENT_EMPTY ||
                            error == ChangePasswordError.CURRENT_WRONG,
                        visualTransformation = if (showCurrent) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCurrent = !showCurrent }) {
                                Icon(
                                    imageVector = if (showCurrent) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = stringResource(
                                        if (showCurrent) R.string.cd_hide_password else R.string.cd_show_password,
                                    ),
                                )
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        ),
                    )
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = onNewPasswordChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_password_input"),
                    label = { Text(stringResource(R.string.label_new_password)) },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = error == ChangePasswordError.NEW_EMPTY ||
                        error == ChangePasswordError.NEW_TOO_SHORT ||
                        error == ChangePasswordError.NEW_TOO_LONG ||
                        error == ChangePasswordError.NEW_EDGE_WHITESPACE ||
                        error == ChangePasswordError.SAME_AS_CURRENT,
                    visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNew = !showNew }) {
                            Icon(
                                imageVector = if (showNew) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(
                                    if (showNew) R.string.cd_hide_password else R.string.cd_show_password,
                                ),
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = onConfirmPasswordChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_password_input"),
                    label = { Text(stringResource(R.string.label_confirm_password)) },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = error == ChangePasswordError.CONFIRM_MISMATCH,
                    visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSave() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("change_password_error"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("cancel_change_password_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = !isSaving,
                shape = MaterialTheme.shapes.small,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                modifier = Modifier.testTag("save_change_password_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.action_save))
            }
        },
    )
}

@Composable
internal fun LinkCloudAccountDialog(
    username: String,
    email: String,
    password: String,
    confirmPassword: String,
    error: LinkCloudError?,
    errorDetail: String? = null,
    isLinking: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var showPassword by remember { mutableStateOf(false) }

    val detail = errorDetail?.takeIf { it.isNotBlank() }
    val errorMessage = when (error) {
        LinkCloudError.EMAIL_EMPTY -> stringResource(R.string.error_email_empty)
        LinkCloudError.EMAIL_INVALID -> stringResource(R.string.error_email_invalid)
        LinkCloudError.PASSWORD_EMPTY -> stringResource(R.string.error_password_empty)
        LinkCloudError.PASSWORD_TOO_SHORT -> stringResource(R.string.error_cloud_password_short)
        LinkCloudError.PASSWORD_TOO_LONG -> stringResource(R.string.error_password_long)
        LinkCloudError.PASSWORD_EDGE_WHITESPACE -> stringResource(R.string.error_password_edge_whitespace)
        LinkCloudError.CONFIRM_MISMATCH -> stringResource(R.string.error_password_mismatch)
        LinkCloudError.DUPLICATE_EMAIL -> stringResource(R.string.error_duplicate_email)
        LinkCloudError.DUPLICATE_USERNAME -> stringResource(R.string.error_duplicate_account)
        LinkCloudError.ALREADY_LINKED -> stringResource(R.string.error_already_linked_cloud)
        LinkCloudError.NETWORK_ERROR -> detail ?: stringResource(R.string.error_network_supabase)
        LinkCloudError.SUPABASE_NOT_CONFIGURED -> stringResource(R.string.error_supabase_not_configured)
        LinkCloudError.LINK_FAILED -> detail ?: stringResource(R.string.error_create_account_failed)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("link_cloud_account_dialog"),
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_link_cloud_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.dialog_link_cloud_subtitle, username),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = onEmailChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_cloud_email_input"),
                    label = { Text(stringResource(R.string.label_email)) },
                    placeholder = { Text(stringResource(R.string.placeholder_email)) },
                    singleLine = true,
                    enabled = !isLinking,
                    isError = error == LinkCloudError.EMAIL_EMPTY ||
                        error == LinkCloudError.EMAIL_INVALID ||
                        error == LinkCloudError.DUPLICATE_EMAIL,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_cloud_password_input"),
                    label = { Text(stringResource(R.string.label_password)) },
                    singleLine = true,
                    enabled = !isLinking,
                    isError = error == LinkCloudError.PASSWORD_EMPTY ||
                        error == LinkCloudError.PASSWORD_TOO_SHORT ||
                        error == LinkCloudError.PASSWORD_TOO_LONG ||
                        error == LinkCloudError.PASSWORD_EDGE_WHITESPACE,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(
                                    if (showPassword) R.string.cd_hide_password else R.string.cd_show_password,
                                ),
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = onConfirmPasswordChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_cloud_confirm_password_input"),
                    label = { Text(stringResource(R.string.label_confirm_password)) },
                    singleLine = true,
                    enabled = !isLinking,
                    isError = error == LinkCloudError.CONFIRM_MISMATCH,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onConfirm() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("link_cloud_error"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isLinking,
                modifier = Modifier.testTag("cancel_link_cloud_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isLinking,
                shape = MaterialTheme.shapes.small,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                modifier = Modifier.testTag("confirm_link_cloud_button"),
            ) {
                if (isLinking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dialog_link_cloud_linking))
                } else {
                    Text(stringResource(R.string.dialog_link_cloud_confirm))
                }
            }
        },
    )
}
