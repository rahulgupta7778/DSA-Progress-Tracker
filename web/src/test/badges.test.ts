import { describe, expect, it } from 'vitest';
import type { ProblemId } from '../domain/bigintJson';
import type { MasterProblem, ProblemStatus, UserProgressRecord } from '../domain/models';
import {
  detectNewlyUnlockedBadges,
  evaluateBadgeCollection,
  formatPhaseSubtitle,
} from '../domain/badges';
import rawRoadmap from '../../../app/src/main/assets/dsa_roadmap.json';

function loadAuthenticMasterProblems(): MasterProblem[] {
  return rawRoadmap.problems.map((p) => ({
    problemId: String(p.problemId) as ProblemId,
    orderIndex: p.orderIndex,
    serialNo: p.serialNo,
    subSerialNo: p.subSerialNo ?? '',
    phase: p.phase,
    topic: p.topic,
    subtopic: p.subtopic ?? '',
    problemName: p.problemName,
    problemUrl: p.problemUrl ?? null,
    platform: p.platform,
    difficulty: p.difficulty,
  }));
}

function makeDoneRecord(problemId: ProblemId, status: ProblemStatus = 'Done'): UserProgressRecord {
  const now = Date.now();
  const iso = new Date(now).toISOString();
  return {
    userId: 'u-test',
    problemId,
    status,
    revisit: 'No Revisit Required',
    notes: '',
    createdAtIso: iso,
    updatedAtIso: iso,
    updatedAtMs: now,
  };
}

describe('Authentic Milestone Badge System (Web)', () => {
  const authenticProblems = loadAuthenticMasterProblems();

  it('produces exact 16 badges (7 milestones, 9 phases, no topic badges) from the authentic 502-problem roadmap', () => {
    const summary = evaluateBadgeCollection(authenticProblems, new Map());

    expect(authenticProblems).toHaveLength(502);
    expect(summary.totalCount).toBe(16);
    expect(summary.unlockedCount).toBe(0);
    expect(summary.completionPercent).toBe(0);

    const milestones = summary.badges.filter((b) => b.category === 'MILESTONE');
    const phases = summary.badges.filter((b) => b.category === 'PHASE');

    expect(milestones.map((b) => b.targetCount)).toEqual([1, 10, 25, 50, 100, 250, 502]);
    expect(milestones.map((b) => b.emblemCode)).toEqual(['1', '10', '25', '50', '100', '250', '502']);
    expect(phases).toHaveLength(9);
    expect(phases.map((b) => b.emblemCode)).toEqual(['P1', 'P2', 'P3', 'P4', 'P5', 'P6', 'P7', 'P8', 'P9']);

    // At 0 solved, closest badge should be First Step (0 / 1)
    expect(summary.closestNextBadge?.id).toBe('milestone:1');
    expect(summary.closestNextBadge?.currentCount).toBe(0);
    expect(summary.closestNextBadge?.targetCount).toBe(1);
  });

  it('returns empty summary when roadmap has no problems', () => {
    const summary = evaluateBadgeCollection([], new Map());
    expect(summary.totalCount).toBe(0);
    expect(summary.unlockedCount).toBe(0);
    expect(summary.closestNextBadge).toBeNull();
  });

  it('detects First Step unlock on the very first solved problem and reverts truthfully when unmarked', () => {
    const first = authenticProblems[0]!;
    const unlock = detectNewlyUnlockedBadges(first.problemId, authenticProblems, new Map(), 'Done');
    expect(unlock).not.toBeNull();
    expect(unlock?.primaryBadge.id).toBe('milestone:1');
    expect(unlock?.primaryBadge.title).toBe('First Step');
    expect(unlock?.additionalCount).toBe(0);

    const afterProgress = new Map<ProblemId, UserProgressRecord>([
      [first.problemId, makeDoneRecord(first.problemId, 'Done')],
    ]);
    const summaryAfter = evaluateBadgeCollection(authenticProblems, afterProgress);
    expect(summaryAfter.unlockedCount).toBe(1);

    // Unmarking reverts badge truthfully back to locked
    const revertedProgress = new Map<ProblemId, UserProgressRecord>([
      [first.problemId, makeDoneRecord(first.problemId, 'Not Attempted')],
    ]);
    const summaryReverted = evaluateBadgeCollection(authenticProblems, revertedProgress);
    expect(summaryReverted.unlockedCount).toBe(0);
  });

  it('unlocks Phase 4 Master cleanly when all 6 OOPS problems in Phase 4 are solved', () => {
    // Phase 4 (OOPS) has 6 problems -> completing the 6th unlocks Phase 4 Master (no topic badge)
    const oopsProblems = authenticProblems.filter((p) => p.topic === 'OOPS');
    expect(oopsProblems).toHaveLength(6);

    const progressBefore = new Map<ProblemId, UserProgressRecord>();
    for (const p of oopsProblems.slice(0, 5)) {
      progressBefore.set(p.problemId, makeDoneRecord(p.problemId, 'Done'));
    }

    const sixth = oopsProblems[5]!;
    const unlock = detectNewlyUnlockedBadges(sixth.problemId, authenticProblems, progressBefore, 'Done');
    expect(unlock).not.toBeNull();
    expect(unlock?.primaryBadge.category).toBe('PHASE');
    expect(unlock?.primaryBadge.title).toBe('Phase 4 Master');
    expect(unlock?.primaryBadge.emblemCode).toBe('P4');
    expect(unlock?.additionalCount).toBe(0);
  });

  it('unlocks all 16 badges at 502/502 and prioritizes Roadmap Finisher on final completion', () => {
    const progressBefore = new Map<ProblemId, UserProgressRecord>();
    for (const p of authenticProblems.slice(0, 501)) {
      progressBefore.set(p.problemId, makeDoneRecord(p.problemId, 'Done'));
    }
    const last = authenticProblems[501]!;
    const unlock = detectNewlyUnlockedBadges(last.problemId, authenticProblems, progressBefore, 'Done');

    expect(unlock?.primaryBadge.id).toBe('milestone:roadmap');
    expect(unlock?.primaryBadge.title).toBe('Roadmap Finisher');
    expect(unlock?.additionalCount).toBe(1); // Phase 9 Master unlocked alongside Roadmap Finisher

    progressBefore.set(last.problemId, makeDoneRecord(last.problemId, 'Done'));
    const full = evaluateBadgeCollection(authenticProblems, progressBefore);
    expect(full.unlockedCount).toBe(16);
    expect(full.completionPercent).toBe(100);
    expect(full.closestNextBadge).toBeNull();
  });

  it('formats authentic phase subtitles cleanly across colon and dash separators', () => {
    expect(formatPhaseSubtitle('PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES')).toBe(
      'Fundamentals & Linear Data Structures',
    );
    expect(formatPhaseSubtitle('PHASE 6 - HIERARCHIAL DATA STRUCTURES')).toBe(
      'Hierarchial Data Structures',
    );
  });
});
