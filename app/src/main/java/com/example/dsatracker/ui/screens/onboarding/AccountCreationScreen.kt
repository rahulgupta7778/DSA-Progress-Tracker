package com.example.dsatracker.ui.screens.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import com.example.dsatracker.ui.components.DsaBrandMark
import com.example.dsatracker.ui.components.DsaCard
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountCreationScreen(
    viewModel: AccountCreationViewModel,
    onAccountCreated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var showDatePicker by remember { mutableStateOf(false) }
    var isPasswordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isAuthenticated) {
        if (uiState.isAuthenticated) {
            onAccountCreated()
        }
    }

    if (showDatePicker) {
        DobDatePickerDialog(
            initialSelectedMillis = uiState.selectedDobMillis,
            onDismiss = { showDatePicker = false },
            onConfirm = { millis ->
                viewModel.onDateOfBirthSelected(millis)
                showDatePicker = false
            },
        )
    }

    val isCloudMode = uiState.backendMode == AuthBackendMode.CLOUD
    val isRegisterMode = uiState.mode == AuthMode.REGISTER

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .testTag("account_creation_screen"),
            verticalArrangement = Arrangement.Center,
        ) {
            DsaBrandMark(
                contentDescription = stringResource(R.string.cd_app_logo),
                size = 48.dp,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(
                    when {
                        uiState.isPasswordRecoveryMode -> R.string.recovery_eyebrow
                        uiState.isForgotPasswordMode -> R.string.forgot_password_eyebrow
                        isCloudMode && isRegisterMode -> R.string.cloud_register_eyebrow
                        isCloudMode -> R.string.cloud_login_eyebrow
                        isRegisterMode -> R.string.onboarding_eyebrow
                        else -> R.string.login_eyebrow
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    when {
                        uiState.isPasswordRecoveryMode -> R.string.recovery_title
                        uiState.isForgotPasswordMode -> R.string.forgot_password_title
                        isCloudMode && isRegisterMode -> R.string.cloud_register_title
                        isCloudMode -> R.string.cloud_login_title
                        isRegisterMode -> R.string.onboarding_title
                        else -> R.string.login_title
                    },
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when {
                        uiState.isPasswordRecoveryMode -> R.string.recovery_subtitle
                        uiState.isForgotPasswordMode -> R.string.forgot_password_subtitle
                        isCloudMode && isRegisterMode -> R.string.cloud_register_subtitle
                        isCloudMode -> R.string.cloud_login_subtitle
                        isRegisterMode -> R.string.onboarding_subtitle
                        else -> R.string.login_subtitle
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (uiState.isPasswordRecoveryMode) {
                PasswordRecoveryCard(
                    newPassword = uiState.recoveryNewPassword,
                    confirmPassword = uiState.recoveryConfirmPassword,
                    passwordError = uiState.recoveryPasswordError,
                    confirmMismatch = uiState.recoveryConfirmMismatch,
                    errorMessage = uiState.recoveryErrorMessage,
                    isUpdating = uiState.isUpdatingRecoveryPassword,
                    onNewPasswordChange = viewModel::onRecoveryNewPasswordChanged,
                    onConfirmPasswordChange = viewModel::onRecoveryConfirmPasswordChanged,
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.submitPasswordRecovery()
                    },
                    onCancel = viewModel::cancelPasswordRecovery,
                )
            } else if (uiState.isForgotPasswordMode) {
                ForgotPasswordCard(
                    email = uiState.resetEmail,
                    emailError = uiState.resetEmailError,
                    errorMessage = uiState.resetErrorMessage,
                    confirmationMessage = uiState.resetConfirmationMessage,
                    isSending = uiState.isSendingResetEmail,
                    onEmailChange = viewModel::onResetEmailChanged,
                    onSubmit = {
                        focusManager.clearFocus()
                        viewModel.submitPasswordResetRequest()
                    },
                    onBackToSignIn = viewModel::closeForgotPassword,
                )
            } else {
            // Create Account vs Sign In switcher (Supabase Cloud only — invite-only allowlist)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AuthModeTab(
                    label = stringResource(R.string.auth_mode_register),
                    icon = null,
                    selected = isRegisterMode,
                    onClick = { viewModel.onModeChanged(AuthMode.REGISTER) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auth_mode_register"),
                )
                AuthModeTab(
                    label = stringResource(R.string.auth_mode_login),
                    icon = null,
                    selected = !isRegisterMode,
                    onClick = { viewModel.onModeChanged(AuthMode.LOGIN) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auth_mode_login"),
                )
            }

            if (isRegisterMode) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_invite_only_banner"),
                ) {
                    Text(
                        text = stringResource(R.string.cloud_invite_only_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (isCloudMode && !uiState.isCloudConfigured) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_unconfigured_banner"),
                ) {
                    Text(
                        text = stringResource(R.string.cloud_not_configured_banner),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            uiState.infoMessage?.let { info ->
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_info_banner"),
                ) {
                    Text(
                        text = info,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            DsaCard(contentPadding = 20.dp) {
                // Local Register: Name field
                if (!isCloudMode && isRegisterMode) {
                    NameInputField(
                        value = uiState.name,
                        error = uiState.nameError,
                        onValueChange = viewModel::onNameChanged,
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Username field (Cloud Register + Local Register + Local Login)
                if (!isCloudMode || isRegisterMode) {
                    UsernameInputField(
                        value = uiState.username,
                        error = uiState.usernameError,
                        helperText = stringResource(
                            when {
                                isCloudMode -> R.string.helper_username_cloud_register
                                isRegisterMode -> R.string.helper_username_register
                                else -> R.string.helper_username_login
                            },
                        ),
                        onValueChange = viewModel::onUsernameChanged,
                        onNext = {
                            if (!isCloudMode && isRegisterMode) {
                                focusManager.clearFocus()
                                showDatePicker = true
                            } else {
                                focusManager.moveFocus(FocusDirection.Down)
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Email field (Cloud Register & Cloud Login)
                if (isCloudMode) {
                    EmailInputField(
                        value = uiState.email,
                        error = uiState.emailError,
                        isRegisterMode = isRegisterMode,
                        onValueChange = viewModel::onEmailChanged,
                        onNext = { focusManager.moveFocus(FocusDirection.Down) },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Password field (Cloud Register, Cloud Login, Local Login)
                if (isCloudMode || !isRegisterMode) {
                    PasswordInputField(
                        value = uiState.password,
                        error = uiState.passwordError,
                        isCloudMode = isCloudMode,
                        isRegisterMode = isRegisterMode,
                        isPasswordVisible = isPasswordVisible,
                        onToggleVisibility = { isPasswordVisible = !isPasswordVisible },
                        onValueChange = viewModel::onPasswordChanged,
                        imeAction = if (isCloudMode && isRegisterMode) ImeAction.Next else ImeAction.Done,
                        onAction = {
                            if (isCloudMode && isRegisterMode) {
                                focusManager.clearFocus()
                                showDatePicker = true
                            } else {
                                focusManager.clearFocus()
                                viewModel.submitAccount()
                            }
                        },
                    )
                    if (isRegisterMode) {
                        Spacer(modifier = Modifier.height(12.dp))
                    } else if (isCloudMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.openForgotPassword()
                                },
                                enabled = !uiState.isSubmitting,
                                modifier = Modifier.testTag("forgot_password_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.action_forgot_password),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }

                // Date of Birth field (Cloud Register & Local Register)
                if (isRegisterMode) {
                    DobSelectorField(
                        displayValue = uiState.selectedDobDisplay,
                        error = uiState.dobError,
                        helperText = stringResource(
                            if (isCloudMode) R.string.helper_dob_cloud
                            else R.string.helper_dob_default_password,
                        ),
                        onOpenPicker = {
                            focusManager.clearFocus()
                            showDatePicker = true
                        },
                    )
                }

                uiState.submissionError?.let { error ->
                    val detail = uiState.submissionErrorDetail?.takeIf { it.isNotBlank() }
                    val message = when (error) {
                        AccountSubmissionError.DUPLICATE_ACCOUNT ->
                            stringResource(R.string.error_duplicate_account)
                        AccountSubmissionError.DUPLICATE_EMAIL ->
                            stringResource(R.string.error_duplicate_email)
                        AccountSubmissionError.EMAIL_NOT_AUTHORIZED ->
                            detail ?: stringResource(R.string.error_email_not_authorized)
                        AccountSubmissionError.ACCESS_REVOKED ->
                            detail ?: stringResource(R.string.error_access_revoked)
                        AccountSubmissionError.INVALID_CREDENTIALS ->
                            stringResource(R.string.error_invalid_credentials)
                        AccountSubmissionError.EMAIL_VERIFICATION_REQUIRED ->
                            stringResource(R.string.error_email_verification_required)
                        AccountSubmissionError.NETWORK_ERROR ->
                            detail ?: stringResource(R.string.error_network_supabase)
                        AccountSubmissionError.SUPABASE_NOT_CONFIGURED ->
                            stringResource(R.string.error_supabase_not_configured)
                        AccountSubmissionError.STORAGE_FAILURE ->
                            detail ?: stringResource(R.string.error_create_account_failed)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    if (error == AccountSubmissionError.ACCESS_REVOKED || error == AccountSubmissionError.EMAIL_NOT_AUTHORIZED) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_submission_error"),
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("account_submission_error"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        viewModel.submitAccount()
                    },
                    enabled = !uiState.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("create_account_button"),
                    shape = MaterialTheme.shapes.medium,
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                    ),
                ) {
                    if (uiState.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(
                                if (isRegisterMode) R.string.btn_creating_account
                                else R.string.btn_signing_in,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Text(
                            text = stringResource(
                                if (isRegisterMode) R.string.btn_create_account
                                else R.string.btn_sign_in,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isCloudMode) R.string.cloud_profile_notice
                        else R.string.local_profile_notice,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ForgotPasswordCard(
    email: String,
    emailError: EmailValidationError?,
    errorMessage: String?,
    confirmationMessage: String?,
    isSending: Boolean,
    onEmailChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBackToSignIn: () -> Unit,
) {
    val errorText = when (emailError) {
        EmailValidationError.EMPTY -> stringResource(R.string.error_email_empty)
        EmailValidationError.INVALID -> stringResource(R.string.error_email_invalid)
        null -> null
    }

    DsaCard(
        modifier = Modifier.testTag("forgot_password_card"),
        contentPadding = 20.dp,
    ) {
        if (!confirmationMessage.isNullOrBlank()) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("forgot_password_confirmation_banner"),
            ) {
                Text(
                    text = confirmationMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        Text(
            text = stringResource(R.string.label_email),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = email,
            onValueChange = onEmailChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_password_email_input"),
            placeholder = { Text(stringResource(R.string.placeholder_email)) },
            leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(20.dp)) },
            singleLine = true,
            isError = errorText != null,
            supportingText = {
                Text(
                    text = errorText ?: stringResource(R.string.helper_forgot_password_email),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )

        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("forgot_password_error"),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onSubmit,
            enabled = !isSending,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("send_reset_link_button"),
            shape = MaterialTheme.shapes.medium,
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
            ),
        ) {
            if (isSending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_sending_reset_link),
                    style = MaterialTheme.typography.labelLarge,
                )
            } else {
                Text(
                    text = stringResource(R.string.btn_send_reset_link),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        TextButton(
            onClick = onBackToSignIn,
            enabled = !isSending,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("back_to_sign_in_button"),
        ) {
            Text(
                text = stringResource(R.string.action_back_to_sign_in),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun PasswordRecoveryCard(
    newPassword: String,
    confirmPassword: String,
    passwordError: PasswordValidationError?,
    confirmMismatch: Boolean,
    errorMessage: String?,
    isUpdating: Boolean,
    onNewPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    var showPasswords by remember { mutableStateOf(false) }
    val newPasswordErrorText = when (passwordError) {
        PasswordValidationError.EMPTY -> stringResource(R.string.error_password_empty)
        PasswordValidationError.TOO_SHORT -> stringResource(R.string.error_cloud_password_short)
        PasswordValidationError.TOO_LONG -> stringResource(R.string.error_password_long)
        PasswordValidationError.HAS_EDGE_WHITESPACE -> stringResource(R.string.error_password_edge_whitespace)
        null -> null
    }
    val confirmErrorText = if (confirmMismatch) stringResource(R.string.error_password_mismatch) else null

    DsaCard(
        modifier = Modifier.testTag("password_recovery_card"),
        contentPadding = 20.dp,
    ) {
        Text(
            text = stringResource(R.string.label_new_password),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = newPassword,
            onValueChange = onNewPasswordChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_new_password_input"),
            placeholder = { Text(stringResource(R.string.placeholder_password)) },
            leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                IconButton(onClick = { showPasswords = !showPasswords }) {
                    Icon(
                        imageVector = if (showPasswords) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(
                            if (showPasswords) R.string.cd_hide_password else R.string.cd_show_password,
                        ),
                    )
                }
            },
            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            isError = newPasswordErrorText != null,
            supportingText = {
                Text(
                    text = newPasswordErrorText ?: stringResource(R.string.helper_password_cloud_register),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.label_confirm_password),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = onConfirmPasswordChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_confirm_password_input"),
            placeholder = { Text(stringResource(R.string.placeholder_password)) },
            leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(20.dp)) },
            visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            isError = confirmErrorText != null,
            supportingText = {
                if (confirmErrorText != null) {
                    Text(text = confirmErrorText, style = MaterialTheme.typography.bodySmall)
                }
            },
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )

        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("recovery_error"),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onSubmit,
            enabled = !isUpdating,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("recovery_update_password_button"),
            shape = MaterialTheme.shapes.medium,
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
            ),
        ) {
            if (isUpdating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_updating_password),
                    style = MaterialTheme.typography.labelLarge,
                )
            } else {
                Text(
                    text = stringResource(R.string.btn_update_password),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        TextButton(
            onClick = onCancel,
            enabled = !isUpdating,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("recovery_cancel_button"),
        ) {
            Text(
                text = stringResource(R.string.action_cancel),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun NameInputField(
    value: String,
    error: NameValidationError?,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit,
) {
    val errorText = when (error) {
        NameValidationError.EMPTY -> stringResource(R.string.error_name_empty)
        NameValidationError.TOO_SHORT -> stringResource(R.string.error_name_short)
        NameValidationError.TOO_LONG -> stringResource(R.string.error_name_long)
        null -> null
    }

    Text(
        text = stringResource(R.string.label_name),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("name_input"),
        placeholder = { Text(stringResource(R.string.placeholder_name)) },
        leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        isError = errorText != null,
        supportingText = {
            Text(text = errorText ?: stringResource(R.string.helper_name), style = MaterialTheme.typography.bodySmall)
        },
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
private fun UsernameInputField(
    value: String,
    error: UsernameValidationError?,
    helperText: String,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit,
) {
    val errorText = when (error) {
        UsernameValidationError.EMPTY -> stringResource(R.string.error_username_empty)
        UsernameValidationError.TOO_SHORT -> stringResource(R.string.error_username_short)
        UsernameValidationError.TOO_LONG -> stringResource(R.string.error_username_long)
        UsernameValidationError.INVALID_CHARACTERS -> stringResource(R.string.error_username_invalid_chars)
        null -> null
    }

    Text(
        text = stringResource(R.string.label_username),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("username_input"),
        placeholder = { Text(stringResource(R.string.placeholder_username)) },
        leadingIcon = { Icon(Icons.Outlined.AlternateEmail, contentDescription = null, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        isError = errorText != null,
        supportingText = {
            Text(text = errorText ?: helperText, style = MaterialTheme.typography.bodySmall)
        },
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
private fun EmailInputField(
    value: String,
    error: EmailValidationError?,
    isRegisterMode: Boolean,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit,
) {
    val errorText = when (error) {
        EmailValidationError.EMPTY -> stringResource(R.string.error_email_empty)
        EmailValidationError.INVALID -> stringResource(R.string.error_email_invalid)
        null -> null
    }

    Text(
        text = stringResource(R.string.label_email),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("email_input"),
        placeholder = { Text(stringResource(R.string.placeholder_email)) },
        leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        isError = errorText != null,
        supportingText = {
            Text(
                text = errorText ?: stringResource(
                    if (isRegisterMode) R.string.helper_email_register else R.string.helper_email_login,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
private fun PasswordInputField(
    value: String,
    error: PasswordValidationError?,
    isCloudMode: Boolean,
    isRegisterMode: Boolean,
    isPasswordVisible: Boolean,
    onToggleVisibility: () -> Unit,
    onValueChange: (String) -> Unit,
    imeAction: ImeAction,
    onAction: () -> Unit,
) {
    val errorText = when (error) {
        PasswordValidationError.EMPTY -> stringResource(R.string.error_password_empty)
        PasswordValidationError.TOO_SHORT -> stringResource(
            if (isCloudMode) R.string.error_cloud_password_short else R.string.error_password_short,
        )
        PasswordValidationError.TOO_LONG -> stringResource(R.string.error_password_long)
        PasswordValidationError.HAS_EDGE_WHITESPACE -> stringResource(R.string.error_password_edge_whitespace)
        null -> null
    }
    val helperRes = when {
        isCloudMode && isRegisterMode -> R.string.helper_password_cloud_register
        isCloudMode -> R.string.helper_password_cloud_login
        else -> R.string.helper_password_login
    }

    Text(
        text = stringResource(R.string.label_password),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("password_input"),
        placeholder = { Text(stringResource(R.string.placeholder_password)) },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(20.dp)) },
        trailingIcon = {
            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier.testTag("toggle_login_password_visibility"),
            ) {
                Icon(
                    imageVector = if (isPasswordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(
                        if (isPasswordVisible) R.string.cd_hide_password else R.string.cd_show_password,
                    ),
                )
            }
        },
        visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true,
        isError = errorText != null,
        supportingText = {
            Text(text = errorText ?: stringResource(helperRes), style = MaterialTheme.typography.bodySmall)
        },
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(
            onNext = { onAction() },
            onDone = { onAction() },
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
private fun DobSelectorField(
    displayValue: String,
    error: DobValidationError?,
    helperText: String,
    onOpenPicker: () -> Unit,
) {
    val dobErrorText = when (error) {
        DobValidationError.EMPTY -> stringResource(R.string.error_dob_empty)
        DobValidationError.INVALID -> stringResource(R.string.error_dob_invalid)
        DobValidationError.IN_FUTURE -> stringResource(R.string.error_dob_future)
        null -> null
    }

    Text(
        text = stringResource(R.string.label_dob),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = displayValue,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dob_input"),
            placeholder = { Text(stringResource(R.string.placeholder_dob)) },
            leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                IconButton(
                    onClick = onOpenPicker,
                    modifier = Modifier.testTag("dob_picker_icon_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = stringResource(R.string.cd_pick_date),
                    )
                }
            },
            singleLine = true,
            isError = dobErrorText != null,
            supportingText = {
                Text(text = dobErrorText ?: helperText, style = MaterialTheme.typography.bodySmall)
            },
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(bottom = 24.dp)
                .clickable(
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenPicker,
                )
                .testTag("dob_field_trigger"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DobDatePickerDialog(
    initialSelectedMillis: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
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
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialSelectedMillis,
        yearRange = 1920..currentYear,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayEndUtcMillis
            override fun isSelectableYear(year: Int): Boolean = year in 1920..currentYear
        },
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { datePickerState.selectedDateMillis?.let(onConfirm) },
                enabled = datePickerState.selectedDateMillis != null,
                modifier = Modifier.testTag("dob_confirm_button"),
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dob_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    ) {
        DatePicker(
            state = datePickerState,
            title = {
                Text(
                    text = stringResource(R.string.date_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp),
                )
            },
        )
    }
}

@Composable
private fun AuthModeTab(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}
