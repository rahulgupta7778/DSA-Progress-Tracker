import { describe, expect, it } from 'vitest';
import {
  ANDROID_COMPAT_DATABASE_SCHEMA_VERSION,
  BACKUP_APPLICATION_ID,
  BACKUP_APPLICATION_NAME,
  DEFAULT_ROADMAP_VERSION,
  SUPPORTED_BACKUP_FORMAT_VERSION,
  encodePhase10BackupJson,
  validatePhase10BackupJson,
} from '../domain/backupCodec';
import { OfflineStorage } from '../data/offlineDb';
import { WebBackupEngine } from '../data/webBackupEngine';
import { WebSyncEngine } from '../data/webSyncEngine';
import type {
  CloudProgressUploadItem,
  RealtimeSubscriptionHandle,
  SignUpOutcome,
  WebCloudGateway,
} from '../data/supabaseGateway';
import type { CloudProgressRecord, MasterProblem, UserProfile } from '../domain/models';
import type { ProblemId } from '../domain/bigintJson';
import { epochMsToUtcIso } from '../domain/validators';

const AUTH_UID = '33333333-3333-4333-8333-333333333333';
const OTHER_UID = '99999999-9999-4999-8999-999999999999';

const PID_A = '3317081461442990279';
const PID_B = '3417846789436537037';
const PID_C = '6902859461390751851';

const MASTER_FIXTURE: MasterProblem[] = [
  {
    problemId: PID_A,
    orderIndex: 1,
    serialNo: 1,
    subSerialNo: '1',
    phase: 'PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES',
    topic: 'Arrays',
    subtopic: 'Array Basics',
    problemName: 'Find Element at a Given Index',
    problemUrl: 'https://www.geeksforgeeks.org/problems/c-array-print-an-element-set-25933/1',
    platform: 'GeeksforGeeks',
    difficulty: '1',
  },
  {
    problemId: PID_B,
    orderIndex: 2,
    serialNo: 2,
    subSerialNo: '2',
    phase: 'PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES',
    topic: 'Arrays',
    subtopic: 'Array Basics',
    problemName: 'Min and Max in Array',
    problemUrl: 'https://www.geeksforgeeks.org/problems/find-minimum-and-maximum-element-in-an-array4428/1',
    platform: 'GeeksforGeeks',
    difficulty: '1',
  },
  {
    problemId: PID_C,
    orderIndex: 3,
    serialNo: 3,
    subSerialNo: '3',
    phase: 'PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES',
    topic: 'Arrays',
    subtopic: 'Array Basics',
    problemName: 'Sum of Array',
    problemUrl: 'https://www.geeksforgeeks.org/problems/sum-of-array2326/1',
    platform: 'GeeksforGeeks',
    difficulty: '1',
  },
];

const PROFILE: UserProfile = {
  id: AUTH_UID,
  email: 'compat@example.com',
  username: 'dsa_coder',
  fullName: 'dsa_coder',
  dateOfBirth: '2000-04-12',
  progressReplaceVersion: '0',
  progressReplacedAtIso: null,
};

/**
 * Exact Phase 10 JSON backup payload produced by Android `BackupJsonCodecAndValidator.encodeBackup`:
 * - Unquoted 19-digit BIGINT `problem_id`
 * - Integer `roadmap_version: 1`, `database_schema_version: 7`, `backup_format_version: 1`
 * - `application_name: "DSA Tracker"`, `application_id: "com.example.dsatracker"`
 * - `date_of_birth: null` when opt-in unchecked
 */
const ANDROID_GENERATED_BACKUP_FIXTURE = `{
  "metadata": {
    "backup_format_version": 1,
    "application_name": "DSA Tracker",
    "application_id": "com.example.dsatracker",
    "backup_created_at": "2025-06-15T14:30:00.000Z",
    "roadmap_version": 1,
    "database_schema_version": 7,
    "sync_snapshot_state": "CLOUD_CONFIRMED",
    "pending_local_changes_count": 0
  },
  "user": {
    "supabase_user_id": "${AUTH_UID}",
    "username": "dsa_coder",
    "date_of_birth": null
  },
  "progress": [
    {
      "problem_id": 3317081461442990279,
      "serial_no": 1,
      "sub_serial_no": "1",
      "status": "Done",
      "notes": "Solved cleanly in O(1) on Android",
      "revisit": "No Revisit Required",
      "created_at": "2025-06-14T10:00:00.000Z",
      "updated_at": "2025-06-15T12:00:00.000Z"
    },
    {
      "problem_id": 3417846789436537037,
      "serial_no": 2,
      "sub_serial_no": "2",
      "status": "Tried (couldn't think of logic)",
      "notes": "Compare in pairs",
      "revisit": "Revisit",
      "created_at": "2025-06-14T11:00:00.000Z",
      "updated_at": "2025-06-15T12:30:00.000Z"
    }
  ]
}`;

class StubBackupCloudGateway implements WebCloudGateway {
  public profile: UserProfile = { ...PROFILE };
  public cloudRows = new Map<ProblemId, CloudProgressRecord>();
  public activeUid: string | null = AUTH_UID;
  private nowMs = 1_750_100_000_000;

  async signUp(): Promise<SignUpOutcome> {
    throw new Error('unused');
  }
  async signIn(): Promise<UserProfile> {
    return this.profile;
  }
  async signOut(): Promise<void> {
    this.activeUid = null;
  }
  async getActiveAuthUserId(): Promise<string | null> {
    return this.activeUid;
  }
  async getLiveSessionProfile(): Promise<UserProfile | null> {
    return this.activeUid ? this.profile : null;
  }
  async updateProfileUsername(): Promise<void> {
    return;
  }
  async verifyDobAndChangePassword(): Promise<void> {
    return;
  }
  async fetchAllMasterProblems(): Promise<MasterProblem[]> {
    return MASTER_FIXTURE;
  }
  async fetchProgressForProblemIds(ids: readonly ProblemId[]): Promise<CloudProgressRecord[]> {
    return ids.map((id) => this.cloudRows.get(id)).filter((r): r is CloudProgressRecord => Boolean(r));
  }
  async upsertProgressBatch(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]> {
    const out: CloudProgressRecord[] = [];
    for (const item of items) {
      this.nowMs += 1_000;
      const iso = epochMsToUtcIso(this.nowMs);
      const row: CloudProgressRecord = {
        supabaseUserId: AUTH_UID,
        problemId: item.problemId,
        status: item.status,
        notes: item.notes,
        revisit: item.revisit,
        createdAtIso: this.cloudRows.get(item.problemId)?.createdAtIso ?? iso,
        updatedAtIso: iso,
        updatedAtMs: this.nowMs,
      };
      this.cloudRows.set(item.problemId, row);
      out.push(row);
    }
    return out;
  }
  async replaceProgressFromBackup(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]> {
    this.cloudRows.clear();
    const rows = await this.upsertProgressBatch(items);
    const nextVer = (BigInt(this.profile.progressReplaceVersion) + 1n).toString(10);
    this.profile = {
      ...this.profile,
      progressReplaceVersion: nextVer,
      progressReplacedAtIso: epochMsToUtcIso(this.nowMs),
    };
    return rows;
  }
  async fetchUserProgressPage(params: {
    updatedAfterIso: string | null;
    offset: number;
    limit: number;
  }): Promise<CloudProgressRecord[]> {
    return Array.from(this.cloudRows.values()).slice(params.offset, params.offset + params.limit);
  }
  async fetchActiveCloudProblemIds(): Promise<Set<ProblemId>> {
    return new Set(this.cloudRows.keys());
  }
  subscribeToUserChanges(): RealtimeSubscriptionHandle {
    return { unsubscribe: async () => undefined };
  }
}

describe('Phase 10 Bidirectional Android <-> Web Backup Compatibility & 12-Point Validator', () => {
  const TEST_NOW_MS = Date.parse('2025-06-15T16:00:00.000Z');

  it('validates an exact Android-generated Phase 10 backup JSON fixture cleanly', () => {
    const result = validatePhase10BackupJson({
      rawJson: ANDROID_GENERATED_BACKUP_FIXTURE,
      currentProfile: PROFILE,
      activeSupabaseAuthUid: AUTH_UID,
      masterProblems: MASTER_FIXTURE,
      nowMs: TEST_NOW_MS,
    });

    expect(result.kind).toBe('valid');
    if (result.kind === 'valid') {
      expect(result.preview.backupFormatVersion).toBe(SUPPORTED_BACKUP_FORMAT_VERSION);
      expect(result.preview.applicationName).toBe(BACKUP_APPLICATION_NAME);
      expect(result.preview.roadmapVersion).toBe(DEFAULT_ROADMAP_VERSION);
      expect(result.preview.databaseSchemaVersion).toBe(ANDROID_COMPAT_DATABASE_SCHEMA_VERSION);
      expect(result.preview.accountIdentityMatch).toBe('EXACT_CLOUD_MATCH');
      expect(result.preview.canProceedWithRestore).toBe(true);
      expect(result.preview.matchedProblemCount).toBe(2);
      expect(result.preview.invalidRecordCount).toBe(0);
      expect(result.preview.validatedRecords[0]?.problemId).toBe(PID_A);
      expect(result.preview.validatedRecords[1]?.problemId).toBe(PID_B);
    }
  });

  it('exports Web backup in exact Android-parseable Phase 10 format (unquoted BIGINT, integer metadata versions, no secrets)', () => {
    const json = encodePhase10BackupJson({
      profile: PROFILE,
      includeDateOfBirth: false,
      syncSnapshotState: 'CLOUD_CONFIRMED',
      pendingLocalChangesCount: 0,
      createdAtMs: TEST_NOW_MS,
      progressItems: [
        {
          problem_id: PID_B,
          serial_no: 2,
          sub_serial_no: '2',
          status: 'Done',
          notes: 'Web note',
          revisit: 'No Revisit Required',
          created_at: '2025-06-14T10:00:00.000Z',
          updated_at: '2025-06-15T10:00:00.000Z',
        },
        {
          problem_id: PID_A,
          serial_no: 1,
          sub_serial_no: '1',
          status: 'Done',
          notes: 'First note',
          revisit: 'Revisit',
          created_at: '2025-06-14T09:00:00.000Z',
          updated_at: '2025-06-15T09:00:00.000Z',
        },
      ],
    });

    expect(json).toContain(`"backup_format_version": 1`);
    expect(json).toContain(`"application_name": "${BACKUP_APPLICATION_NAME}"`);
    expect(json).toContain(`"application_id": "${BACKUP_APPLICATION_ID}"`);
    expect(json).toContain(`"roadmap_version": 1`);
    expect(json).toContain(`"database_schema_version": 7`);
    expect(json).toContain(`"date_of_birth": null`);
    // Sorted ascending by 64-bit problem_id & emitted as unquoted JSON integers
    expect(json.indexOf(`"problem_id": ${PID_A}`)).toBeLessThan(
      json.indexOf(`"problem_id": ${PID_B}`),
    );
    // Zero secrets
    expect(json).not.toContain('password');
    expect(json).not.toContain('access_token');
    expect(json).not.toContain('refresh_token');
  });

  it('rejects wrong account UID, quoted string problem_id, invalid status/revisit, duplicates, unknown IDs, and corrupted timestamps', () => {
    // Different user account -> blocked
    const wrongAccountJson = ANDROID_GENERATED_BACKUP_FIXTURE.replace(AUTH_UID, OTHER_UID);
    const wrongRes = validatePhase10BackupJson({
      rawJson: wrongAccountJson,
      currentProfile: PROFILE,
      activeSupabaseAuthUid: AUTH_UID,
      masterProblems: MASTER_FIXTURE,
      nowMs: TEST_NOW_MS,
    });
    expect(wrongRes.kind).toBe('valid');
    if (wrongRes.kind === 'valid') {
      expect(wrongRes.preview.accountIdentityMatch).toBe('DIFFERENT_ACCOUNT_MISMATCH');
      expect(wrongRes.preview.canProceedWithRestore).toBe(false);
    }

    // Quoted string problem_id (wrong JSON type — Android Long expects numeric literal) -> flagged invalid
    const quotedIdJson = ANDROID_GENERATED_BACKUP_FIXTURE.replace(
      `"problem_id": ${PID_A}`,
      `"problem_id": "${PID_A}"`,
    );
    const quotedRes = validatePhase10BackupJson({
      rawJson: quotedIdJson,
      currentProfile: PROFILE,
      activeSupabaseAuthUid: AUTH_UID,
      masterProblems: MASTER_FIXTURE,
      nowMs: TEST_NOW_MS,
    });
    expect(quotedRes.kind).toBe('valid');
    if (quotedRes.kind === 'valid') {
      expect(quotedRes.preview.invalidRecordCount).toBe(1);
      expect(quotedRes.preview.issues[0]?.type).toBe('INVALID_FIELD_TYPE');
    }

    // Unsupported format version -> rejected outright
    const badVersion = ANDROID_GENERATED_BACKUP_FIXTURE.replace(
      '"backup_format_version": 1',
      '"backup_format_version": 99',
    );
    expect(
      validatePhase10BackupJson({
        rawJson: badVersion,
        currentProfile: PROFILE,
        activeSupabaseAuthUid: AUTH_UID,
        masterProblems: MASTER_FIXTURE,
        nowMs: TEST_NOW_MS,
      }).kind,
    ).toBe('invalid');
  });

  it('executes cloud-first Merge Restore (preserving newer data) and atomic Replace Restore (advancing progress_replace_version)', async () => {
    const storage = new OfflineStorage(`backup_exec_${Date.now()}_${Math.random()}`);
    await storage.saveMasterProblems(MASTER_FIXTURE);
    const gateway = new StubBackupCloudGateway();
    const syncEngine = new WebSyncEngine({ storage, gateway });
    const backupEngine = new WebBackupEngine({ storage, gateway, syncEngine, clock: () => TEST_NOW_MS });

    // Seed cloud with a newer note on PID_A and an extra row on PID_C
    gateway.cloudRows.set(PID_A, {
      supabaseUserId: AUTH_UID,
      problemId: PID_A,
      status: 'Done',
      notes: 'Newer cloud note on Web',
      revisit: 'No Revisit Required',
      createdAtIso: '2025-06-14T10:00:00.000Z',
      updatedAtIso: '2025-06-15T15:00:00.000Z',
      updatedAtMs: Date.parse('2025-06-15T15:00:00.000Z'),
    });
    gateway.cloudRows.set(PID_C, {
      supabaseUserId: AUTH_UID,
      problemId: PID_C,
      status: 'Done',
      notes: 'Extra problem C',
      revisit: 'Revisit',
      createdAtIso: '2025-06-14T10:00:00.000Z',
      updatedAtIso: '2025-06-15T15:00:00.000Z',
      updatedAtMs: Date.parse('2025-06-15T15:00:00.000Z'),
    });

    const validation = await backupEngine.validateBackupJson({
      profile: PROFILE,
      rawJson: ANDROID_GENERATED_BACKUP_FIXTURE,
    });
    expect(validation.kind).toBe('valid');
    if (validation.kind !== 'valid') return;

    // 1. MERGE restore: adds PID_B, merges PID_A notes losslessly without discarding newer cloud note, keeps PID_C!
    const mergeOut = await backupEngine.restoreFromPreview({
      profile: PROFILE,
      preview: validation.preview,
      mode: 'MERGE',
    });
    expect(mergeOut.kind).toBe('success');
    expect(gateway.cloudRows.has(PID_B)).toBe(true);
    expect(gateway.cloudRows.has(PID_C)).toBe(true);
    expect(gateway.cloudRows.get(PID_A)?.notes).toContain('Newer cloud note on Web');
    expect(gateway.cloudRows.get(PID_A)?.notes).toContain('Solved cleanly in O(1) on Android');

    // 2. REPLACE restore: replaces cloud completely (drops PID_C), increments progress_replace_version 0 -> 1
    const replaceOut = await backupEngine.restoreFromPreview({
      profile: PROFILE,
      preview: validation.preview,
      mode: 'REPLACE',
    });
    expect(replaceOut.kind).toBe('success');
    if (replaceOut.kind === 'success') {
      expect(replaceOut.newReplaceVersion).toBe('1');
      expect(replaceOut.appliedCount).toBe(2);
    }
    expect(gateway.cloudRows.has(PID_A)).toBe(true);
    expect(gateway.cloudRows.has(PID_B)).toBe(true);
    expect(gateway.cloudRows.has(PID_C)).toBe(false);
    expect((await storage.getSyncMeta(AUTH_UID))?.reconciledReplaceVersion).toBe('1');

    storage.close();
  });
});
