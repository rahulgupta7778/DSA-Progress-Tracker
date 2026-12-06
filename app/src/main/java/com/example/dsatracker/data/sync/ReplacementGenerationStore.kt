package com.example.dsatracker.data.sync

import com.example.dsatracker.data.preferences.AppPreferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Snapshot of a locally queued offline mutation that was created under an older replacement
 * generation than the current cloud `profiles.progress_replace_version`.
 *
 * Preserved safely so Replace Restore is never silently overridden by stale offline edits AND
 * the user's offline work is never silently discarded without an explicit recovery decision.
 */
@Serializable
data class QuarantinedOfflineEdit(
    @SerialName("problem_id")
    val problemId: Long,
    @SerialName("status")
    val status: String,
    @SerialName("notes")
    val notes: String,
    @SerialName("revisit")
    val revisit: String,
    @SerialName("dirty_fields")
    val dirtyFields: String,
    @SerialName("local_updated_at")
    val localUpdatedAtMillis: Long,
    @SerialName("base_replace_version")
    val baseReplaceVersion: Long,
    @SerialName("superseded_by_replace_version")
    val supersededByReplaceVersion: Long,
)

/**
 * Persists per-user replacement-generation state without requiring Room schema changes:
 * - Last reconciled cloud `profiles.progress_replace_version`
 * - Per-problem `base_replace_version` for pending local mutations
 * - Preserved old-generation offline edits awaiting explicit user recovery (Re-apply or Discard)
 */
interface ReplacementGenerationStore {
    suspend fun getReconciledReplaceVersion(userId: Long): Long
    suspend fun setReconciledReplaceVersion(userId: Long, version: Long)

    suspend fun getPendingMutationGeneration(userId: Long, problemId: Long): Long?
    suspend fun recordPendingMutationGeneration(userId: Long, problemId: Long, baseReplaceVersion: Long)
    suspend fun clearPendingMutationGeneration(userId: Long, problemId: Long)
    suspend fun clearAllPendingMutationGenerations(userId: Long)

    fun observeQuarantinedEdits(userId: Long): Flow<List<QuarantinedOfflineEdit>>
    suspend fun getQuarantinedEdits(userId: Long): List<QuarantinedOfflineEdit>
    suspend fun upsertQuarantinedEdits(userId: Long, edits: List<QuarantinedOfflineEdit>)
    suspend fun clearQuarantinedEdits(userId: Long)

    suspend fun clearAllForUser(userId: Long)
}

class DataStoreReplacementGenerationStore(
    private val preferencesDataStore: AppPreferencesDataStore,
) : ReplacementGenerationStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val mapSerializer = MapSerializer(Long.serializer(), Long.serializer())
    private val quarantineSerializer = ListSerializer(QuarantinedOfflineEdit.serializer())

    override suspend fun getReconciledReplaceVersion(userId: Long): Long {
        return preferencesDataStore.getReconciledReplaceVersion(userId)
    }

    override suspend fun setReconciledReplaceVersion(userId: Long, version: Long) {
        preferencesDataStore.setReconciledReplaceVersion(userId, version.coerceAtLeast(0L))
    }

    override suspend fun getPendingMutationGeneration(userId: Long, problemId: Long): Long? {
        val raw = preferencesDataStore.getPendingMutationGenerationsJson(userId) ?: return null
        val map = decodeGenerationMap(raw)
        return map[problemId]
    }

    override suspend fun recordPendingMutationGeneration(
        userId: Long,
        problemId: Long,
        baseReplaceVersion: Long,
    ) {
        preferencesDataStore.updatePendingMutationGenerationsJson(userId) { raw ->
            val map = decodeGenerationMap(raw).toMutableMap()
            map[problemId] = baseReplaceVersion.coerceAtLeast(0L)
            json.encodeToString(mapSerializer, map)
        }
    }

    override suspend fun clearPendingMutationGeneration(userId: Long, problemId: Long) {
        preferencesDataStore.updatePendingMutationGenerationsJson(userId) { raw ->
            val map = decodeGenerationMap(raw).toMutableMap()
            if (map.remove(problemId) == null) {
                raw
            } else if (map.isEmpty()) {
                null
            } else {
                json.encodeToString(mapSerializer, map)
            }
        }
    }

    override suspend fun clearAllPendingMutationGenerations(userId: Long) {
        preferencesDataStore.clearPendingMutationGenerations(userId)
    }

    override fun observeQuarantinedEdits(userId: Long): Flow<List<QuarantinedOfflineEdit>> {
        return preferencesDataStore.observeQuarantinedOfflineEditsJson(userId).map { raw ->
            decodeQuarantinedList(raw)
        }
    }

    override suspend fun getQuarantinedEdits(userId: Long): List<QuarantinedOfflineEdit> {
        return observeQuarantinedEdits(userId).first()
    }

    override suspend fun upsertQuarantinedEdits(userId: Long, edits: List<QuarantinedOfflineEdit>) {
        if (edits.isEmpty()) return
        preferencesDataStore.updateQuarantinedOfflineEditsJson(userId) { raw ->
            val byProblem = decodeQuarantinedList(raw).associateBy { it.problemId }.toMutableMap()
            edits.forEach { incoming ->
                byProblem[incoming.problemId] = incoming
            }
            val merged = byProblem.values.sortedBy { it.problemId }
            json.encodeToString(quarantineSerializer, merged)
        }
    }

    override suspend fun clearQuarantinedEdits(userId: Long) {
        preferencesDataStore.clearQuarantinedOfflineEdits(userId)
    }

    override suspend fun clearAllForUser(userId: Long) {
        preferencesDataStore.clearReplacementGenerationState(userId)
    }

    private fun decodeGenerationMap(raw: String?): Map<Long, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString(mapSerializer, raw) }.getOrDefault(emptyMap())
    }

    private fun decodeQuarantinedList(raw: String?): List<QuarantinedOfflineEdit> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(quarantineSerializer, raw) }.getOrDefault(emptyList())
    }
}

/**
 * Thread-safe in-memory implementation used in JVM unit tests and as a non-breaking default.
 */
class InMemoryReplacementGenerationStore : ReplacementGenerationStore {
    private val reconciledVersions = mutableMapOf<Long, Long>()
    private val pendingGenerations = mutableMapOf<Long, MutableMap<Long, Long>>()
    private val quarantinedState = MutableStateFlow<Map<Long, List<QuarantinedOfflineEdit>>>(emptyMap())

    override suspend fun getReconciledReplaceVersion(userId: Long): Long =
        synchronized(this) { reconciledVersions[userId] ?: 0L }

    override suspend fun setReconciledReplaceVersion(userId: Long, version: Long) {
        synchronized(this) { reconciledVersions[userId] = version.coerceAtLeast(0L) }
    }

    override suspend fun getPendingMutationGeneration(userId: Long, problemId: Long): Long? =
        synchronized(this) { pendingGenerations[userId]?.get(problemId) }

    override suspend fun recordPendingMutationGeneration(
        userId: Long,
        problemId: Long,
        baseReplaceVersion: Long,
    ) {
        synchronized(this) {
            pendingGenerations.getOrPut(userId) { mutableMapOf() }[problemId] =
                baseReplaceVersion.coerceAtLeast(0L)
        }
    }

    override suspend fun clearPendingMutationGeneration(userId: Long, problemId: Long) {
        synchronized(this) {
            pendingGenerations[userId]?.remove(problemId)
        }
    }

    override suspend fun clearAllPendingMutationGenerations(userId: Long) {
        synchronized(this) {
            pendingGenerations.remove(userId)
        }
    }

    override fun observeQuarantinedEdits(userId: Long): Flow<List<QuarantinedOfflineEdit>> =
        quarantinedState.map { it[userId].orEmpty() }

    override suspend fun getQuarantinedEdits(userId: Long): List<QuarantinedOfflineEdit> =
        quarantinedState.value[userId].orEmpty()

    override suspend fun upsertQuarantinedEdits(userId: Long, edits: List<QuarantinedOfflineEdit>) {
        if (edits.isEmpty()) return
        quarantinedState.update { current ->
            val existing = current[userId].orEmpty().associateBy { it.problemId }.toMutableMap()
            edits.forEach { existing[it.problemId] = it }
            current + (userId to existing.values.sortedBy { it.problemId })
        }
    }

    override suspend fun clearQuarantinedEdits(userId: Long) {
        quarantinedState.update { current -> current - userId }
    }

    override suspend fun clearAllForUser(userId: Long) {
        synchronized(this) {
            reconciledVersions.remove(userId)
            pendingGenerations.remove(userId)
        }
        quarantinedState.update { current -> current - userId }
    }
}
