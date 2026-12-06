package com.example.dsatracker.domain.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class UserProfile(
    val userId: Long,
    val name: String,
    val username: String,
    val dateOfBirthIso: String,
    val createdAtMillis: Long,
    val email: String? = null,
    val supabaseUserId: String? = null,
) {
    val isCloudLinked: Boolean
        get() = !supabaseUserId.isNullOrBlank()
}

/**
 * Outcome of cloud registration or cloud account linking via Supabase Auth.
 */
sealed interface CloudAuthOutcome {
    data class Authenticated(val profile: UserProfile) : CloudAuthOutcome
    data class EmailVerificationRequired(
        val email: String,
        val message: String,
    ) : CloudAuthOutcome
}

data class MasterProblem(
    val problemId: Long,
    val orderIndex: Int,
    val serialNo: Int,
    val subSerialNo: String,
    val phase: String,
    val topic: String,
    val subtopic: String,
    val problemName: String,
    val problemUrl: String?,
    val platform: String,
    val difficulty: String,
)

/**
 * Exact five problem tracking statuses from the master DSA workbook.
 */
enum class ProblemStatus(
    val storageValue: String,
    val displayLabel: String,
) {
    NOT_ATTEMPTED(
        storageValue = "Not Attempted",
        displayLabel = "Not Attempted",
    ),
    TRIED(
        storageValue = "Tried (couldn't think of logic)",
        displayLabel = "Tried (couldn't think of logic)",
    ),
    LOGIC_DONE(
        storageValue = "Logic Done (couldn't code)",
        displayLabel = "Logic Done (couldn't code)",
    ),
    CODE_DONE(
        storageValue = "Code Done (but has error)",
        displayLabel = "Code Done (but has error)",
    ),
    DONE(
        storageValue = "Done",
        displayLabel = "Done",
    );

    companion object {
        fun fromStorageValue(value: String?): ProblemStatus {
            val normalized = value?.trim().orEmpty()
            if (normalized.isEmpty()) return NOT_ATTEMPTED
            entries.firstOrNull { it.storageValue.equals(normalized, ignoreCase = true) }?.let { return it }
            return when (normalized.uppercase(Locale.US)) {
                "SOLVED" -> DONE
                "IN_PROGRESS" -> TRIED
                "NOT_STARTED" -> NOT_ATTEMPTED
                else -> NOT_ATTEMPTED
            }
        }
    }
}

/**
 * Exact four revisit tracking statuses from the master DSA workbook.
 */
enum class RevisitStatus(
    val storageValue: String,
    val displayLabel: String,
) {
    NOT_ATTEMPTED(
        storageValue = "Not Attempted",
        displayLabel = "Not Attempted",
    ),
    REVISIT(
        storageValue = "Revisit",
        displayLabel = "Revisit",
    ),
    CAN_REVISIT(
        storageValue = "Can Revisit",
        displayLabel = "Can Revisit",
    ),
    NO_REVISIT_REQUIRED(
        storageValue = "No Revisit Required",
        displayLabel = "No Revisit Required",
    );

    companion object {
        fun fromStorageValue(value: String?): RevisitStatus {
            val normalized = value?.trim().orEmpty()
            if (normalized.isEmpty()) return NOT_ATTEMPTED
            return entries.firstOrNull { it.storageValue.equals(normalized, ignoreCase = true) }
                ?: NOT_ATTEMPTED
        }
    }
}

data class UserProgress(
    val progressId: Long,
    val userId: Long,
    val problemId: Long,
    val status: ProblemStatus,
    val notes: String,
    val revisit: RevisitStatus,
    val updatedAtMillis: Long,
)

enum class ThemePreference(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorageKey(key: String?): ThemePreference =
            entries.firstOrNull { it.storageKey == key } ?: SYSTEM
    }
}

data class DashboardSummary(
    val totalProblems: Int,
    val solvedProblems: Int,
    val remainingProblems: Int,
    val isRoadmapInitialized: Boolean,
) {
    val completionFraction: Float
        get() = if (totalProblems > 0) {
            (solvedProblems.toFloat() / totalProblems.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Min-SDK 24 safe date parsing and display formatting helpers.
 */
object DateFormatting {

    private const val ISO_PATTERN = "yyyy-MM-dd"
    private const val DISPLAY_PATTERN = "dd MMM yyyy"

    fun utcMillisToIsoDate(utcMillis: Long): String {
        val formatter = SimpleDateFormat(ISO_PATTERN, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(utcMillis))
    }

    fun formatIsoDateForDisplay(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return try {
            val parser = SimpleDateFormat(ISO_PATTERN, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val parsed = parser.parse(isoDate) ?: return isoDate
            val display = SimpleDateFormat(DISPLAY_PATTERN, Locale.getDefault()).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            display.format(parsed)
        } catch (_: Exception) {
            isoDate
        }
    }

    fun formatTimestampForDisplay(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val display = SimpleDateFormat(DISPLAY_PATTERN, Locale.getDefault())
        return display.format(Date(epochMillis))
    }
}
