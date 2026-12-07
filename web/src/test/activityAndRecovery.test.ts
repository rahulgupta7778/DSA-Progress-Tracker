import { describe, expect, it, vi } from 'vitest';
import type { SupabaseClient } from '@supabase/supabase-js';
import {
  activityIntensityForCount,
  computeActivityConsistency,
} from '../domain/activityHeatmap';
import type { ProblemId } from '../domain/bigintJson';
import type { UserProgressRecord } from '../domain/models';
import {
  CloudAccessRevokedError,
  SupabaseCloudGatewayImpl,
} from '../data/supabaseGateway';

function makeProgress(
  problemId: string,
  status: UserProgressRecord['status'],
  updatedAtMs: number,
): UserProgressRecord {
  const iso = new Date(updatedAtMs).toISOString();
  return {
    userId: 'uid-1',
    problemId: problemId as ProblemId,
    status,
    revisit: 'Not Attempted',
    notes: '',
    createdAtIso: iso,
    updatedAtIso: iso,
    updatedAtMs,
  };
}

describe('Real Daily Activity Heatmap & Consistency Tracker (Web)', () => {
  it('returns zero streaks and zero active days when no problems are solved', () => {
    const progress = new Map<ProblemId, UserProgressRecord>([
      ['1' as ProblemId, makeProgress('1', 'Not Attempted', Date.now())],
      ['2' as ProblemId, makeProgress('2', "Tried (couldn't think of logic)", Date.now())],
    ]);

    const summary = computeActivityConsistency(progress, { weeksToShow: 12 });
    expect(summary.currentStreakDays).toBe(0);
    expect(summary.longestStreakDays).toBe(0);
    expect(summary.totalActiveDays).toBe(0);
    expect(summary.activeDaysInWindow).toBe(0);
    expect(summary.solvedLast7Days).toBe(0);
    expect(summary.solvedToday).toBe(0);
    expect(summary.bestDay).toBeNull();
    expect(summary.weeks).toHaveLength(12);
    expect(summary.weeks.every((w) => w.days.every((d) => d.count === 0 && d.intensity === 0))).toBe(true);
  });

  it('computes accurate current streak, longest streak, 7-day solved count, and best day from real Done records', () => {
    // Anchor at 2026-06-15 12:00 local time
    const localDayMs = (y: number, m: number, d: number, hour = 12) =>
      new Date(y, m - 1, d, hour, 0, 0, 0).getTime();

    const nowMs = localDayMs(2026, 6, 15, 18);

    const progress = new Map<ProblemId, UserProgressRecord>([
      // Earlier 4-day streak in May (May 10..13)
      ['1' as ProblemId, makeProgress('1', 'Done', localDayMs(2026, 5, 10))],
      ['2' as ProblemId, makeProgress('2', 'Done', localDayMs(2026, 5, 11))],
      ['3' as ProblemId, makeProgress('3', 'Done', localDayMs(2026, 5, 12))],
      ['4' as ProblemId, makeProgress('4', 'Done', localDayMs(2026, 5, 13))],
      // Current 3-day streak ending today (June 13, 14, 15) with 5 solved on June 14
      ['5' as ProblemId, makeProgress('5', 'Done', localDayMs(2026, 6, 13))],
      ['6' as ProblemId, makeProgress('6', 'Done', localDayMs(2026, 6, 14, 9))],
      ['7' as ProblemId, makeProgress('7', 'Done', localDayMs(2026, 6, 14, 11))],
      ['8' as ProblemId, makeProgress('8', 'Done', localDayMs(2026, 6, 14, 13))],
      ['9' as ProblemId, makeProgress('9', 'Done', localDayMs(2026, 6, 14, 15))],
      ['10' as ProblemId, makeProgress('10', 'Done', localDayMs(2026, 6, 14, 17))],
      ['11' as ProblemId, makeProgress('11', 'Done', localDayMs(2026, 6, 15, 10))],
      ['12' as ProblemId, makeProgress('12', 'Done', localDayMs(2026, 6, 15, 14))],
      // Non-done status today must NOT be counted
      ['13' as ProblemId, makeProgress('13', 'Code Done (but has error)', localDayMs(2026, 6, 15, 16))],
    ]);

    const summary = computeActivityConsistency(progress, { weeksToShow: 16, nowMs });
    expect(summary.currentStreakDays).toBe(3);
    expect(summary.longestStreakDays).toBe(4);
    expect(summary.totalActiveDays).toBe(7);
    expect(summary.solvedToday).toBe(2);
    expect(summary.solvedLast7Days).toBe(8);
    expect(summary.bestDay).toEqual({ dateIso: '2026-06-14', count: 5 });
    expect(activityIntensityForCount(0)).toBe(0);
    expect(activityIntensityForCount(1)).toBe(1);
    expect(activityIntensityForCount(2)).toBe(2);
    expect(activityIntensityForCount(4)).toBe(3);
    expect(activityIntensityForCount(5)).toBe(4);
  });

  it('preserves current streak when yesterday was active even before solving today', () => {
    const localDayMs = (y: number, m: number, d: number) =>
      new Date(y, m - 1, d, 12, 0, 0, 0).getTime();
    const nowMs = localDayMs(2026, 6, 15);

    const progress = new Map<ProblemId, UserProgressRecord>([
      ['1' as ProblemId, makeProgress('1', 'Done', localDayMs(2026, 6, 13))],
      ['2' as ProblemId, makeProgress('2', 'Done', localDayMs(2026, 6, 14))],
    ]);

    const summary = computeActivityConsistency(progress, { weeksToShow: 8, nowMs });
    expect(summary.solvedToday).toBe(0);
    expect(summary.currentStreakDays).toBe(2);
    expect(summary.longestStreakDays).toBe(2);
  });
});

describe('Forgot Password & Password Recovery Flow (Web)', () => {
  it('calls resetPasswordForEmail with normalized email and avoids leaking non-existent accounts', async () => {
    const resetSpy = vi.fn().mockResolvedValue({ data: {}, error: { message: 'User not found' } });
    const fakeClient = {
      auth: { resetPasswordForEmail: resetSpy },
    } as unknown as SupabaseClient;

    const gateway = new SupabaseCloudGatewayImpl(fakeClient);
    await expect(
      gateway.sendPasswordResetEmail('  User@Domain.ORG  ', 'https://app.example.org/auth'),
    ).resolves.toBeUndefined();

    expect(resetSpy).toHaveBeenCalledWith('user@domain.org', {
      redirectTo: 'https://app.example.org/auth',
    });
  });

  it('rejects completePasswordRecovery when user access has been revoked', async () => {
    const fakeClient = {
      auth: {
        getUser: vi.fn().mockResolvedValue({
          data: { user: { id: 'uid-revoked' } },
          error: null,
        }),
        updateUser: vi.fn(),
      },
      rpc: vi.fn().mockResolvedValue({ data: false, error: null }),
    } as unknown as SupabaseClient;

    const gateway = new SupabaseCloudGatewayImpl(fakeClient);
    await expect(gateway.completePasswordRecovery('NewStrongPass1')).rejects.toBeInstanceOf(
      CloudAccessRevokedError,
    );
  });
});
