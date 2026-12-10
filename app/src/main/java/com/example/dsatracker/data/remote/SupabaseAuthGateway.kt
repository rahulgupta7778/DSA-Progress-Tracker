package com.example.dsatracker.data.remote

import com.example.dsatracker.domain.validation.AccountException
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

interface SupabaseAuthGateway {
    val isConfigured: Boolean

    suspend fun signUpWithEmail(
        email: String,
        password: String,
        fullName: String,
        username: String,
        dateOfBirthIso: String,
    ): Result<CloudSignUpResult>

    suspend fun signInWithEmail(
        email: String,
        password: String,
    ): Result<CloudUserRecord>

    suspend fun restoreCurrentSession(): Result<CloudUserRecord?>

    suspend fun signOut(): Result<Unit>

    suspend fun updateProfileName(supabaseUserId: String, fullName: String): Result<Unit>

    suspend fun updateProfileUsername(supabaseUserId: String, username: String): Result<Unit>

    suspend fun fetchLiveCloudProfile(): Result<CloudUserRecord> =
        Result.failure(AccountException.SupabaseNotConfigured())

    suspend fun verifyDobAndChangePassword(
        confirmedDobIso: String,
        newPassword: String,
    ): Result<Unit>

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> =
        Result.failure(AccountException.SupabaseNotConfigured())

    suspend fun completePasswordRecovery(newPassword: String): Result<Unit> =
        Result.failure(AccountException.SupabaseNotConfigured())
}

class SupabaseAuthGatewayImpl(
    private val clientProvider: SupabaseClientProvider,
) : SupabaseAuthGateway {

    override val isConfigured: Boolean
        get() = clientProvider.isConfigured

    override suspend fun signUpWithEmail(
        email: String,
        password: String,
        fullName: String,
        username: String,
        dateOfBirthIso: String,
    ): Result<CloudSignUpResult> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            // Pre-check server-side allowlist RPC so unauthorized emails receive a clear message.
            // The BEFORE INSERT trigger on auth.users enforces this unbypassably on the server.
            val emailAllowedResult = runCatching {
                client.postgrest.rpc(
                    function = "check_registration_email_allowed",
                    parameters = buildJsonObject { put("candidate_email", email) },
                ).decodeAs<Boolean>()
            }
            if (emailAllowedResult.isSuccess && emailAllowedResult.getOrNull() == false) {
                return Result.failure(AccountException.EmailNotAuthorized())
            }
            emailAllowedResult.exceptionOrNull()?.let { rpcErr ->
                if (!SupabaseErrorMapper.isMissingRpcError(rpcErr)) {
                    return Result.failure(SupabaseErrorMapper.map(rpcErr))
                }
            }

            val usernameAvailable = runCatching {
                client.postgrest.rpc(
                    function = "is_username_available",
                    parameters = buildJsonObject { put("candidate_username", username) },
                ).decodeAs<Boolean>()
            }.getOrNull()
            if (usernameAvailable == false) {
                return Result.failure(AccountException.DuplicateAccount())
            }

            val signedUpUser = client.auth.signUpWith(
                provider = Email,
                redirectUrl = SupabaseConfig.AUTH_REDIRECT_URL,
            ) {
                this.email = email
                this.password = password
                data = buildJsonObject {
                    put("full_name", fullName)
                    put("username", username)
                    put("date_of_birth", dateOfBirthIso)
                }
            }

            val session = client.auth.currentSessionOrNull()

            // Supabase returns a user with an explicit empty identities list when email confirmation is on and email already exists.
            if (session == null && signedUpUser != null && signedUpUser.identities?.isEmpty() == true) {
                return Result.failure(AccountException.DuplicateEmail())
            }

            if (session == null) {
                return Result.success(CloudSignUpResult.EmailVerificationRequired(email = email))
            }

            val resolvedUser = session.user
                ?: signedUpUser
                ?: runCatching {
                    client.auth.retrieveUserForCurrentSession(updateSession = true)
                }.getOrNull()
            val userId = resolvedUser?.id
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            upsertProfileRow(
                client = client,
                profile = SupabaseProfileUpsertDto(
                    id = userId,
                    fullName = fullName,
                    username = username,
                    dateOfBirth = dateOfBirthIso,
                ),
            )

            Result.success(
                CloudSignUpResult.Authenticated(
                    CloudUserRecord(
                        supabaseUserId = userId,
                        email = resolvedUser.email ?: email,
                        fullName = fullName,
                        username = username,
                        dateOfBirthIso = dateOfBirthIso,
                    ),
                ),
            )
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun signInWithEmail(
        email: String,
        password: String,
    ): Result<CloudUserRecord> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            client.auth.signInWith(Email) {
                this.email = email
                this.password = password
            }

            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            val userInfo = session.user
                ?: runCatching {
                    client.auth.retrieveUserForCurrentSession(updateSession = true)
                }.getOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            verifyCurrentUserStillAllowed(client)

            val resolved = fetchOrCreateProfileForSession(
                client = client,
                userId = userInfo.id,
                fallbackEmail = userInfo.email ?: email,
                metadata = userInfo.userMetadata,
            )
            Result.success(resolved)
        } catch (throwable: Throwable) {
            val mapped = SupabaseErrorMapper.map(throwable)
            if (mapped is AccountException.AccessRevoked) {
                clearLocalSessionQuietly(client)
            }
            Result.failure(mapped)
        }
    }

    override suspend fun restoreCurrentSession(): Result<CloudUserRecord?> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.success(null)

        return try {
            client.auth.awaitInitialization()
            val initialSession = client.auth.currentSessionOrNull() ?: return Result.success(null)

            // Refresh near-expired or expired access tokens before calling /auth/v1/user so we do not
            // send stale JWTs or trigger session_not_found errors during cold startup.
            if (isSessionNearExpiry(initialSession)) {
                val refreshAttempt = runCatching { client.auth.refreshCurrentSession() }
                refreshAttempt.exceptionOrNull()?.let { refreshErr ->
                    val mappedRefresh = SupabaseErrorMapper.map(refreshErr)
                    when (mappedRefresh) {
                        is AccountException.AccessRevoked -> {
                            clearLocalSessionQuietly(client)
                            return Result.failure(mappedRefresh)
                        }
                        is AccountException.UnauthenticatedCloudSession -> {
                            clearLocalSessionQuietly(client)
                            return Result.failure(mappedRefresh)
                        }
                        else -> Unit
                    }
                }
            }

            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            val userInfo = session.user
                ?: runCatching {
                    client.auth.retrieveUserForCurrentSession(updateSession = true)
                }.getOrElse { err ->
                    val mapped = SupabaseErrorMapper.map(err)
                    if (mapped is AccountException.AccessRevoked ||
                        mapped is AccountException.UnauthenticatedCloudSession
                    ) {
                        clearLocalSessionQuietly(client)
                        return Result.failure(mapped)
                    }
                    null
                }
                ?: return Result.success(null)
            val email = userInfo.email.orEmpty()

            val profile = runCatching {
                val liveUser = client.auth.retrieveUserForCurrentSession(updateSession = true)
                verifyCurrentUserStillAllowed(client)
                fetchOrCreateProfileForSession(
                    client = client,
                    userId = liveUser.id,
                    fallbackEmail = liveUser.email ?: email,
                    metadata = liveUser.userMetadata,
                )
            }.getOrElse { err ->
                val mapped = SupabaseErrorMapper.map(err)
                if (mapped is AccountException.AccessRevoked ||
                    mapped is AccountException.UnauthenticatedCloudSession
                ) {
                    clearLocalSessionQuietly(client)
                    return Result.failure(mapped)
                }
                if (mapped !is AccountException.NetworkError) {
                    return Result.success(null)
                }
                // Offline fallback ONLY for genuine network errors: preserve authenticated session metadata.
                val metaUsername = userInfo.userMetadata.stringField("username")
                val metaFullName = userInfo.userMetadata.stringField("full_name")
                val metaDob = userInfo.userMetadata.stringField("date_of_birth")
                if (metaUsername.isBlank() || metaDob.isBlank()) {
                    return Result.success(null)
                }
                CloudUserRecord(
                    supabaseUserId = userInfo.id,
                    email = email,
                    fullName = metaFullName.ifBlank { metaUsername },
                    username = metaUsername,
                    dateOfBirthIso = metaDob,
                )
            }
            Result.success(profile)
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun signOut(): Result<Unit> {
        val client = clientProvider.getClientOrNull() ?: return Result.success(Unit)
        return try {
            client.auth.awaitInitialization()
            if (client.auth.currentSessionOrNull() == null) {
                return Result.success(Unit)
            }
            // Scope sign-out strictly to this device so signing out on Android does not
            // invalidate other logged-in devices (e.g., Web) or fail with session_not_found.
            client.auth.signOut(SignOutScope.LOCAL)
            Result.success(Unit)
        } catch (throwable: Throwable) {
            clearLocalSessionQuietly(client)
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun updateProfileName(
        supabaseUserId: String,
        fullName: String,
    ): Result<Unit> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        return try {
            client.auth.awaitInitialization()
            val currentSession = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            if (currentSession.user?.id != supabaseUserId) {
                return Result.failure(AccountException.UnauthenticatedCloudSession())
            }
            client.postgrest.from("profiles").update(
                buildJsonObject { put("full_name", fullName) },
            ) {
                filter { eq("id", supabaseUserId) }
            }
            // Keep Auth user metadata aligned with public.profiles across devices.
            runCatching {
                client.auth.updateUser {
                    data = buildJsonObject { put("full_name", fullName) }
                }
            }
            Result.success(Unit)
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun updateProfileUsername(
        supabaseUserId: String,
        username: String,
    ): Result<Unit> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())
        return try {
            client.auth.awaitInitialization()
            val currentSession = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            if (currentSession.user?.id != supabaseUserId) {
                return Result.failure(AccountException.UnauthenticatedCloudSession())
            }
            client.postgrest.from("profiles").update(
                buildJsonObject { put("username", username) },
            ) {
                filter { eq("id", supabaseUserId) }
            }
            // Keep Auth user metadata aligned with public.profiles across devices.
            runCatching {
                client.auth.updateUser {
                    data = buildJsonObject { put("username", username) }
                }
            }
            Result.success(Unit)
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun fetchLiveCloudProfile(): Result<CloudUserRecord> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            client.auth.awaitInitialization()
            val initialSession = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            if (isSessionNearExpiry(initialSession)) {
                client.auth.refreshCurrentSession()
            }
            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            // Re-verify session live against Supabase Auth so password/session revocations or admin
            // removals from allowed_emails are detected immediately.
            val liveUser = client.auth.retrieveUserForCurrentSession(updateSession = true)
            verifyCurrentUserStillAllowed(client)
            val resolvedEmail = liveUser.email ?: session.user?.email.orEmpty()

            val profile = fetchOrCreateProfileForSession(
                client = client,
                userId = liveUser.id,
                fallbackEmail = resolvedEmail,
                metadata = liveUser.userMetadata,
            )
            Result.success(profile)
        } catch (throwable: Throwable) {
            val mapped = SupabaseErrorMapper.map(throwable)
            if (mapped is AccountException.UnauthenticatedCloudSession ||
                mapped is AccountException.AccessRevoked
            ) {
                clearLocalSessionQuietly(client)
            }
            Result.failure(mapped)
        }
    }

    override suspend fun verifyDobAndChangePassword(
        confirmedDobIso: String,
        newPassword: String,
    ): Result<Unit> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            client.auth.awaitInitialization()
            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            val userId = session.user?.id
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            // Verify DOB server-side via RLS-enforced RPC (falls back to authenticated profile check).
            val dobMatches = runCatching {
                client.postgrest.rpc(
                    function = "verify_current_user_dob",
                    parameters = buildJsonObject { put("input_dob", confirmedDobIso) },
                ).decodeAs<Boolean>()
            }.getOrElse {
                val ownProfile = client.postgrest.from("profiles")
                    .select {
                        filter { eq("id", userId) }
                    }
                    .decodeSingleOrNull<SupabaseProfileDto>()
                ownProfile != null && ownProfile.dateOfBirth == confirmedDobIso
            }

            if (!dobMatches) {
                return Result.failure(AccountException.DobVerificationFailed())
            }

            client.auth.updateUser {
                password = newPassword
            }
            // Touch profiles.updated_at (without modifying profile values) so other logged-in
            // devices subscribed to public.profiles Realtime immediately re-verify their live session.
            runCatching {
                val ownProfile = client.postgrest.from("profiles")
                    .select { filter { eq("id", userId) } }
                    .decodeSingleOrNull<SupabaseProfileDto>()
                if (ownProfile != null) {
                    client.postgrest.from("profiles").update(
                        buildJsonObject { put("full_name", ownProfile.fullName) },
                    ) {
                        filter { eq("id", userId) }
                    }
                }
            }
            Result.success(Unit)
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            client.auth.resetPasswordForEmail(
                email = email,
                redirectUrl = SupabaseConfig.AUTH_REDIRECT_URL,
            )
            Result.success(Unit)
        } catch (throwable: Throwable) {
            val raw = SupabaseErrorMapper.collectErrorText(throwable)
            // Non-enumerating: do not reveal whether an email exists in Auth.
            if (raw.contains("user_not_found") || raw.contains("not found")) {
                return Result.success(Unit)
            }
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun completePasswordRecovery(newPassword: String): Result<Unit> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            client.auth.awaitInitialization()
            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())
            val userId = session.user?.id
                ?: return Result.failure(AccountException.UnauthenticatedCloudSession())

            verifyCurrentUserStillAllowed(client)

            client.auth.updateUser {
                password = newPassword
            }

            // Touch profiles.updated_at so other logged-in devices re-verify their live session.
            runCatching {
                val ownProfile = client.postgrest.from("profiles")
                    .select { filter { eq("id", userId) } }
                    .decodeSingleOrNull<SupabaseProfileDto>()
                if (ownProfile != null) {
                    client.postgrest.from("profiles").update(
                        buildJsonObject { put("full_name", ownProfile.fullName) },
                    ) {
                        filter { eq("id", userId) }
                    }
                }
            }
            Result.success(Unit)
        } catch (throwable: Throwable) {
            val mapped = SupabaseErrorMapper.map(throwable)
            if (mapped is AccountException.AccessRevoked ||
                mapped is AccountException.UnauthenticatedCloudSession
            ) {
                clearLocalSessionQuietly(client)
            }
            Result.failure(mapped)
        }
    }

    private suspend fun fetchOrCreateProfileForSession(
        client: SupabaseClient,
        userId: String,
        fallbackEmail: String,
        metadata: Map<String, kotlinx.serialization.json.JsonElement>?,
    ): CloudUserRecord {
        val existing = client.postgrest.from("profiles")
            .select {
                filter { eq("id", userId) }
            }
            .decodeSingleOrNull<SupabaseProfileDto>()

        if (existing != null) {
            return CloudUserRecord(
                supabaseUserId = existing.id,
                email = fallbackEmail,
                fullName = existing.fullName.ifBlank { existing.username },
                username = existing.username,
                dateOfBirthIso = existing.dateOfBirth,
                progressReplaceVersion = existing.progressReplaceVersion.coerceAtLeast(0L),
                progressReplacedAtIso = existing.progressReplacedAt,
            )
        }

        // Complete profile creation on first verified sign-in using registration metadata.
        val metaUsername = metadata.stringField("username")
        val metaFullName = metadata.stringField("full_name").ifBlank { metaUsername }
        val metaDob = metadata.stringField("date_of_birth")

        if (metaUsername.isBlank() || metaDob.isBlank()) {
            throw AccountException.UserNotFound(
                "Cloud profile record is missing. Please register again or contact support.",
            )
        }

        val created = SupabaseProfileUpsertDto(
            id = userId,
            fullName = metaFullName,
            username = metaUsername,
            dateOfBirth = metaDob,
        )
        upsertProfileRow(client = client, profile = created)

        return CloudUserRecord(
            supabaseUserId = userId,
            email = fallbackEmail,
            fullName = metaFullName,
            username = metaUsername,
            dateOfBirthIso = metaDob,
        )
    }

    /**
     * Inserts a new row into public.profiles first (requires only INSERT RLS), and falls back to
     * updating the caller's own row only when a primary-key conflict (profiles_pkey) indicates
     * the profile row already exists (for example, created by a trigger or prior attempt).
     */
    private suspend fun upsertProfileRow(
        client: SupabaseClient,
        profile: SupabaseProfileUpsertDto,
    ) {
        try {
            client.postgrest.from("profiles").insert(profile)
        } catch (insertError: Throwable) {
            val raw = SupabaseErrorMapper.collectErrorText(insertError)
            val isPrimaryKeyConflict = (raw.contains("profiles_pkey") ||
                (raw.contains("23505") || raw.contains("duplicate key"))) &&
                !raw.contains("username")
            if (isPrimaryKeyConflict) {
                client.postgrest.from("profiles").update(
                    buildJsonObject {
                        put("full_name", profile.fullName)
                        put("username", profile.username)
                        put("date_of_birth", profile.dateOfBirth)
                    },
                ) {
                    filter { eq("id", profile.id) }
                }
            } else {
                throw insertError
            }
        }
    }

    private suspend fun verifyCurrentUserStillAllowed(client: SupabaseClient) {
        val result = runCatching {
            client.postgrest.rpc(function = "is_current_user_allowed").decodeAs<Boolean>()
        }
        if (result.isSuccess && result.getOrNull() == false) {
            throw AccountException.AccessRevoked()
        }
        result.exceptionOrNull()?.let { err ->
            if (!SupabaseErrorMapper.isMissingRpcError(err)) {
                val mapped = SupabaseErrorMapper.map(err)
                if (mapped is AccountException.AccessRevoked || mapped is AccountException.UnauthenticatedCloudSession) {
                    throw mapped
                }
            }
        }
    }

    private suspend fun clearLocalSessionQuietly(client: SupabaseClient) {
        runCatching { client.auth.signOut(SignOutScope.LOCAL) }
    }

    private fun isSessionNearExpiry(
        session: io.github.jan.supabase.auth.user.UserSession,
    ): Boolean {
        val expiresAtMillis = runCatching { session.expiresAt.toEpochMilliseconds() }.getOrNull()
            ?: return false
        return expiresAtMillis <= System.currentTimeMillis() + SESSION_REFRESH_BUFFER_MS
    }

    private fun Map<String, kotlinx.serialization.json.JsonElement>?.stringField(key: String): String {
        val element = this?.get(key) ?: return ""
        return (element as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            .ifEmpty { runCatching { element.jsonPrimitive.content.trim() }.getOrDefault("") }
    }

    companion object {
        private const val SESSION_REFRESH_BUFFER_MS = 30_000L
    }
}

object SupabaseErrorMapper {
    internal fun collectErrorText(throwable: Throwable): String {
        return buildString {
            append(throwable.message.orEmpty())
            var cause = throwable.cause
            var depth = 0
            while (cause != null && depth < 4) {
                append(' ')
                append(cause.message.orEmpty())
                cause = cause.cause
                depth++
            }
        }.lowercase()
    }

    internal fun isMissingRpcError(throwable: Throwable): Boolean {
        val raw = collectErrorText(throwable)
        return raw.contains("pgrst202") ||
            raw.contains("42883") ||
            raw.contains("could not find the function") ||
            raw.contains("does not exist")
    }

    fun map(throwable: Throwable): AccountException {
        if (throwable is AccountException) return throwable

        val raw = collectErrorText(throwable)

        return when {
            isNetworkThrowable(throwable) ||
                raw.contains("unable to resolve host") ||
                raw.contains("failed to connect") ||
                raw.contains("network is unreachable") ||
                raw.contains("connection refused") ||
                raw.contains("timeout") -> AccountException.NetworkError(cause = throwable)

            raw.contains("email_not_authorized") ||
                raw.contains("not authorized to create an account") ||
                raw.contains("database error saving new user") ->
                AccountException.EmailNotAuthorized()

            raw.contains("user from sub claim in jwt does not exist") ||
                raw.contains("user_not_found") ||
                raw.contains("user_banned") ->
                AccountException.AccessRevoked()

            raw.contains("user_already_exists") ||
                raw.contains("already been registered") ||
                raw.contains("user already registered") ||
                raw.contains("email address already") -> AccountException.DuplicateEmail()

            raw.contains("idx_profiles_username_lower") ||
                (raw.contains("duplicate key") && raw.contains("username")) ->
                AccountException.DuplicateAccount()

            raw.contains("email_not_confirmed") ||
                raw.contains("email not confirmed") ->
                AccountException.EmailVerificationRequired()

            raw.contains("invalid_credentials") ||
                raw.contains("invalid login credentials") ||
                raw.contains("invalid email or password") ->
                AccountException.InvalidCredentials()

            raw.contains("same_password") ||
                raw.contains("different from the old password") ->
                AccountException.InvalidInput("New password must be different from your previous password.")

            raw.contains("weak_password") ||
                raw.contains("password should be at least") ->
                AccountException.InvalidInput("Password must be at least 6 characters long.")

            raw.contains("email_address_invalid") ||
                raw.contains("unable to validate email") ->
                AccountException.InvalidInput("Please enter a valid email address.")

            raw.contains("over_email_send_rate_limit") ||
                raw.contains("rate limit") ->
                AccountException.NetworkError(
                    message = "Too many requests. Please wait a moment and try again.",
                    cause = throwable,
                )

            raw.contains("error sending confirmation email") ||
                raw.contains("smtp") ->
                AccountException.StorageFailure(
                    message = "Supabase could not send the confirmation email. Check your Supabase Auth email/SMTP settings or disable email confirmation in Supabase.",
                    cause = throwable,
                )

            raw.contains("signup_disabled") ||
                raw.contains("signups not allowed") ->
                AccountException.StorageFailure(
                    message = "Email sign-up is currently disabled in your Supabase Auth settings.",
                    cause = throwable,
                )

            raw.contains("pgrst205") ||
                raw.contains("42p01") ||
                raw.contains("could not find the table") ||
                (raw.contains("profiles") && raw.contains("does not exist")) ->
                AccountException.StorageFailure(
                    message = "Supabase 'profiles' table is missing. Run supabase/migrations/001_initial_schema.sql and 002_rls_policies.sql in Supabase SQL Editor, then Sign In.",
                    cause = throwable,
                )

            raw.contains("42501") ||
                raw.contains("row-level security") ||
                raw.contains("permission denied") ->
                AccountException.StorageFailure(
                    message = "Supabase blocked saving your profile due to database permissions (RLS). Run supabase/migrations/002_rls_policies.sql in Supabase SQL Editor, then Sign In.",
                    cause = throwable,
                )

            raw.contains("23514") ||
                raw.contains("chk_profiles_") ->
                AccountException.InvalidInput(
                    "Profile details did not meet database validation rules. Check your username and date of birth.",
                )

            raw.contains("jwt") ||
                raw.contains("not authenticated") ||
                raw.contains("session_not_found") ||
                raw.contains("session from session_id claim in jwt does not exist") ||
                raw.contains("refresh_token_not_found") ||
                raw.contains("invalid refresh token") ->
                AccountException.UnauthenticatedCloudSession()

            else -> AccountException.StorageFailure(
                message = "Cloud request failed. Please verify your Supabase setup and connection, then try again.",
                cause = throwable,
            )
        }
    }

    private fun isNetworkThrowable(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 5) {
            if (current is UnknownHostException ||
                current is ConnectException ||
                current is SocketTimeoutException ||
                current is IOException
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}
