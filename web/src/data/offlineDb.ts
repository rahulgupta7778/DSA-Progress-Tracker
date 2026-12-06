import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import { compareProblemIds, formatReplaceVersion, parseReplaceVersion, type ProblemId } from '../domain/bigintJson';
import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  mergeDirtyFields,
  type MasterProblem,
  type PendingMutationRecord,
  type PendingProfileEdit,
  type ProblemStatus,
  type QuarantinedOfflineEdit,
  type RevisitStatus,
  type UserProgressRecord,
  type UserSyncMeta,
} from '../domain/models';
import { epochMsToUtcIso } from '../domain/validators';
import { isUntouchedDefault } from '../domain/conflictResolver';

/**
 * Browser Offline Storage (IndexedDB) for DSA Tracker Web.
 *
 * Security & Privacy Invariants:
 * - Stores ONLY the 502 public master problems and per-user progress/sync metadata strictly
 *   partitioned by authenticated `userId` (`auth.uid()`).
 * - NEVER stores passwords, password hashes, access tokens, refresh tokens, or service keys.
 * - IndexedDB is NOT automatically encrypted by browsers; confirmed sign-out purges all
 *   user-scoped records from `user_progress`, `pending_mutations`, `quarantined_edits`, and
 *   `sync_meta` so shared computers do not retain another user's private study notes.
 */

export const OFFLINE_DB_NAME = 'dsa_tracker_offline_v1';
export const OFFLINE_DB_VERSION = 1;

interface DsaTrackerOfflineSchema extends DBSchema {
  master_problems: {
    key: ProblemId;
    value: MasterProblem;
    indexes: {
      by_order_index: number;
    };
  };
  user_progress: {
    key: [string, ProblemId];
    value: UserProgressRecord;
    indexes: {
      by_user: string;
    };
  };
  pending_mutations: {
    key: [string, ProblemId];
    value: PendingMutationRecord;
    indexes: {
      by_user: string;
    };
  };
  quarantined_edits: {
    key: [string, ProblemId];
    value: QuarantinedOfflineEdit;
    indexes: {
      by_user: string;
    };
  };
  sync_meta: {
    key: string;
    value: UserSyncMeta;
  };
}

export class OfflineStorage {
  private dbPromise: Promise<IDBPDatabase<DsaTrackerOfflineSchema>> | null = null;
  private readonly dbName: string;

  constructor(dbName: string = OFFLINE_DB_NAME) {
    this.dbName = dbName;
  }

  private getDb(): Promise<IDBPDatabase<DsaTrackerOfflineSchema>> {
    if (!this.dbPromise) {
      this.dbPromise = openDB<DsaTrackerOfflineSchema>(this.dbName, OFFLINE_DB_VERSION, {
        upgrade(db) {
          if (!db.objectStoreNames.contains('master_problems')) {
            const masterStore = db.createObjectStore('master_problems', {
              keyPath: 'problemId',
            });
            masterStore.createIndex('by_order_index', 'orderIndex', { unique: false });
          }

          if (!db.objectStoreNames.contains('user_progress')) {
            const progressStore = db.createObjectStore('user_progress', {
              keyPath: ['userId', 'problemId'],
            });
            progressStore.createIndex('by_user', 'userId', { unique: false });
          }

          if (!db.objectStoreNames.contains('pending_mutations')) {
            const pendingStore = db.createObjectStore('pending_mutations', {
              keyPath: ['userId', 'problemId'],
            });
            pendingStore.createIndex('by_user', 'userId', { unique: false });
          }

          if (!db.objectStoreNames.contains('quarantined_edits')) {
            const quarantineStore = db.createObjectStore('quarantined_edits', {
              keyPath: ['userId', 'problemId'],
            });
            quarantineStore.createIndex('by_user', 'userId', { unique: false });
          }

          if (!db.objectStoreNames.contains('sync_meta')) {
            db.createObjectStore('sync_meta', {
              keyPath: 'userId',
            });
          }
        },
      });
    }
    return this.dbPromise;
  }

  async close(): Promise<void> {
    if (this.dbPromise) {
      const db = await this.dbPromise;
      db.close();
      this.dbPromise = null;
    }
  }

  // ---------------------------------------------------------------------------
  // Master Problems (502 authentic roadmap records)
  // ---------------------------------------------------------------------------

  async getAllMasterProblems(): Promise<MasterProblem[]> {
    const db = await this.getDb();
    const rows = await db.getAllFromIndex('master_problems', 'by_order_index');
    return rows.sort((a, b) => a.orderIndex - b.orderIndex);
  }

  async saveMasterProblems(problems: readonly MasterProblem[]): Promise<void> {
    if (problems.length === 0) return;
    const db = await this.getDb();
    const tx = db.transaction('master_problems', 'readwrite');
    for (const p of problems) {
      await tx.store.put(p);
    }
    await tx.done;
  }

  // ---------------------------------------------------------------------------
  // User Sync Metadata (strictly per authenticated userId)
  // ---------------------------------------------------------------------------

  async getSyncMeta(userId: string): Promise<UserSyncMeta | null> {
    const db = await this.getDb();
    return (await db.get('sync_meta', userId)) ?? null;
  }

  async upsertSyncMeta(meta: UserSyncMeta): Promise<void> {
    const db = await this.getDb();
    await db.put('sync_meta', {
      ...meta,
      reconciledReplaceVersion: formatReplaceVersion(parseReplaceVersion(meta.reconciledReplaceVersion)),
    });
  }

  async setPendingProfileEdit(userId: string, edit: PendingProfileEdit | null): Promise<void> {
    const db = await this.getDb();
    const existing = await db.get('sync_meta', userId);
    if (!existing) return;
    await db.put('sync_meta', {
      ...existing,
      pendingProfileEdit: edit,
    });
  }

  // ---------------------------------------------------------------------------
  // User Progress (strictly partitioned by [userId, problemId])
  // ---------------------------------------------------------------------------

  async getAllProgressForUser(userId: string): Promise<UserProgressRecord[]> {
    const db = await this.getDb();
    const rows = await db.getAllFromIndex('user_progress', 'by_user', userId);
    return rows.filter((r) => r.userId === userId);
  }

  async getProgressMapForUser(userId: string): Promise<Map<ProblemId, UserProgressRecord>> {
    const rows = await this.getAllProgressForUser(userId);
    const map = new Map<ProblemId, UserProgressRecord>();
    for (const row of rows) {
      map.set(row.problemId, row);
    }
    return map;
  }

  async getNonDefaultProgressForUser(userId: string): Promise<UserProgressRecord[]> {
    const rows = await this.getAllProgressForUser(userId);
    return rows
      .filter((row) => !isUntouchedDefault(row))
      .sort((a, b) => compareProblemIds(a.problemId, b.problemId));
  }

  async getProgressRow(userId: string, problemId: ProblemId): Promise<UserProgressRecord | null> {
    const db = await this.getDb();
    return (await db.get('user_progress', [userId, problemId])) ?? null;
  }

  async putProgressRow(record: UserProgressRecord): Promise<void> {
    const db = await this.getDb();
    await db.put('user_progress', record);
  }

  async putProgressRows(records: readonly UserProgressRecord[]): Promise<void> {
    if (records.length === 0) return;
    const db = await this.getDb();
    const tx = db.transaction('user_progress', 'readwrite');
    for (const record of records) {
      await tx.store.put(record);
    }
    await tx.done;
  }

  /**
   * Atomically updates local `user_progress` AND enqueues/coalesces a generation-tagged
   * entry in `pending_mutations` in one IndexedDB readwrite transaction so offline edits
   * survive tab close and browser restarts with exact `baseReplaceVersion`.
   */
  async recordLocalProgressEdit(params: {
    userId: string;
    problemId: ProblemId;
    status?: ProblemStatus;
    revisit?: RevisitStatus;
    notes?: string;
    dirtyField: string;
    nowMs: number;
  }): Promise<{ progress: UserProgressRecord; mutation: PendingMutationRecord }> {
    const db = await this.getDb();
    const tx = db.transaction(['user_progress', 'pending_mutations', 'sync_meta'], 'readwrite');
    const progressStore = tx.objectStore('user_progress');
    const pendingStore = tx.objectStore('pending_mutations');
    const metaStore = tx.objectStore('sync_meta');

    const existingProgress = await progressStore.get([params.userId, params.problemId]);
    const existingPending = await pendingStore.get([params.userId, params.problemId]);
    const meta = await metaStore.get(params.userId);
    const activeReplaceVersion = formatReplaceVersion(
      parseReplaceVersion(meta?.reconciledReplaceVersion ?? '0'),
    );

    const updatedIso = epochMsToUtcIso(params.nowMs);
    const nextProgress: UserProgressRecord = {
      userId: params.userId,
      problemId: params.problemId,
      status: params.status ?? existingProgress?.status ?? DEFAULT_PROBLEM_STATUS,
      revisit: params.revisit ?? existingProgress?.revisit ?? DEFAULT_REVISIT_STATUS,
      notes: params.notes ?? existingProgress?.notes ?? '',
      createdAtIso: existingProgress?.createdAtIso ?? updatedIso,
      updatedAtIso: updatedIso,
      updatedAtMs: params.nowMs,
    };

    const nextMutation: PendingMutationRecord = {
      userId: params.userId,
      problemId: params.problemId,
      status: nextProgress.status,
      notes: nextProgress.notes,
      revisit: nextProgress.revisit,
      dirtyFields: mergeDirtyFields(existingPending?.dirtyFields, params.dirtyField),
      localUpdatedAtMs: params.nowMs,
      baseReplaceVersion: activeReplaceVersion,
      queueStatus: 'PENDING',
      retryCount: 0,
      nextRetryAtMs: 0,
      lastError: null,
      createdAtMs: existingPending?.createdAtMs ?? params.nowMs,
      updatedAtMs: params.nowMs,
    };

    await progressStore.put(nextProgress);
    await pendingStore.put(nextMutation);
    await tx.done;

    return { progress: nextProgress, mutation: nextMutation };
  }

  // ---------------------------------------------------------------------------
  // Pending Mutation Queue (strictly scoped to userId)
  // ---------------------------------------------------------------------------

  async getPendingMutationsForUser(userId: string): Promise<PendingMutationRecord[]> {
    const db = await this.getDb();
    const rows = await db.getAllFromIndex('pending_mutations', 'by_user', userId);
    return rows
      .filter((r) => r.userId === userId)
      .sort((a, b) => a.localUpdatedAtMs - b.localUpdatedAtMs);
  }

  async getPendingMutation(userId: string, problemId: ProblemId): Promise<PendingMutationRecord | null> {
    const db = await this.getDb();
    return (await db.get('pending_mutations', [userId, problemId])) ?? null;
  }

  async putPendingMutation(mutation: PendingMutationRecord): Promise<void> {
    const db = await this.getDb();
    await db.put('pending_mutations', mutation);
  }

  /**
   * Race-condition guard matching Android `SyncDao.deleteEntryIfUnchanged`:
   * Deletes the queue entry ONLY if `localUpdatedAtMs <= confirmedLocalUpdatedAtMs`.
   * If the user edited the problem again while upload was in flight, preserves the newer edit.
   */
  async deletePendingMutationIfUnchanged(
    userId: string,
    problemId: ProblemId,
    confirmedLocalUpdatedAtMs: number,
  ): Promise<boolean> {
    const db = await this.getDb();
    const tx = db.transaction('pending_mutations', 'readwrite');
    const existing = await tx.store.get([userId, problemId]);
    if (!existing) {
      await tx.done;
      return false;
    }
    if (existing.localUpdatedAtMs <= confirmedLocalUpdatedAtMs) {
      await tx.store.delete([userId, problemId]);
      await tx.done;
      return true;
    }
    await tx.done;
    return false;
  }

  async deletePendingMutations(userId: string, problemIds: readonly ProblemId[]): Promise<void> {
    if (problemIds.length === 0) return;
    const db = await this.getDb();
    const tx = db.transaction('pending_mutations', 'readwrite');
    for (const problemId of problemIds) {
      await tx.store.delete([userId, problemId]);
    }
    await tx.done;
  }

  async resetRetryStateForUser(userId: string, nowMs: number): Promise<void> {
    const db = await this.getDb();
    const tx = db.transaction('pending_mutations', 'readwrite');
    const rows = await tx.store.index('by_user').getAll(userId);
    for (const row of rows) {
      await tx.store.put({
        ...row,
        queueStatus: 'PENDING',
        retryCount: 0,
        nextRetryAtMs: 0,
        lastError: null,
        updatedAtMs: nowMs,
      });
    }
    await tx.done;
  }

  async markAllPendingAuthRequired(userId: string, reason: string, nowMs: number): Promise<void> {
    const db = await this.getDb();
    const tx = db.transaction('pending_mutations', 'readwrite');
    const rows = await tx.store.index('by_user').getAll(userId);
    for (const row of rows) {
      await tx.store.put({
        ...row,
        queueStatus: 'AUTH_REQUIRED',
        lastError: reason,
        updatedAtMs: nowMs,
      });
    }
    await tx.done;
  }

  // ---------------------------------------------------------------------------
  // Quarantined Superseded Offline Edits (Replacement-Generation Safety)
  // ---------------------------------------------------------------------------

  async getQuarantinedEditsForUser(userId: string): Promise<QuarantinedOfflineEdit[]> {
    const db = await this.getDb();
    const rows = await db.getAllFromIndex('quarantined_edits', 'by_user', userId);
    return rows
      .filter((r) => r.userId === userId)
      .sort((a, b) => compareProblemIds(a.problemId, b.problemId));
  }

  async putQuarantinedEdits(edits: readonly QuarantinedOfflineEdit[]): Promise<void> {
    if (edits.length === 0) return;
    const db = await this.getDb();
    const tx = db.transaction('quarantined_edits', 'readwrite');
    for (const edit of edits) {
      await tx.store.put(edit);
    }
    await tx.done;
  }

  async clearQuarantinedEditsForUser(userId: string): Promise<void> {
    const db = await this.getDb();
    const tx = db.transaction('quarantined_edits', 'readwrite');
    const keys = await tx.store.index('by_user').getAllKeys(userId);
    for (const key of keys) {
      await tx.store.delete(key);
    }
    await tx.done;
  }

  /**
   * Atomically replaces all local progress & pending queue entries for a user after a
   * cloud-confirmed Replace Restore initiated from this browser.
   */
  async replaceLocalProgressForUser(params: {
    userId: string;
    newRows: readonly UserProgressRecord[];
    newReplaceVersion: string;
    newReplacedAtIso: string | null;
    maxServerUpdatedAtIso: string | null;
    nowMs: number;
  }): Promise<void> {
    const db = await this.getDb();
    const tx = db.transaction(
      ['user_progress', 'pending_mutations', 'quarantined_edits', 'sync_meta'],
      'readwrite',
    );

    const progressStore = tx.objectStore('user_progress');
    const pendingStore = tx.objectStore('pending_mutations');
    const quarantineStore = tx.objectStore('quarantined_edits');
    const metaStore = tx.objectStore('sync_meta');

    // Clear ONLY this user's records across user-scoped stores.
    for (const key of await progressStore.index('by_user').getAllKeys(params.userId)) {
      await progressStore.delete(key);
    }
    for (const key of await pendingStore.index('by_user').getAllKeys(params.userId)) {
      await pendingStore.delete(key);
    }
    for (const key of await quarantineStore.index('by_user').getAllKeys(params.userId)) {
      await quarantineStore.delete(key);
    }

    for (const row of params.newRows) {
      await progressStore.put(row);
    }

    const existingMeta = await metaStore.get(params.userId);
    const normalizedVersion = formatReplaceVersion(parseReplaceVersion(params.newReplaceVersion));
    await metaStore.put({
      userId: params.userId,
      username: existingMeta?.username ?? '',
      email: existingMeta?.email ?? '',
      dateOfBirth: existingMeta?.dateOfBirth ?? '',
      fullName: existingMeta?.fullName ?? '',
      lastPulledAtIso: params.maxServerUpdatedAtIso ?? existingMeta?.lastPulledAtIso ?? null,
      reconciledReplaceVersion: normalizedVersion,
      progressReplacedAtIso: params.newReplacedAtIso,
      lastSyncedAtMs: params.nowMs,
      lastSyncError: null,
      authExpired: false,
      pendingProfileEdit: existingMeta?.pendingProfileEdit ?? null,
    });

    await tx.done;
  }

  /**
   * Purges ALL offline user progress, pending mutations, quarantined edits, and sync metadata
   * for `userId` (invoked on confirmed logout or account switch). Preserves public master_problems.
   */
  async clearUserOfflineData(userId: string): Promise<void> {
    const db = await this.getDb();
    const tx = db.transaction(
      ['user_progress', 'pending_mutations', 'quarantined_edits', 'sync_meta'],
      'readwrite',
    );

    for (const key of await tx.objectStore('user_progress').index('by_user').getAllKeys(userId)) {
      await tx.objectStore('user_progress').delete(key);
    }
    for (const key of await tx.objectStore('pending_mutations').index('by_user').getAllKeys(userId)) {
      await tx.objectStore('pending_mutations').delete(key);
    }
    for (const key of await tx.objectStore('quarantined_edits').index('by_user').getAllKeys(userId)) {
      await tx.objectStore('quarantined_edits').delete(key);
    }
    await tx.objectStore('sync_meta').delete(userId);
    await tx.done;
  }
}

export const offlineStorage = new OfflineStorage();
