package com.example.dsatracker.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.DateFormatting
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    REGISTER,
    LOGIN,
}

enum class AuthBackendMode {
    CLOUD,
    LOCAL,
}

enum class AccountSubmissionError {
    DUPLICATE_ACCOUNT,
    DUPLICATE_EMAIL,
    EMAIL_NOT_AUTHORIZED,
    ACCESS_REVOKED,
    INVALID_CREDENTIALS,
    EMAIL_VERIFICATION_REQUIRED,
    NETWORK_ERROR,
    SUPABASE_NOT_CONFIGURED,
    STORAGE_FAILURE,
}

data class AccountCreationUiState(
    val backendMode: AuthBackendMode = AuthBackendMode.CLOUD,
    val isCloudConfigured: Boolean = false,
    val mode: AuthMode = AuthMode.REGISTER,
    val hasExistingLocalProfiles: Boolean = false,
    val name: String = "",
    val username: String = "",
    val email: String = "",
    val password: String = "",
    val selectedDobMillis: Long? = null,
    val selectedDobIso: String = "",
    val selectedDobDisplay: String = "",
    val nameError: NameValidationError? = null,
    val usernameError: UsernameValidationError? = null,
    val emailError: EmailValidationError? = null,
    val passwordError: PasswordValidationError? = null,
    val dobError: DobValidationError? = null,
    val isSubmitting: Boolean = false,
    val submissionError: AccountSubmissionError? = null,
    val submissionErrorDetail: String? = null,
    val infoMessage: String? = null,
    val isAuthenticated: Boolean = false,
)

class AccountCreationViewModel(
    private val userRepository: UserRepository,
    private val currentTimeProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AccountCreationUiState(
            backendMode = AuthBackendMode.CLOUD,
            isCloudConfigured = userRepository.isCloudConfigured,
        ),
    )
    val uiState: StateFlow<AccountCreationUiState> = _uiState.asStateFlow()

    init {
        detectExistingLocalProfiles()
        observeDeepLinkAuthentication()
        observeAccessRevokedNotice()
    }

    private fun observeAccessRevokedNotice() {
        viewModelScope.launch {
            userRepository.accessRevokedNotice.collect { notice ->
                if (!notice.isNullOrBlank()) {
                    _uiState.update { state ->
                        state.copy(
                            mode = AuthMode.LOGIN,
                            password = "",
                            isSubmitting = false,
                            submissionError = AccountSubmissionError.ACCESS_REVOKED,
                            submissionErrorDetail = notice,
                            infoMessage = null,
                            isAuthenticated = false,
                        )
                    }
                }
            }
        }
    }

    private fun observeDeepLinkAuthentication() {
        viewModelScope.launch {
            userRepository.observeActiveUser().collect { activeUser ->
                if (activeUser != null && activeUser.isCloudLinked && !_uiState.value.isAuthenticated) {
                    _uiState.update { state ->
                        state.copy(
                            password = "",
                            isSubmitting = false,
                            submissionError = null,
                            submissionErrorDetail = null,
                            infoMessage = null,
                            isAuthenticated = true,
                        )
                    }
                }
            }
        }
    }

    private fun detectExistingLocalProfiles() {
        viewModelScope.launch {
            val hasProfiles = runCatching { userRepository.hasAnyLocalUsers() }.getOrDefault(false)
            _uiState.update { state ->
                state.copy(
                    hasExistingLocalProfiles = hasProfiles,
                    mode = if (hasProfiles) AuthMode.LOGIN else AuthMode.REGISTER,
                )
            }
        }
    }

    private fun clearPersistedRevokedNoticeIfNeeded() {
        if (_uiState.value.submissionError == AccountSubmissionError.ACCESS_REVOKED) {
            viewModelScope.launch {
                runCatching { userRepository.clearAccessRevokedNotice() }
            }
        }
    }

    fun onBackendModeChanged(newBackendMode: AuthBackendMode) {
        // Offline local-only accounts are disabled so every account is verified against the Supabase allowlist.
        if (newBackendMode != AuthBackendMode.CLOUD) return
        if (_uiState.value.isSubmitting || _uiState.value.backendMode == newBackendMode) return
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                backendMode = AuthBackendMode.CLOUD,
                password = "",
                nameError = null,
                usernameError = null,
                emailError = null,
                passwordError = null,
                dobError = null,
                submissionError = null,
                submissionErrorDetail = null,
                infoMessage = null,
            )
        }
    }

    fun onModeChanged(newMode: AuthMode) {
        if (_uiState.value.isSubmitting || _uiState.value.mode == newMode) return
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                mode = newMode,
                password = "",
                nameError = null,
                usernameError = null,
                emailError = null,
                passwordError = null,
                dobError = null,
                submissionError = null,
                submissionErrorDetail = null,
                infoMessage = null,
            )
        }
    }

    fun onNameChanged(value: String) {
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                name = value,
                nameError = null,
                submissionError = null,
                submissionErrorDetail = null,
            )
        }
    }

    fun onUsernameChanged(value: String) {
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                username = value,
                usernameError = null,
                submissionError = null,
                submissionErrorDetail = null,
            )
        }
    }

    fun onEmailChanged(value: String) {
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                email = value,
                emailError = null,
                submissionError = null,
                submissionErrorDetail = null,
                infoMessage = null,
            )
        }
    }

    fun onPasswordChanged(value: String) {
        clearPersistedRevokedNoticeIfNeeded()
        _uiState.update { state ->
            state.copy(
                password = value,
                passwordError = null,
                submissionError = null,
                submissionErrorDetail = null,
            )
        }
    }

    fun onDateOfBirthSelected(utcMillis: Long) {
        clearPersistedRevokedNoticeIfNeeded()
        val nowMillis = currentTimeProvider()
        val dobError = AccountValidator.validateDateOfBirthMillis(
            utcMillis = utcMillis,
            nowUtcMillis = nowMillis,
        )
        val isoDate = DateFormatting.utcMillisToIsoDate(utcMillis)
        val displayDate = DateFormatting.formatIsoDateForDisplay(isoDate)

        _uiState.update { state ->
            state.copy(
                selectedDobMillis = utcMillis,
                selectedDobIso = isoDate,
                selectedDobDisplay = displayDate,
                dobError = dobError,
                submissionError = null,
                submissionErrorDetail = null,
            )
        }
    }

    fun submitAccount() {
        val current = _uiState.value
        if (current.isSubmitting || current.isAuthenticated) return
        clearPersistedRevokedNoticeIfNeeded()
        submitCloudAccount(current)
    }

    private fun submitCloudAccount(current: AccountCreationUiState) {
        val normalizedUsername = AccountValidator.normalizeUsername(current.username)
        val normalizedEmail = AccountValidator.normalizeEmail(current.email)

        val usernameError = if (current.mode == AuthMode.REGISTER) {
            AccountValidator.validateUsername(normalizedUsername)
        } else {
            null
        }
        val emailError = AccountValidator.validateEmail(normalizedEmail)
        val passwordError = if (current.mode == AuthMode.REGISTER) {
            AccountValidator.validateCloudPassword(current.password)
        } else {
            if (current.password.isEmpty()) PasswordValidationError.EMPTY else null
        }
        val dobError = if (current.mode == AuthMode.REGISTER) {
            if (current.selectedDobMillis == null) {
                DobValidationError.EMPTY
            } else {
                AccountValidator.validateDateOfBirthIso(
                    isoDate = current.selectedDobIso,
                    nowUtcMillis = currentTimeProvider(),
                )
            }
        } else {
            null
        }

        if (usernameError != null || emailError != null || passwordError != null || dobError != null) {
            _uiState.update {
                it.copy(
                    usernameError = usernameError,
                    emailError = emailError,
                    passwordError = passwordError,
                    dobError = dobError,
                    submissionError = null,
                    submissionErrorDetail = null,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    submissionError = null,
                    submissionErrorDetail = null,
                    infoMessage = null,
                )
            }

            when (current.mode) {
                AuthMode.REGISTER -> {
                    val result = userRepository.registerCloudUser(
                        name = AccountValidator.normalizeName(current.name).ifBlank { normalizedUsername },
                        username = normalizedUsername,
                        email = normalizedEmail,
                        password = current.password,
                        dateOfBirthIso = current.selectedDobIso,
                    )
                    result.fold(
                        onSuccess = { outcome ->
                            when (outcome) {
                                is CloudAuthOutcome.Authenticated -> {
                                    _uiState.update {
                                        it.copy(
                                            username = normalizedUsername,
                                            email = normalizedEmail,
                                            password = "",
                                            isSubmitting = false,
                                            submissionError = null,
                                            submissionErrorDetail = null,
                                            infoMessage = null,
                                            isAuthenticated = true,
                                        )
                                    }
                                }

                                is CloudAuthOutcome.EmailVerificationRequired -> {
                                    _uiState.update {
                                        it.copy(
                                            mode = AuthMode.LOGIN,
                                            email = outcome.email,
                                            password = "",
                                            isSubmitting = false,
                                            submissionError = null,
                                            submissionErrorDetail = null,
                                            infoMessage = outcome.message,
                                            isAuthenticated = false,
                                        )
                                    }
                                }
                            }
                        },
                        onFailure = { error ->
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    submissionError = mapAccountException(error),
                                    submissionErrorDetail = extractSafeErrorDetail(error),
                                )
                            }
                        },
                    )
                }

                AuthMode.LOGIN -> {
                    val result = userRepository.loginCloudUser(
                        email = normalizedEmail,
                        password = current.password,
                    )
                    result.fold(
                        onSuccess = {
                            _uiState.update {
                                it.copy(
                                    email = normalizedEmail,
                                    password = "",
                                    isSubmitting = false,
                                    submissionError = null,
                                    submissionErrorDetail = null,
                                    infoMessage = null,
                                    isAuthenticated = true,
                                )
                            }
                        },
                        onFailure = { error ->
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    submissionError = mapAccountException(error),
                                    submissionErrorDetail = extractSafeErrorDetail(error),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private fun submitLocalAccount(current: AccountCreationUiState) {
        val normalizedName = AccountValidator.normalizeName(current.name)
        val normalizedUsername = AccountValidator.normalizeUsername(current.username)

        val nameError = if (current.mode == AuthMode.REGISTER) {
            AccountValidator.validateName(normalizedName)
        } else {
            null
        }
        val usernameError = AccountValidator.validateUsername(normalizedUsername)
        val dobError = if (current.mode == AuthMode.REGISTER) {
            if (current.selectedDobMillis == null) {
                DobValidationError.EMPTY
            } else {
                AccountValidator.validateDateOfBirthIso(
                    isoDate = current.selectedDobIso,
                    nowUtcMillis = currentTimeProvider(),
                )
            }
        } else {
            null
        }
        val passwordError = if (current.mode == AuthMode.LOGIN) {
            if (current.password.isEmpty()) PasswordValidationError.EMPTY else null
        } else {
            null
        }

        if (nameError != null || usernameError != null || dobError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    nameError = nameError,
                    usernameError = usernameError,
                    dobError = dobError,
                    passwordError = passwordError,
                    submissionError = null,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSubmitting = true, submissionError = null, submissionErrorDetail = null)
            }

            val result = when (current.mode) {
                AuthMode.REGISTER -> userRepository.createLocalUser(
                    name = normalizedName,
                    username = normalizedUsername,
                    dateOfBirthIso = current.selectedDobIso,
                )

                AuthMode.LOGIN -> userRepository.loginLocalUser(
                    username = normalizedUsername,
                    password = current.password,
                )
            }

            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            name = normalizedName,
                            username = normalizedUsername,
                            password = "",
                            isSubmitting = false,
                            submissionError = null,
                            submissionErrorDetail = null,
                            isAuthenticated = true,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            submissionError = mapAccountException(error),
                            submissionErrorDetail = extractSafeErrorDetail(error),
                        )
                    }
                },
            )
        }
    }

    private fun mapAccountException(error: Throwable): AccountSubmissionError {
        return when (error) {
            is AccountException.DuplicateAccount -> AccountSubmissionError.DUPLICATE_ACCOUNT
            is AccountException.DuplicateEmail -> AccountSubmissionError.DUPLICATE_EMAIL
            is AccountException.EmailNotAuthorized -> AccountSubmissionError.EMAIL_NOT_AUTHORIZED
            is AccountException.AccessRevoked -> AccountSubmissionError.ACCESS_REVOKED
            is AccountException.InvalidCredentials -> AccountSubmissionError.INVALID_CREDENTIALS
            is AccountException.EmailVerificationRequired -> AccountSubmissionError.EMAIL_VERIFICATION_REQUIRED
            is AccountException.NetworkError -> AccountSubmissionError.NETWORK_ERROR
            is AccountException.SupabaseNotConfigured -> AccountSubmissionError.SUPABASE_NOT_CONFIGURED
            else -> AccountSubmissionError.STORAGE_FAILURE
        }
    }

    private fun extractSafeErrorDetail(error: Throwable): String? {
        return when (error) {
            is AccountException.EmailNotAuthorized,
            is AccountException.AccessRevoked,
            is AccountException.StorageFailure,
            is AccountException.InvalidInput,
            is AccountException.UnauthenticatedCloudSession,
            is AccountException.UserNotFound,
            is AccountException.NetworkError -> error.message?.trim()?.takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    companion object {
        fun factory(userRepository: UserRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AccountCreationViewModel(userRepository) as T
                }
            }
    }
}
