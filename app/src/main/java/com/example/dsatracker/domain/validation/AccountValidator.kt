package com.example.dsatracker.domain.validation

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class NameValidationError {
    EMPTY,
    TOO_SHORT,
    TOO_LONG,
}

enum class UsernameValidationError {
    EMPTY,
    TOO_SHORT,
    TOO_LONG,
    INVALID_CHARACTERS,
}

enum class DobValidationError {
    EMPTY,
    INVALID,
    IN_FUTURE,
}

enum class EmailValidationError {
    EMPTY,
    INVALID,
}

enum class PasswordValidationError {
    EMPTY,
    TOO_SHORT,
    TOO_LONG,
    HAS_EDGE_WHITESPACE,
}

sealed class AccountException(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    class DuplicateAccount(message: String = "An account with this username already exists.") :
        AccountException(message)

    class DuplicateEmail(message: String = "An account with this email already exists.") :
        AccountException(message)

    class InvalidCredentials(message: String = "Invalid email or password.") :
        AccountException(message)

    class WrongCurrentPassword(message: String = "Current password does not match.") :
        AccountException(message)

    class DobVerificationFailed(
        message: String = "Date of birth does not match your registered profile.",
    ) : AccountException(message)

    class EmailVerificationRequired(
        message: String = "Please verify your email address before signing in.",
    ) : AccountException(message)

    class NetworkError(
        message: String = "Unable to reach Supabase right now. Check your internet connection and try again.",
        cause: Throwable? = null,
    ) : AccountException(message, cause)

    class SupabaseNotConfigured(
        message: String = "Supabase credentials are not configured. Set SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY in AI Studio Secrets.",
    ) : AccountException(message)

    class AlreadyLinkedToCloud(
        message: String = "This local account is already linked to a Supabase cloud account.",
    ) : AccountException(message)

    class UnauthenticatedCloudSession(
        message: String = "Please sign in with your Supabase email and password to continue.",
    ) : AccountException(message)

    class EmailNotAuthorized(
        message: String = "This email is not authorized to create an account. Contact the administrator for access.",
    ) : AccountException(message)

    class AccessRevoked(
        message: String = "Your access has been revoked and your account data has been permanently removed by the administrator.",
    ) : AccountException(message)

    class InvalidInput(message: String) : AccountException(message)

    class UserNotFound(message: String = "User profile was not found.") :
        AccountException(message)

    class StorageFailure(message: String, cause: Throwable? = null) :
        AccountException(message, cause)
}

/**
 * Shared validation and normalization rules separating display Name from login Username and DOB.
 */
object AccountValidator {

    const val MIN_NAME_LENGTH = 2
    const val MAX_NAME_LENGTH = 50
    const val MIN_USERNAME_LENGTH = 3
    const val MAX_USERNAME_LENGTH = 30
    const val MIN_PASSWORD_LENGTH = 4
    const val MIN_CLOUD_PASSWORD_LENGTH = 6
    const val MAX_PASSWORD_LENGTH = 64
    const val MIN_BIRTH_YEAR = 1900

    private const val ISO_DATE_PATTERN = "yyyy-MM-dd"
    private val MULTIPLE_SPACES_REGEX = Regex("\\s+")
    private val USERNAME_ALLOWED_REGEX = Regex("^[A-Za-z0-9._-]+$")
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun normalizeName(raw: String): String {
        return raw.trim().replace(MULTIPLE_SPACES_REGEX, " ")
    }

    fun validateName(raw: String): NameValidationError? {
        val normalized = normalizeName(raw)
        return when {
            normalized.isEmpty() -> NameValidationError.EMPTY
            normalized.length < MIN_NAME_LENGTH -> NameValidationError.TOO_SHORT
            normalized.length > MAX_NAME_LENGTH -> NameValidationError.TOO_LONG
            else -> null
        }
    }

    fun normalizeUsername(raw: String): String {
        return raw.trim()
    }

    fun validateUsername(raw: String): UsernameValidationError? {
        val normalized = normalizeUsername(raw)
        return when {
            normalized.isEmpty() -> UsernameValidationError.EMPTY
            normalized.length < MIN_USERNAME_LENGTH -> UsernameValidationError.TOO_SHORT
            normalized.length > MAX_USERNAME_LENGTH -> UsernameValidationError.TOO_LONG
            !USERNAME_ALLOWED_REGEX.matches(normalized) -> UsernameValidationError.INVALID_CHARACTERS
            else -> null
        }
    }

    fun normalizeEmail(raw: String): String {
        return raw.trim().lowercase(Locale.US)
    }

    fun validateEmail(raw: String): EmailValidationError? {
        val normalized = normalizeEmail(raw)
        return when {
            normalized.isEmpty() -> EmailValidationError.EMPTY
            normalized.length > 254 || !EMAIL_REGEX.matches(normalized) -> EmailValidationError.INVALID
            else -> null
        }
    }

    fun validatePassword(raw: String): PasswordValidationError? {
        return when {
            raw.isEmpty() -> PasswordValidationError.EMPTY
            raw.trim() != raw -> PasswordValidationError.HAS_EDGE_WHITESPACE
            raw.length < MIN_PASSWORD_LENGTH -> PasswordValidationError.TOO_SHORT
            raw.length > MAX_PASSWORD_LENGTH -> PasswordValidationError.TOO_LONG
            else -> null
        }
    }

    fun validateCloudPassword(raw: String): PasswordValidationError? {
        return when {
            raw.isEmpty() -> PasswordValidationError.EMPTY
            raw.trim() != raw -> PasswordValidationError.HAS_EDGE_WHITESPACE
            raw.length < MIN_CLOUD_PASSWORD_LENGTH -> PasswordValidationError.TOO_SHORT
            raw.length > MAX_PASSWORD_LENGTH -> PasswordValidationError.TOO_LONG
            else -> null
        }
    }

    fun validateDateOfBirthMillis(
        utcMillis: Long?,
        nowUtcMillis: Long = System.currentTimeMillis(),
    ): DobValidationError? {
        if (utcMillis == null) return DobValidationError.EMPTY

        val endOfTodayUtc = endOfDayUtcMillis(nowUtcMillis)
        if (utcMillis > endOfTodayUtc) {
            return DobValidationError.IN_FUTURE
        }

        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        val year = calendar.get(Calendar.YEAR)
        if (year < MIN_BIRTH_YEAR) {
            return DobValidationError.INVALID
        }

        return null
    }

    fun validateDateOfBirthIso(
        isoDate: String,
        nowUtcMillis: Long = System.currentTimeMillis(),
    ): DobValidationError? {
        val trimmed = isoDate.trim()
        if (trimmed.isEmpty()) return DobValidationError.EMPTY
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) {
            return DobValidationError.INVALID
        }

        val parsedMillis = try {
            val parser = SimpleDateFormat(ISO_DATE_PATTERN, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            parser.parse(trimmed)?.time
        } catch (_: Exception) {
            null
        } ?: return DobValidationError.INVALID

        return validateDateOfBirthMillis(
            utcMillis = parsedMillis,
            nowUtcMillis = nowUtcMillis,
        )
    }

    private fun endOfDayUtcMillis(utcMillis: Long): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
}
