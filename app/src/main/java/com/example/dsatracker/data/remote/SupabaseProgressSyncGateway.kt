package com.example.dsatracker.data.remote

import com.example.dsatracker.domain.validation.AccountException
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Payload uploaded to public.user_progress.
 * Omits updated_at so PostgreSQL DEFAULT now() and trg_user_progress_updated_at maintain
 * server-authoritative timestamps for conflict resolution and cross-device ordering.
 */
@Serializable
data class SupabaseProgressUpsertDto(
    @SerialName("user_id")
    val userId: String,
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("status")
    val status: String,
    @SerialName("notes")
    val notes: String,
    @SerialName("revisit")
    val revisit: String,
)

/**
 * Payload item passed to the atomic PostgreSQL RPC replace_user_progress_from_backup.
 * Omits user_id because the server RPC strictly derives user_id from auth.uid().
 */
@Serializable
data class SupabaseReplaceRecordItemDto(
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("status")
    val status: String,
    @SerialName("notes")
    val notes: String,
    @SerialName("revisit")
    val revisit: String,
)

@Serializable
private data class ReplaceProgressRpcParams(
    @SerialName("records")
    val records: List<SupabaseReplaceRecordItemDto>,
)

/**
 * Normalized remote user_progress record returned from Supabase.
 */
data class CloudProgressRecord(
    val supabaseUserId: String,
    val problemId: Long,
    val status: String,
    val notes: String,
    val revisit: String,
    val updatedAtIso: String,
    val updatedAtMillis: Long,
    val createdAtIso: String? = null,
)

/**
 * Upload request for a single problem belonging to the currently authenticated user.
 * Note: user_id is ALWAYS derived from the active Supabase Auth session, never trusted from callers.
 */
data class CloudProgressUploadItem(
    val problemId: Long,
    val status: String,
    val notes: String,
    val revisit: String,
)

interface CloudProgressGateway {
    val isConfigured: Boolean

    /**
     * Returns the currently authenticated Supabase Auth user UUID from the active SDK session,
     * or null when unauthenticated or expired.
     */
    suspend fun getAuthenticatedSupabaseUserId(): String?

    /**
     * Fetches existing cloud progress rows for the active authenticated user restricted to [problemIds].
     * Used before upload to detect newer cloud changes and resolve conflicts safely.
     */
    suspend fun fetchProgressForProblemIds(
        problemIds: List<Long>,
    ): Result<List<CloudProgressRecord>>

    /**
     * Idempotently upserts a batch of user progress rows for the active authenticated user,
     * respecting UNIQUE(user_id, problem_id) and returning server-stamped rows.
     */
    suspend fun upsertProgressBatch(
        items: List<CloudProgressUploadItem>,
    ): Result<List<CloudProgressRecord>>

    /**
     * Atomically replaces all cloud progress rows for the currently authenticated user
     * using the RLS-enforced PostgreSQL transaction RPC (with safe upsert-then-prune fallback).
     */
    suspend fun replaceProgressForAuthenticatedUser(
        items: List<CloudProgressUploadItem>,
    ): Result<List<CloudProgressRecord>>

    /**
     * Retrieves a deterministic page of cloud progress rows for the active authenticated user.
     */
    suspend fun fetchUserProgressPage(
        updatedAfterIso: String?,
        offset: Long,
        limit: Int,
    ): Result<List<CloudProgressRecord>>

    /**
     * Fetches ONLY the active cloud `problem_id` values for the authenticated user (a lightweight
     * ID-only projection used for targeted deletion reconciliation after a Replace Restore).
     * Returns null only for legacy test fakes that do not override this method.
     */
    suspend fun fetchActiveCloudProblemIds(): Result<Set<Long>>? = null

    /**
     * Emits notifications whenever Supabase Realtime reports a change to the active user's
     * public.user_progress rows (for example from the web client). Gracefully completes if
     * Realtime is unavailable so pull/WorkManager sync continues uninterrupted.
     */
    fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit>
}

class SupabaseProgressSyncGatewayImpl(
    private val clientProvider: SupabaseClientProvider,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : CloudProgressGateway {

    override val isConfigured: Boolean
        get() = clientProvider.isConfigured

    override suspend fun getAuthenticatedSupabaseUserId(): String? {
        val client = clientProvider.getClientOrNull() ?: return null
        return runCatching {
            client.auth.awaitInitialization()
            val session = client.auth.currentSessionOrNull() ?: return@runCatching null
            session.user?.id ?: runCatching {
                client.auth.retrieveUserForCurrentSession(updateSession = true).id
            }.getOrNull()
        }.getOrNull()
    }

    override suspend fun fetchProgressForProblemIds(
        problemIds: List<Long>,
    ): Result<List<CloudProgressRecord>> {
        if (problemIds.isEmpty()) return Result.success(emptyList())
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            val authUid = requireActiveSessionUserId(client)
            val distinctIds = problemIds.distinct()
            val results = mutableListOf<CloudProgressRecord>()

            distinctIds.chunked(FETCH_BY_IDS_CHUNK_SIZE).forEach { chunk ->
                val rows = client.postgrest.from(TABLE_USER_PROGRESS)
                    .select {
                        filter {
                            eq("user_id", authUid)
                            isIn("problem_id", chunk)
                        }
                    }
                    .decodeList<SupabaseUserProgressDto>()
                rows.mapTo(results) { dto -> dto.toCloudRecord(clock) }
            }
            Result.success(results)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun upsertProgressBatch(
        items: List<CloudProgressUploadItem>,
    ): Result<List<CloudProgressRecord>> {
        if (items.isEmpty()) return Result.success(emptyList())
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            val authUid = requireActiveSessionUserId(client)
            val confirmed = mutableListOf<CloudProgressRecord>()

            items.chunked(UPSERT_CHUNK_SIZE).forEach { chunk ->
                val payload = chunk.map { item ->
                    SupabaseProgressUpsertDto(
                        userId = authUid,
                        problemId = item.problemId,
                        status = item.status,
                        notes = item.notes,
                        revisit = item.revisit,
                    )
                }
                val rows = client.postgrest.from(TABLE_USER_PROGRESS)
                    .upsert(payload) {
                        onConflict = "user_id,problem_id"
                        select()
                    }
                    .decodeList<SupabaseUserProgressDto>()
                rows.mapTo(confirmed) { dto -> dto.toCloudRecord(clock) }
            }

            Result.success(confirmed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun replaceProgressForAuthenticatedUser(
        items: List<CloudProgressUploadItem>,
    ): Result<List<CloudProgressRecord>> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            val authUid = requireActiveSessionUserId(client)
            val rpcPayload = buildJsonObject {
                put(
                    "records",
                    buildJsonArray {
                        items.forEach { item ->
                            add(
                                buildJsonObject {
                                    put("problem_id", item.problemId)
                                    put("status", item.status)
                                    put("notes", item.notes)
                                    put("revisit", item.revisit)
                                },
                            )
                        }
                    },
                )
            }

            val rpcAttempt = runCatching {
                client.postgrest.rpc(
                    function = RPC_REPLACE_PROGRESS_FROM_BACKUP,
                    parameters = rpcPayload,
                ).decodeList<SupabaseUserProgressDto>()
            }

            if (rpcAttempt.isSuccess) {
                val confirmed = rpcAttempt.getOrThrow().map { it.toCloudRecord(clock) }
                return Result.success(confirmed)
            }

            val rpcError = rpcAttempt.exceptionOrNull()
            if (rpcError is CancellationException) throw rpcError

            val rawMessage = rpcError?.message.orEmpty().lowercase()
            val isRpcMissing = rawMessage.contains("pgrst202") ||
                rawMessage.contains("42883") ||
                rawMessage.contains("could not find the function") ||
                rawMessage.contains("does not exist")

            if (!isRpcMissing) {
                return Result.failure(SupabaseErrorMapper.map(rpcError!!))
            }

            // Safe fallback when 005_backup_restore_rpc.sql has not yet been applied:
            // 1. Upsert all target rows FIRST so progress is never wiped if network drops mid-flight.
            val confirmed = if (items.isNotEmpty()) {
                upsertProgressBatch(items).getOrElse { return Result.failure(it) }
            } else {
                emptyList()
            }

            // 2. Delete ONLY obsolete rows belonging to authUid (strict RLS enforced).
            val targetIds = items.map { it.problemId }.toSet()
            val allCloudIds = mutableListOf<Long>()
            var offset = 0L
            while (true) {
                val page = fetchUserProgressPage(
                    updatedAfterIso = null,
                    offset = offset,
                    limit = MAX_PAGE_SIZE,
                ).getOrElse { return Result.failure(it) }
                if (page.isEmpty()) break
                page.filter { it.supabaseUserId == authUid }.mapTo(allCloudIds) { it.problemId }
                if (page.size < MAX_PAGE_SIZE) break
                offset += page.size
            }

            val obsoleteIds = allCloudIds.filter { it !in targetIds }
            obsoleteIds.chunked(FETCH_BY_IDS_CHUNK_SIZE).forEach { chunk ->
                client.postgrest.from(TABLE_USER_PROGRESS).delete {
                    filter {
                        eq("user_id", authUid)
                        isIn("problem_id", chunk)
                    }
                }
            }

            Result.success(confirmed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun fetchUserProgressPage(
        updatedAfterIso: String?,
        offset: Long,
        limit: Int,
    ): Result<List<CloudProgressRecord>> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            val authUid = requireActiveSessionUserId(client)
            val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
            val safeOffset = offset.coerceAtLeast(0L)
            val rangeEnd = safeOffset + safeLimit - 1L

            val rows = client.postgrest.from(TABLE_USER_PROGRESS)
                .select {
                    filter {
                        eq("user_id", authUid)
                        if (!updatedAfterIso.isNullOrBlank()) {
                            gte("updated_at", updatedAfterIso)
                        }
                    }
                    order("updated_at", Order.ASCENDING)
                    order("problem_id", Order.ASCENDING)
                    range(safeOffset, rangeEnd)
                }
                .decodeList<SupabaseUserProgressDto>()

            Result.success(rows.map { dto -> dto.toCloudRecord(clock) })
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override suspend fun fetchActiveCloudProblemIds(): Result<Set<Long>> {
        val client = clientProvider.getClientOrNull()
            ?: return Result.failure(AccountException.SupabaseNotConfigured())

        return try {
            val authUid = requireActiveSessionUserId(client)
            val ids = linkedSetOf<Long>()
            var offset = 0L
            while (true) {
                val rangeEnd = offset + MAX_PAGE_SIZE - 1L
                val page = client.postgrest.from(TABLE_USER_PROGRESS)
                    .select(Columns.raw("problem_id")) {
                        filter { eq("user_id", authUid) }
                        order("problem_id", Order.ASCENDING)
                        range(offset, rangeEnd)
                    }
                    .decodeList<SupabaseProblemIdDto>()
                if (page.isEmpty()) break
                page.mapTo(ids) { it.problemId }
                if (page.size < MAX_PAGE_SIZE) break
                offset += page.size
            }
            Result.success(ids)
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            Result.failure(SupabaseErrorMapper.map(throwable))
        }
    }

    override fun observeRemoteProgressChanges(expectedSupabaseUserId: String): Flow<Unit> {
        val client = clientProvider.getClientOrNull() ?: return emptyFlow()
        if (expectedSupabaseUserId.isBlank()) return emptyFlow()

        return flow {
            var backoffMillis = REALTIME_INITIAL_RECONNECT_MS
            while (currentCoroutineContext().isActive) {
                val authUid = getAuthenticatedSupabaseUserId()
                if (authUid.isNullOrBlank() || authUid != expectedSupabaseUserId) {
                    return@flow
                }

                val channelId = "dsa-sync-$authUid-${clock()}"
                val channel = client.realtime.channel(channelId)
                try {
                    val progressFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                        table = TABLE_USER_PROGRESS
                        filter("user_id", FilterOperator.EQ, authUid)
                    }
                    val profileFlow = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                        table = TABLE_PROFILES
                        filter("id", FilterOperator.EQ, authUid)
                    }
                    channel.subscribe()
                    backoffMillis = REALTIME_INITIAL_RECONNECT_MS
                    merge(progressFlow, profileFlow).collect {
                        emit(Unit)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Transient WebSocket or network interruption: reconnect with bounded backoff.
                } finally {
                    runCatching { channel.unsubscribe() }
                    runCatching { client.realtime.removeChannel(channel) }
                }

                delay(backoffMillis)
                backoffMillis = (backoffMillis * 2L).coerceAtMost(REALTIME_MAX_RECONNECT_MS)
            }
        }
    }

    private suspend fun requireActiveSessionUserId(
        client: io.github.jan.supabase.SupabaseClient,
    ): String {
        client.auth.awaitInitialization()
        val session = client.auth.currentSessionOrNull()
            ?: throw AccountException.UnauthenticatedCloudSession()
        return session.user?.id
            ?: runCatching {
                client.auth.retrieveUserForCurrentSession(updateSession = true).id
            }.getOrNull()
            ?: throw AccountException.UnauthenticatedCloudSession()
    }

    private fun SupabaseUserProgressDto.toCloudRecord(clock: () -> Long): CloudProgressRecord {
        val iso = updatedAt?.takeIf { it.isNotBlank() }
            ?: SyncTimestampCodec.epochMillisToUtcIso(clock())
        val millis = SyncTimestampCodec.parseIsoToEpochMillis(iso) ?: clock()
        return CloudProgressRecord(
            supabaseUserId = userId,
            problemId = problemId,
            status = status,
            notes = notes,
            revisit = revisit,
            updatedAtIso = iso,
            updatedAtMillis = millis,
            createdAtIso = createdAt?.takeIf { it.isNotBlank() },
        )
    }

    companion object {
        private const val TABLE_PROFILES = "profiles"
        private const val TABLE_USER_PROGRESS = "user_progress"
        private const val RPC_REPLACE_PROGRESS_FROM_BACKUP = "replace_user_progress_from_backup"
        private const val FETCH_BY_IDS_CHUNK_SIZE = 100
        private const val UPSERT_CHUNK_SIZE = 50
        private const val MAX_PAGE_SIZE = 500
        private const val REALTIME_INITIAL_RECONNECT_MS = 2_000L
        private const val REALTIME_MAX_RECONNECT_MS = 30_000L
    }
}
