import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  dirtyFieldsIncludeNotes,
  normalizeProblemStatus,
  normalizeRevisitStatus,
  type CloudProgressRecord,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from './models';

export type ConflictWinner = 'LOCAL' | 'CLOUD' | 'MERGED' | 'IDENTICAL';

export interface ProgressConflictResolution {
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  resolvedUpdatedAtMs: number;
  winner: ConflictWinner;
  requiresLocalUpdate: boolean;
  requiresUpload: boolean;
  wasConflict: boolean;
}

/**
 * Exact deterministic divider verified in Android ProgressConflictResolver.kt.
 */
export const MERGED_NOTE_DIVIDER = '\n\n--- Synced note ---\n';

export function isUntouchedDefault(local: Pick<UserProgressRecord, 'status' | 'revisit' | 'notes'>): boolean {
  return (
    normalizeProblemStatus(local.status) === DEFAULT_PROBLEM_STATUS &&
    normalizeRevisitStatus(local.revisit) === DEFAULT_REVISIT_STATUS &&
    local.notes.trim().length === 0
  );
}

/**
 * Byte-for-byte deterministic TypeScript port of Android `ProgressConflictResolver.resolve(...)`.
 *
 * Guarantees that Android and Web converge to the exact same final state for every
 * concurrent edit, offline conflict, tie-breaker, and lossless note merge.
 */
export function resolveProgressConflict(params: {
  local: UserProgressRecord | null;
  cloud: CloudProgressRecord | null;
  hasPendingLocalChange: boolean;
  localDirtyFields?: string | null;
  pendingLocalUpdatedAtMs?: number | null;
}): ProgressConflictResolution {
  const { local, cloud, hasPendingLocalChange, localDirtyFields, pendingLocalUpdatedAtMs } = params;

  if (local === null && cloud === null) {
    return {
      status: DEFAULT_PROBLEM_STATUS,
      notes: '',
      revisit: DEFAULT_REVISIT_STATUS,
      resolvedUpdatedAtMs: 0,
      winner: 'IDENTICAL',
      requiresLocalUpdate: false,
      requiresUpload: false,
      wasConflict: false,
    };
  }

  if (local === null && cloud !== null) {
    return {
      status: normalizeProblemStatus(cloud.status),
      notes: cloud.notes,
      revisit: normalizeRevisitStatus(cloud.revisit),
      resolvedUpdatedAtMs: cloud.updatedAtMs,
      winner: 'CLOUD',
      requiresLocalUpdate: true,
      requiresUpload: false,
      wasConflict: false,
    };
  }

  if (local !== null && cloud === null) {
    const localTimestamp = Math.max(local.updatedAtMs, pendingLocalUpdatedAtMs ?? local.updatedAtMs);
    return {
      status: normalizeProblemStatus(local.status),
      notes: local.notes,
      revisit: normalizeRevisitStatus(local.revisit),
      resolvedUpdatedAtMs: localTimestamp,
      winner: 'LOCAL',
      requiresLocalUpdate: false,
      requiresUpload: hasPendingLocalChange,
      wasConflict: false,
    };
  }

  const localRow = local!;
  const cloudRow = cloud!;

  const localStatus = normalizeProblemStatus(localRow.status);
  const localRevisit = normalizeRevisitStatus(localRow.revisit);
  const localNotes = localRow.notes;

  const cloudStatus = normalizeProblemStatus(cloudRow.status);
  const cloudRevisit = normalizeRevisitStatus(cloudRow.revisit);
  const cloudNotes = cloudRow.notes;

  const localTimestamp = Math.max(localRow.updatedAtMs, pendingLocalUpdatedAtMs ?? localRow.updatedAtMs);
  const cloudTimestamp = cloudRow.updatedAtMs;

  // Identical normalized values -> align timestamp without unnecessary upload or echo loop.
  if (
    localStatus === cloudStatus &&
    localRevisit === cloudRevisit &&
    localNotes.trim() === cloudNotes.trim()
  ) {
    const maxTs = Math.max(localTimestamp, cloudTimestamp);
    return {
      status: cloudStatus,
      notes: cloudNotes.length >= localNotes.length ? cloudNotes : localNotes,
      revisit: cloudRevisit,
      resolvedUpdatedAtMs: maxTs,
      winner: 'IDENTICAL',
      requiresLocalUpdate: localRow.updatedAtMs < maxTs || localRow.notes !== cloudNotes,
      requiresUpload: false,
      wasConflict: false,
    };
  }

  // No pending local edit -> accept cloud when local is untouched default or cloud is >= local.
  if (!hasPendingLocalChange) {
    const cloudShouldApply = isUntouchedDefault(localRow) || cloudTimestamp >= localTimestamp;
    if (cloudShouldApply) {
      return {
        status: cloudStatus,
        notes: cloudNotes,
        revisit: cloudRevisit,
        resolvedUpdatedAtMs: cloudTimestamp,
        winner: 'CLOUD',
        requiresLocalUpdate: true,
        requiresUpload: false,
        wasConflict: false,
      };
    }
    return {
      status: localStatus,
      notes: localNotes,
      revisit: localRevisit,
      resolvedUpdatedAtMs: localTimestamp,
      winner: 'LOCAL',
      requiresLocalUpdate: false,
      requiresUpload: false,
      wasConflict: false,
    };
  }

  // True concurrent conflict: both local pending edit and cloud row exist with different values.
  const localWinsPrimary = chooseLocalAsPrimaryWinner({
    localTimestamp,
    cloudTimestamp,
    localStatus,
    cloudStatus,
    localRevisit,
    cloudRevisit,
  });

  const winningStatus = localWinsPrimary ? localStatus : cloudStatus;
  const winningRevisit = localWinsPrimary ? localRevisit : cloudRevisit;
  const localTouchedNotes = dirtyFieldsIncludeNotes(localDirtyFields);

  const mergedNotes = mergeNotesLosslessly({
    localNotes,
    cloudNotes,
    localWinsPrimary,
    localTouchedNotes,
  });

  const resolvedTs = Math.max(localTimestamp, cloudTimestamp);

  const differsFromLocal =
    winningStatus !== localStatus ||
    winningRevisit !== localRevisit ||
    mergedNotes !== localNotes ||
    resolvedTs !== localRow.updatedAtMs;

  const differsFromCloud =
    winningStatus !== cloudStatus ||
    winningRevisit !== cloudRevisit ||
    mergedNotes !== cloudNotes;

  const notesWereCombined =
    mergedNotes !== localNotes &&
    mergedNotes !== cloudNotes &&
    mergedNotes.includes(MERGED_NOTE_DIVIDER);

  const winner: ConflictWinner = notesWereCombined
    ? 'MERGED'
    : localWinsPrimary
      ? 'LOCAL'
      : 'CLOUD';

  return {
    status: winningStatus,
    notes: mergedNotes,
    revisit: winningRevisit,
    resolvedUpdatedAtMs: resolvedTs,
    winner,
    requiresLocalUpdate: differsFromLocal,
    requiresUpload: differsFromCloud,
    wasConflict: true,
  };
}

export function mergeNotesLosslessly(params: {
  localNotes: string;
  cloudNotes: string;
  localWinsPrimary: boolean;
  localTouchedNotes: boolean;
}): string {
  const { localNotes, cloudNotes, localWinsPrimary, localTouchedNotes } = params;
  const localTrimmed = localNotes.trim();
  const cloudTrimmed = cloudNotes.trim();

  if (localTrimmed === cloudTrimmed) {
    return localWinsPrimary ? localNotes : cloudNotes;
  }
  if (localTrimmed.length === 0) {
    // Respect explicit local clear ONLY when local explicitly modified notes and won.
    return localWinsPrimary && localTouchedNotes ? '' : cloudNotes;
  }
  if (cloudTrimmed.length === 0) {
    // Never discard a non-empty local note during a concurrent status-only cloud update.
    return localNotes;
  }
  // Idempotent re-sync guard: if one note already contains the other, keep the richer superset.
  if (localTrimmed.includes(cloudTrimmed)) return localNotes;
  if (cloudTrimmed.includes(localTrimmed)) return cloudNotes;

  return localWinsPrimary
    ? `${localTrimmed}${MERGED_NOTE_DIVIDER}${cloudTrimmed}`
    : `${cloudTrimmed}${MERGED_NOTE_DIVIDER}${localTrimmed}`;
}

function chooseLocalAsPrimaryWinner(params: {
  localTimestamp: number;
  cloudTimestamp: number;
  localStatus: ProblemStatus;
  cloudStatus: ProblemStatus;
  localRevisit: RevisitStatus;
  cloudRevisit: RevisitStatus;
}): boolean {
  const {
    localTimestamp,
    cloudTimestamp,
    localStatus,
    cloudStatus,
    localRevisit,
    cloudRevisit,
  } = params;

  if (localTimestamp > cloudTimestamp) return true;
  if (cloudTimestamp > localTimestamp) return false;

  const localStatusRank = statusRank(localStatus);
  const cloudStatusRank = statusRank(cloudStatus);
  if (localStatusRank !== cloudStatusRank) {
    return localStatusRank > cloudStatusRank;
  }

  const localRevisitRank = revisitRank(localRevisit);
  const cloudRevisitRank = revisitRank(cloudRevisit);
  if (localRevisitRank !== cloudRevisitRank) {
    return localRevisitRank > cloudRevisitRank;
  }

  // Deterministic tie-break: server-authoritative cloud value wins.
  return false;
}

function statusRank(status: ProblemStatus): number {
  switch (status) {
    case 'Not Attempted':
      return 0;
    case "Tried (couldn't think of logic)":
      return 1;
    case "Logic Done (couldn't code)":
      return 2;
    case 'Code Done (but has error)':
      return 3;
    case 'Done':
      return 4;
  }
}

function revisitRank(revisit: RevisitStatus): number {
  switch (revisit) {
    case 'Not Attempted':
      return 0;
    case 'No Revisit Required':
      return 1;
    case 'Can Revisit':
      return 2;
    case 'Revisit':
      return 3;
  }
}
