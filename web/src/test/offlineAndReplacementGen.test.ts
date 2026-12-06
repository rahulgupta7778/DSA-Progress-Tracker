import { describe, expect, it } from 'vitest';
import { OfflineStorage } from '../data/offlineDb';
import { WebSyncEngine } from '../data/webSyncEngine';
import type {
  CloudProgressUploadItem,
  RealtimeSubscriptionHandle,
  RealtimeSubscriptionHandlers,
  SignUpOutcome,
  WebCloudGateway,
} from '../data/supabaseGateway';
import {
  DEFAULT_PROBLEM_STATUS,
  SYNC_DIRTY_FIELDS,
  type CloudProgressRecord,
  type MasterProblem,
  type UserProfile,
} from '../domain/models';
import type { ProblemId } from '../domain/bigintJson';
import { epochMsToUtcIso } from '../domain/validators';

const USER_A = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
const USER_B = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';

const PID_1 = '3317081461442990279';
const PID_2 = '3417846789436537037';
const PID_3 = '6902859461390751851';

class FakeCloudBackend implements WebCloudGateway {
  public profiles = new Map<string, UserProfile>();
  public rowsByUser = new Map<string, Map<ProblemId, CloudProgressRecord>>();
  public activeUid: string | null = USER_A;
  public handlersByUser = new Map<string, Set<RealtimeSubscriptionHandlers>>();
  public realtimeDeliveryEnabled = true;
  public clockMs = 1_750_000_000_000;

  constructor() {
    this.profiles.set(USER_A, {
      id: USER_A,
      email: 'alice@example.com',
      username: 'alice',
      fullName: 'alice',
      dateOfBirth: '1999-01-01',
      progressReplaceVersion: '0',
      progressReplacedAtIso: null,
    });
    this.profiles.set(USER_B, {
      id: USER_B,
      email: 'bob@example.com',
      username: 'bob',
      fullName: 'bob',
      dateOfBirth: '1998-02-02',
      progressReplaceVersion: '0',
      progressReplacedAtIso: null,
    });
  }

  private userMap(uid: string): Map<ProblemId, CloudProgressRecord> {
    let m = this.rowsByUser.get(uid);
    if (!m) {
      m = new Map();
      this.rowsByUser.set(uid, m);
    }
    return m;
  }

  async signUp(): Promise<SignUpOutcome> {
    throw new Error('Not used in sync tests');
  }
  async signIn(): Promise<UserProfile> {
    return this.profiles.get(this.activeUid!)!;
  }
  async signOut(): Promise<void> {
    this.activeUid = null;
  }
  async getActiveAuthUserId(): Promise<string | null> {
    return this.activeUid;
  }
  async getLiveSessionProfile(): Promise<UserProfile | null> {
    return this.activeUid ? (this.profiles.get(this.activeUid) ?? null) : null;
  }
  async updateProfileUsername(userId: string, username: string): Promise<void> {
    const p = this.profiles.get(userId)!;
    const updated: UserProfile = { ...p, username };
    this.profiles.set(userId, updated);
    this.emitProfile(updated);
  }
  async verifyDobAndChangePassword(): Promise<void> {
    return;
  }
  async fetchAllMasterProblems(): Promise<MasterProblem[]> {
    return [];
  }
  async fetchProgressForProblemIds(problemIds: readonly ProblemId[]): Promise<CloudProgressRecord[]> {
    const uid = this.activeUid!;
    const m = this.userMap(uid);
    return problemIds.map((id) => m.get(id)).filter((r): r is CloudProgressRecord => Boolean(r));
  }
  async upsertProgressBatch(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]> {
    const uid = this.activeUid!;
    const m = this.userMap(uid);
    const confirmed: CloudProgressRecord[] = [];
    for (const item of items) {
      this.clockMs += 100;
      const iso = epochMsToUtcIso(this.clockMs);
      const prev = m.get(item.problemId);
      const row: CloudProgressRecord = {
        supabaseUserId: uid,
        problemId: item.problemId,
        status: item.status,
        notes: item.notes,
        revisit: item.revisit,
        createdAtIso: prev?.createdAtIso ?? iso,
        updatedAtIso: iso,
        updatedAtMs: this.clockMs,
      };
      m.set(item.problemId, row);
      confirmed.push(row);
      this.emitProgress(uid, row);
    }
    return confirmed;
  }
  async replaceProgressFromBackup(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]> {
    const uid = this.activeUid!;
    const m = new Map<ProblemId, CloudProgressRecord>();
    const confirmed: CloudProgressRecord[] = [];
    for (const item of items) {
      this.clockMs += 100;
      const iso = epochMsToUtcIso(this.clockMs);
      const row: CloudProgressRecord = {
        supabaseUserId: uid,
        problemId: item.problemId,
        status: item.status,
        notes: item.notes,
        revisit: item.revisit,
        createdAtIso: iso,
        updatedAtIso: iso,
        updatedAtMs: this.clockMs,
      };
      m.set(item.problemId, row);
      confirmed.push(row);
    }
    this.rowsByUser.set(uid, m);

    const p = this.profiles.get(uid)!;
    const nextGen = (BigInt(p.progressReplaceVersion) + 1n).toString(10);
    this.clockMs += 50;
    const updatedProfile: UserProfile = {
      ...p,
      progressReplaceVersion: nextGen,
      progressReplacedAtIso: epochMsToUtcIso(this.clockMs),
    };
    this.profiles.set(uid, updatedProfile);
    this.emitProfile(updatedProfile);
    for (const row of confirmed) {
      this.emitProgress(uid, row);
    }
    return confirmed;
  }
  async fetchUserProgressPage(params: {
    updatedAfterIso: string | null;
    offset: number;
    limit: number;
  }): Promise<CloudProgressRecord[]> {
    const uid = this.activeUid!;
    const rows = Array.from(this.userMap(uid).values())
      .filter((r) => !params.updatedAfterIso || r.updatedAtIso >= params.updatedAfterIso)
      .sort((a, b) => a.updatedAtMs - b.updatedAtMs);
    return rows.slice(params.offset, params.offset + params.limit);
  }
  async fetchActiveCloudProblemIds(): Promise<Set<ProblemId>> {
    const uid = this.activeUid!;
    return new Set(this.userMap(uid).keys());
  }
  subscribeToUserChanges(
    expectedUserId: string,
    handlers: RealtimeSubscriptionHandlers,
  ): RealtimeSubscriptionHandle {
    let set = this.handlersByUser.get(expectedUserId);
    if (!set) {
      set = new Set();
      this.handlersByUser.set(expectedUserId, set);
    }
    set.add(handlers);
    handlers.onConnectionStateChange('CONNECTED');
    return {
      unsubscribe: async () => {
        set?.delete(handlers);
      },
    };
  }

  emitProgress(uid: string, row: CloudProgressRecord): void {
    if (!this.realtimeDeliveryEnabled) return;
    const listeners = this.handlersByUser.get(uid);
    if (!listeners) return;
    for (const h of listeners) h.onProgressEvent(row);
  }

  emitProfile(profile: UserProfile): void {
    if (!this.realtimeDeliveryEnabled) return;
    const listeners = this.handlersByUser.get(profile.id);
    if (!listeners) return;
    for (const h of listeners) {
      h.onProfileEvent({
        id: profile.id,
        username: profile.username,
        fullName: profile.fullName,
        dateOfBirth: profile.dateOfBirth,
        progressReplaceVersion: profile.progressReplaceVersion,
        progressReplacedAtIso: profile.progressReplacedAtIso,
      });
    }
  }
}

describe('IndexedDB isolation, Real-Time Sync, and Replacement-Generation Protection', () => {
  it('persists offline edits across reload, isolates User A vs User B, and purges only signed-out user data', async () => {
    const dbName = `isolation_test_${Date.now()}_${Math.random()}`;
    const storage1 = new OfflineStorage(dbName);

    await storage1.recordLocalProgressEdit({
      userId: USER_A,
      problemId: PID_1,
      status: 'Done',
      notes: 'Alice private note',
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
      nowMs: 1_000,
    });
    await storage1.recordLocalProgressEdit({
      userId: USER_B,
      problemId: PID_1,
      status: "Tried (couldn't think of logic)",
      notes: 'Bob private note',
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
      nowMs: 2_000,
    });
    storage1.close();

    // Reopen database (simulating page refresh)
    const storage2 = new OfflineStorage(dbName);
    const aliceMap = await storage2.getProgressMapForUser(USER_A);
    const bobMap = await storage2.getProgressMapForUser(USER_B);

    expect(aliceMap.get(PID_1)?.notes).toBe('Alice private note');
    expect(bobMap.get(PID_1)?.notes).toBe('Bob private note');

    // Clear User A on confirmed logout -> User B untouched
    await storage2.clearUserOfflineData(USER_A);
    expect((await storage2.getProgressMapForUser(USER_A)).size).toBe(0);
    expect((await storage2.getPendingMutationsForUser(USER_A)).length).toBe(0);
    expect((await storage2.getProgressMapForUser(USER_B)).get(PID_1)?.notes).toBe('Bob private note');
    storage2.close();
  });

  it('MANDATORY CORRECTION #1: prevents old offline edits from resurrecting records deleted by cross-device Replace Restore, quarantines them safely, and supports Re-apply & Discard', async () => {
    const cloud = new FakeCloudBackend();
    let laptopOnline = true;
    let laptopClock = 1_750_000_000_000;

    const storage = new OfflineStorage(`replace_gen_${Date.now()}_${Math.random()}`);
    const engine = new WebSyncEngine({
      storage,
      gateway: cloud,
      clock: () => laptopClock,
      isOnlineProvider: () => laptopOnline,
    });

    await engine.startForUser(cloud.profiles.get(USER_A)!);

    // Initial state: PID_1 and PID_2 exist in cloud at generation 0
    await cloud.upsertProgressBatch([
      { problemId: PID_1, status: 'Done', notes: 'Initial P1', revisit: 'No Revisit Required' },
      { problemId: PID_2, status: 'Done', notes: 'Initial P2', revisit: 'Revisit' },
    ]);
    await engine.synchronizeUser(USER_A, { fullPull: true });

    // Laptop goes OFFLINE (no network & no Realtime frames) and edits PID_1 & PID_2 under baseReplaceVersion = 0
    laptopOnline = false;
    cloud.realtimeDeliveryEnabled = false;
    laptopClock += 5_000;
    await engine.recordLocalEdit({
      userId: USER_A,
      problemId: PID_1,
      status: 'Done',
      notes: 'Offline laptop edit on deleted P1',
      dirtyField: SYNC_DIRTY_FIELDS.NOTES,
    });
    await engine.recordLocalEdit({
      userId: USER_A,
      problemId: PID_2,
      status: 'Code Done (but has error)',
      notes: 'Offline laptop edit on kept P2',
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
    });

    // Meanwhile, Android phone performs Replace Restore keeping ONLY PID_2 (removing PID_1, adding PID_3)
    // Atomically increments profiles.progress_replace_version: 0 -> 1
    await cloud.replaceProgressFromBackup([
      { problemId: PID_2, status: 'Done', notes: 'Restored P2 from backup', revisit: 'No Revisit Required' },
      { problemId: PID_3, status: 'Done', notes: 'Restored P3 from backup', revisit: 'Revisit' },
    ]);

    // Laptop reconnects and synchronizes!
    laptopOnline = true;
    cloud.realtimeDeliveryEnabled = true;
    const outcome = await engine.synchronizeUser(USER_A, { fullPull: false });
    expect(outcome.kind).toBe('success');
    if (outcome.kind === 'success') {
      expect(outcome.quarantinedCount).toBe(2);
    }

    // CRITICAL ASSERTION 1: PID_1 MUST NOT be resurrected in Supabase!
    const activeCloudIds = await cloud.fetchActiveCloudProblemIds();
    expect(activeCloudIds.has(PID_1)).toBe(false);
    expect(activeCloudIds.has(PID_2)).toBe(true);
    expect(activeCloudIds.has(PID_3)).toBe(true);

    // CRITICAL ASSERTION 2: Local laptop state reflects cloud Replace Restore accurately
    const localAfter = await storage.getProgressMapForUser(USER_A);
    expect(localAfter.get(PID_1)?.status ?? DEFAULT_PROBLEM_STATUS).toBe(DEFAULT_PROBLEM_STATUS);
    expect(localAfter.get(PID_1)?.notes ?? '').toBe('');
    expect(localAfter.get(PID_2)?.notes).toBe('Restored P2 from backup');
    expect(localAfter.get(PID_3)?.status).toBe('Done');

    // CRITICAL ASSERTION 3: Old offline edits were NOT silently lost — they are quarantined!
    const quarantined = await storage.getQuarantinedEditsForUser(USER_A);
    expect(quarantined).toHaveLength(2);
    expect(quarantined.every((q) => q.baseReplaceVersion === '0' && q.supersededByReplaceVersion === '1')).toBe(true);

    // CRITICAL ASSERTION 4: New edits created AFTER replacement (generation 1) sync normally!
    laptopClock += 5_000;
    await engine.recordLocalEdit({
      userId: USER_A,
      problemId: PID_3,
      status: 'Done',
      notes: 'Post-replace laptop edit',
      dirtyField: SYNC_DIRTY_FIELDS.NOTES,
    });
    await engine.synchronizeUser(USER_A);
    expect(cloud.rowsByUser.get(USER_A)?.get(PID_3)?.notes).toContain('Post-replace laptop edit');

    // CRITICAL ASSERTION 5: Explicit user recovery ("Re-apply & Sync") merges notes losslessly & uploads!
    const reappliedCount = await engine.reapplyQuarantinedOfflineEdits(USER_A);
    expect(reappliedCount).toBe(2);
    expect((await storage.getQuarantinedEditsForUser(USER_A)).length).toBe(0);
    expect(cloud.rowsByUser.get(USER_A)?.get(PID_1)?.notes).toBe('Offline laptop edit on deleted P1');
    expect(cloud.rowsByUser.get(USER_A)?.get(PID_2)?.notes).toContain('Offline laptop edit on kept P2');
    expect(cloud.rowsByUser.get(USER_A)?.get(PID_2)?.notes).toContain('Restored P2 from backup');

    await engine.stop();
    storage.close();
  });

  it('propagates real-time updates automatically between two live devices without manual refresh', async () => {
    const cloud = new FakeCloudBackend();
    const storageWeb1 = new OfflineStorage(`rt_web1_${Date.now()}_${Math.random()}`);
    const storageWeb2 = new OfflineStorage(`rt_web2_${Date.now()}_${Math.random()}`);

    const engine1 = new WebSyncEngine({ storage: storageWeb1, gateway: cloud });
    const engine2 = new WebSyncEngine({ storage: storageWeb2, gateway: cloud });

    let web2DataChangedCalls = 0;
    let web2ObservedUsername = 'alice';
    engine2.setListeners({
      onDataChanged: () => {
        web2DataChangedCalls += 1;
      },
      onProfileChanged: (p) => {
        web2ObservedUsername = p.username;
      },
      onSyncStatusChanged: () => undefined,
      onAuthExpired: () => undefined,
    });

    await engine1.startForUser(cloud.profiles.get(USER_A)!);
    await engine2.startForUser(cloud.profiles.get(USER_A)!);

    // Device 1 edits PID_1 and syncs -> Realtime delivers immediately to Device 2
    await engine1.recordLocalEdit({
      userId: USER_A,
      problemId: PID_1,
      status: 'Done',
      notes: 'Solved on Device 1',
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
    });
    await engine1.synchronizeUser(USER_A);

    // Wait microtasks for async Realtime event handler on Device 2
    await new Promise((r) => setTimeout(r, 40));

    const dev2Row = await storageWeb2.getProgressRow(USER_A, PID_1);
    expect(dev2Row?.status).toBe('Done');
    expect(dev2Row?.notes).toBe('Solved on Device 1');
    expect(web2DataChangedCalls).toBeGreaterThan(0);

    // Device 1 renames username -> Realtime profile UPDATE arrives on Device 2 automatically
    await engine1.updateUsername(USER_A, 'alice_updated');
    await new Promise((r) => setTimeout(r, 40));
    expect(web2ObservedUsername).toBe('alice_updated');

    await engine1.stop();
    await engine2.stop();
    storageWeb1.close();
    storageWeb2.close();
  });
});
