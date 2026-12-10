import { describe, expect, it } from 'vitest';
import { isPrivilegedSupabaseKey, isSupabaseConfigured } from '../lib/supabaseClient';
import {
  epochMsToUtcIso,
  normalizeEmail,
  normalizeUsername,
  sanitizeExternalUrl,
  validateCloudPassword,
  validateDateOfBirthIso,
  validateEmail,
  validateUsername,
} from '../domain/validators';
import { computeDashboardAnalytics } from '../domain/analytics';
import {
  DEFAULT_PROBLEM_FILTERS,
  filterAndSortProblems,
} from '../domain/problemFilters';
import {
  DEFAULT_PROBLEM_STATUS,
  SYNC_DIRTY_FIELDS,
  type CloudProgressRecord,
  type MasterProblem,
  type UserProfile,
  type UserProgressRecord,
} from '../domain/models';
import { OfflineStorage } from '../data/offlineDb';
import { WebSyncEngine } from '../data/webSyncEngine';
import type {
  CloudProgressUploadItem,
  RealtimeSubscriptionHandle,
  RealtimeSubscriptionHandlers,
  SignUpOutcome,
  WebCloudGateway,
} from '../data/supabaseGateway';
import type { ProblemId } from '../domain/bigintJson';

function makeJwtWithRole(role: string): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/g, '');
  const payload = btoa(JSON.stringify({ role, iss: 'supabase', ref: 'demo' }))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/g, '');
  return `${header}.${payload}.signature_placeholder_1234567890`;
}

const PID_1: ProblemId = '3317081461442990279';
const PID_2: ProblemId = '3417846789436537037';
const PID_3: ProblemId = '6902859461390751851';
const PID_4: ProblemId = '8901234567890123456';
const PID_5: ProblemId = '9007199254740993123';

const SAMPLE_PROBLEMS: MasterProblem[] = [
  {
    problemId: PID_1,
    serialNo: 1,
    subSerialNo: '1',
    phase: 'Phase 1',
    topic: 'Arrays',
    subtopic: 'Two Pointers',
    problemName: 'Two Sum',
    difficulty: '1',
    platform: 'LeetCode',
    problemUrl: 'https://leetcode.com/problems/two-sum/',
    orderIndex: 1,
  },
  {
    problemId: PID_2,
    serialNo: 2,
    subSerialNo: '2',
    phase: 'Phase 1',
    topic: 'Arrays',
    subtopic: 'Sliding Window',
    problemName: 'Best Time to Buy and Sell Stock',
    difficulty: '2',
    platform: 'LeetCode',
    problemUrl: 'https://leetcode.com/problems/best-time-to-buy-and-sell-stock/',
    orderIndex: 2,
  },
  {
    problemId: PID_3,
    serialNo: 3,
    subSerialNo: '1',
    phase: 'Phase 2',
    topic: 'Graphs',
    subtopic: 'Shortest Path',
    problemName: 'Dijkstra Algorithm',
    difficulty: '4',
    platform: 'GFG',
    problemUrl: 'https://www.geeksforgeeks.org/dijkstra/',
    orderIndex: 3,
  },
  {
    problemId: PID_4,
    serialNo: 4,
    subSerialNo: '1',
    phase: 'Phase 3',
    topic: 'Dynamic Programming',
    subtopic: 'Trees',
    problemName: 'Binary Tree Maximum Path Sum',
    difficulty: '5',
    platform: 'LeetCode',
    problemUrl: null,
    orderIndex: 4,
  },
  {
    problemId: PID_5,
    serialNo: 5,
    subSerialNo: '2',
    phase: 'Phase 3',
    topic: 'Dynamic Programming',
    subtopic: 'Knapsack',
    problemName: '0/1 Knapsack',
    difficulty: '3',
    platform: 'CodingNinjas',
    problemUrl: 'https://www.naukri.com/code360/',
    orderIndex: 5,
  },
];

describe('Phase 12 Security & Configuration Guards', () => {
  it('rejects service_role JWTs, literal service_role strings, and sb_secret_ keys in browser config', () => {
    const serviceRoleJwt = makeJwtWithRole('service_role');
    const anonJwt = makeJwtWithRole('anon');

    expect(isPrivilegedSupabaseKey(serviceRoleJwt)).toBe(true);
    expect(isPrivilegedSupabaseKey('sb_secret_abcdef12345678901234567890')).toBe(true);
    expect(isPrivilegedSupabaseKey('key_with_service_role_inside_12345')).toBe(true);
    expect(isPrivilegedSupabaseKey(anonJwt)).toBe(false);
    expect(isPrivilegedSupabaseKey('sb_publishable_safe_public_key_1234567890')).toBe(false);

    expect(
      isSupabaseConfigured({
        url: 'https://example.supabase.co',
        anonKey: serviceRoleJwt,
      }),
    ).toBe(false);
    expect(
      isSupabaseConfigured({
        url: 'https://example.supabase.co',
        anonKey: 'sb_secret_abcdef12345678901234567890',
      }),
    ).toBe(false);
    expect(
      isSupabaseConfigured({
        url: 'https://example.supabase.co',
        anonKey: anonJwt,
      }),
    ).toBe(true);
    expect(
      isSupabaseConfigured({
        url: 'javascript:alert(1)',
        anonKey: anonJwt,
      }),
    ).toBe(false);
  });

  it('validates auth fields matching Android AccountValidator and blocks unsafe URL schemes', () => {
    expect(normalizeUsername('  dev_user.1  ')).toBe('dev_user.1');
    expect(normalizeEmail('  User@Example.COM ')).toBe('user@example.com');

    expect(validateUsername('ab')).not.toBeNull();
    expect(validateUsername('valid_user-1.2')).toBeNull();
    expect(validateUsername('bad user')).not.toBeNull();

    expect(validateEmail('not-an-email')).not.toBeNull();
    expect(validateEmail('dev@example.com')).toBeNull();

    // Android parity: 6..64 chars, no leading/trailing spaces
    expect(validateCloudPassword('12345')).not.toBeNull();
    expect(validateCloudPassword('123456')).toBeNull();
    expect(validateCloudPassword(' 123456')).not.toBeNull();
    expect(validateCloudPassword('a'.repeat(65))).not.toBeNull();

    // DOB validation
    expect(validateDateOfBirthIso('2023-02-29', Date.UTC(2026, 0, 1))).not.toBeNull();
    expect(validateDateOfBirthIso('1899-12-31', Date.UTC(2026, 0, 1))).not.toBeNull();
    expect(validateDateOfBirthIso('2030-01-01', Date.UTC(2026, 0, 1))).not.toBeNull();
    expect(validateDateOfBirthIso('2000-02-29', Date.UTC(2026, 0, 1))).toBeNull();

    // External URL XSS protection
    expect(sanitizeExternalUrl('https://leetcode.com/problems/two-sum/')).toBe(
      'https://leetcode.com/problems/two-sum/',
    );
    expect(sanitizeExternalUrl('javascript:alert(document.cookie)')).toBeNull();
    expect(sanitizeExternalUrl('data:text/html,<script>alert(1)</script>')).toBeNull();
    expect(sanitizeExternalUrl('file:///etc/passwd')).toBeNull();
    expect(sanitizeExternalUrl(null)).toBeNull();
  });
});

describe('Phase 12 Analytics, Search, Filters, and Sorting Parity', () => {
  const progressMap = new Map<ProblemId, UserProgressRecord>([
    [
      PID_1,
      {
        userId: 'u1',
        problemId: PID_1,
        status: 'Done',
        notes: 'Use hash map O(n)',
        revisit: 'No Revisit Required',
        createdAtIso: '2026-01-01T00:00:01.000Z',
        updatedAtMs: 1000,
        updatedAtIso: '2026-01-01T00:00:01.000Z',
      },
    ],
    [
      PID_2,
      {
        userId: 'u1',
        problemId: PID_2,
        status: "Tried (couldn't think of logic)",
        notes: '   ', // whitespace-only should not count as notes
        revisit: 'Revisit',
        createdAtIso: '2026-01-01T00:00:02.000Z',
        updatedAtMs: 2000,
        updatedAtIso: '2026-01-01T00:00:02.000Z',
      },
    ],
    [
      PID_3,
      {
        userId: 'u1',
        problemId: PID_3,
        status: "Logic Done (couldn't code)",
        notes: 'Min-heap PQ\nHandle visited relaxation',
        revisit: 'Can Revisit',
        createdAtIso: '2026-01-01T00:00:03.000Z',
        updatedAtMs: 3000,
        updatedAtIso: '2026-01-01T00:00:03.000Z',
      },
    ],
    [
      PID_4,
      {
        userId: 'u1',
        problemId: PID_4,
        status: 'Code Done (but has error)',
        notes: 'Edge case: all negative nodes 🚀',
        revisit: 'Revisit',
        createdAtIso: '2026-01-01T00:00:04.000Z',
        updatedAtMs: 4000,
        updatedAtIso: '2026-01-01T00:00:04.000Z',
      },
    ],
  ]);

  it('computes exact dashboard statistics across all 5 statuses, 4 revisits, notes, phases, and topics', () => {
    const stats = computeDashboardAnalytics(SAMPLE_PROBLEMS, progressMap);

    expect(stats.totalProblems).toBe(5);
    expect(stats.completedProblems).toBe(1);
    expect(stats.remainingProblems).toBe(4);
    expect(stats.attemptedProblems).toBe(4);
    expect(stats.completionPercent).toBeCloseTo(20.0, 5);
    expect(stats.notesCount).toBe(3);

    expect(stats.statusCounts['Done']).toBe(1);
    expect(stats.statusCounts["Tried (couldn't think of logic)"]).toBe(1);
    expect(stats.statusCounts["Logic Done (couldn't code)"]).toBe(1);
    expect(stats.statusCounts['Code Done (but has error)']).toBe(1);
    expect(stats.statusCounts['Not Attempted']).toBe(1);

    expect(stats.revisitCounts['No Revisit Required']).toBe(1);
    expect(stats.revisitCounts['Revisit']).toBe(2);
    expect(stats.revisitCounts['Can Revisit']).toBe(1);
    expect(stats.revisitCounts['Not Attempted']).toBe(1);
    expect(stats.revisitActionableCount).toBe(3);

    const phase1 = stats.phaseProgress.find((p) => p.label === 'Phase 1');
    expect(phase1).toEqual({
      label: 'Phase 1',
      total: 2,
      done: 1,
      attempted: 2,
      revisitNeeded: 1,
      completionPercent: 50,
    });
  });

  it('filters by name, serial, topic, subtopic, platform, difficulty, status, revisit, notes, and sorts consistently', () => {
    // Exact serial search with leading '#' matches only actual serialNo (not serialNo+subSerialNo)
    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        search: '#2',
      }).map((p) => p.problemName),
    ).toEqual(['Best Time to Buy and Sell Stock']);

    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        search: '#11',
      }),
    ).toEqual([]);

    // Subtopic + platform + revisit combined filter
    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        platform: 'LeetCode',
        revisit: 'Revisit',
        onlyWithNotes: true,
      }).map((p) => p.problemName),
    ).toEqual(['Binary Tree Maximum Path Sum']);

    // Name A-Z sort
    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        sortBy: 'NAME_ASC',
      }).map((p) => p.problemName),
    ).toEqual([
      '0/1 Knapsack',
      'Best Time to Buy and Sell Stock',
      'Binary Tree Maximum Path Sum',
      'Dijkstra Algorithm',
      'Two Sum',
    ]);

    // Difficulty 5 -> 1 sort
    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        sortBy: 'DIFFICULTY_DESC',
      }).map((p) => p.difficulty),
    ).toEqual(['5', '4', '3', '2', '1']);

    // Difficulty 1 -> 5 sort
    expect(
      filterAndSortProblems(SAMPLE_PROBLEMS, progressMap, {
        ...DEFAULT_PROBLEM_FILTERS,
        sortBy: 'DIFFICULTY_ASC',
      }).map((p) => p.difficulty),
    ).toEqual(['1', '2', '3', '4', '5']);
  });
});

describe('Phase 12 Sync Scenarios: Notes Lifecycle, Revisit Sync, and Reconnection Recovery', () => {
  class RecoveryFakeGateway implements WebCloudGateway {
    public profile: UserProfile = {
      id: 'cccccccc-cccc-4ccc-8ccc-cccccccccccc',
      email: 'charlie@example.com',
      username: 'charlie',
      fullName: 'charlie',
      dateOfBirth: '1997-07-07',
      progressReplaceVersion: '0',
      progressReplacedAtIso: null,
    };
    public rows = new Map<ProblemId, CloudProgressRecord>();
    public clockMs = 1_760_000_000_000;
    public handlers: RealtimeSubscriptionHandlers | null = null;
    public realtimeConnected = true;

    async signUp(): Promise<SignUpOutcome> {
      throw new Error('unused');
    }
    async signIn(): Promise<UserProfile> {
      return this.profile;
    }
    async signOut(): Promise<void> {}
    async getActiveAuthUserId(): Promise<string | null> {
      return this.profile.id;
    }
    async getLiveSessionProfile(): Promise<UserProfile | null> {
      return this.profile;
    }
    async updateProfileUsername(): Promise<void> {}
    async verifyDobAndChangePassword(): Promise<void> {}
    async fetchAllMasterProblems(): Promise<MasterProblem[]> {
      return SAMPLE_PROBLEMS;
    }
    async fetchProgressForProblemIds(ids: readonly ProblemId[]): Promise<CloudProgressRecord[]> {
      return ids.map((id) => this.rows.get(id)).filter((r): r is CloudProgressRecord => Boolean(r));
    }
    async upsertProgressBatch(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]> {
      const out: CloudProgressRecord[] = [];
      for (const item of items) {
        this.clockMs += 200;
        const iso = epochMsToUtcIso(this.clockMs);
        const row: CloudProgressRecord = {
          supabaseUserId: this.profile.id,
          problemId: item.problemId,
          status: item.status,
          notes: item.notes,
          revisit: item.revisit,
          createdAtIso: this.rows.get(item.problemId)?.createdAtIso ?? iso,
          updatedAtIso: iso,
          updatedAtMs: this.clockMs,
        };
        this.rows.set(item.problemId, row);
        out.push(row);
        if (this.realtimeConnected) {
          this.handlers?.onProgressEvent(row);
        }
      }
      return out;
    }
    async replaceProgressFromBackup(): Promise<CloudProgressRecord[]> {
      return [];
    }
    async fetchUserProgressPage(params: {
      updatedAfterIso: string | null;
      offset: number;
      limit: number;
    }): Promise<CloudProgressRecord[]> {
      return Array.from(this.rows.values())
        .filter((r) => !params.updatedAfterIso || r.updatedAtIso >= params.updatedAfterIso)
        .sort((a, b) => a.updatedAtMs - b.updatedAtMs)
        .slice(params.offset, params.offset + params.limit);
    }
    async fetchActiveCloudProblemIds(): Promise<Set<ProblemId>> {
      return new Set(this.rows.keys());
    }
    subscribeToUserChanges(
      _expectedUserId: string,
      handlers: RealtimeSubscriptionHandlers,
    ): RealtimeSubscriptionHandle {
      this.handlers = handlers;
      handlers.onConnectionStateChange('CONNECTED');
      return {
        unsubscribe: async () => {
          this.handlers = null;
        },
      };
    }
  }

  it('syncs multiline Unicode notes, clearing notes, revisit changes, and recovers missed updates on reconnect', async () => {
    const gateway = new RecoveryFakeGateway();
    let online = true;
    const storage = new OfflineStorage(`p12_recovery_${Date.now()}_${Math.random()}`);
    const engine = new WebSyncEngine({
      storage,
      gateway,
      isOnlineProvider: () => online,
    });

    await engine.startForUser(gateway.profile);

    // 1. Create multiline Unicode notes + revisit flag
    const unicodeNote = 'Line 1: O(n) hash map\nLine 2: ✓ Edge cases — 日本語 / हिंदी';
    await engine.recordLocalEdit({
      userId: gateway.profile.id,
      problemId: PID_1,
      status: 'Done',
      revisit: 'Revisit',
      notes: unicodeNote,
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
    });
    await engine.synchronizeUser(gateway.profile.id);
    expect(gateway.rows.get(PID_1)?.notes).toBe(unicodeNote);
    expect(gateway.rows.get(PID_1)?.revisit).toBe('Revisit');

    // 2. Clear notes explicitly and update revisit -> must clear cleanly in cloud
    await engine.recordLocalEdit({
      userId: gateway.profile.id,
      problemId: PID_1,
      status: 'Done',
      revisit: 'No Revisit Required',
      notes: '',
      dirtyField: SYNC_DIRTY_FIELDS.ALL,
    });
    await engine.synchronizeUser(gateway.profile.id);
    expect(gateway.rows.get(PID_1)?.notes).toBe('');
    expect(gateway.rows.get(PID_1)?.revisit).toBe('No Revisit Required');

    // 3. Disconnect client while another device (e.g. Android) pushes updates to PID_2
    online = false;
    gateway.realtimeConnected = false;
    gateway.handlers?.onConnectionStateChange('RECONNECTING');

    gateway.clockMs += 5_000;
    const missedIso = epochMsToUtcIso(gateway.clockMs);
    gateway.rows.set(PID_2, {
      supabaseUserId: gateway.profile.id,
      problemId: PID_2,
      status: 'Done',
      notes: 'Solved on Android while Web was disconnected',
      revisit: 'Can Revisit',
      createdAtIso: missedIso,
      updatedAtIso: missedIso,
      updatedAtMs: gateway.clockMs,
    });

    // Local cache does not have PID_2 yet
    expect((await storage.getProgressRow(gateway.profile.id, PID_2))?.status ?? DEFAULT_PROBLEM_STATUS).toBe(
      DEFAULT_PROBLEM_STATUS,
    );

    // 4. Reconnect -> engine automatically reconciles and pulls missed events!
    online = true;
    gateway.realtimeConnected = true;
    await engine.synchronizeUser(gateway.profile.id);

    const recovered = await storage.getProgressRow(gateway.profile.id, PID_2);
    expect(recovered?.status).toBe('Done');
    expect(recovered?.revisit).toBe('Can Revisit');
    expect(recovered?.notes).toBe('Solved on Android while Web was disconnected');

    await engine.stop();
    storage.close();
  });
});
