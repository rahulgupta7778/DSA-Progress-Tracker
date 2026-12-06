import {
  formatReplaceVersion,
  parseReplaceVersion,
  type ProblemId,
} from '../domain/bigintJson';
import {
  ANDROID_COMPAT_DATABASE_SCHEMA_VERSION,
  DEFAULT_ROADMAP_VERSION,
  encodePhase10BackupJson,
  suggestedBackupFileName,
  validatePhase10BackupJson,
  type BackupProgressItemPayload,
  type BackupRestorePreview,
  type BackupSyncSnapshotState,
  type BackupValidationResult,
  type RestoreMode,
  type ValidatedBackupProgressRecord,
} from '../domain/backupCodec';
import { isUntouchedDefault, resolveProgressConflict } from '../domain/conflictResolver';
import {
  SYNC_DIRTY_FIELDS,
  type CloudProgressRecord,
  type UserProfile,
  type UserProgressRecord,
} from '../domain/models';
import { epochMsToUtcIso } from '../domain/validators';
import type { OfflineStorage } from './offlineDb';
import {
  CloudAuthExpiredError,
  mapSupabaseErrorMessage,
  type CloudProgressUploadItem,
  type WebCloudGateway,
} from './supabaseGateway';
import type { WebSyncEngine } from './webSyncEngine';

export interface PreparedWebBackupExport {
  suggestedFileName: string;
  jsonContent: string;
  recordCount: number;
  syncSnapshotState: BackupSyncSnapshotState;
  pendingLocalChangesCount: number;
  includesDateOfBirth: boolean;
  syncAttemptedBeforeExport: boolean;
  syncSucceededBeforeExport: boolean;
  syncWarningMessage: string | null;
}

export type WebBackupRestoreOutcome =
  | {
      kind: 'success';
      mode: RestoreMode;
      appliedCount: number;
      addedCount: number;
      updatedCount: number;
      skippedOlderOrIdenticalCount: number;
      skippedInvalidOrUnmatchedCount: number;
      cloudConfirmed: boolean;
      newReplaceVersion?: string;
    }
  | { kind: 'interrupted_after_cloud_commit'; message: string }
  | { kind: 'failure'; message: string };

const CLOUD_FETCH_PAGE_SIZE = 200;

/**
 * Web counterpart to Android `BackupRestoreEngine.kt`.
 *
 * Guarantees:
 * - Pre-export cloud sync attempt without discarding unsynchronized offline changes
 * - Strict live `auth.uid()` verification before any restore write
 * - Cloud-first transactional Merge and atomic Replace Restore (`replace_user_progress_from_backup`)
 * - Preserves replacement-generation counter (`progress_replace_version`) across Replace Restore
 *   so all other Android and Web devices reconcile deletions safely without resurrecting old edits.
 */
export class WebBackupEngine {
  private readonly storage: OfflineStorage;
  private readonly gateway: WebCloudGateway;
  private readonly syncEngine: WebSyncEngine;
  private readonly clock: () => number;

  constructor(params: {
    storage: OfflineStorage;
    gateway: WebCloudGateway;
    syncEngine: WebSyncEngine;
    clock?: () => number;
  }) {
    this.storage = params.storage;
    this.gateway = params.gateway;
    this.syncEngine = params.syncEngine;
    this.clock = params.clock ?? (() => Date.now());
  }

  async prepareBackupExport(params: {
    profile: UserProfile;
    includeDateOfBirth: boolean;
  }): Promise<PreparedWebBackupExport> {
    let syncSucceeded = false;
    let syncWarningMessage: string | null = null;

    const syncOutcome = await this.syncEngine.synchronizeUser(params.profile.id, {
      forceRetry: false,
      fullPull: true,
    });

    switch (syncOutcome.kind) {
      case 'success':
        syncSucceeded = true;
        break;
      case 'offline':
        syncWarningMessage =
          'Browser is offline. This backup includes your latest local progress and any unsynchronized changes.';
        break;
      case 'auth_expired':
        syncWarningMessage =
          'Cloud session is unavailable. This backup contains your local progress including any unsynchronized changes.';
        break;
      case 'transient_failure':
        syncWarningMessage =
          'Cloud sync could not finish before export. All pending local changes were preserved in this backup.';
        break;
    }

    const [nonDefaultRows, pendingQueue, meta, masterProblems] = await Promise.all([
      this.storage.getNonDefaultProgressForUser(params.profile.id),
      this.storage.getPendingMutationsForUser(params.profile.id),
      this.storage.getSyncMeta(params.profile.id),
      this.storage.getAllMasterProblems(),
    ]);

    const masterById = new Map(masterProblems.map((m) => [m.problemId, m]));
    const pendingCount = pendingQueue.length;

    const syncSnapshotState: BackupSyncSnapshotState =
      pendingCount === 0 && syncSucceeded
        ? 'CLOUD_CONFIRMED'
        : pendingCount > 0 && meta?.lastSyncedAtMs != null
          ? 'COMBINED_CLOUD_AND_LOCAL_PENDING'
          : 'LOCAL_PENDING';

    if (pendingCount > 0 && !syncWarningMessage) {
      syncWarningMessage = `This backup includes ${pendingCount} unsynchronized local change(s).`;
    }

    const progressItems: BackupProgressItemPayload[] = [];
    for (const row of nonDefaultRows) {
      const master = masterById.get(row.problemId);
      if (!master) continue;
      const updatedIso = row.updatedAtIso || epochMsToUtcIso(row.updatedAtMs);
      const createdIso = row.createdAtIso || updatedIso;
      progressItems.push({
        problem_id: row.problemId,
        serial_no: master.serialNo,
        sub_serial_no: master.subSerialNo,
        status: row.status,
        notes: row.notes,
        revisit: row.revisit,
        created_at: createdIso,
        updated_at: updatedIso,
      });
    }

    const now = this.clock();
    const jsonContent = encodePhase10BackupJson({
      profile: params.profile,
      includeDateOfBirth: params.includeDateOfBirth,
      roadmapVersion: DEFAULT_ROADMAP_VERSION,
      databaseSchemaVersion: ANDROID_COMPAT_DATABASE_SCHEMA_VERSION,
      syncSnapshotState,
      pendingLocalChangesCount: pendingCount,
      progressItems,
      createdAtMs: now,
    });

    return {
      suggestedFileName: suggestedBackupFileName(now),
      jsonContent,
      recordCount: progressItems.length,
      syncSnapshotState,
      pendingLocalChangesCount: pendingCount,
      includesDateOfBirth:
        params.includeDateOfBirth && params.profile.dateOfBirth.trim().length > 0,
      syncAttemptedBeforeExport: true,
      syncSucceededBeforeExport: syncSucceeded,
      syncWarningMessage,
    };
  }

  async validateBackupJson(params: {
    profile: UserProfile;
    rawJson: string;
  }): Promise<BackupValidationResult> {
    const [activeAuthUid, masterProblems] = await Promise.all([
      this.gateway.getActiveAuthUserId(),
      this.storage.getAllMasterProblems(),
    ]);

    return validatePhase10BackupJson({
      rawJson: params.rawJson,
      currentProfile: params.profile,
      activeSupabaseAuthUid: activeAuthUid,
      masterProblems,
      nowMs: this.clock(),
    });
  }

  async restoreFromPreview(params: {
    profile: UserProfile;
    preview: BackupRestorePreview;
    mode: RestoreMode;
  }): Promise<WebBackupRestoreOutcome> {
    const { profile, preview, mode } = params;
    const masterProblems = await this.storage.getAllMasterProblems();
    if (masterProblems.length === 0) {
      return {
        kind: 'failure',
        message: 'The master DSA roadmap is not loaded yet. Please refresh before restoring.',
      };
    }

    const activeAuthUid = await this.gateway.getActiveAuthUserId();
    if (!preview.canProceedWithRestore || !activeAuthUid || activeAuthUid !== profile.id) {
      return {
        kind: 'failure',
        message:
          preview.accountIdentityMatch === 'DIFFERENT_ACCOUNT_MISMATCH'
            ? `This backup belongs to a different account and cannot be restored into @${profile.username}.`
            : 'Your Supabase session expired. Sign in again before restoring this backup.',
      };
    }

    if (preview.backupSupabaseUserId && preview.backupSupabaseUserId !== activeAuthUid) {
      return {
        kind: 'failure',
        message: 'This backup belongs to a different Supabase account and cannot be restored here.',
      };
    }

    const validMasterIds = new Set(masterProblems.map((m) => m.problemId));
    const seen = new Set<ProblemId>();
    const cleanRecords: ValidatedBackupProgressRecord[] = [];
    for (const r of preview.validatedRecords) {
      if (validMasterIds.has(r.problemId) && !seen.has(r.problemId)) {
        seen.add(r.problemId);
        cleanRecords.push(r);
      }
    }

    const skippedInvalidOrUnmatched = preview.invalidRecordCount + preview.unmatchedProblemCount;

    if (mode === 'MERGE') {
      return this.executeMergeRestore(profile, cleanRecords, skippedInvalidOrUnmatched);
    }
    return this.executeReplaceRestore(profile, cleanRecords, skippedInvalidOrUnmatched);
  }

  private async executeMergeRestore(
    profile: UserProfile,
    records: readonly ValidatedBackupProgressRecord[],
    skippedInvalidOrUnmatched: number,
  ): Promise<WebBackupRestoreOutcome> {
    let cloudRowsByProblem: Map<ProblemId, CloudProgressRecord>;
    try {
      cloudRowsByProblem = await this.fetchAllCloudRows(profile.id);
    } catch (err) {
      return { kind: 'failure', message: formatRestoreError(err) };
    }

    const localMap = await this.storage.getProgressMapForUser(profile.id);
    let addedCount = 0;
    let updatedCount = 0;
    let skippedOlderOrIdenticalCount = 0;

    const uploadCandidates: CloudProgressUploadItem[] = [];
    const localTargets: UserProgressRecord[] = [];

    for (const backup of records) {
      const localRow = localMap.get(backup.problemId) ?? null;
      const cloudRow = cloudRowsByProblem.get(backup.problemId) ?? null;
      const effectiveCurrent = chooseEffectiveCurrent(localRow, cloudRow);

      if (!effectiveCurrent) {
        addedCount += 1;
        uploadCandidates.push({
          problemId: backup.problemId,
          status: backup.status,
          notes: backup.notes,
          revisit: backup.revisit,
        });
        localTargets.push({
          userId: profile.id,
          problemId: backup.problemId,
          status: backup.status,
          notes: backup.notes,
          revisit: backup.revisit,
          createdAtIso: backup.createdAtIso,
          updatedAtIso: backup.updatedAtIso,
          updatedAtMs: backup.updatedAtMs,
        });
        continue;
      }

      const resolution = resolveProgressConflict({
        local: {
          userId: profile.id,
          problemId: backup.problemId,
          status: backup.status,
          notes: backup.notes,
          revisit: backup.revisit,
          createdAtIso: backup.createdAtIso,
          updatedAtIso: backup.updatedAtIso,
          updatedAtMs: backup.updatedAtMs,
        },
        cloud: {
          supabaseUserId: profile.id,
          problemId: backup.problemId,
          status: effectiveCurrent.status,
          notes: effectiveCurrent.notes,
          revisit: effectiveCurrent.revisit,
          createdAtIso: cloudRow?.createdAtIso ?? null,
          updatedAtIso: epochMsToUtcIso(effectiveCurrent.updatedAtMs),
          updatedAtMs: effectiveCurrent.updatedAtMs,
        },
        hasPendingLocalChange: true,
        localDirtyFields: SYNC_DIRTY_FIELDS.ALL,
        pendingLocalUpdatedAtMs: backup.updatedAtMs,
      });

      const differsFromCurrent =
        resolution.status !== effectiveCurrent.status ||
        resolution.revisit !== effectiveCurrent.revisit ||
        resolution.notes !== effectiveCurrent.notes;

      const differsFromCloud =
        !cloudRow ||
        resolution.status !== cloudRow.status ||
        resolution.revisit !== cloudRow.revisit ||
        resolution.notes !== cloudRow.notes;

      if (differsFromCurrent) {
        updatedCount += 1;
        if (differsFromCloud) {
          uploadCandidates.push({
            problemId: backup.problemId,
            status: resolution.status,
            notes: resolution.notes,
            revisit: resolution.revisit,
          });
        }
        localTargets.push({
          userId: profile.id,
          problemId: backup.problemId,
          status: resolution.status,
          notes: resolution.notes,
          revisit: resolution.revisit,
          createdAtIso: cloudRow?.createdAtIso ?? backup.createdAtIso,
          updatedAtIso: epochMsToUtcIso(resolution.resolvedUpdatedAtMs),
          updatedAtMs: resolution.resolvedUpdatedAtMs,
        });
      } else {
        skippedOlderOrIdenticalCount += 1;
        if (
          cloudRow &&
          (!localRow ||
            localRow.status !== cloudRow.status ||
            localRow.revisit !== cloudRow.revisit ||
            localRow.notes !== cloudRow.notes)
        ) {
          localTargets.push({
            userId: profile.id,
            problemId: backup.problemId,
            status: cloudRow.status,
            notes: cloudRow.notes,
            revisit: cloudRow.revisit,
            createdAtIso: cloudRow.createdAtIso,
            updatedAtIso: cloudRow.updatedAtIso,
            updatedAtMs: cloudRow.updatedAtMs,
          });
        }
      }
    }

    // Apply cloud changes FIRST.
    const confirmedByProblem = new Map<ProblemId, CloudProgressRecord>();
    if (uploadCandidates.length > 0) {
      try {
        const confirmed = await this.gateway.upsertProgressBatch(uploadCandidates);
        for (const row of confirmed) {
          if (row.supabaseUserId === profile.id) {
            confirmedByProblem.set(row.problemId, row);
          }
        }
      } catch (err) {
        return { kind: 'failure', message: formatRestoreError(err) };
      }
    }

    // Update IndexedDB ONLY after cloud confirmation succeeds.
    try {
      const rowsToPersist: UserProgressRecord[] = localTargets.map((target) => {
        const serverRow = confirmedByProblem.get(target.problemId);
        if (!serverRow) return target;
        return {
          userId: profile.id,
          problemId: serverRow.problemId,
          status: serverRow.status,
          notes: serverRow.notes,
          revisit: serverRow.revisit,
          createdAtIso: serverRow.createdAtIso,
          updatedAtIso: serverRow.updatedAtIso,
          updatedAtMs: serverRow.updatedAtMs,
        };
      });

      await this.storage.putProgressRows(rowsToPersist);
      if (confirmedByProblem.size > 0) {
        await this.storage.deletePendingMutations(profile.id, Array.from(confirmedByProblem.keys()));
      }

      return {
        kind: 'success',
        mode: 'MERGE',
        appliedCount: addedCount + updatedCount,
        addedCount,
        updatedCount,
        skippedOlderOrIdenticalCount,
        skippedInvalidOrUnmatchedCount: skippedInvalidOrUnmatched,
        cloudConfirmed: true,
      };
    } catch {
      return {
        kind: 'interrupted_after_cloud_commit',
        message:
          'Backup merge succeeded in Supabase, but updating browser cache was interrupted. Click Sync Now to finish reconciliation.',
      };
    }
  }

  private async executeReplaceRestore(
    profile: UserProfile,
    records: readonly ValidatedBackupProgressRecord[],
    skippedInvalidOrUnmatched: number,
  ): Promise<WebBackupRestoreOutcome> {
    const uploadItems: CloudProgressUploadItem[] = records.map((item) => ({
      problemId: item.problemId,
      status: item.status,
      notes: item.notes,
      revisit: item.revisit,
    }));

    // Step 1: Atomic PostgreSQL Replace Restore RPC (DELETE + INSERT + progress_replace_version + 1).
    let confirmedRows: CloudProgressRecord[];
    try {
      confirmedRows = await this.gateway.replaceProgressFromBackup(uploadItems);
    } catch (err) {
      return { kind: 'failure', message: formatRestoreError(err) };
    }

    // Step 2: Fetch authoritative new progress_replace_version from profiles (or advance monotonically).
    const existingMeta = await this.storage.getSyncMeta(profile.id);
    const prevVersion = parseReplaceVersion(existingMeta?.reconciledReplaceVersion ?? '0');
    let serverProfile: UserProfile | null = null;
    try {
      serverProfile = await this.gateway.getLiveSessionProfile();
    } catch {
      serverProfile = null;
    }

    const serverVersion = parseReplaceVersion(serverProfile?.progressReplaceVersion ?? '0');
    const nextVersion = serverVersion > prevVersion ? serverVersion : prevVersion + 1n;
    const nextVersionStr = formatReplaceVersion(nextVersion);

    // Step 3: Atomically replace IndexedDB state for this user and record the new replacement generation.
    try {
      const now = this.clock();
      const newLocalRows: UserProgressRecord[] = confirmedRows.map((row) => ({
        userId: profile.id,
        problemId: row.problemId,
        status: row.status,
        notes: row.notes,
        revisit: row.revisit,
        createdAtIso: row.createdAtIso,
        updatedAtIso: row.updatedAtIso,
        updatedAtMs: row.updatedAtMs,
      }));

      const maxServerUpdatedAtIso =
        confirmedRows.reduce<CloudProgressRecord | null>(
          (best, row) => (!best || row.updatedAtMs > best.updatedAtMs ? row : best),
          null,
        )?.updatedAtIso ?? epochMsToUtcIso(now);

      await this.storage.replaceLocalProgressForUser({
        userId: profile.id,
        newRows: newLocalRows,
        newReplaceVersion: nextVersionStr,
        newReplacedAtIso: serverProfile?.progressReplacedAtIso ?? epochMsToUtcIso(now),
        maxServerUpdatedAtIso,
        nowMs: now,
      });

      return {
        kind: 'success',
        mode: 'REPLACE',
        appliedCount: confirmedRows.length,
        addedCount: confirmedRows.length,
        updatedCount: 0,
        skippedOlderOrIdenticalCount: 0,
        skippedInvalidOrUnmatchedCount: skippedInvalidOrUnmatched,
        cloudConfirmed: true,
        newReplaceVersion: nextVersionStr,
      };
    } catch {
      return {
        kind: 'interrupted_after_cloud_commit',
        message:
          'Cloud progress was replaced in Supabase, but updating browser cache was interrupted. Click Sync Now to reconcile.',
      };
    }
  }

  private async fetchAllCloudRows(userId: string): Promise<Map<ProblemId, CloudProgressRecord>> {
    const map = new Map<ProblemId, CloudProgressRecord>();
    let offset = 0;
    while (true) {
      const page = await this.gateway.fetchUserProgressPage({
        updatedAfterIso: null,
        offset,
        limit: CLOUD_FETCH_PAGE_SIZE,
      });
      if (page.length === 0) break;
      for (const row of page) {
        if (row.supabaseUserId === userId) {
          map.set(row.problemId, row);
        }
      }
      if (page.length < CLOUD_FETCH_PAGE_SIZE) break;
      offset += page.length;
    }
    return map;
  }
}

function chooseEffectiveCurrent(
  localRow: UserProgressRecord | null,
  cloudRow: CloudProgressRecord | null,
): {
  status: UserProgressRecord['status'];
  notes: string;
  revisit: UserProgressRecord['revisit'];
  updatedAtMs: number;
} | null {
  const nonDefaultLocal = localRow && !isUntouchedDefault(localRow) ? localRow : null;
  if (!nonDefaultLocal && !cloudRow) return null;
  if (!nonDefaultLocal && cloudRow) {
    return {
      status: cloudRow.status,
      notes: cloudRow.notes,
      revisit: cloudRow.revisit,
      updatedAtMs: cloudRow.updatedAtMs,
    };
  }
  if (nonDefaultLocal && !cloudRow) {
    return {
      status: nonDefaultLocal.status,
      notes: nonDefaultLocal.notes,
      revisit: nonDefaultLocal.revisit,
      updatedAtMs: nonDefaultLocal.updatedAtMs,
    };
  }
  const local = nonDefaultLocal!;
  const cloud = cloudRow!;
  return cloud.updatedAtMs >= local.updatedAtMs
    ? {
        status: cloud.status,
        notes: cloud.notes,
        revisit: cloud.revisit,
        updatedAtMs: cloud.updatedAtMs,
      }
    : {
        status: local.status,
        notes: local.notes,
        revisit: local.revisit,
        updatedAtMs: local.updatedAtMs,
      };
}

function formatRestoreError(err: unknown): string {
  if (err instanceof CloudAuthExpiredError) {
    return 'Your cloud session expired. Sign in again to restore this backup.';
  }
  return mapSupabaseErrorMessage(err);
}
