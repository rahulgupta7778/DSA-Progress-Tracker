import {
  STRICT_INT64_SENTINEL,
  compareProblemIds,
  isValidPositiveInt64String,
  parseBackupJsonStrict,
  unquoteBigIntFieldsInJson,
  type ProblemId,
} from './bigintJson';
import {
  PROBLEM_STATUSES,
  REVISIT_STATUSES,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProfile,
} from './models';
import { epochMsToUtcIso, parseIsoToEpochMs } from './validators';

/**
 * Exact Phase 10 Manual JSON Backup Codec & 12-Point Validator.
 *
 * Verified field-by-field against Android:
 *   - BackupJsonCodecAndValidator.kt
 *   - BackupModels.kt
 *   - BackupRestoreEngine.kt
 *   - Phase10BackupRestoreTest.kt
 *
 * Guarantees bit-for-bit bidirectional compatibility between Android Kotlin Long and
 * Web JavaScript/TypeScript across all 19-digit BIGINT problem_ids.
 */

export const SUPPORTED_BACKUP_FORMAT_VERSION = 1;
export const BACKUP_APPLICATION_NAME = 'DSA Tracker';
export const BACKUP_APPLICATION_ID = 'com.example.dsatracker';
export const DEFAULT_ROADMAP_VERSION = 1;
export const ANDROID_COMPAT_DATABASE_SCHEMA_VERSION = 7;

const MIN_VALID_EPOCH_MS = 946_684_800_000; // 2000-01-01T00:00:00.000Z
const MAX_FUTURE_SKEW_MS = 86_400_000; // +24h clock skew allowance

const ALLOWED_STATUS_SET = new Set<string>(PROBLEM_STATUSES);
const ALLOWED_REVISIT_SET = new Set<string>(REVISIT_STATUSES);

export type BackupSyncSnapshotState =
  | 'CLOUD_CONFIRMED'
  | 'LOCAL_PENDING'
  | 'COMBINED_CLOUD_AND_LOCAL_PENDING'
  | 'LOCAL_ONLY';

export type RestoreMode = 'MERGE' | 'REPLACE';

export type AccountIdentityMatch =
  | 'EXACT_CLOUD_MATCH'
  | 'LOCAL_USERNAME_MATCH'
  | 'CLOUD_SESSION_EXPIRED'
  | 'DIFFERENT_ACCOUNT_MISMATCH';

export type BackupIssueType =
  | 'INVALID_FIELD_TYPE'
  | 'INVALID_STATUS'
  | 'INVALID_REVISIT'
  | 'CORRUPTED_TIMESTAMP'
  | 'DUPLICATE_PROBLEM_ID'
  | 'UNKNOWN_PROBLEM_ID';

export interface BackupRecordIssue {
  recordIndex: number;
  problemId: ProblemId | null;
  type: BackupIssueType;
  message: string;
}

export interface BackupProgressItemPayload {
  problem_id: ProblemId;
  serial_no: number;
  sub_serial_no: string;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  created_at: string;
  updated_at: string;
}

export interface ValidatedBackupProgressRecord {
  problemId: ProblemId;
  serialNo: number;
  subSerialNo: string;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
  createdAtIso: string;
  createdAtMs: number;
  updatedAtIso: string;
  updatedAtMs: number;
}

export interface BackupRestorePreview {
  backupFormatVersion: number;
  applicationName: string;
  backupCreatedAtIso: string;
  backupCreatedAtMs: number;
  roadmapVersion: number;
  databaseSchemaVersion: number;
  syncSnapshotState: string;
  backupSupabaseUserId: string | null;
  backupUsername: string;
  backupDateOfBirthIso: string | null;
  currentAccountUsername: string;
  currentAccountEmail: string;
  accountIdentityMatch: AccountIdentityMatch;
  canProceedWithRestore: boolean;
  totalProgressRecords: number;
  matchedProblemCount: number;
  unmatchedProblemCount: number;
  invalidRecordCount: number;
  duplicateProblemCount: number;
  issues: BackupRecordIssue[];
  validatedRecords: ValidatedBackupProgressRecord[];
}

export type BackupValidationResult =
  | { kind: 'valid'; preview: BackupRestorePreview }
  | { kind: 'invalid'; errorMessage: string };

export function suggestedBackupFileName(nowMs: number = Date.now()): string {
  const d = new Date(nowMs);
  const year = d.getUTCFullYear();
  const month = String(d.getUTCMonth() + 1).padStart(2, '0');
  const day = String(d.getUTCDate()).padStart(2, '0');
  return `DSA_Tracker_Backup_${year}-${month}-${day}.json`;
}

/**
 * Encodes a Phase 10 backup matching Android's exact JSON structure, key order, and
 * unquoted 64-bit integer literals for `problem_id` so Android's kotlinx.serialization
 * `Long` decoder parses Web-generated backups identically without precision loss.
 */
export function encodePhase10BackupJson(params: {
  profile: UserProfile;
  includeDateOfBirth: boolean;
  roadmapVersion?: number;
  databaseSchemaVersion?: number;
  syncSnapshotState: BackupSyncSnapshotState;
  pendingLocalChangesCount: number;
  progressItems: readonly BackupProgressItemPayload[];
  createdAtMs: number;
}): string {
  const sortedProgress = [...params.progressItems].sort((a, b) =>
    compareProblemIds(a.problem_id, b.problem_id),
  );

  const doc = {
    metadata: {
      backup_format_version: SUPPORTED_BACKUP_FORMAT_VERSION,
      application_name: BACKUP_APPLICATION_NAME,
      application_id: BACKUP_APPLICATION_ID,
      backup_created_at: epochMsToUtcIso(params.createdAtMs),
      roadmap_version: params.roadmapVersion ?? DEFAULT_ROADMAP_VERSION,
      database_schema_version:
        params.databaseSchemaVersion ?? ANDROID_COMPAT_DATABASE_SCHEMA_VERSION,
      sync_snapshot_state: params.syncSnapshotState,
      pending_local_changes_count: Math.max(0, Math.trunc(params.pendingLocalChangesCount)),
    },
    user: {
      supabase_user_id: params.profile.id || null,
      username: params.profile.username,
      date_of_birth:
        params.includeDateOfBirth && params.profile.dateOfBirth.trim().length > 0
          ? params.profile.dateOfBirth.trim()
          : null,
    },
    progress: sortedProgress,
  };

  const quotedJson = JSON.stringify(doc, null, 2);
  // Emit exact unquoted 64-bit JSON integer literals for problem_id (Android Kotlin Long parity).
  return unquoteBigIntFieldsInJson(quotedJson);
}

/**
 * Runs all 12 mandatory Phase 10 backup validations identically to Android's
 * `BackupJsonCodecAndValidator.validateAndBuildPreview`.
 */
export function validatePhase10BackupJson(params: {
  rawJson: string;
  currentProfile: UserProfile;
  activeSupabaseAuthUid: string | null;
  masterProblems: readonly MasterProblem[];
  nowMs?: number;
}): BackupValidationResult {
  const nowMs = params.nowMs ?? Date.now();

  // 12. Master roadmap availability
  if (params.masterProblems.length === 0) {
    return {
      kind: 'invalid',
      errorMessage:
        'The master DSA roadmap is not initialized yet. Please wait for the roadmap to load before restoring.',
    };
  }
  const masterById = new Map<ProblemId, MasterProblem>();
  for (const m of params.masterProblems) {
    masterById.set(m.problemId, m);
  }

  if (!params.rawJson || params.rawJson.trim().length === 0) {
    return { kind: 'invalid', errorMessage: 'The selected backup file is empty.' };
  }

  // 1. JSON syntax (using lossless strict 64-bit integer tokenizer)
  let rootElement: unknown;
  try {
    rootElement = parseBackupJsonStrict(params.rawJson);
  } catch {
    return { kind: 'invalid', errorMessage: 'The selected file is not valid JSON.' };
  }

  if (!isPlainObject(rootElement)) {
    return { kind: 'invalid', errorMessage: 'Backup root must be a JSON object.' };
  }

  // 4. Required top-level sections
  const metadataObj = rootElement.metadata;
  const userObj = rootElement.user;
  const progressArray = rootElement.progress;

  if (!isPlainObject(metadataObj)) {
    return { kind: 'invalid', errorMessage: "Backup is missing the required 'metadata' section." };
  }
  if (!isPlainObject(userObj)) {
    return { kind: 'invalid', errorMessage: "Backup is missing the required 'user' section." };
  }
  if (!Array.isArray(progressArray)) {
    return { kind: 'invalid', errorMessage: "Backup is missing the required 'progress' array." };
  }

  // 2. Backup format version (strict integer)
  const formatVersion = strictInt(metadataObj.backup_format_version);
  if (formatVersion === null) {
    return {
      kind: 'invalid',
      errorMessage: "Backup is missing a valid numeric 'backup_format_version'.",
    };
  }
  if (formatVersion !== SUPPORTED_BACKUP_FORMAT_VERSION) {
    return {
      kind: 'invalid',
      errorMessage: `Unsupported backup format version (${formatVersion}). This version of DSA Tracker supports format version ${SUPPORTED_BACKUP_FORMAT_VERSION}.`,
    };
  }

  // 3. Application name & identifier
  const appName = strictString(metadataObj.application_name)?.trim();
  const appId = strictString(metadataObj.application_id)?.trim();
  if (appName !== BACKUP_APPLICATION_NAME || appId !== BACKUP_APPLICATION_ID) {
    return {
      kind: 'invalid',
      errorMessage: 'This file does not appear to be a valid DSA Tracker backup.',
    };
  }

  // 4 & 6. Metadata timestamps & schema versions
  const backupCreatedAtIso = strictString(metadataObj.backup_created_at)?.trim();
  if (!backupCreatedAtIso) {
    return { kind: 'invalid', errorMessage: "Backup metadata is missing 'backup_created_at'." };
  }
  const backupCreatedAtMs = parseValidatedTimestamp(backupCreatedAtIso, nowMs);
  if (backupCreatedAtMs === null) {
    return {
      kind: 'invalid',
      errorMessage: 'Backup metadata contains a corrupted creation timestamp.',
    };
  }

  const roadmapVersion = strictInt(metadataObj.roadmap_version);
  if (roadmapVersion === null || roadmapVersion < 0) {
    return {
      kind: 'invalid',
      errorMessage: "Backup metadata is missing a valid 'roadmap_version'.",
    };
  }

  const dbSchemaVersion = strictInt(metadataObj.database_schema_version);
  if (dbSchemaVersion === null || dbSchemaVersion <= 0) {
    return {
      kind: 'invalid',
      errorMessage: "Backup metadata is missing a valid 'database_schema_version'.",
    };
  }

  const syncSnapshotState =
    strictString(metadataObj.sync_snapshot_state)?.trim() || 'UNKNOWN';

  // User identity fields
  const backupUsername = strictString(userObj.username)?.trim();
  if (!backupUsername) {
    return {
      kind: 'invalid',
      errorMessage: "Backup user section is missing a valid 'username'.",
    };
  }

  let backupSupabaseUserId: string | null = null;
  if ('supabase_user_id' in userObj && userObj.supabase_user_id !== null) {
    const rawUid = strictString(userObj.supabase_user_id);
    if (rawUid === null) {
      return {
        kind: 'invalid',
        errorMessage: "Backup 'supabase_user_id' has an invalid data type.",
      };
    }
    backupSupabaseUserId = rawUid.trim() || null;
  }

  let backupDob: string | null = null;
  if ('date_of_birth' in userObj && userObj.date_of_birth !== null) {
    const rawDob = strictString(userObj.date_of_birth);
    if (rawDob === null) {
      return {
        kind: 'invalid',
        errorMessage: "Backup 'date_of_birth' has an invalid data type.",
      };
    }
    backupDob = rawDob.trim() || null;
  }

  // 11. Authenticated user identity validation (NEVER trust backup user_id over active Supabase session)
  const accountIdentityMatch = evaluateAccountIdentityMatch({
    currentProfile: params.currentProfile,
    activeSupabaseAuthUid: params.activeSupabaseAuthUid,
    backupSupabaseUserId,
    backupUsername,
  });

  // 5, 6, 7, 8, 9, 10. Strict per-record validation
  const seenProblemIds = new Set<ProblemId>();
  const validatedRecords: ValidatedBackupProgressRecord[] = [];
  const issues: BackupRecordIssue[] = [];
  let unmatchedProblemCount = 0;
  let invalidRecordCount = 0;
  let duplicateProblemCount = 0;

  progressArray.forEach((element, index) => {
    if (!isPlainObject(element)) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId: null,
        type: 'INVALID_FIELD_TYPE',
        message: `Record #${index} is not a JSON object.`,
      });
      return;
    }

    const problemId = strictPositiveInt64(element.problem_id);
    if (problemId === null) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId: null,
        type: 'INVALID_FIELD_TYPE',
        message: `Record #${index} has a missing or invalid 'problem_id'.`,
      });
      return;
    }

    // 9. Duplicate problem_id detection
    if (seenProblemIds.has(problemId)) {
      invalidRecordCount += 1;
      duplicateProblemCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'DUPLICATE_PROBLEM_ID',
        message: `Duplicate entry for problem #${problemId} skipped.`,
      });
      return;
    }
    seenProblemIds.add(problemId);

    const serialNo = strictInt(element.serial_no);
    const subSerialNo = strictString(element.sub_serial_no);
    const status = strictString(element.status);
    const notes = strictString(element.notes);
    const revisit = strictString(element.revisit);
    const createdAtIso = strictString(element.created_at);
    const updatedAtIso = strictString(element.updated_at);

    if (
      serialNo === null ||
      serialNo < 0 ||
      subSerialNo === null ||
      status === null ||
      notes === null ||
      revisit === null ||
      createdAtIso === null ||
      updatedAtIso === null
    ) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'INVALID_FIELD_TYPE',
        message: `Problem #${problemId} has missing or mistyped required fields.`,
      });
      return;
    }

    // 7. Exact 5 status values
    if (!ALLOWED_STATUS_SET.has(status)) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'INVALID_STATUS',
        message: `Problem #${problemId} has an unsupported status value.`,
      });
      return;
    }

    // 8. Exact 4 revisit values
    if (!ALLOWED_REVISIT_SET.has(revisit)) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'INVALID_REVISIT',
        message: `Problem #${problemId} has an unsupported revisit value.`,
      });
      return;
    }

    // 6. Timestamp bounds
    const createdAtMs = parseValidatedTimestamp(createdAtIso, nowMs);
    const updatedAtMs = parseValidatedTimestamp(updatedAtIso, nowMs);
    if (createdAtMs === null || updatedAtMs === null) {
      invalidRecordCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'CORRUPTED_TIMESTAMP',
        message: `Problem #${problemId} has a corrupted timestamp.`,
      });
      return;
    }

    // 10. Master roadmap compatibility
    const masterProblem = masterById.get(problemId);
    if (!masterProblem) {
      unmatchedProblemCount += 1;
      issues.push({
        recordIndex: index,
        problemId,
        type: 'UNKNOWN_PROBLEM_ID',
        message: `Problem #${problemId} does not exist in the current master roadmap.`,
      });
      return;
    }

    validatedRecords.push({
      problemId,
      serialNo: masterProblem.serialNo,
      subSerialNo: masterProblem.subSerialNo,
      status: status as ProblemStatus,
      notes,
      revisit: revisit as RevisitStatus,
      createdAtIso,
      createdAtMs,
      updatedAtIso,
      updatedAtMs,
    });
  });

  const canProceedWithRestore =
    accountIdentityMatch === 'EXACT_CLOUD_MATCH' ||
    accountIdentityMatch === 'LOCAL_USERNAME_MATCH';

  return {
    kind: 'valid',
    preview: {
      backupFormatVersion: formatVersion,
      applicationName: appName,
      backupCreatedAtIso,
      backupCreatedAtMs,
      roadmapVersion,
      databaseSchemaVersion: dbSchemaVersion,
      syncSnapshotState,
      backupSupabaseUserId,
      backupUsername,
      backupDateOfBirthIso: backupDob,
      currentAccountUsername: params.currentProfile.username,
      currentAccountEmail: params.currentProfile.email,
      accountIdentityMatch,
      canProceedWithRestore,
      totalProgressRecords: progressArray.length,
      matchedProblemCount: validatedRecords.length,
      unmatchedProblemCount,
      invalidRecordCount,
      duplicateProblemCount,
      issues,
      validatedRecords,
    },
  };
}

function evaluateAccountIdentityMatch(params: {
  currentProfile: UserProfile;
  activeSupabaseAuthUid: string | null;
  backupSupabaseUserId: string | null;
  backupUsername: string;
}): AccountIdentityMatch {
  const { currentProfile, activeSupabaseAuthUid, backupSupabaseUserId, backupUsername } = params;

  if (!activeSupabaseAuthUid || activeSupabaseAuthUid !== currentProfile.id) {
    return 'CLOUD_SESSION_EXPIRED';
  }

  if (backupSupabaseUserId) {
    return backupSupabaseUserId === activeSupabaseAuthUid
      ? 'EXACT_CLOUD_MATCH'
      : 'DIFFERENT_ACCOUNT_MISMATCH';
  }

  // Backup exported from an offline local Android profile prior to cloud linking: require username match.
  return backupUsername.toLowerCase() === currentProfile.username.toLowerCase()
    ? 'LOCAL_USERNAME_MATCH'
    : 'DIFFERENT_ACCOUNT_MISMATCH';
}

function parseValidatedTimestamp(iso: string, nowMs: number): number | null {
  const parsed = parseIsoToEpochMs(iso);
  if (parsed === null) return null;
  if (parsed < MIN_VALID_EPOCH_MS) return null;
  if (parsed > nowMs + MAX_FUTURE_SKEW_MS) return null;
  return parsed;
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function strictString(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  if (value.startsWith(STRICT_INT64_SENTINEL)) return null;
  return value;
}

function strictInt(value: unknown): number | null {
  if (typeof value !== 'number') return null;
  if (!Number.isInteger(value) || value < -2147483648 || value > 2147483647) return null;
  return value;
}

function strictPositiveInt64(value: unknown): ProblemId | null {
  if (typeof value === 'string' && value.startsWith(STRICT_INT64_SENTINEL)) {
    const rawDigits = value.slice(STRICT_INT64_SENTINEL.length);
    if (!isValidPositiveInt64String(rawDigits)) return null;
    return BigInt(rawDigits).toString(10);
  }
  return null;
}
