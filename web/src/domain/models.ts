import type { ProblemId } from './bigintJson';

/**
 * Exact workbook ProblemStatus storage values verified against Android ProblemStatus.kt
 * and supabase/migrations/001_initial_schema.sql CHECK constraints.
 */
export const PROBLEM_STATUSES = [
  'Not Attempted',
  "Tried (couldn't think of logic)",
  "Logic Done (couldn't code)",
  'Code Done (but has error)',
  'Done',
] as const;

export type ProblemStatus = (typeof PROBLEM_STATUSES)[number];

export const DEFAULT_PROBLEM_STATUS: ProblemStatus = 'Not Attempted';

export function normalizeProblemStatus(raw: string | null | undefined): ProblemStatus {
  const trimmed = (raw ?? '').trim();
  return (PROBLEM_STATUSES as readonly string[]).includes(trimmed)
    ? (trimmed as ProblemStatus)
    : DEFAULT_PROBLEM_STATUS;
}

/**
 * Exact workbook RevisitStatus storage values verified against Android RevisitStatus.kt
 * and supabase/migrations/001_initial_schema.sql CHECK constraints.
 */
export const REVISIT_STATUSES = [
  'Not Attempted',
  'Revisit',
  'Can Revisit',
  'No Revisit Required',
] as const;

export type RevisitStatus = (typeof REVISIT_STATUSES)[number];

export const DEFAULT_REVISIT_STATUS: RevisitStatus = 'Not Attempted';

export function normalizeRevisitStatus(raw: string | null | undefined): RevisitStatus {
  const trimmed = (raw ?? '').trim();
  return (REVISIT_STATUSES as readonly string[]).includes(trimmed)
    ? (trimmed as RevisitStatus)
    : DEFAULT_REVISIT_STATUS;
}

export const SYNC_DIRTY_FIELDS = {
  STATUS: 'STATUS',
  REVISIT: 'REVISIT',
  NOTES: 'NOTES',
  ALL: 'STATUS,REVISIT,NOTES',
} as const;

export function mergeDirtyFields(existing: string | null | undefined, added: string): string {
  const tokens = new Set<string>();
  for (const part of (existing ?? '').split(',')) {
    const trimmed = part.trim();
    if (trimmed) tokens.add(trimmed);
  }
  for (const part of added.split(',')) {
    const trimmed = part.trim();
    if (trimmed) tokens.add(trimmed);
  }
  return tokens.size === 0 ? SYNC_DIRTY_FIELDS.ALL : Array.from(tokens).join(',');
}

export function dirtyFieldsIncludeNotes(dirtyFields: string | null | undefined): boolean {
  const tokens = (dirtyFields ?? '').split(',').map((t) => t.trim());
  return tokens.includes(SYNC_DIRTY_FIELDS.NOTES) || tokens.includes('ALL');
}

export interface MasterProblem {
  problemId: ProblemId;
  orderIndex: number;
  serialNo: number;
  subSerialNo: string;
  phase: string;
  topic: string;
  subtopic: string;
  problemName: string;
  problemUrl: string | null;
  platform: string;
  difficulty: string;
}

export interface UserProgressRecord {
  userId: string;
  problemId: ProblemId;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  createdAtIso: string | null;
  updatedAtIso: string;
  updatedAtMs: number;
}

export interface CloudProgressRecord {
  supabaseUserId: string;
  problemId: ProblemId;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  createdAtIso: string | null;
  updatedAtIso: string;
  updatedAtMs: number;
}

export type PendingQueueStatus = 'PENDING' | 'IN_PROGRESS' | 'FAILED' | 'AUTH_REQUIRED';

export interface PendingMutationRecord {
  userId: string;
  problemId: ProblemId;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  dirtyFields: string;
  localUpdatedAtMs: number;
  /** Authoritative replacement-generation counter under which this local mutation was created. */
  baseReplaceVersion: string;
  queueStatus: PendingQueueStatus;
  retryCount: number;
  nextRetryAtMs: number;
  lastError: string | null;
  createdAtMs: number;
  updatedAtMs: number;
}

/**
 * Preserved snapshot of an offline edit created under an older replacement generation
 * (`baseReplaceVersion < cloud.progress_replace_version`). Never auto-uploaded and never
 * silently deleted — requires an explicit user recovery decision (Re-apply & Sync or Discard).
 */
export interface QuarantinedOfflineEdit {
  userId: string;
  problemId: ProblemId;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  dirtyFields: string;
  localUpdatedAtMs: number;
  baseReplaceVersion: string;
  supersededByReplaceVersion: string;
  quarantinedAtMs: number;
}

export interface PendingProfileEdit {
  username?: string;
  updatedAtMs: number;
}

export interface UserSyncMeta {
  userId: string;
  username: string;
  email: string;
  dateOfBirth: string;
  fullName: string;
  lastPulledAtIso: string | null;
  reconciledReplaceVersion: string;
  progressReplacedAtIso: string | null;
  lastSyncedAtMs: number | null;
  lastSyncError: string | null;
  authExpired: boolean;
  pendingProfileEdit: PendingProfileEdit | null;
}

export interface UserProfile {
  id: string;
  email: string;
  username: string;
  fullName: string;
  dateOfBirth: string;
  progressReplaceVersion: string;
  progressReplacedAtIso: string | null;
}

export type SyncStatus =
  | 'SYNCED'
  | 'SYNCING'
  | 'PENDING_CHANGES'
  | 'OFFLINE'
  | 'SYNC_FAILED'
  | 'AUTH_EXPIRED';

export type RealtimeConnectionState = 'CONNECTED' | 'CONNECTING' | 'RECONNECTING' | 'DISCONNECTED';

export interface SyncStatusSnapshot {
  status: SyncStatus;
  isOnline: boolean;
  isSyncing: boolean;
  realtimeState: RealtimeConnectionState;
  pendingCount: number;
  failedCount: number;
  supersededOfflineEditCount: number;
  reconciledReplaceVersion: string;
  lastSyncedAtMs: number | null;
  errorMessage: string | null;
  authExpired: boolean;
}
