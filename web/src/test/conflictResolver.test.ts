import { describe, expect, it } from 'vitest';
import {
  mergeNotesLosslessly,
  resolveProgressConflict,
} from '../domain/conflictResolver';
import {
  SYNC_DIRTY_FIELDS,
  type CloudProgressRecord,
  type UserProgressRecord,
} from '../domain/models';

const UID = '22222222-2222-4222-8222-222222222222';
const PID = '3317081461442990279';

function makeLocal(overrides: Partial<UserProgressRecord> = {}): UserProgressRecord {
  return {
    userId: UID,
    problemId: PID,
    status: 'Not Attempted',
    notes: '',
    revisit: 'Not Attempted',
    createdAtIso: '2025-06-15T10:00:00.000Z',
    updatedAtIso: '2025-06-15T10:00:00.000Z',
    updatedAtMs: 1_000,
    ...overrides,
  };
}

function makeCloud(overrides: Partial<CloudProgressRecord> = {}): CloudProgressRecord {
  return {
    supabaseUserId: UID,
    problemId: PID,
    status: 'Not Attempted',
    notes: '',
    revisit: 'Not Attempted',
    createdAtIso: '2025-06-15T10:00:00.000Z',
    updatedAtIso: '2025-06-15T10:00:00.000Z',
    updatedAtMs: 1_000,
    ...overrides,
  };
}

describe('Phase 9 ProgressConflictResolver parity', () => {
  it('applies cloud cleanly when there is no pending local change and cloud is newer', () => {
    const res = resolveProgressConflict({
      local: makeLocal({ status: "Tried (couldn't think of logic)", updatedAtMs: 1_000 }),
      cloud: makeCloud({ status: 'Done', notes: 'Two-pointer O(n)', updatedAtMs: 2_000 }),
      hasPendingLocalChange: false,
      localDirtyFields: null,
      pendingLocalUpdatedAtMs: null,
    });

    expect(res.winner).toBe('CLOUD');
    expect(res.status).toBe('Done');
    expect(res.notes).toBe('Two-pointer O(n)');
    expect(res.requiresLocalUpdate).toBe(true);
    expect(res.requiresUpload).toBe(false);
  });

  it('rejects stale out-of-order Realtime/pull events older than local timestamp', () => {
    const res = resolveProgressConflict({
      local: makeLocal({ status: 'Done', notes: 'Fresh note', updatedAtMs: 5_000 }),
      cloud: makeCloud({ status: "Tried (couldn't think of logic)", notes: 'Old', updatedAtMs: 3_000 }),
      hasPendingLocalChange: false,
      localDirtyFields: null,
      pendingLocalUpdatedAtMs: null,
    });

    expect(res.winner).toBe('LOCAL');
    expect(res.status).toBe('Done');
    expect(res.notes).toBe('Fresh note');
    expect(res.requiresLocalUpdate).toBe(false);
    expect(res.requiresUpload).toBe(false);
  });

  it('suppresses echo loops when incoming Realtime matches local state identically', () => {
    // First receipt with newer server timestamp aligns timestamp without triggering upload
    const align = resolveProgressConflict({
      local: makeLocal({ status: 'Done', revisit: 'Revisit', notes: 'Same', updatedAtMs: 2_000 }),
      cloud: makeCloud({ status: 'Done', revisit: 'Revisit', notes: 'Same', updatedAtMs: 2_500 }),
      hasPendingLocalChange: false,
      localDirtyFields: null,
      pendingLocalUpdatedAtMs: null,
    });
    expect(align.winner).toBe('IDENTICAL');
    expect(align.requiresUpload).toBe(false);

    // Once timestamp is aligned, repeated echoes require neither local write nor upload
    const echo = resolveProgressConflict({
      local: makeLocal({ status: 'Done', revisit: 'Revisit', notes: 'Same', updatedAtMs: 2_500 }),
      cloud: makeCloud({ status: 'Done', revisit: 'Revisit', notes: 'Same', updatedAtMs: 2_500 }),
      hasPendingLocalChange: false,
      localDirtyFields: null,
      pendingLocalUpdatedAtMs: null,
    });
    expect(echo.requiresLocalUpdate).toBe(false);
    expect(echo.requiresUpload).toBe(false);
  });

  it('merges differing non-empty notes losslessly with exact Android separator when both devices edited offline', () => {
    const res = resolveProgressConflict({
      local: makeLocal({
        status: 'Done',
        notes: 'Laptop note: binary search',
        revisit: 'No Revisit Required',
        updatedAtMs: 4_000,
      }),
      cloud: makeCloud({
        status: 'Code Done (but has error)',
        notes: 'Phone note: watch overflow',
        revisit: 'Revisit',
        updatedAtMs: 3_000,
      }),
      hasPendingLocalChange: true,
      localDirtyFields: SYNC_DIRTY_FIELDS.ALL,
      pendingLocalUpdatedAtMs: 4_000,
    });

    expect(res.winner).toBe('MERGED');
    expect(res.wasConflict).toBe(true);
    expect(res.status).toBe('Done');
    expect(res.notes).toBe('Laptop note: binary search\n\n--- Synced note ---\nPhone note: watch overflow');
    expect(res.requiresUpload).toBe(true);
    expect(res.requiresLocalUpdate).toBe(true);
  });

  it('respects explicit local note clear when local is newer and dirtyFields includes NOTES', () => {
    const res = resolveProgressConflict({
      local: makeLocal({ status: 'Done', notes: '', updatedAtMs: 6_000 }),
      cloud: makeCloud({ status: 'Done', notes: 'Old phone note', updatedAtMs: 4_000 }),
      hasPendingLocalChange: true,
      localDirtyFields: SYNC_DIRTY_FIELDS.NOTES,
      pendingLocalUpdatedAtMs: 6_000,
    });

    expect(res.notes).toBe('');
    expect(res.requiresUpload).toBe(true);
  });

  it('preserves cloud notes when local only updated STATUS and never touched NOTES', () => {
    const res = resolveProgressConflict({
      local: makeLocal({ status: 'Done', notes: '', updatedAtMs: 6_000 }),
      cloud: makeCloud({ status: "Tried (couldn't think of logic)", notes: 'Important phone note', updatedAtMs: 4_000 }),
      hasPendingLocalChange: true,
      localDirtyFields: SYNC_DIRTY_FIELDS.STATUS,
      pendingLocalUpdatedAtMs: 6_000,
    });

    expect(res.status).toBe('Done');
    expect(res.notes).toBe('Important phone note');
    expect(res.requiresUpload).toBe(true);
  });

  it('uses deterministic equal-timestamp tie-breakers (higher status rank first, then revisit rank)', () => {
    const statusTieBreak = resolveProgressConflict({
      local: makeLocal({
        status: 'Done',
        revisit: 'Not Attempted',
        updatedAtMs: 5_000,
      }),
      cloud: makeCloud({
        status: "Logic Done (couldn't code)",
        revisit: 'Revisit',
        updatedAtMs: 5_000,
      }),
      hasPendingLocalChange: true,
      localDirtyFields: SYNC_DIRTY_FIELDS.ALL,
      pendingLocalUpdatedAtMs: 5_000,
    });
    expect(statusTieBreak.winner).toBe('LOCAL');
    expect(statusTieBreak.status).toBe('Done'); // rank 4 > rank 2

    const revisitTieBreak = resolveProgressConflict({
      local: makeLocal({
        status: 'Done',
        revisit: 'Not Attempted',
        updatedAtMs: 5_000,
      }),
      cloud: makeCloud({
        status: 'Done',
        revisit: 'Revisit',
        updatedAtMs: 5_000,
      }),
      hasPendingLocalChange: true,
      localDirtyFields: SYNC_DIRTY_FIELDS.ALL,
      pendingLocalUpdatedAtMs: 5_000,
    });
    expect(revisitTieBreak.winner).toBe('CLOUD');
    expect(revisitTieBreak.revisit).toBe('Revisit'); // rank 3 > rank 0 when status tied
  });

  it('is idempotent when one note already contains the other (no duplicate separator accumulation)', () => {
    const combined = 'Laptop note\n\n--- Synced note ---\nPhone note';
    const mergedAgain = mergeNotesLosslessly({
      localNotes: combined,
      cloudNotes: 'Phone note',
      localWinsPrimary: true,
      localTouchedNotes: true,
    });
    expect(mergedAgain).toBe(combined);
  });
});
