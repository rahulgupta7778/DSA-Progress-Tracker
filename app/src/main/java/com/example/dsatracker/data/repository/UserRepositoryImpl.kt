package com.example.dsatracker.data.repository

import com.example.dsatracker.data.dao.SyncDao
import com.example.dsatracker.data.dao.UserDao
import com.example.dsatracker.data.dao.UserProgressDao
import com.example.dsatracker.data.entities.UserEntity
import com.example.dsatracker.data.entities.UserSyncStateEntity
import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import com.example.dsatracker.data.remote.SupabaseAuthGateway
import com.example.dsatracker.data.security.PasswordHasher
import com.example.dsatracker.domain.model.CloudAuthOutcome
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProfile
import com.example.dsatracker.domain.repository.UserRepository
import com.example.dsatracker.domain.validation.AccountException
import com.example.dsatracker.domain.validation.AccountValidator
import com.example.dsatracker.domain.validation.DobValidationError
import com.example.dsatracker.domain.validation.NameValidationError
import com.example.dsatracker.domain.validation.PasswordValidationError
import com.example.dsatracker.domain.validation.UsernameValidationError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class UserRepositoryImpl(
    private val userDao: UserDao,
    private val preferencesDataStore: AppPreferencesDataStore,
    private val userProgressDao: UserProgressDao? = null,
    private val syncDao: SyncDao? = null,
    private val supabaseAuthGateway: SupabaseAuthGateway? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val currentTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val onCloudSessionReady: (() -> Unit)? = null,
    private val onUserSignedOutCallback: (() -> Unit)? = null,
    private val onLocalProfileUpdated: ((Long) -> Unit)? = null,
) : UserRepository {

    private val accountMutationMutex = Mutex()
    private val _isPasswordRecoveryPending = MutableStateFlow(false)
    private val cloudCoordinator = CloudAccountCoordinator(
        userDao = userDao,
        preferencesDataStore = preferencesDataStore,
        userProgressDao = userProgressDao,
        supabaseAuthGateway = supabaseAuthGateway,
        currentTimeProvider = currentTimeProvider,
    )

    override val isCloudConfigured: Boolean
        get() = cloudCoordinator.isConfigured

    override val isPasswordRecoveryPending: Flow<Boolean> = _isPasswordRecoveryPending.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActiveUser(): Flow<UserProfile?> {
        return preferencesDataStore.activeUserId
            .flatMapLatest { activeId ->
                if (activeId != null) {
                    userDao.observeUserById(activeId).map { it?.toDomain() }
                } else {
                    flowOf(null)
                }
            }
            .catch { emit(null) }
    }

    override suspend fun getActiveUserOnce(): UserProfile? = withContext(ioDispatcher) {
        runCatching {
            val storedId = preferencesDataStore.activeUserId.first()
            if (storedId != null) {
                val found = userDao.getUserById(storedId)
                if (found != null) {
                    return@runCatching found.toDomain()
                }
            }
            // Do not auto-restore if the user explicitly signed out to switch or log back in
            val explicitlySignedOut = preferencesDataStore.isExplicitlySignedOut.first()
            if (explicitlySignedOut) {
                return@runCatching null
            }
            // Fallback recovery if Room holds an existing profile but DataStore was cleared
            val latest = userDao.getLatestUser()
            if (latest != null) {
                preferencesDataStore.setActiveUserId(latest.userId)
                return@runCatching latest.toDomain()
            }
            null
        }.getOrNull()
    }

    override suspend fun hasAnyLocalUsers(): Boolean = withContext(ioDispatcher) {
        runCatching { userDao.getUserCount() > 0 }.getOrDefault(false)
    }

    override suspend fun hasAnyUnlinkedLocalUsers(): Boolean = withContext(ioDispatcher) {
        runCatching { userDao.getUnlinkedLocalUserCount() > 0 }.getOrDefault(false)
    }

    override val accessRevokedNotice: Flow<String?>
        get() = preferencesDataStore.accessRevokedNotice

    override suspend fun clearAccessRevokedNotice() = withContext(ioDispatcher) {
        preferencesDataStore.setAccessRevokedNotice(null)
    }

    override suspend fun restoreCloudSessionIfAvailable() = withContext(ioDispatcher) {
        var revokedReason: String? = null
        var revokedUserId: Long? = null
        accountMutationMutex.withLock {
            val result = runCatching {
                cloudCoordinator.restoreCloudSessionIfAvailable(ignoreExplicitSignOut = false)
            }.getOrNull()
            val err = result?.exceptionOrNull()
            when (err) {
                is AccountException.AccessRevoked -> {
                    revokedReason = err.message
                    val storedId = runCatching { preferencesDataStore.activeUserId.first() }.getOrNull()
                    val localUser = storedId?.let { userDao.getUserById(it) } ?: userDao.getLatestUser()
                    revokedUserId = localUser?.userId
                }

                is AccountException.UnauthenticatedCloudSession -> {
                    val storedId = runCatching { preferencesDataStore.activeUserId.first() }.getOrNull()
                    val localUser = storedId?.let { userDao.getUserById(it) }
                    if (localUser != null && !localUser.supabaseUserId.isNullOrBlank()) {
                        val reason = err.message?.takeIf { it.isNotBlank() }
                            ?: "Your cloud session expired. Sign in again to synchronize."
                        runCatching {
                            val existing = syncDao?.getSyncStateForUser(localUser.userId)
                                ?: UserSyncStateEntity(userId = localUser.userId)
                            syncDao?.upsertSyncState(
                                existing.copy(
                                    lastSyncError = reason,
                                    authExpired = true,
                                ),
                            )
                        }
                    }
                }

                else -> Unit
            }
        }
        val reason = revokedReason
        if (reason != null) {
            val uid = revokedUserId
            if (uid != null) {
                revokeAndPurgeLocalUser(userId = uid, reason = reason)
            } else {
                onUserSignedOutCallback?.invoke()
                accountMutationMutex.withLock {
                    cloudCoordinator.signOutCloudQuietly()
                    preferencesDataStore.clearPendingProfileSync()
                    preferencesDataStore.clearActiveUserSession()
                    preferencesDataStore.setAccessRevokedNotice(reason)
                }
            }
        }
        Unit
    }

    override suspend fun onCloudAuthCallbackReceived(isPasswordRecovery: Boolean) = withContext(ioDispatcher) {
        if (isPasswordRecovery) {
            _isPasswordRecoveryPending.value = true
        }
        accountMutationMutex.withLock {
            runCatching { cloudCoordinator.restoreCloudSessionIfAvailable(ignoreExplicitSignOut = true) }
        }
        if (!isPasswordRecovery) {
            val activeUser = runCatching { getActiveUserOnce() }.getOrNull()
            if (activeUser?.isCloudLinked == true) {
                onCloudSessionReady?.invoke()
            }
        }
        Unit
    }

    override suspend fun requestPasswordReset(email: String): Result<Unit> = withContext(ioDispatcher) {
        val gateway = supabaseAuthGateway
            ?: return@withContext Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return@withContext Result.failure(AccountException.SupabaseNotConfigured())
        }
        val normalized = AccountValidator.normalizeEmail(email)
        if (AccountValidator.validateEmail(normalized) != null) {
            return@withContext Result.failure(AccountException.InvalidInput("Please enter a valid email address."))
        }
        gateway.sendPasswordResetEmail(normalized)
    }

    override suspend fun completePasswordRecovery(newPassword: String): Result<Unit> = withContext(ioDispatcher) {
        val gateway = supabaseAuthGateway
            ?: return@withContext Result.failure(AccountException.SupabaseNotConfigured())
        if (!gateway.isConfigured) {
            return@withContext Result.failure(AccountException.SupabaseNotConfigured())
        }
        val passwordError = AccountValidator.validateCloudPassword(newPassword)
        if (passwordError != null) {
            return@withContext Result.failure(
                AccountException.InvalidInput(
                    when (passwordError) {
                        PasswordValidationError.EMPTY -> "New password is required."
                        PasswordValidationError.TOO_SHORT -> "Password must be at least 6 characters."
                        PasswordValidationError.TOO_LONG -> "Password must be 64 characters or fewer."
                        PasswordValidationError.HAS_EDGE_WHITESPACE -> "Password cannot start or end with spaces."
                    },
                ),
            )
        }
        val result = accountMutationMutex.withLock {
            val updated = gateway.completePasswordRecovery(newPassword)
            if (updated.isSuccess) {
                _isPasswordRecoveryPending.value = false
                runCatching { cloudCoordinator.restoreCloudSessionIfAvailable(ignoreExplicitSignOut = true) }
            }
            updated
        }
        if (result.isSuccess) {
            val activeUser = runCatching { getActiveUserOnce() }.getOrNull()
            if (activeUser?.isCloudLinked == true) {
                onCloudSessionReady?.invoke()
            }
        }
        result
    }

    override suspend fun cancelPasswordRecovery() {
        _isPasswordRecoveryPending.value = false
    }

    override suspend fun registerCloudUser(
        name: String,
        username: String,
        email: String,
        password: String,
        dateOfBirthIso: String,
    ): Result<CloudAuthOutcome> = withContext(ioDispatcher) {
        val result = accountMutationMutex.withLock {
            cloudCoordinator.registerCloudUser(
                name = name,
                username = username,
                email = email,
                password = password,
                dateOfBirthIso = dateOfBirthIso,
            )
        }
        if (result.getOrNull() is CloudAuthOutcome.Authenticated) {
            onCloudSessionReady?.invoke()
        }
        result
    }

    override suspend fun loginCloudUser(
        email: String,
        password: String,
    ): Result<UserProfile> = withContext(ioDispatcher) {
        val result = accountMutationMutex.withLock {
            cloudCoordinator.loginCloudUser(
                email = email,
                password = password,
            )
        }
        if (result.isSuccess) {
            onCloudSessionReady?.invoke()
        }
        result
    }

    override suspend fun linkLocalUserToCloud(
        userId: Long,
        email: String,
        password: String,
    ): Result<CloudAuthOutcome> = withContext(ioDispatcher) {
        val result = accountMutationMutex.withLock {
            cloudCoordinator.linkLocalUserToCloud(
                userId = userId,
                email = email,
                password = password,
            )
        }
        if (result.getOrNull() is CloudAuthOutcome.Authenticated) {
            onCloudSessionReady?.invoke()
        }
        result
    }

    override suspend fun changeCloudPasswordWithDob(
        userId: Long,
        confirmedDateOfBirthIso: String,
        newPassword: String,
    ): Result<Unit> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            cloudCoordinator.changeCloudPasswordWithDob(
                userId = userId,
                confirmedDateOfBirthIso = confirmedDateOfBirthIso,
                newPassword = newPassword,
            )
        }
    }

    override suspend fun createLocalUser(
        name: String,
        username: String,
        dateOfBirthIso: String,
    ): Result<UserProfile> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            try {
                val normalizedName = AccountValidator.normalizeName(name)
                val normalizedUsername = AccountValidator.normalizeUsername(username)
                val trimmedDob = dateOfBirthIso.trim()

                val nameError = AccountValidator.validateName(normalizedName)
                if (nameError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (nameError) {
                                NameValidationError.EMPTY -> "Name cannot be empty."
                                NameValidationError.TOO_SHORT -> "Name is too short."
                                NameValidationError.TOO_LONG -> "Name is too long."
                            },
                        ),
                    )
                }

                val usernameError = AccountValidator.validateUsername(normalizedUsername)
                if (usernameError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (usernameError) {
                                UsernameValidationError.EMPTY -> "Username cannot be empty."
                                UsernameValidationError.TOO_SHORT -> "Username is too short."
                                UsernameValidationError.TOO_LONG -> "Username is too long."
                                UsernameValidationError.INVALID_CHARACTERS ->
                                    "Username contains unsupported characters."
                            },
                        ),
                    )
                }

                val dobError = AccountValidator.validateDateOfBirthIso(
                    isoDate = trimmedDob,
                    nowUtcMillis = currentTimeProvider(),
                )
                if (dobError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (dobError) {
                                DobValidationError.EMPTY -> "Date of birth is required."
                                DobValidationError.INVALID -> "Date of birth is invalid."
                                DobValidationError.IN_FUTURE -> "Date of birth cannot be in the future."
                            },
                        ),
                    )
                }

                // Prevent accidental duplicate account creation by unique login username
                val duplicateByUsername = userDao.findUserByUsernameIgnoreCase(normalizedUsername)
                if (duplicateByUsername != null) {
                    return@withLock Result.failure(AccountException.DuplicateAccount())
                }

                // Initialize default password from Date of Birth (DDMMYYYY) and store only salted PBKDF2 hash
                val defaultPassword = PasswordHasher.defaultPasswordFromDobIso(trimmedDob)
                val hashed = PasswordHasher.hashPassword(defaultPassword)

                val now = currentTimeProvider()
                val entity = UserEntity(
                    fullName = normalizedName,
                    username = normalizedUsername,
                    dateOfBirth = trimmedDob,
                    passwordHash = hashed.hashHex,
                    passwordSalt = hashed.saltHex,
                    createdAt = now,
                )
                val newId = userDao.insertUser(entity)
                runCatching {
                    userProgressDao?.initializeDefaultProgressForUser(
                        userId = newId,
                        defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                        defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                        updatedAt = now,
                    )
                }
                preferencesDataStore.setActiveUserId(newId)
                Result.success(entity.copy(userId = newId).toDomain())
            } catch (exception: AccountException) {
                Result.failure(exception)
            } catch (exception: Exception) {
                Result.failure(
                    AccountException.StorageFailure(
                        message = exception.message ?: "Failed to create local user profile.",
                        cause = exception,
                    ),
                )
            }
        }
    }

    override suspend fun loginLocalUser(
        username: String,
        password: String,
    ): Result<UserProfile> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            try {
                val normalizedUsername = AccountValidator.normalizeUsername(username)
                if (AccountValidator.validateUsername(normalizedUsername) != null || password.isEmpty()) {
                    return@withLock Result.failure(AccountException.InvalidCredentials())
                }

                val matchedUser = userDao.findUserByUsernameIgnoreCase(normalizedUsername)
                    ?: return@withLock Result.failure(AccountException.InvalidCredentials())

                if (!matchedUser.supabaseUserId.isNullOrBlank()) {
                    return@withLock Result.failure(
                        AccountException.UnauthenticatedCloudSession(
                            "This account is linked to Supabase. Please sign in with your email and password.",
                        ),
                    )
                }

                val isPasswordValid = verifyAndUpgradeIfLegacy(
                    user = matchedUser,
                    candidatePassword = password,
                )
                if (!isPasswordValid) {
                    return@withLock Result.failure(AccountException.InvalidCredentials())
                }

                runCatching {
                    userProgressDao?.initializeDefaultProgressForUser(
                        userId = matchedUser.userId,
                        defaultStatus = ProblemStatus.NOT_ATTEMPTED.storageValue,
                        defaultRevisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                        updatedAt = currentTimeProvider(),
                    )
                }
                preferencesDataStore.setActiveUserId(matchedUser.userId)
                Result.success(matchedUser.toDomain())
            } catch (exception: AccountException) {
                Result.failure(exception)
            } catch (exception: Exception) {
                Result.failure(
                    AccountException.StorageFailure(
                        message = exception.message ?: "Failed to sign in locally.",
                        cause = exception,
                    ),
                )
            }
        }
    }

    override suspend fun signOutLocalUser() = withContext(ioDispatcher) {
        onUserSignedOutCallback?.invoke()
        accountMutationMutex.withLock {
            cloudCoordinator.signOutCloudQuietly()
            preferencesDataStore.clearPendingProfileSync()
            preferencesDataStore.clearActiveUserSession()
        }
    }

    override suspend fun revokeAndPurgeLocalUser(
        userId: Long,
        reason: String,
    ) = withContext(ioDispatcher) {
        onUserSignedOutCallback?.invoke()
        accountMutationMutex.withLock {
            cloudCoordinator.signOutCloudQuietly()
            runCatching { userProgressDao?.deleteAllProgressForUser(userId) }
            runCatching { syncDao?.deleteAllQueueEntriesForUser(userId) }
            runCatching { syncDao?.deleteSyncStateForUser(userId) }
            runCatching { userDao.deleteUserById(userId) }
            runCatching { preferencesDataStore.clearReplacementGenerationState(userId) }
            runCatching { preferencesDataStore.clearPendingProfileSync(userId) }
            preferencesDataStore.clearActiveUserSession()
            preferencesDataStore.setAccessRevokedNotice(reason)
        }
    }

    override suspend fun updateName(
        userId: Long,
        newName: String,
    ): Result<UserProfile> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            try {
                val normalizedName = AccountValidator.normalizeName(newName)
                val nameError = AccountValidator.validateName(normalizedName)
                if (nameError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (nameError) {
                                NameValidationError.EMPTY -> "Name cannot be empty."
                                NameValidationError.TOO_SHORT -> "Name is too short."
                                NameValidationError.TOO_LONG -> "Name is too long."
                            },
                        ),
                    )
                }

                val existingUser = userDao.getUserById(userId)
                    ?: return@withLock Result.failure(AccountException.UserNotFound())

                if (existingUser.fullName == normalizedName) {
                    return@withLock Result.success(existingUser.toDomain())
                }

                val updatedRows = userDao.updateFullName(userId = userId, fullName = normalizedName)
                if (updatedRows <= 0) {
                    return@withLock Result.failure(AccountException.UserNotFound())
                }

                if (!existingUser.supabaseUserId.isNullOrBlank()) {
                    val cloudSync = cloudCoordinator.syncNameToCloudIfLinked(existingUser, normalizedName)
                    if (cloudSync.isFailure) {
                        preferencesDataStore.markPendingProfileSync(
                            userId = userId,
                            fullName = normalizedName,
                            updatedAtMillis = currentTimeProvider(),
                        )
                        onLocalProfileUpdated?.invoke(userId)
                    } else {
                        val pending = runCatching { preferencesDataStore.pendingProfileSync.first() }.getOrNull()
                        if (pending != null && pending.userId == userId && pending.username == null) {
                            preferencesDataStore.clearPendingProfileSync(userId)
                        }
                    }
                }
                Result.success(existingUser.copy(fullName = normalizedName).toDomain())
            } catch (exception: AccountException) {
                Result.failure(exception)
            } catch (exception: Exception) {
                Result.failure(
                    AccountException.StorageFailure(
                        message = exception.message ?: "Failed to update name.",
                        cause = exception,
                    ),
                )
            }
        }
    }

    override suspend fun updateUsername(
        userId: Long,
        newUsername: String,
    ): Result<UserProfile> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            try {
                val normalizedUsername = AccountValidator.normalizeUsername(newUsername)
                val usernameError = AccountValidator.validateUsername(normalizedUsername)
                if (usernameError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (usernameError) {
                                UsernameValidationError.EMPTY -> "Username cannot be empty."
                                UsernameValidationError.TOO_SHORT -> "Username is too short."
                                UsernameValidationError.TOO_LONG -> "Username is too long."
                                UsernameValidationError.INVALID_CHARACTERS ->
                                    "Username contains unsupported characters."
                            },
                        ),
                    )
                }

                val existingUser = userDao.getUserById(userId)
                    ?: return@withLock Result.failure(AccountException.UserNotFound())

                if (existingUser.username == normalizedUsername) {
                    return@withLock Result.success(existingUser.toDomain())
                }

                val collidingUser = userDao.findUserByUsernameIgnoreCase(normalizedUsername)
                if (collidingUser != null && collidingUser.userId != userId) {
                    return@withLock Result.failure(AccountException.DuplicateAccount())
                }

                var usernamePendingCloudSync = false
                if (!existingUser.supabaseUserId.isNullOrBlank()) {
                    val cloudUpdate = cloudCoordinator.syncUsernameToCloudIfLinked(
                        user = existingUser,
                        username = normalizedUsername,
                    )
                    if (cloudUpdate.isFailure) {
                        val failure = cloudUpdate.exceptionOrNull()
                        if (failure is AccountException.DuplicateAccount) {
                            return@withLock Result.failure(failure)
                        }
                        usernamePendingCloudSync = true
                    }
                }

                val updatedRows = userDao.updateUsername(
                    userId = userId,
                    username = normalizedUsername,
                )
                if (updatedRows <= 0) {
                    return@withLock Result.failure(AccountException.UserNotFound())
                }

                if (usernamePendingCloudSync) {
                    preferencesDataStore.markPendingProfileSync(
                        userId = userId,
                        username = normalizedUsername,
                        updatedAtMillis = currentTimeProvider(),
                    )
                    onLocalProfileUpdated?.invoke(userId)
                } else if (!existingUser.supabaseUserId.isNullOrBlank()) {
                    val pending = runCatching { preferencesDataStore.pendingProfileSync.first() }.getOrNull()
                    if (pending != null && pending.userId == userId && pending.fullName == null) {
                        preferencesDataStore.clearPendingProfileSync(userId)
                    }
                }

                Result.success(existingUser.copy(username = normalizedUsername).toDomain())
            } catch (exception: AccountException) {
                Result.failure(exception)
            } catch (exception: Exception) {
                Result.failure(
                    AccountException.StorageFailure(
                        message = exception.message ?: "Failed to update username.",
                        cause = exception,
                    ),
                )
            }
        }
    }

    override suspend fun changePassword(
        userId: Long,
        currentPassword: String,
        newPassword: String,
    ): Result<Unit> = withContext(ioDispatcher) {
        accountMutationMutex.withLock {
            try {
                if (currentPassword.isEmpty()) {
                    return@withLock Result.failure(AccountException.WrongCurrentPassword())
                }

                val newPasswordError = AccountValidator.validatePassword(newPassword)
                if (newPasswordError != null) {
                    return@withLock Result.failure(
                        AccountException.InvalidInput(
                            when (newPasswordError) {
                                PasswordValidationError.EMPTY -> "New password is required."
                                PasswordValidationError.TOO_SHORT -> "New password is too short."
                                PasswordValidationError.TOO_LONG -> "New password is too long."
                                PasswordValidationError.HAS_EDGE_WHITESPACE ->
                                    "Password cannot start or end with spaces."
                            },
                        ),
                    )
                }

                val existingUser = userDao.getUserById(userId)
                    ?: return@withLock Result.failure(AccountException.UserNotFound())

                val isCurrentValid = verifyAndUpgradeIfLegacy(
                    user = existingUser,
                    candidatePassword = currentPassword,
                )
                if (!isCurrentValid) {
                    return@withLock Result.failure(AccountException.WrongCurrentPassword())
                }

                val newHashed = PasswordHasher.hashPassword(newPassword)
                val updatedRows = userDao.updatePasswordHash(
                    userId = userId,
                    passwordHash = newHashed.hashHex,
                    passwordSalt = newHashed.saltHex,
                )
                if (updatedRows <= 0) {
                    return@withLock Result.failure(AccountException.UserNotFound())
                }

                Result.success(Unit)
            } catch (exception: AccountException) {
                Result.failure(exception)
            } catch (exception: Exception) {
                Result.failure(
                    AccountException.StorageFailure(
                        message = exception.message ?: "Failed to update password.",
                        cause = exception,
                    ),
                )
            }
        }
    }

    override fun observeAllUsers(): Flow<List<UserProfile>> {
        return userDao.observeAllUsers()
            .map { users -> users.map { it.toDomain() } }
            .catch { emit(emptyList()) }
    }

    private suspend fun verifyAndUpgradeIfLegacy(
        user: UserEntity,
        candidatePassword: String,
    ): Boolean {
        if (user.passwordHash.isNotBlank() && user.passwordSalt.isNotBlank()) {
            return PasswordHasher.verifyPassword(
                password = candidatePassword,
                expectedHashHex = user.passwordHash,
                saltHex = user.passwordSalt,
            )
        }

        // Legacy v2 row migrated before password hashing: verify against DOB (DDMMYYYY) and upgrade
        val expectedDobPassword = runCatching {
            PasswordHasher.defaultPasswordFromDobIso(user.dateOfBirth)
        }.getOrNull() ?: return false

        val matched = MessageDigest.isEqual(
            candidatePassword.toByteArray(Charsets.UTF_8),
            expectedDobPassword.toByteArray(Charsets.UTF_8),
        )
        if (matched) {
            val upgraded = PasswordHasher.hashPassword(expectedDobPassword)
            userDao.updatePasswordHash(
                userId = user.userId,
                passwordHash = upgraded.hashHex,
                passwordSalt = upgraded.saltHex,
            )
        }
        return matched
    }
}

private fun UserEntity.toDomain(): UserProfile = toUserProfile()
