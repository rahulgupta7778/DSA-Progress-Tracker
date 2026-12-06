package com.example.dsatracker.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Serializable DTOs matching the Supabase PostgreSQL schema (001_initial_schema.sql).
 */
@Serializable
data class SupabaseProfileDto(
    @SerialName("id")
    val id: String,
    @SerialName("full_name")
    val fullName: String = "",
    @SerialName("username")
    val username: String,
    @SerialName("date_of_birth")
    val dateOfBirth: String,
    @SerialName("progress_replace_version")
    val progressReplaceVersion: Long = 0L,
    @SerialName("progress_replaced_at")
    val progressReplacedAt: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
)

@Serializable
data class SupabaseProblemIdDto(
    @SerialName("problem_id")
    val problemId: Long,
)

@Serializable
data class SupabaseProfileUpsertDto(
    @SerialName("id")
    val id: String,
    @SerialName("full_name")
    val fullName: String,
    @SerialName("username")
    val username: String,
    @SerialName("date_of_birth")
    val dateOfBirth: String,
)

@Serializable
data class SupabaseMasterProblemDto(
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("order_index")
    val orderIndex: Int,
    @SerialName("serial_no")
    val serialNo: Int,
    @SerialName("sub_serial_no")
    val subSerialNo: String,
    @SerialName("phase")
    val phase: String,
    @SerialName("topic")
    val topic: String,
    @SerialName("subtopic")
    val subtopic: String,
    @SerialName("problem_name")
    val problemName: String,
    @SerialName("problem_url")
    val problemUrl: String? = null,
    @SerialName("platform")
    val platform: String,
    @SerialName("difficulty")
    val difficulty: String,
)

@Serializable
data class SupabaseUserProgressDto(
    @SerialName("id")
    val id: String? = null,
    @SerialName("user_id")
    val userId: String,
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("status")
    val status: String,
    @SerialName("notes")
    val notes: String = "",
    @SerialName("revisit")
    val revisit: String,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
)

data class CloudUserRecord(
    val supabaseUserId: String,
    val email: String,
    val fullName: String,
    val username: String,
    val dateOfBirthIso: String,
    val progressReplaceVersion: Long = 0L,
    val progressReplacedAtIso: String? = null,
)

sealed interface CloudSignUpResult {
    data class Authenticated(val user: CloudUserRecord) : CloudSignUpResult
    data class EmailVerificationRequired(val email: String) : CloudSignUpResult
}
