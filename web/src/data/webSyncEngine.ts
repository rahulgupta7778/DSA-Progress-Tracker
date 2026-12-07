import {
  formatReplaceVersion,
  parseReplaceVersion,
  type ProblemId,
} from '../domain/bigintJson';
import {
  mergeNotesLosslessly,
  resolveProgressConflict,
} from '../domain/conflictResolver';
import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  SYNC_DIRTY_FIELDS,
  dirtyFieldsIncludeNotes,
  type CloudProgressRecord,
  type PendingMutationRecord,
  type ProblemStatus,
  type QuarantinedOfflineEdit,
  type RealtimeConnectionState,
  type RevisitStatus,
  type SyncStatus,
  type SyncStatusSnapshot,
  type UserProfile,
  type UserProgressRecord,
  type UserSyncMeta,
} from '../domain/models';
import { epochMsToUtcIso, parseIsoToEpochMs } from '../domain/validators';
import type { OfflineStorage } from './offlineDb';
import {
  CloudAccessRevokedError,
  CloudAuthExpiredError,
  mapSupabaseErrorMessage,
  type CloudProgressUploadItem,
  type RealtimeSubscriptionHandle,
  type WebCloudGateway,
} from './supabaseGateway';

export type SyncRunOutcome =
  | { kind: 'success'; uploadedCount: number; downloadedCount: number; conflictsResolved: number; quarantinedCount: number }
  | { kind: 'offline' }
  | { kind: 'auth_expired'; reason: string; revoked?: boolean }
  | { kind: 'transient_failure'; message: string };

export interface WebSyncEngineListeners {
  onDataChanged: () => void;
  onProfileChanged: (profile: UserProfile) => void;
  onSyncStatusChanged: (snapshot: SyncStatusSnapshot) => void;
  onAuthExpired: (reason: string, options?: { revoked?: boolean }) => void;
}

const UPLOAD_BATCH_SIZE = 50;
const DOWNLOAD_PAGE_SIZE = 200;
const MAX_UPLOAD_PASSES = 20;
const MAX_RETRY_COUNT = 5;
const WATERMARK_OVERLAP_MS = 5_000;
const LOCAL_DEBOUNCE_MS = 350;
const REALTIME_RECONNECT_INITIAL_MS = 2_000;
const REALTIME_RECONNECT_MAX_MS = 30_000;

/**
 * Real-time two-way offline-first synchronization engine for DSA Tracker Web.
 *
 * Parity guarantees with Android Phase 9 + Phase 11:
 * - Single serialized sync pass (no overlapping uploads/pulls)
 * - Exact Phase 9 ProgressConflictResolver parity (including lossless note merge)
 * - Authoritative `profiles.progress_replace_version` replacement-generation tracking
 * - Old-generation offline mutations are quarantined (NEVER auto-uploaded to resurrect
 *   deleted records, and NEVER silently discarded)
 * - Single Realtime channel per authenticated user with auto-reconnect and missed-event
 *   recovery on reconnect, browser `online`, and tab foreground (`visibilitychange`).
 */
export class WebSyncEngine {
  private readonly storage: OfflineStorage;
  private readonly gateway: WebCloudGateway;
  private readonly clock: () => number;
  private readonly isOnlineProvider: () => boolean;
  private listeners: WebSyncEngineListeners | null = null;

  private activeUserId: string | null = null;
  private activeSubscription: RealtimeSubscriptionHandle | null = null;
  private realtimeState: RealtimeConnectionState = 'DISCONNECTED';
  private isSyncing = false;
  private syncChain: Promise<SyncRunOutcome> = Promise.resolve({
    kind: 'success',
    uploadedCount: 0,
    downloadedCount: 0,
    conflictsResolved: 0,
    quarantinedCount: 0,
  });

  private localDebounceTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectBackoffMs = REALTIME_RECONNECT_INITIAL_MS;
  private broadcastChannel: BroadcastChannel | null = null;
  private domListenersAttached = false;

  constructor(params: {
    storage: OfflineStorage;
    gateway: WebCloudGateway;
    clock?: () => number;
    isOnlineProvider?: () => boolean;
  }) {
    this.storage = params.storage;
    this.gateway = params.gateway;
    this.clock = params.clock ?? (() => Date.now());
    this.isOnlineProvider =
      params.isOnlineProvider ??
      (() => (typeof navigator === 'undefined' ? true : navigator.onLine));
  }

  setListeners(listeners: WebSyncEngineListeners | null): void {
    this.listeners = listeners;
  }

  async startForUser(profile: UserProfile): Promise<void> {
    if (this.activeUserId === profile.id && this.activeSubscription) {
      return;
    }

    await this.stop();
    this.activeUserId = profile.id;

    // Ensure sync_meta exists in IndexedDB for this authenticated user.
    const existingMeta = await this.storage.getSyncMeta(profile.id);
    if (!existingMeta) {
      await this.storage.upsertSyncMeta({
        userId: profile.id,
        username: profile.username,
        email: profile.email,
        dateOfBirth: profile.dateOfBirth,
        fullName: profile.fullName,
        lastPulledAtIso: null,
        reconciledReplaceVersion: formatReplaceVersion(parseReplaceVersion(profile.progressReplaceVersion)),
        progressReplacedAtIso: profile.progressReplacedAtIso,
        lastSyncedAtMs: null,
        lastSyncError: null,
        authExpired: false,
        pendingProfileEdit: null,
      });
    }

    this.attachBrowserLifecycleListeners();
    this.startBroadcastChannel(profile.id);
    this.openRealtimeChannel(profile.id);
    await this.emitStatusSnapshot(profile.id);
  }

  async stop(): Promise<void> {
    this.activeUserId = null;
    if (this.localDebounceTimer) {
      clearTimeout(this.localDebounceTimer);
      this.localDebounceTimer = null;
    }
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    this.reconnectBackoffMs = REALTIME_RECONNECT_INITIAL_MS;
    this.detachBrowserLifecycleListeners();

    if (this.broadcastChannel) {
      try {
        this.broadcastChannel.close();
      } catch {
        // Ignore close errors.
      }
      this.broadcastChannel = null;
    }

    if (this.activeSubscription) {
      const sub = this.activeSubscription;
      this.activeSubscription = null;
      await sub.unsubscribe();
    }
    this.realtimeState = 'DISCONNECTED';
  }

  /**
   * Records a local progress mutation atomically into IndexedDB (tagged with active
   * `reconciledReplaceVersion`) and schedules debounced cloud upload.
   */
  async recordLocalEdit(params: {
    userId: string;
    problemId: ProblemId;
    status?: ProblemStatus;
    revisit?: RevisitStatus;
    notes?: string;
    dirtyField: string;
  }): Promise<UserProgressRecord> {
    const { progress } = await this.storage.recordLocalProgressEdit({
      ...params,
      nowMs: this.clock(),
    });
    this.notifyCrossTab('local_edit');
    this.listeners?.onDataChanged();
    await this.emitStatusSnapshot(params.userId);
    this.scheduleDebouncedSync(params.userId);
    return progress;
  }

  /**
   * Records a username edit locally (and pushes immediately if online, or queues in
   * IndexedDB `sync_meta.pendingProfileEdit` if offline).
   */
  async updateUsername(userId: string, newUsername: string): Promise<void> {
    const now = this.clock();
    const meta = await this.storage.getSyncMeta(userId);
    if (meta) {
      await this.storage.upsertSyncMeta({
        ...meta,
        username: newUsername,
        pendingProfileEdit: { username: newUsername, updatedAtMs: now },
      });
      this.listeners?.onProfileChanged(metaToProfile(meta, newUsername));
    }

    if (this.isOnlineProvider()) {
      await this.synchronizeUser(userId, { forceRetry: false, fullPull: false });
    } else {
      await this.emitStatusSnapshot(userId);
    }
  }

  scheduleDebouncedSync(userId: string): void {
    if (this.localDebounceTimer) {
      clearTimeout(this.localDebounceTimer);
    }
    this.localDebounceTimer = setTimeout(() => {
      this.localDebounceTimer = null;
      if (this.activeUserId === userId && this.isOnlineProvider()) {
        void this.synchronizeUser(userId, { forceRetry: false, fullPull: false });
      }
    }, LOCAL_DEBOUNCE_MS);
  }

  synchronizeUser(
    userId: string,
    options: { forceRetry?: boolean; fullPull?: boolean } = {},
  ): Promise<SyncRunOutcome> {
    // Serialize sync passes cleanly so concurrent triggers never race.
    const next = this.syncChain.then(() => this.runSynchronizeInternal(userId, options));
    this.syncChain = next.catch(() => ({
      kind: 'transient_failure',
      message: 'Unable to synchronize right now.',
    }));
    return next;
  }

  /**
   * Explicit user recovery action: re-applies preserved superseded offline edits under the
   * current replacement generation (merging notes losslessly with current local rows) and
   * uploads them cleanly to Supabase.
   */
  async reapplyQuarantinedOfflineEdits(userId: string): Promise<number> {
    const quarantined = await this.storage.getQuarantinedEditsForUser(userId);
    if (quarantined.length === 0) return 0;

    const now = this.clock();
    for (const edit of quarantined) {
      const currentLocal = await this.storage.getProgressRow(userId, edit.problemId);
      const mergedNotes =
        currentLocal && currentLocal.notes.trim().length > 0
          ? mergeNotesLosslessly({
              localNotes: edit.notes,
              cloudNotes: currentLocal.notes,
              localWinsPrimary: true,
              localTouchedNotes: dirtyFieldsIncludeNotes(edit.dirtyFields),
            })
          : edit.notes;

      await this.storage.recordLocalProgressEdit({
        userId,
        problemId: edit.problemId,
        status: edit.status,
        revisit: edit.revisit,
        notes: mergedNotes,
        dirtyField: edit.dirtyFields,
        nowMs: now,
      });
    }

    await this.storage.clearQuarantinedEditsForUser(userId);
    this.notifyCrossTab('quarantine_reapplied');
    this.listeners?.onDataChanged();
    await this.emitStatusSnapshot(userId);

    if (this.isOnlineProvider()) {
      await this.synchronizeUser(userId, { forceRetry: true, fullPull: false });
    }
    return quarantined.length;
  }

  /**
   * Explicit user recovery action: discards preserved superseded offline edits ONLY after
   * user confirmation.
   */
  async discardQuarantinedOfflineEdits(userId: string): Promise<void> {
    await this.storage.clearQuarantinedEditsForUser(userId);
    this.notifyCrossTab('quarantine_discarded');
    this.listeners?.onDataChanged();
    await this.emitStatusSnapshot(userId);
  }

  async getStatusSnapshot(userId: string): Promise<SyncStatusSnapshot> {
    const [pending, quarantined, meta] = await Promise.all([
      this.storage.getPendingMutationsForUser(userId),
      this.storage.getQuarantinedEditsForUser(userId),
      this.storage.getSyncMeta(userId),
    ]);

    const pendingCount = pending.length;
    const failedCount = pending.filter(
      (p) => p.queueStatus === 'FAILED' || p.queueStatus === 'AUTH_REQUIRED',
    ).length;
    const isOnline = this.isOnlineProvider();
    const authExpired = meta?.authExpired === true;
    const lastError = meta?.lastSyncError ?? null;
    const lastSyncedAtMs = meta?.lastSyncedAtMs ?? null;

    let status: SyncStatus;
    if (this.isSyncing) {
      status = 'SYNCING';
    } else if (authExpired) {
      status = 'AUTH_EXPIRED';
    } else if (!isOnline) {
      status = 'OFFLINE';
    } else if (failedCount > 0 || lastError !== null) {
      status = 'SYNC_FAILED';
    } else if (pendingCount > 0) {
      status = 'PENDING_CHANGES';
    } else if (lastSyncedAtMs !== null) {
      status = 'SYNCED';
    } else {
      status = 'PENDING_CHANGES';
    }

    return {
      status,
      isOnline,
      isSyncing: this.isSyncing,
      realtimeState: isOnline ? this.realtimeState : 'DISCONNECTED',
      pendingCount,
      failedCount,
      supersededOfflineEditCount: quarantined.length,
      reconciledReplaceVersion: meta?.reconciledReplaceVersion ?? '0',
      lastSyncedAtMs,
      errorMessage:
        status === 'SYNC_FAILED' || status === 'AUTH_EXPIRED' ? lastError : null,
      authExpired,
    };
  }

  // ---------------------------------------------------------------------------
  // Internal Serialized Two-Way Synchronization Pass
  // ---------------------------------------------------------------------------

  private async runSynchronizeInternal(
    userId: string,
    options: { forceRetry?: boolean; fullPull?: boolean },
  ): Promise<SyncRunOutcome> {
    if (!this.isOnlineProvider()) {
      await this.emitStatusSnapshot(userId);
      return { kind: 'offline' };
    }

    this.isSyncing = true;
    await this.emitStatusSnapshot(userId);

    try {
      const authUid = await this.gateway.getActiveAuthUserId();
      if (!authUid || authUid !== userId) {
        const reason = 'Your cloud session expired. Sign in again to synchronize.';
        await this.markAuthExpired(userId, reason);
        return { kind: 'auth_expired', reason };
      }

      let meta = await this.storage.getSyncMeta(userId);
      if (options.forceRetry || meta?.authExpired) {
        await this.storage.resetRetryStateForUser(userId, this.clock());
      }

      // ---------------- PHASE 0: PROFILE & LIVE AUTH SESSION SYNC ----------------
      if (meta?.pendingProfileEdit?.username) {
        try {
          await this.gateway.updateProfileUsername(userId, meta.pendingProfileEdit.username);
          await this.storage.setPendingProfileEdit(userId, null);
        } catch (err) {
          if (err instanceof CloudAuthExpiredError) {
            const revoked = err instanceof CloudAccessRevokedError;
            await this.markAuthExpired(userId, err.message, revoked);
            return { kind: 'auth_expired', reason: err.message, revoked };
          }
          // Duplicate username -> authoritative cloud username wins; transient -> retry later.
          if (String((err as Error)?.message ?? '').toLowerCase().includes('already taken')) {
            await this.storage.setPendingProfileEdit(userId, null);
          }
        }
      }

      let cloudProfile: UserProfile | null = null;
      try {
        cloudProfile = await this.gateway.getLiveSessionProfile();
      } catch (err) {
        if (err instanceof CloudAuthExpiredError) {
          const revoked = err instanceof CloudAccessRevokedError;
          await this.markAuthExpired(userId, err.message, revoked);
          return { kind: 'auth_expired', reason: err.message, revoked };
        }
        return await this.recordTransientFailure(userId, mapSupabaseErrorMessage(err));
      }

      if (!cloudProfile || cloudProfile.id !== userId) {
        const reason = 'Active cloud session does not match this account. Please sign in again.';
        await this.markAuthExpired(userId, reason);
        return { kind: 'auth_expired', reason };
      }

      meta = {
        userId,
        username: cloudProfile.username,
        email: cloudProfile.email,
        dateOfBirth: cloudProfile.dateOfBirth,
        fullName: cloudProfile.fullName,
        lastPulledAtIso: meta?.lastPulledAtIso ?? null,
        reconciledReplaceVersion: meta?.reconciledReplaceVersion ?? '0',
        progressReplacedAtIso: cloudProfile.progressReplacedAtIso,
        lastSyncedAtMs: meta?.lastSyncedAtMs ?? null,
        lastSyncError: meta?.lastSyncError ?? null,
        authExpired: false,
        pendingProfileEdit: meta?.pendingProfileEdit ?? null,
      };
      await this.storage.upsertSyncMeta(meta);
      this.listeners?.onProfileChanged(cloudProfile);

      // ---------------- PHASE 0.5: REPLACEMENT-GENERATION RECONCILIATION ----------------
      const cloudReplaceVersion = parseReplaceVersion(cloudProfile.progressReplaceVersion);
      const localReplaceVersion = parseReplaceVersion(meta.reconciledReplaceVersion);
      const hasNewerReplacement = cloudReplaceVersion > localReplaceVersion;
      let quarantinedCount = 0;

      if (hasNewerReplacement) {
        quarantinedCount = await this.reconcileReplacementGeneration(
          userId,
          cloudReplaceVersion,
        );
      }

      // ---------------- PHASE 1: UPLOAD CURRENT-GENERATION PENDING MUTATIONS ----------------
      const uploadStats = await this.uploadPendingQueue(userId);
      let uploadedCount = uploadStats.uploadedCount;
      let conflictsResolved = uploadStats.conflictsResolved;

      // ---------------- PHASE 2: PAGINATED INCREMENTAL DOWNLOAD ----------------
      const effectiveFullPull =
        Boolean(options.fullPull) || hasNewerReplacement || !meta.lastPulledAtIso;
      const downloadStats = await this.downloadRemoteChanges({
        userId,
        lastPulledAtIso: meta.lastPulledAtIso,
        fullPull: effectiveFullPull,
      });
      const downloadedCount = downloadStats.downloadedCount;
      conflictsResolved += downloadStats.conflictsResolved;

      // ---------------- PHASE 3: FOLLOW-UP UPLOAD IF DOWNLOAD PRODUCED MERGED NOTES ----------------
      if (downloadStats.queuedMergedUploads) {
        const followUp = await this.uploadPendingQueue(userId);
        uploadedCount += followUp.uploadedCount;
        conflictsResolved += followUp.conflictsResolved;
      }

      // Persist watermark & advance reconciledReplaceVersion ONLY after reconciliation & pull succeeded.
      const remaining = await this.storage.getPendingMutationsForUser(userId);
      const remainingFailed = remaining.filter(
        (m) => m.queueStatus === 'FAILED' || m.queueStatus === 'AUTH_REQUIRED',
      ).length;
      const completionMs = this.clock();

      const updatedMeta: UserSyncMeta = {
        ...meta,
        lastPulledAtIso: downloadStats.nextWatermarkIso ?? meta.lastPulledAtIso,
        reconciledReplaceVersion: hasNewerReplacement
          ? formatReplaceVersion(cloudReplaceVersion)
          : meta.reconciledReplaceVersion,
        lastSyncedAtMs: remainingFailed === 0 ? completionMs : meta.lastSyncedAtMs,
        lastSyncError: remainingFailed === 0 ? null : meta.lastSyncError,
        authExpired: false,
      };
      await this.storage.upsertSyncMeta(updatedMeta);

      if (downloadedCount > 0 || uploadedCount > 0 || quarantinedCount > 0 || hasNewerReplacement) {
        this.listeners?.onDataChanged();
        this.notifyCrossTab('sync_completed');
      }

      return {
        kind: 'success',
        uploadedCount,
        downloadedCount,
        conflictsResolved,
        quarantinedCount,
      };
    } catch (err) {
      if (err instanceof CloudAuthExpiredError) {
        const revoked = err instanceof CloudAccessRevokedError;
        await this.markAuthExpired(userId, err.message, revoked);
        return { kind: 'auth_expired', reason: err.message, revoked };
      }
      return await this.recordTransientFailure(userId, mapSupabaseErrorMessage(err));
    } finally {
      this.isSyncing = false;
      await this.emitStatusSnapshot(userId);
    }
  }

  /**
   * Handles `cloud.progress_replace_version > local.reconciledReplaceVersion` identically
   * to Android `ProgressSyncEngine.reconcileReplacementGeneration`:
   * 1. Moves older-generation pending mutations (`baseReplaceVersion < cloudReplaceVersion`)
   *    out of `pending_mutations` into `quarantined_edits` so they NEVER resurrect replaced rows
   *    and are NEVER silently discarded.
   * 2. Fetches ONLY active cloud `problem_id`s (lightweight ID projection).
   * 3. Resets local non-default rows absent from cloud unless a newer current-generation local
   *    mutation exists for that problem.
   */
  private async reconcileReplacementGeneration(
    userId: string,
    cloudReplaceVersion: bigint,
  ): Promise<number> {
    const activeCloudIds = await this.gateway.fetchActiveCloudProblemIds();
    const pendingEntries = await this.storage.getPendingMutationsForUser(userId);

    const quarantined: QuarantinedOfflineEdit[] = [];
    const staleIds: ProblemId[] = [];
    const currentGenPendingIds = new Set<ProblemId>();
    const now = this.clock();

    for (const entry of pendingEntries) {
      const baseGen = parseReplaceVersion(entry.baseReplaceVersion);
      if (baseGen < cloudReplaceVersion) {
        const localRow = await this.storage.getProgressRow(userId, entry.problemId);
        quarantined.push({
          userId,
          problemId: entry.problemId,
          status: localRow?.status ?? entry.status,
          notes: localRow?.notes ?? entry.notes,
          revisit: localRow?.revisit ?? entry.revisit,
          dirtyFields: entry.dirtyFields,
          localUpdatedAtMs: entry.localUpdatedAtMs,
          baseReplaceVersion: formatReplaceVersion(baseGen),
          supersededByReplaceVersion: formatReplaceVersion(cloudReplaceVersion),
          quarantinedAtMs: now,
        });
        staleIds.push(entry.problemId);
      } else {
        currentGenPendingIds.add(entry.problemId);
      }
    }

    if (quarantined.length > 0) {
      await this.storage.putQuarantinedEdits(quarantined);
    }
    if (staleIds.length > 0) {
      await this.storage.deletePendingMutations(userId, staleIds);
    }

    // Targeted reset of local non-default rows deleted by Replace Restore OR quarantined from an older generation.
    const staleIdSet = new Set<ProblemId>(staleIds);
    const nonDefaultLocal = await this.storage.getNonDefaultProgressForUser(userId);
    const resetRows: UserProgressRecord[] = [];
    const resetIso = epochMsToUtcIso(0);

    for (const row of nonDefaultLocal) {
      const shouldReset =
        (!activeCloudIds.has(row.problemId) || staleIdSet.has(row.problemId)) &&
        !currentGenPendingIds.has(row.problemId);
      if (shouldReset) {
        resetRows.push({
          userId,
          problemId: row.problemId,
          status: DEFAULT_PROBLEM_STATUS,
          notes: '',
          revisit: DEFAULT_REVISIT_STATUS,
          createdAtIso: row.createdAtIso,
          updatedAtIso: resetIso,
          updatedAtMs: 0,
        });
      }
    }

    if (resetRows.length > 0) {
      await this.storage.putProgressRows(resetRows);
    }

    return quarantined.length;
  }

  private async uploadPendingQueue(
    userId: string,
  ): Promise<{ uploadedCount: number; conflictsResolved: number }> {
    let uploadedCount = 0;
    let conflictsResolved = 0;

    for (let pass = 0; pass < MAX_UPLOAD_PASSES; pass++) {
      const now = this.clock();
      const allPending = await this.storage.getPendingMutationsForUser(userId);
      const batch = allPending
        .filter(
          (e) =>
            e.retryCount < MAX_RETRY_COUNT &&
            e.nextRetryAtMs <= now &&
            (e.queueStatus === 'PENDING' ||
              e.queueStatus === 'FAILED' ||
              e.queueStatus === 'IN_PROGRESS'),
        )
        .slice(0, UPLOAD_BATCH_SIZE);

      if (batch.length === 0) break;

      const problemIds = batch.map((b) => b.problemId);
      let remoteRows: CloudProgressRecord[];
      try {
        remoteRows = await this.gateway.fetchProgressForProblemIds(problemIds);
      } catch (err) {
        if (err instanceof CloudAuthExpiredError) throw err;
        await this.markBatchFailed(batch, mapSupabaseErrorMessage(err));
        throw err;
      }

      const remoteByProblem = new Map<ProblemId, CloudProgressRecord>();
      for (const row of remoteRows) {
        if (row.supabaseUserId === userId) {
          remoteByProblem.set(row.problemId, row);
        }
      }

      const toUpload: Array<{
        problemId: ProblemId;
        expectedLocalUpdatedAtMs: number;
        payload: CloudProgressUploadItem;
      }> = [];

      for (const entry of batch) {
        const localRow = await this.storage.getProgressRow(userId, entry.problemId);
        if (!localRow) {
          await this.storage.deletePendingMutationIfUnchanged(
            userId,
            entry.problemId,
            entry.localUpdatedAtMs,
          );
          continue;
        }

        const remoteRow = remoteByProblem.get(entry.problemId) ?? null;
        const resolution = resolveProgressConflict({
          local: localRow,
          cloud: remoteRow,
          hasPendingLocalChange: true,
          localDirtyFields: entry.dirtyFields,
          pendingLocalUpdatedAtMs: entry.localUpdatedAtMs,
        });

        if (resolution.wasConflict) conflictsResolved += 1;

        if (resolution.requiresUpload) {
          toUpload.push({
            problemId: entry.problemId,
            expectedLocalUpdatedAtMs: entry.localUpdatedAtMs,
            payload: {
              problemId: entry.problemId,
              status: resolution.status,
              notes: resolution.notes,
              revisit: resolution.revisit,
            },
          });
        } else {
          const deleted = await this.storage.deletePendingMutationIfUnchanged(
            userId,
            entry.problemId,
            entry.localUpdatedAtMs,
          );
          if (deleted && resolution.requiresLocalUpdate) {
            await this.storage.putProgressRow({
              userId,
              problemId: entry.problemId,
              status: resolution.status,
              notes: resolution.notes,
              revisit: resolution.revisit,
              createdAtIso: remoteRow?.createdAtIso ?? localRow.createdAtIso,
              updatedAtIso: epochMsToUtcIso(resolution.resolvedUpdatedAtMs),
              updatedAtMs: resolution.resolvedUpdatedAtMs,
            });
          }
        }
      }

      if (toUpload.length > 0) {
        let confirmedRows: CloudProgressRecord[];
        try {
          confirmedRows = await this.gateway.upsertProgressBatch(
            toUpload.map((c) => c.payload),
          );
        } catch (err) {
          if (err instanceof CloudAuthExpiredError) throw err;
          const failedEntries = batch.filter((b) =>
            toUpload.some((u) => u.problemId === b.problemId),
          );
          await this.markBatchFailed(failedEntries, mapSupabaseErrorMessage(err));
          throw err;
        }

        const confirmedByProblem = new Map<ProblemId, CloudProgressRecord>();
        for (const row of confirmedRows) {
          if (row.supabaseUserId === userId) {
            confirmedByProblem.set(row.problemId, row);
          }
        }

        for (const candidate of toUpload) {
          const serverRow = confirmedByProblem.get(candidate.problemId);
          if (serverRow) {
            const deleted = await this.storage.deletePendingMutationIfUnchanged(
              userId,
              candidate.problemId,
              candidate.expectedLocalUpdatedAtMs,
            );
            if (deleted) {
              await this.storage.putProgressRow({
                userId,
                problemId: serverRow.problemId,
                status: serverRow.status,
                notes: serverRow.notes,
                revisit: serverRow.revisit,
                createdAtIso: serverRow.createdAtIso,
                updatedAtIso: serverRow.updatedAtIso,
                updatedAtMs: serverRow.updatedAtMs,
              });
            }
            uploadedCount += 1;
          } else {
            const existing = await this.storage.getPendingMutation(userId, candidate.problemId);
            if (existing) {
              await this.markBatchFailed([existing], 'Server did not confirm progress update.');
            }
          }
        }
      }

      if (batch.length < UPLOAD_BATCH_SIZE) break;
    }

    return { uploadedCount, conflictsResolved };
  }

  private async downloadRemoteChanges(params: {
    userId: string;
    lastPulledAtIso: string | null;
    fullPull: boolean;
  }): Promise<{
    downloadedCount: number;
    conflictsResolved: number;
    nextWatermarkIso: string | null;
    queuedMergedUploads: boolean;
  }> {
    const queryWatermarkIso = params.fullPull
      ? null
      : computeOverlapWatermarkIso(params.lastPulledAtIso);

    let offset = 0;
    let downloadedCount = 0;
    let conflictsResolved = 0;
    let queuedMergedUploads = false;
    let maxWatermarkMs = parseIsoToEpochMs(params.lastPulledAtIso) ?? 0;
    let maxWatermarkIso = params.lastPulledAtIso;

    while (true) {
      const page = await this.gateway.fetchUserProgressPage({
        updatedAfterIso: queryWatermarkIso,
        offset,
        limit: DOWNLOAD_PAGE_SIZE,
      });

      if (page.length === 0) break;

      for (const remote of page) {
        if (remote.supabaseUserId !== params.userId) continue;

        if (remote.updatedAtMs >= maxWatermarkMs) {
          maxWatermarkMs = remote.updatedAtMs;
          maxWatermarkIso = remote.updatedAtIso;
        }

        const applied = await this.applyRemoteProgressRecord(params.userId, remote);
        if (applied.updatedLocal) downloadedCount += 1;
        if (applied.wasConflict) conflictsResolved += 1;
        if (applied.queuedMergedUpload) queuedMergedUploads = true;
      }

      if (page.length < DOWNLOAD_PAGE_SIZE) break;
      offset += page.length;
    }

    return {
      downloadedCount,
      conflictsResolved,
      nextWatermarkIso: maxWatermarkIso,
      queuedMergedUploads,
    };
  }

  private async applyRemoteProgressRecord(
    userId: string,
    remote: CloudProgressRecord,
  ): Promise<{ updatedLocal: boolean; wasConflict: boolean; queuedMergedUpload: boolean }> {
    const localRow = await this.storage.getProgressRow(userId, remote.problemId);
    const pendingEntry = await this.storage.getPendingMutation(userId, remote.problemId);

    const resolution = resolveProgressConflict({
      local: localRow,
      cloud: remote,
      hasPendingLocalChange: pendingEntry !== null,
      localDirtyFields: pendingEntry?.dirtyFields ?? null,
      pendingLocalUpdatedAtMs: pendingEntry?.localUpdatedAtMs ?? null,
    });

    if (resolution.requiresLocalUpdate) {
      await this.storage.putProgressRow({
        userId,
        problemId: remote.problemId,
        status: resolution.status,
        notes: resolution.notes,
        revisit: resolution.revisit,
        createdAtIso: remote.createdAtIso ?? localRow?.createdAtIso ?? remote.updatedAtIso,
        updatedAtIso: epochMsToUtcIso(resolution.resolvedUpdatedAtMs),
        updatedAtMs: resolution.resolvedUpdatedAtMs,
      });
    }

    let queuedMergedUpload = false;
    if (pendingEntry) {
      if (!resolution.requiresUpload) {
        await this.storage.deletePendingMutationIfUnchanged(
          userId,
          remote.problemId,
          pendingEntry.localUpdatedAtMs,
        );
      } else if (resolution.winner === 'MERGED') {
        const now = this.clock();
        await this.storage.putPendingMutation({
          ...pendingEntry,
          status: resolution.status,
          notes: resolution.notes,
          revisit: resolution.revisit,
          dirtyFields: SYNC_DIRTY_FIELDS.ALL,
          localUpdatedAtMs: resolution.resolvedUpdatedAtMs,
          queueStatus: 'PENDING',
          retryCount: 0,
          nextRetryAtMs: 0,
          lastError: null,
          updatedAtMs: now,
        });
        queuedMergedUpload = true;
      }
    }

    return {
      updatedLocal: resolution.requiresLocalUpdate,
      wasConflict: resolution.wasConflict,
      queuedMergedUpload,
    };
  }

  // ---------------------------------------------------------------------------
  // Real-Time Subscription & Reconnection Lifecycle
  // ---------------------------------------------------------------------------

  private openRealtimeChannel(userId: string): void {
    if (this.activeSubscription) {
      void this.activeSubscription.unsubscribe();
      this.activeSubscription = null;
    }

    this.activeSubscription = this.gateway.subscribeToUserChanges(userId, {
      onProgressEvent: (record) => {
        void this.handleRealtimeProgressEvent(userId, record);
      },
      onProfileEvent: (profilePatch) => {
        void this.handleRealtimeProfileEvent(userId, profilePatch);
      },
      onConnectionStateChange: (state) => {
        this.realtimeState = state;
        void this.emitStatusSnapshot(userId);
        if (state === 'CONNECTED') {
          this.reconnectBackoffMs = REALTIME_RECONNECT_INITIAL_MS;
          if (this.reconnectTimer) {
            clearTimeout(this.reconnectTimer);
            this.reconnectTimer = null;
          }
        } else if (
          (state === 'RECONNECTING' || state === 'DISCONNECTED') &&
          this.activeUserId === userId &&
          this.isOnlineProvider()
        ) {
          this.scheduleRealtimeReconnect(userId);
        }
      },
      onProfileDeleted: () => {
        if (this.activeUserId === userId) {
          void this.markAuthExpired(
            userId,
            'Your access has been revoked and your account data has been permanently removed by the administrator.',
            true,
          );
        }
      },
      onSubscribed: () => {
        // Recover any events missed during connection/reconnection window automatically.
        if (this.activeUserId === userId && this.isOnlineProvider()) {
          void this.synchronizeUser(userId, { forceRetry: false, fullPull: false });
        }
      },
    });
  }

  private async handleRealtimeProgressEvent(
    userId: string,
    record: CloudProgressRecord,
  ): Promise<void> {
    if (this.activeUserId !== userId || record.supabaseUserId !== userId) return;
    const outcome = await this.applyRemoteProgressRecord(userId, record);
    if (outcome.updatedLocal) {
      // Update lastSynced watermark cleanly so dashboard & sync badge reflect live receipt.
      const meta = await this.storage.getSyncMeta(userId);
      if (meta) {
        const prevMs = parseIsoToEpochMs(meta.lastPulledAtIso) ?? 0;
        if (record.updatedAtMs >= prevMs) {
          await this.storage.upsertSyncMeta({
            ...meta,
            lastPulledAtIso: record.updatedAtIso,
            lastSyncedAtMs: this.clock(),
          });
        }
      }
      this.listeners?.onDataChanged();
      await this.emitStatusSnapshot(userId);
    }
    if (outcome.queuedMergedUpload) {
      this.scheduleDebouncedSync(userId);
    }
  }

  private async handleRealtimeProfileEvent(
    userId: string,
    patch: {
      id: string;
      username: string;
      fullName: string;
      dateOfBirth: string;
      progressReplaceVersion: string;
      progressReplacedAtIso: string | null;
    },
  ): Promise<void> {
    if (this.activeUserId !== userId || patch.id !== userId) return;

    const meta = await this.storage.getSyncMeta(userId);
    const localGen = parseReplaceVersion(meta?.reconciledReplaceVersion ?? '0');
    const incomingGen = parseReplaceVersion(patch.progressReplaceVersion);

    if (meta) {
      await this.storage.upsertSyncMeta({
        ...meta,
        username: patch.username,
        fullName: patch.fullName,
        dateOfBirth: patch.dateOfBirth,
        progressReplacedAtIso: patch.progressReplacedAtIso,
      });
      this.listeners?.onProfileChanged({
        id: userId,
        email: meta.email,
        username: patch.username,
        fullName: patch.fullName,
        dateOfBirth: patch.dateOfBirth,
        progressReplaceVersion: patch.progressReplaceVersion,
        progressReplacedAtIso: patch.progressReplacedAtIso,
      });
    }

    // Trigger immediate full reconciliation if another device completed a Replace Restore
    // OR re-verify live session on profile touch (e.g., cross-device password change).
    if (incomingGen > localGen || this.isOnlineProvider()) {
      void this.synchronizeUser(userId, {
        forceRetry: false,
        fullPull: incomingGen > localGen,
      });
    }
  }

  private scheduleRealtimeReconnect(userId: string): void {
    if (this.reconnectTimer || this.activeUserId !== userId) return;
    const delayMs = this.reconnectBackoffMs;
    this.reconnectBackoffMs = Math.min(this.reconnectBackoffMs * 2, REALTIME_RECONNECT_MAX_MS);
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      if (this.activeUserId === userId && this.isOnlineProvider()) {
        this.openRealtimeChannel(userId);
      }
    }, delayMs);
  }

  private readonly handleWindowOnline = (): void => {
    if (!this.activeUserId) return;
    const uid = this.activeUserId;
    this.reconnectBackoffMs = REALTIME_RECONNECT_INITIAL_MS;
    this.openRealtimeChannel(uid);
    void this.synchronizeUser(uid, { forceRetry: false, fullPull: false });
  };

  private readonly handleWindowOffline = (): void => {
    if (!this.activeUserId) return;
    this.realtimeState = 'DISCONNECTED';
    void this.emitStatusSnapshot(this.activeUserId);
  };

  private readonly handleVisibilityChange = (): void => {
    if (
      typeof document !== 'undefined' &&
      document.visibilityState === 'visible' &&
      this.activeUserId &&
      this.isOnlineProvider()
    ) {
      void this.synchronizeUser(this.activeUserId, { forceRetry: false, fullPull: false });
    }
  };

  private attachBrowserLifecycleListeners(): void {
    if (this.domListenersAttached || typeof window === 'undefined') return;
    window.addEventListener('online', this.handleWindowOnline);
    window.addEventListener('offline', this.handleWindowOffline);
    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', this.handleVisibilityChange);
    }
    this.domListenersAttached = true;
  }

  private detachBrowserLifecycleListeners(): void {
    if (!this.domListenersAttached || typeof window === 'undefined') return;
    window.removeEventListener('online', this.handleWindowOnline);
    window.removeEventListener('offline', this.handleWindowOffline);
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.handleVisibilityChange);
    }
    this.domListenersAttached = false;
  }

  private startBroadcastChannel(userId: string): void {
    if (typeof BroadcastChannel === 'undefined') return;
    try {
      this.broadcastChannel = new BroadcastChannel(`dsa-tracker-sync-${userId}`);
      this.broadcastChannel.onmessage = () => {
        if (this.activeUserId === userId) {
          this.listeners?.onDataChanged();
          void this.emitStatusSnapshot(userId);
        }
      };
    } catch {
      this.broadcastChannel = null;
    }
  }

  private notifyCrossTab(eventType: string): void {
    try {
      this.broadcastChannel?.postMessage({ type: eventType, at: this.clock() });
    } catch {
      // Ignore cross-tab post errors.
    }
  }

  private async markBatchFailed(
    entries: readonly PendingMutationRecord[],
    message: string,
  ): Promise<void> {
    const now = this.clock();
    for (const entry of entries) {
      const nextRetry = entry.retryCount + 1;
      await this.storage.putPendingMutation({
        ...entry,
        queueStatus: 'FAILED',
        retryCount: nextRetry,
        nextRetryAtMs: now + computeBackoffMs(nextRetry),
        lastError: message,
        updatedAtMs: now,
      });
    }
  }

  private async markAuthExpired(
    userId: string,
    reason: string,
    revoked = false,
  ): Promise<void> {
    const now = this.clock();
    await this.storage.markAllPendingAuthRequired(userId, reason, now);
    const meta = await this.storage.getSyncMeta(userId);
    if (meta) {
      await this.storage.upsertSyncMeta({
        ...meta,
        authExpired: true,
        lastSyncError: reason,
      });
    }
    this.listeners?.onAuthExpired(reason, { revoked });
    await this.emitStatusSnapshot(userId);
  }

  private async recordTransientFailure(
    userId: string,
    message: string,
  ): Promise<SyncRunOutcome> {
    const meta = await this.storage.getSyncMeta(userId);
    if (meta) {
      await this.storage.upsertSyncMeta({
        ...meta,
        lastSyncError: message,
        authExpired: false,
      });
    }
    return { kind: 'transient_failure', message };
  }

  private async emitStatusSnapshot(userId: string): Promise<void> {
    if (!this.listeners) return;
    const snapshot = await this.getStatusSnapshot(userId);
    this.listeners.onSyncStatusChanged(snapshot);
  }
}

function computeOverlapWatermarkIso(lastPulledIso: string | null): string | null {
  const parsed = parseIsoToEpochMs(lastPulledIso);
  if (parsed === null) return null;
  return epochMsToUtcIso(Math.max(0, parsed - WATERMARK_OVERLAP_MS));
}

function computeBackoffMs(retryCount: number): number {
  switch (retryCount) {
    case 1:
      return 30_000;
    case 2:
      return 120_000;
    case 3:
      return 300_000;
    case 4:
      return 900_000;
    default:
      return 1_800_000;
  }
}

function metaToProfile(meta: UserSyncMeta, usernameOverride?: string): UserProfile {
  return {
    id: meta.userId,
    email: meta.email,
    username: usernameOverride ?? meta.username,
    fullName: meta.fullName,
    dateOfBirth: meta.dateOfBirth,
    progressReplaceVersion: meta.reconciledReplaceVersion,
    progressReplacedAtIso: meta.progressReplacedAtIso,
  };
}
