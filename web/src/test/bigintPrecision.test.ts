import { describe, expect, it } from 'vitest';
import {
  STRICT_INT64_SENTINEL,
  compareProblemIds,
  parseBackupJsonStrict,
  quoteBigIntFieldsInJson,
  unquoteBigIntFieldsInJson,
} from '../domain/bigintJson';
import {
  encodePhase10BackupJson,
  validatePhase10BackupJson,
} from '../domain/backupCodec';
import {
  createBigIntSafeFetch,
  createBigIntSafeRealtimeDecode,
} from '../lib/supabaseClient';
import { OfflineStorage } from '../data/offlineDb';
import type { MasterProblem, UserProfile } from '../domain/models';

// Authentic 19-digit BIGINT problem_ids verbatim from supabase/migrations/003_seed_master_problems.sql.
// Every one of these exceeds Number.MAX_SAFE_INTEGER (9007199254740991) and would be corrupted by JSON.parse!
const REAL_IDS = [
  '3317081461442990279',
  '3417846789436537037',
  '6902859461390751851',
  '7368824557914973936',
  '8834157892524392454',
] as const;

const TEST_PROFILE: UserProfile = {
  id: '11111111-1111-4111-8111-111111111111',
  email: 'bigint@example.com',
  username: 'bigint_tester',
  fullName: 'bigint_tester',
  dateOfBirth: '1999-05-14',
  progressReplaceVersion: '0',
  progressReplacedAtIso: null,
};

function makeMaster(problemId: string, idx: number): MasterProblem {
  return {
    problemId,
    orderIndex: idx + 1,
    serialNo: idx + 1,
    subSerialNo: String(idx + 1),
    phase: 'PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES',
    topic: 'Arrays',
    subtopic: 'Array Basics',
    problemName: `Real Problem ${idx + 1}`,
    problemUrl: 'https://www.geeksforgeeks.org/problems/example/1',
    platform: 'GeeksforGeeks',
    difficulty: '1',
  };
}

describe('64-bit BIGINT problem_id precision across entire pipeline', () => {
  it('proves native JSON.parse corrupts real 19-digit IDs while quoteBigIntFieldsInJson preserves every digit', () => {
    const rawPgJson = `[${REAL_IDS.map(
      (id, idx) =>
        `{"problem_id":${id},"order_index":${idx + 1},"notes":"Keep literal \\"problem_id\\": 123 untouched"}`,
    ).join(',')}]`;

    // Confirm naive JSON.parse indeed loses precision on these real IDs
    const naive = JSON.parse(rawPgJson) as Array<{ problem_id: number }>;
    expect(String(naive[0]?.problem_id)).not.toBe(REAL_IDS[0]);

    // Our stateful JSON lexer quotes bare integer tokens for problem_id without altering string literals
    const safeJson = quoteBigIntFieldsInJson(rawPgJson);
    const parsed = JSON.parse(safeJson) as Array<{ problem_id: string; notes: string }>;

    REAL_IDS.forEach((expectedId, idx) => {
      expect(parsed[idx]?.problem_id).toBe(expectedId);
      expect(parsed[idx]?.notes).toBe('Keep literal "problem_id": 123 untouched');
    });
  });

  it('preserves 19-digit IDs end-to-end across PostgREST fetch -> IndexedDB -> Phase 10 Backup Export -> Strict Import -> Outgoing RPC fetch', async () => {
    const capturedRequests: string[] = [];

    const mockBaseFetch: typeof fetch = async (_input, init) => {
      if (typeof init?.body === 'string') {
        capturedRequests.push(init.body);
      }
      // Return raw PostgREST-style JSON with unquoted 19-digit BIGINT problem_ids
      const rawResponse = JSON.stringify(
        REAL_IDS.map((_id, idx) => ({
          problem_id: `PLACEHOLDER_${idx}`,
          order_index: idx + 1,
          serial_no: idx + 1,
          sub_serial_no: String(idx + 1),
          phase: 'PHASE 1',
          topic: 'Arrays',
          subtopic: 'Basics',
          problem_name: `Problem ${idx + 1}`,
          problem_url: null,
          platform: 'LeetCode',
          difficulty: '2',
        })),
      );
      const rawWithBareBigInts = REAL_IDS.reduce(
        (acc, id, idx) => acc.replace(`"PLACEHOLDER_${idx}"`, id),
        rawResponse,
      );

      return new Response(rawWithBareBigInts, {
        status: 200,
        headers: { 'content-type': 'application/json; charset=utf-8' },
      });
    };

    const safeFetch = createBigIntSafeFetch(mockBaseFetch);

    // 1. Simulate incoming PostgREST SELECT response
    const res = await safeFetch('https://example.supabase.co/rest/v1/master_problems');
    const fetchedRows = (await res.json()) as Array<{ problem_id: string }>;
    expect(fetchedRows.map((r) => r.problem_id)).toEqual([...REAL_IDS]);

    // 2. Store into IndexedDB & read back
    const dbName = `bigint_roundtrip_${Date.now()}_${Math.random()}`;
    const storage = new OfflineStorage(dbName);
    const masters = REAL_IDS.map((id, idx) => makeMaster(id, idx));
    await storage.saveMasterProblems(masters);

    for (const id of REAL_IDS) {
      await storage.recordLocalProgressEdit({
        userId: TEST_PROFILE.id,
        problemId: id,
        status: 'Done',
        revisit: 'Revisit',
        notes: `Notes referencing "problem_id": ${id}`,
        dirtyField: 'STATUS,REVISIT,NOTES',
        nowMs: 1_750_000_000_000,
      });
    }

    const storedMap = await storage.getProgressMapForUser(TEST_PROFILE.id);
    for (const id of REAL_IDS) {
      expect(storedMap.get(id)?.problemId).toBe(id);
      expect(storedMap.get(id)?.status).toBe('Done');
    }

    // 3. Export Phase 10 JSON backup -> must emit UNQUOTED 64-bit integers matching Android Kotlin Long
    const backupJson = encodePhase10BackupJson({
      profile: TEST_PROFILE,
      includeDateOfBirth: false,
      syncSnapshotState: 'CLOUD_CONFIRMED',
      pendingLocalChangesCount: 0,
      createdAtMs: 1_750_000_100_000,
      progressItems: REAL_IDS.map((id, idx) => ({
        problem_id: id,
        serial_no: idx + 1,
        sub_serial_no: String(idx + 1),
        status: 'Done',
        notes: `Notes referencing "problem_id": ${id}`,
        revisit: 'Revisit',
        created_at: '2025-06-15T10:00:00.000Z',
        updated_at: '2025-06-15T10:05:00.000Z',
      })),
    });

    for (const id of REAL_IDS) {
      expect(backupJson).toContain(`"problem_id": ${id},`);
      expect(backupJson).not.toContain(`"problem_id": "${id}"`);
    }

    // 4. Validate backup strictly -> all 5 19-digit IDs recovered bit-for-bit
    const validation = validatePhase10BackupJson({
      rawJson: backupJson,
      currentProfile: TEST_PROFILE,
      activeSupabaseAuthUid: TEST_PROFILE.id,
      masterProblems: masters,
      nowMs: 1_750_000_200_000,
    });
    expect(validation.kind).toBe('valid');
    if (validation.kind === 'valid') {
      const expectedSorted = [...REAL_IDS].sort(compareProblemIds);
      expect(validation.preview.validatedRecords.map((r) => r.problemId)).toEqual(expectedSorted);
      expect(validation.preview.validatedRecords[0]?.notes).toBe(
        `Notes referencing "problem_id": ${expectedSorted[0]}`,
      );
    }

    // 5. Outgoing RPC request body unquotes canonical 19-digit string IDs into exact JSON integers
    await safeFetch('https://example.supabase.co/rest/v1/rpc/replace_user_progress_from_backup', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        records: REAL_IDS.map((id) => ({
          problem_id: id,
          status: 'Done',
          notes: 'User note with "problem_id": "999" inside string',
          revisit: 'No Revisit Required',
        })),
      }),
    });

    expect(capturedRequests).toHaveLength(1);
    for (const id of REAL_IDS) {
      expect(capturedRequests[0]).toContain(`"problem_id":${id},`);
    }
    // String content inside notes was NEVER mutated
    expect(capturedRequests[0]).toContain('User note with \\"problem_id\\": \\"999\\" inside string');
    await storage.close();
  });

  it('decodes Realtime VSN 2.0.0 array frames and VSN 1.0.0 object frames without losing 64-bit precision', () => {
    const decode = createBigIntSafeRealtimeDecode();

    // Phoenix VSN 2.0.0 array frame: [join_ref, ref, topic, event, payload]
    const rawVsn2Frame = `[null,null,"realtime:public:user_progress","postgres_changes",{"data":{"type":"UPDATE","record":{"user_id":"${TEST_PROFILE.id}","problem_id":3317081461442990279,"status":"Done","notes":"\\"problem_id\\": 42","revisit":"Revisit","updated_at":"2025-06-15T12:00:00Z"}}}]`;

    let decodedVsn2: Record<string, unknown> | null = null;
    decode(rawVsn2Frame, (msg) => {
      decodedVsn2 = msg as Record<string, unknown>;
    });

    expect(decodedVsn2).not.toBeNull();
    const vsn2Payload = (decodedVsn2 as unknown as { payload: { data: { record: Record<string, string> } } })
      .payload;
    expect(vsn2Payload.data.record.problem_id).toBe('3317081461442990279');
    expect(vsn2Payload.data.record.notes).toBe('"problem_id": 42');

    // Profile update with large 64-bit progress_replace_version in VSN 1.0.0 object frame
    const rawVsn1Frame = `{"topic":"realtime:public:profiles","event":"postgres_changes","payload":{"data":{"type":"UPDATE","record":{"id":"${TEST_PROFILE.id}","username":"alice","progress_replace_version":9007199254740999}}}}`;
    let decodedVsn1: Record<string, unknown> | null = null;
    decode(rawVsn1Frame, (msg) => {
      decodedVsn1 = msg as Record<string, unknown>;
    });

    const vsn1Record = (decodedVsn1 as unknown as { payload: { data: { record: Record<string, string> } } })
      .payload.data.record;
    expect(vsn1Record.progress_replace_version).toBe('9007199254740999');
  });

  it('distinguishes bare 64-bit integer literals from quoted strings in strict backup parsing', () => {
    const bareJson = `{"problem_id": 8834157892524392454}`;
    const quotedJson = `{"problem_id": "8834157892524392454"}`;

    const parsedBare = parseBackupJsonStrict(bareJson) as { problem_id: string };
    const parsedQuoted = parseBackupJsonStrict(quotedJson) as { problem_id: string };

    expect(parsedBare.problem_id).toBe(`${STRICT_INT64_SENTINEL}8834157892524392454`);
    expect(parsedQuoted.problem_id).toBe('8834157892524392454');

    const roundTripped = unquoteBigIntFieldsInJson(`{"problem_id":"${REAL_IDS[2]}"}`);
    expect(roundTripped).toBe(`{"problem_id":${REAL_IDS[2]}}`);
  });
});
