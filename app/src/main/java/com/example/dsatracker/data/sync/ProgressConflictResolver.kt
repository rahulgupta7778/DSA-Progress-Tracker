package com.example.dsatracker.data.sync

import com.example.dsatracker.data.entities.SyncDirtyFields
import com.example.dsatracker.data.entities.UserProgressEntity
import com.example.dsatracker.data.remote.CloudProgressRecord
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus

enum class ConflictWinner {
    LOCAL,
    CLOUD,
    MERGED,
}

data class ConflictResolution(
    val winner: ConflictWinner,
    val status: String,
    val notes: String,
    val revisit: String,
    val resolvedUpdatedAtMillis: Long,
    val requiresUpload: Boolean,
    val requiresLocalUpdate: Boolean,
    val wasConflict: Boolean,
)

/**
 * Deterministic, lossless conflict resolver for two-way progress synchronization.
 *
 * Strategy:
 * 1. Non-conflict fast paths:
 *    - Missing local row or untouched local default row (with no pending edit) always accepts cloud.
 *    - Missing cloud row uploads local.
 *    - Without a pending local edit, newer-or-equal cloud timestamp updates local.
 * 2. Concurrent conflict (both an unsynchronized local edit and an existing cloud row):
 *    - Compare modification timestamps (`localUpdatedAtMillis` vs authoritative `cloud.updatedAtMillis`).
 *    - Latest timestamp wins for status and revisit, preventing stale offline edits from overwriting newer cloud state.
 *    - If timestamps are equal (indistinguishable), apply a deterministic tie-breaker:
 *      (a) higher ProblemStatus progress rank (Done > Code Done > Logic Done > Tried > Not Attempted),
 *      (b) higher RevisitStatus rank (Revisit > Can Revisit > No Revisit Required > Not Attempted),
 *      (c) server-authoritative cloud value.
 * 3. Lossless notes preservation:
 *    - Distinct non-blank notes from both devices are never silently discarded; they are merged
 *      deterministically (winner note first, followed by a stable divider and the other note).
 *    - If one side did not touch notes during an edit (tracked via dirtyFields), the other side's
 *      non-blank notes are preserved. Explicit local note clearing is respected only when local
 *      explicitly edited notes and is strictly newer than cloud.
 */
object ProgressConflictResolver {

    const val MERGED_NOTE_DIVIDER = "\n\n--- Synced note ---\n"

    fun resolve(
        local: UserProgressEntity?,
        cloud: CloudProgressRecord?,
        hasPendingLocalChange: Boolean,
        localDirtyFields: String? = SyncDirtyFields.ALL,
        pendingLocalUpdatedAtMillis: Long? = null,
    ): ConflictResolution {
        if (local == null && cloud == null) {
            return ConflictResolution(
                winner = ConflictWinner.CLOUD,
                status = ProblemStatus.NOT_ATTEMPTED.storageValue,
                notes = "",
                revisit = RevisitStatus.NOT_ATTEMPTED.storageValue,
                resolvedUpdatedAtMillis = 0L,
                requiresUpload = false,
                requiresLocalUpdate = false,
                wasConflict = false,
            )
        }

        if (local == null && cloud != null) {
            return ConflictResolution(
                winner = ConflictWinner.CLOUD,
                status = normalizeStatus(cloud.status),
                notes = cloud.notes,
                revisit = normalizeRevisit(cloud.revisit),
                resolvedUpdatedAtMillis = cloud.updatedAtMillis,
                requiresUpload = false,
                requiresLocalUpdate = true,
                wasConflict = false,
            )
        }

        val localRow = local!!
        val normalizedLocalStatus = normalizeStatus(localRow.status)
        val normalizedLocalRevisit = normalizeRevisit(localRow.revisit)
        val localTimestamp = maxOf(localRow.updatedAt, pendingLocalUpdatedAtMillis ?: 0L)

        if (cloud == null) {
            return ConflictResolution(
                winner = ConflictWinner.LOCAL,
                status = normalizedLocalStatus,
                notes = localRow.notes,
                revisit = normalizedLocalRevisit,
                resolvedUpdatedAtMillis = localTimestamp,
                requiresUpload = hasPendingLocalChange,
                requiresLocalUpdate = false,
                wasConflict = false,
            )
        }

        val normalizedCloudStatus = normalizeStatus(cloud.status)
        val normalizedCloudRevisit = normalizeRevisit(cloud.revisit)

        // Identical payload: align timestamps cleanly without redundant uploads.
        if (normalizedLocalStatus == normalizedCloudStatus &&
            normalizedLocalRevisit == normalizedCloudRevisit &&
            localRow.notes == cloud.notes
        ) {
            val alignedTimestamp = maxOf(localTimestamp, cloud.updatedAtMillis)
            return ConflictResolution(
                winner = ConflictWinner.CLOUD,
                status = normalizedCloudStatus,
                notes = cloud.notes,
                revisit = normalizedCloudRevisit,
                resolvedUpdatedAtMillis = alignedTimestamp,
                requiresUpload = false,
                requiresLocalUpdate = localRow.updatedAt != alignedTimestamp,
                wasConflict = false,
            )
        }

        // Fast path when no unsynchronized local edit is pending.
        if (!hasPendingLocalChange) {
            val acceptCloud = isUntouchedDefault(localRow) || cloud.updatedAtMillis >= localTimestamp
            return if (acceptCloud) {
                ConflictResolution(
                    winner = ConflictWinner.CLOUD,
                    status = normalizedCloudStatus,
                    notes = cloud.notes,
                    revisit = normalizedCloudRevisit,
                    resolvedUpdatedAtMillis = cloud.updatedAtMillis,
                    requiresUpload = false,
                    requiresLocalUpdate = true,
                    wasConflict = false,
                )
            } else {
                // Local has a newer synced value than an older cloud snapshot; never regress local.
                ConflictResolution(
                    winner = ConflictWinner.LOCAL,
                    status = normalizedLocalStatus,
                    notes = localRow.notes,
                    revisit = normalizedLocalRevisit,
                    resolvedUpdatedAtMillis = localTimestamp,
                    requiresUpload = false,
                    requiresLocalUpdate = false,
                    wasConflict = false,
                )
            }
        }

        // True concurrent conflict: both an unsynchronized local edit and a cloud row exist.
        val localWinsPrimary = choosePrimaryWinnerIsLocal(
            localTimestamp = localTimestamp,
            cloudTimestamp = cloud.updatedAtMillis,
            localStatus = ProblemStatus.fromStorageValue(normalizedLocalStatus),
            cloudStatus = ProblemStatus.fromStorageValue(normalizedCloudStatus),
            localRevisit = RevisitStatus.fromStorageValue(normalizedLocalRevisit),
            cloudRevisit = RevisitStatus.fromStorageValue(normalizedCloudRevisit),
        )

        val chosenStatus = if (localWinsPrimary) normalizedLocalStatus else normalizedCloudStatus
        val chosenRevisit = if (localWinsPrimary) normalizedLocalRevisit else normalizedCloudRevisit
        val chosenNotes = mergeNotesLosslessly(
            localNotes = localRow.notes,
            cloudNotes = cloud.notes,
            localWinsPrimary = localWinsPrimary,
            localTouchedNotes = SyncDirtyFields.includesNotes(localDirtyFields),
        )

        val differsFromCloud = chosenStatus != normalizedCloudStatus ||
            chosenRevisit != normalizedCloudRevisit ||
            chosenNotes != cloud.notes
        val differsFromLocal = chosenStatus != normalizedLocalStatus ||
            chosenRevisit != normalizedLocalRevisit ||
            chosenNotes != localRow.notes

        val winner = when {
            differsFromCloud && differsFromLocal -> ConflictWinner.MERGED
            localWinsPrimary && differsFromCloud -> ConflictWinner.LOCAL
            !differsFromCloud -> ConflictWinner.CLOUD
            else -> ConflictWinner.MERGED
        }

        return ConflictResolution(
            winner = winner,
            status = chosenStatus,
            notes = chosenNotes,
            revisit = chosenRevisit,
            resolvedUpdatedAtMillis = maxOf(localTimestamp, cloud.updatedAtMillis),
            requiresUpload = differsFromCloud,
            requiresLocalUpdate = differsFromLocal || localRow.updatedAt < cloud.updatedAtMillis,
            wasConflict = true,
        )
    }

    fun isUntouchedDefault(entity: UserProgressEntity): Boolean {
        return ProblemStatus.fromStorageValue(entity.status) == ProblemStatus.NOT_ATTEMPTED &&
            RevisitStatus.fromStorageValue(entity.revisit) == RevisitStatus.NOT_ATTEMPTED &&
            entity.notes.isBlank()
    }

    private fun choosePrimaryWinnerIsLocal(
        localTimestamp: Long,
        cloudTimestamp: Long,
        localStatus: ProblemStatus,
        cloudStatus: ProblemStatus,
        localRevisit: RevisitStatus,
        cloudRevisit: RevisitStatus,
    ): Boolean {
        if (localTimestamp != cloudTimestamp) {
            return localTimestamp > cloudTimestamp
        }
        // Deterministic tie-breaker when timestamps are indistinguishable:
        // 1. Higher ProblemStatus progression rank
        val statusDiff = statusRank(localStatus) - statusRank(cloudStatus)
        if (statusDiff != 0) return statusDiff > 0
        // 2. Higher RevisitStatus priority rank
        val revisitDiff = revisitRank(localRevisit) - revisitRank(cloudRevisit)
        if (revisitDiff != 0) return revisitDiff > 0
        // 3. Server-authoritative cloud tie-breaker
        return false
    }

    internal fun mergeNotesLosslessly(
        localNotes: String,
        cloudNotes: String,
        localWinsPrimary: Boolean,
        localTouchedNotes: Boolean,
    ): String {
        val localTrimmed = localNotes.trim()
        val cloudTrimmed = cloudNotes.trim()

        if (localTrimmed == cloudTrimmed) {
            return if (localWinsPrimary) localNotes else cloudNotes
        }
        if (localTrimmed.isEmpty()) {
            // Respect explicit local clear ONLY when local explicitly modified notes and won.
            return if (localWinsPrimary && localTouchedNotes) "" else cloudNotes
        }
        if (cloudTrimmed.isEmpty()) {
            // Never discard a non-empty local note during a concurrent status-only cloud update.
            return localNotes
        }
        // If one note already contains the other (idempotent re-sync), keep the richer superset.
        if (localTrimmed.contains(cloudTrimmed)) return localNotes
        if (cloudTrimmed.contains(localTrimmed)) return cloudNotes

        return if (localWinsPrimary) {
            "$localTrimmed$MERGED_NOTE_DIVIDER$cloudTrimmed"
        } else {
            "$cloudTrimmed$MERGED_NOTE_DIVIDER$localTrimmed"
        }
    }

    private fun statusRank(status: ProblemStatus): Int = when (status) {
        ProblemStatus.NOT_ATTEMPTED -> 0
        ProblemStatus.TRIED -> 1
        ProblemStatus.LOGIC_DONE -> 2
        ProblemStatus.CODE_DONE -> 3
        ProblemStatus.DONE -> 4
    }

    private fun revisitRank(revisit: RevisitStatus): Int = when (revisit) {
        RevisitStatus.NOT_ATTEMPTED -> 0
        RevisitStatus.NO_REVISIT_REQUIRED -> 1
        RevisitStatus.CAN_REVISIT -> 2
        RevisitStatus.REVISIT -> 3
    }

    private fun normalizeStatus(raw: String): String =
        ProblemStatus.fromStorageValue(raw).storageValue

    private fun normalizeRevisit(raw: String): String =
        RevisitStatus.fromStorageValue(raw).storageValue
}
