package com.example.dsatracker.data.repository

import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.remote.CloudSignUpResult
import com.example.dsatracker.data.remote.CloudUserRecord
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.EmailValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import kotlinx.coroutines.flow.first

/**
 * Coordinates Supabase Auth + PostgreSQL profile operations with local Room user caching.
 * Keeps cloud passwords strictly out of Room, DataStore, and logs.
 */
internal class CloudAccountCoordinator(
    private val userDao: UserDao,
    private val preferencesDataStore: AppPreferencesDataStore,
    private val userProgressDao: UserProgressDao?,
    private val supabaseAuthGateway: SupabaseAuthGateway?,
    private val currentTimeProvider: () -> Long,
) {
    val isConfigured: Boolean
        get() = supabaseAuthGateway?.isConfigured == true

    suspend fun registerCloudUser(
        name: String,
        username: String,
        email: String,
        password: String,
        dateOfBirthIso: String,
    ): Result<CloudAuthOutcome> {
        val gateway = supabaseAuthGateway
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return Result.failure(AccountException.SupabaseNotConfigured())
        }

        val normalizedUsername = AccountValidator.normalizeUsername(username)
        val normalizedName = AccountValidator.normalizeName(name).ifBlank { normalizedUsername }
        val normalizedEmail = AccountValidator.normalizeEmail(email)
        val trimmedDob = dateOfBirthIso.trim()

        validateNameOrNull(normalizedName)?.let { return Result.failure(it) }
        validateUsernameOrNull(normalizedUsername)?.let { return Result.failure(it) }
        validateEmailOrNull(normalizedEmail)?.let { return Result.failure(it) }
        validateCloudPasswordOrNull(password)?.let { return Result.failure(it) }
        validateDobOrNull(trimmedDob)?.let { return Result.failure(it) }

        val signUpResult = gateway.signUpWithEmail(
            email = normalizedEmail,
            password = password,
            fullName = normalizedName,
            username = normalizedUsername,
            dateOfBirthIso = trimmedDob,
        )

        val outcome = signUpResult.getOrElse { return Result.failure(it) }
        return when (outcome) {
            is CloudSignUpResult.EmailVerificationRequired -> {
                Result.success(
                    CloudAuthOutcome.EmailVerificationRequired(
                        email = outcome.email,
                        message = "Check ${outcome.email} to confirm your account, then sign in with your email and password.",
                    ),
                )
            }

            is CloudSignUpResult.Authenticated -> {
                try {
                    val localProfile = upsertLocalCachedCloudUser(outcome.user)
                    preferencesDataStore.setActiveUserId(localProfile.userId)
                    Result.success(CloudAuthOutcome.Authenticated(localProfile))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    Result.failure(
                        AccountException.StorageFailure(
                            message = "Your cloud account was created, but saving your local session failed. Please try signing in.",
                            cause = exception,
                        ),
                    )
                }
            }
        }
    }

    suspend fun loginCloudUser(
        email: String,
        password: String,
    ): Result<UserProfile> {
        val gateway = supabaseAuthGateway
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return Result.failure(AccountException.SupabaseNotConfigured())
        }

        val normalizedEmail = AccountValidator.normalizeEmail(email)
        validateEmailOrNull(normalizedEmail)?.let { return Result.failure(it) }
        if (password.isEmpty()) {
            return Result.failure(AccountException.InvalidCredentials())
        }

        val cloudUser = gateway.signInWithEmail(
            email = normalizedEmail,
            password = password,
        ).getOrElse { return Result.failure(it) }

        return try {
            val localProfile = upsertLocalCachedCloudUser(cloudUser)
            preferencesDataStore.setActiveUserId(localProfile.userId)
            Result.success(localProfile)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            Result.failure(
                AccountException.StorageFailure(
                    message = "Signed in to Supabase, but caching your local profile failed. Please try again.",
                    cause = exception,
                ),
            )
        }
    }

    suspend fun linkLocalUserToCloud(
        userId: Long,
        email: String,
        password: String,
    ): Result<CloudAuthOutcome> {
        val gateway = supabaseAuthGateway
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return Result.failure(AccountException.SupabaseNotConfigured())
        }

        val existingLocal = userDao.getUserById(userId)
            ?: return Result.failure(AccountException.UserNotFound())

        if (!existingLocal.supabaseUserId.isNullOrBlank()) {
            return Result.failure(AccountException.AlreadyLinkedToCloud())
        }

        val normalizedEmail = AccountValidator.normalizeEmail(email)
        validateEmailOrNull(normalizedEmail)?.let { return Result.failure(it) }
        validateCloudPasswordOrNull(password)?.let { return Result.failure(it) }

        val signUpResult = gateway.signUpWithEmail(
            email = normalizedEmail,
            password = password,
            fullName = existingLocal.fullName.ifBlank { existingLocal.username },
            username = existingLocal.username,
            dateOfBirthIso = existingLocal.dateOfBirth,
        )

        val outcome = signUpResult.getOrElse { return Result.failure(it) }
        return when (outcome) {
            is CloudSignUpResult.EmailVerificationRequired -> {
                Result.success(
                    CloudAuthOutcome.EmailVerificationRequired(
                        email = outcome.email,
                        message = "Verification email sent to ${outcome.email}. Verify your email and sign in to finish linking your local profile.",
                    ),
                )
            }

            is CloudSignUpResult.Authenticated -> {
                try {
                    val alreadyMapped = userDao.findUserBySupabaseUserId(outcome.user.supabaseUserId)
                    if (alreadyMapped != null && alreadyMapped.userId != existingLocal.userId) {
                        return Result.failure(AccountException.AlreadyLinkedToCloud())
                    }

                    val updatedRows = userDao.linkUserToSupabase(
                        userId = existingLocal.userId,
                        supabaseUserId = outcome.user.supabaseUserId,
                        email = outcome.user.email,
                    )
                    if (updatedRows <= 0) {
                        return Result.failure(AccountException.AlreadyLinkedToCloud())
                    }

                    val linked = userDao.getUserById(existingLocal.userId)
                        ?: existingLocal.copy(
                            supabaseUserId = outcome.user.supabaseUserId,
                            email = outcome.user.email,
                            passwordHash = "",
                            passwordSalt = "",
                        )
                    Result.success(CloudAuthOutcome.Authenticated(linked.toUserProfile()))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    Result.failure(
                        AccountException.StorageFailure(
                            message = "Your cloud account was created, but linking your local profile failed. Please sign in with your email and password.",
                            cause = exception,
                        ),
                    )
                }
            }
        }
    }

    suspend fun changeCloudPasswordWithDob(
        userId: Long,
        confirmedDateOfBirthIso: String,
        newPassword: String,
    ): Result<Unit> {
        val gateway = supabaseAuthGateway
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return Result.failure(AccountException.SupabaseNotConfigured())
        }

        val existingUser = userDao.getUserById(userId)
            ?: return Result.failure(AccountException.UserNotFound())

        if (existingUser.supabaseUserId.isNullOrBlank()) {
            return Result.failure(AccountException.UnauthenticatedCloudSession())
        }

        val trimmedDob = confirmedDateOfBirthIso.trim()
        validateDobOrNull(trimmedDob)?.let { return Result.failure(it) }
        validateCloudPasswordOrNull(newPassword)?.let { return Result.failure(it) }

        if (existingUser.dateOfBirth != trimmedDob) {
            return Result.failure(AccountException.DobVerificationFailed())
        }

        return gateway.verifyDobAndChangePassword(
            confirmedDobIso = trimmedDob,
            newPassword = newPassword,
        )
    }

    suspend fun restoreCloudSessionIfAvailable(ignoreExplicitSignOut: Boolean = false): Result<Unit> {
        val gateway = supabaseAuthGateway ?: return Result.success(Unit)
        if (!gateway.isConfigured) return Result.success(Unit)

        if (!ignoreExplicitSignOut) {
            val explicitlySignedOut = runCatching {
                preferencesDataStore.isExplicitlySignedOut.first()
            }.getOrDefault(false)
            if (explicitlySignedOut) return Result.success(Unit)
        }

        val restoreResult = runCatching { gateway.restoreCurrentSession() }
            .getOrElse { Result.failure(it) }

        val failure = restoreResult.exceptionOrNull()
        if (failure is AccountException.AccessRevoked ||
            failure is AccountException.UnauthenticatedCloudSession
        ) {
            return Result.failure(failure)
        }

        val restored = restoreResult.getOrNull() ?: return Result.success(Unit)

        val localProfile = upsertLocalCachedCloudUser(restored)
        val currentStoredId = runCatching { preferencesDataStore.activeUserId.first() }.getOrNull()
        if (currentStoredId == null || currentStoredId != localProfile.userId) {
            preferencesDataStore.setActiveUserId(localProfile.userId)
        }
        return Result.success(Unit)
    }

    suspend fun syncNameToCloudIfLinked(user: UserEntity, fullName: String): Result<Unit> {
        val cloudId = user.supabaseUserId?.takeIf { it.isNotBlank() } ?: return Result.success(Unit)
        val gateway = supabaseAuthGateway?.takeIf { it.isConfigured } ?: return Result.success(Unit)
        return gateway.updateProfileName(supabaseUserId = cloudId, fullName = fullName)
    }

    suspend fun syncUsernameToCloudIfLinked(user: UserEntity, username: String): Result<Unit> {
        val cloudId = user.supabaseUserId?.takeIf { it.isNotBlank() } ?: return Result.success(Unit)
        val gateway = supabaseAuthGateway?.takeIf { it.isConfigured } ?: return Result.success(Unit)
        return gateway.updateProfileUsername(supabaseUserId = cloudId, username = username)
    }

    suspend fun signOutCloudQuietly() {
        val gateway = supabaseAuthGateway?.takeIf { it.isConfigured } ?: return
        runCatching { gateway.signOut() }
    }

    private suspend fun upsertLocalCachedCloudUser(cloudUser: CloudUserRecord): UserProfile {
        val now = currentTimeProvider()
        val existingByCloudId = userDao.findUserBySupabaseUserId(cloudUser.supabaseUserId)
        if (existingByCloudId != null) {
            userDao.updateCloudProfileFields(
                userId = existingByCloudId.userId,
                fullName = cloudUser.fullName,
                username = cloudUser.username,
                dateOfBirth = cloudUser.dateOfBirthIso,
                email = cloudUser.email,
            )
            ensureDefaultProgress(existingByCloudId.userId, now)
            return existingByCloudId.copy(
                fullName = cloudUser.fullName,
                username = cloudUser.username,
                dateOfBirth = cloudUser.dateOfBirthIso,
                email = cloudUser.email,
            ).toUserProfile()
        }

        // If an unlinked local account matches username & DOB (e.g., completing email-verified linking),
        // preserve that local user row and all its Room progress instead of creating a duplicate row.
        val matchingUnlinkedLocal = userDao.findUserByUsernameIgnoreCaseAndDob(
            username = cloudUser.username,
            dateOfBirth = cloudUser.dateOfBirthIso,
        )?.takeIf { it.supabaseUserId.isNullOrBlank() }

        if (matchingUnlinkedLocal != null) {
            userDao.linkUserToSupabase(
                userId = matchingUnlinkedLocal.userId,
                supabaseUserId = cloudUser.supabaseUserId,
                email = cloudUser.email,
            )
            userDao.updateCloudProfileFields(
                userId = matchingUnlinkedLocal.userId,
                fullName = cloudUser.fullName,
                username = cloudUser.username,
                dateOfBirth = cloudUser.dateOfBirthIso,
                email = cloudUser.email,
            )
            ensureDefaultProgress(matchingUnlinkedLocal.userId, now)
            return matchingUnlinkedLocal.copy(
                fullName = cloudUser.fullName,
                username = cloudUser.username,
                dateOfBirth = cloudUser.dateOfBirthIso,
                supabaseUserId = cloudUser.supabaseUserId,
                email = cloudUser.email,
                passwordHash = "",
                passwordSalt = "",
            ).toUserProfile()
        }

        // Insert new local Room cache row for the cloud user — NEVER store cloud passwords locally.
        val newEntity = UserEntity(
            fullName = cloudUser.fullName.ifBlank { cloudUser.username },
            username = cloudUser.username,
            dateOfBirth = cloudUser.dateOfBirthIso,
            passwordHash = "",
            passwordSalt = "",
            createdAt = now,
            supabaseUserId = cloudUser.supabaseUserId,
            email = cloudUser.email,
        )
        val newId = userDao.insertUser(newEntity)
        ensureDefaultProgress(newId, now)
        return newEntity.copy(userId = newId).toUserProfile()
    }

    private suspend fun ensureDefaultProgress(userId: Long, now: Long) {
        runCatching {
            userProgressDao?.initializeDefaultProgressForUser(
                userId = userId,
                defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                updatedAt = now,
            )
        }
    }

    private fun validateNameOrNull(normalizedName: String): AccountException? {
        return when (AccountValidator.validateName(normalizedName)) {
            null -> null
            NameValidationError.EMPTY -> AccountException.InvalidInput("Name cannot be empty.")
            NameValidationError.TOO_SHORT -> AccountException.InvalidInput("Name is too short.")
            NameValidationError.TOO_LONG -> AccountException.InvalidInput("Name is too long.")
        }
    }

    private fun validateUsernameOrNull(normalizedUsername: String): AccountException? {
        return when (AccountValidator.validateUsername(normalizedUsername)) {
            null -> null
            UsernameValidationError.EMPTY -> AccountException.InvalidInput("Username cannot be empty.")
            UsernameValidationError.TOO_SHORT -> AccountException.InvalidInput("Username is too short.")
            UsernameValidationError.TOO_LONG -> AccountException.InvalidInput("Username is too long.")
            UsernameValidationError.INVALID_CHARACTERS ->
                AccountException.InvalidInput("Username contains unsupported characters.")
        }
    }

    private fun validateEmailOrNull(normalizedEmail: String): AccountException? {
        return when (AccountValidator.validateEmail(normalizedEmail)) {
            null -> null
            EmailValidationError.EMPTY -> AccountException.InvalidInput("Email address is required.")
            EmailValidationError.INVALID -> AccountException.InvalidInput("Enter a valid email address.")
        }
    }

    private fun validateCloudPasswordOrNull(password: String): AccountException? {
        return when (AccountValidator.validateCloudPassword(password)) {
            null -> null
            PasswordValidationError.EMPTY -> AccountException.InvalidInput("Password is required.")
            PasswordValidationError.TOO_SHORT ->
                AccountException.InvalidInput("Password must be at least ${AccountValidator.MIN_CLOUD_PASSWORD_LENGTH} characters.")
            PasswordValidationError.TOO_LONG -> AccountException.InvalidInput("Password is too long.")
            PasswordValidationError.HAS_EDGE_WHITESPACE ->
                AccountException.InvalidInput("Password cannot start or end with spaces.")
        }
    }

    private fun validateDobOrNull(trimmedDob: String): AccountException? {
        return when (
            AccountValidator.validateDateOfBirthIso(
                isoDate = trimmedDob,
                nowUtcMillis = currentTimeProvider(),
            )
        ) {
            null -> null
            DobValidationError.EMPTY -> AccountException.InvalidInput("Date of birth is required.")
            DobValidationError.INVALID -> AccountException.InvalidInput("Date of birth is invalid.")
            DobValidationError.IN_FUTURE -> AccountException.InvalidInput("Date of birth cannot be in the future.")
        }
    }
}

internal fun UserEntity.toUserProfile(): UserProfile = UserProfile(
    userId = userId,
    name = fullName.ifBlank { username },
    username = username,
    dateOfBirthIso = dateOfBirth,
    createdAtMillis = createdAt,
    email = email,
    supabaseUserId = supabaseUserId,
)
