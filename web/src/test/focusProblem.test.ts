import { describe, expect, it } from 'vitest';
import type { ProblemId } from '../domain/bigintJson';
import type { MasterProblem, ProblemStatus, RevisitStatus, UserProgressRecord } from '../domain/models';
import { detectCompletionMilestone, pickUpNextProblem } from '../domain/focusProblem';

function makeProblem(
  id: string,
  serialNo: number,
  phase: string,
  topic: string,
): MasterProblem {
  return {
    problemId: id as ProblemId,
    orderIndex: serialNo - 1,
    serialNo,
    subSerialNo: String(serialNo),
    phase,
    topic,
    subtopic: 'Core',
    problemName: `Problem ${serialNo}`,
    problemUrl: 'https://leetcode.com/problems/example/',
    platform: 'LeetCode',
    difficulty: '2',
  };
}

function makeProgress(
  id: string,
  status: ProblemStatus,
  revisit: RevisitStatus = 'Not Attempted',
): UserProgressRecord {
  const now = Date.now();
  const iso = new Date(now).toISOString();
  return {
    userId: 'u-1',
    problemId: id as ProblemId,
    status,
    revisit,
    notes: '',
    createdAtIso: iso,
    updatedAtIso: iso,
    updatedAtMs: now,
  };
}

describe('Up Next Focus Selector & Completion Milestones (Web)', () => {
  const p1 = makeProblem('101', 1, 'Phase 1', 'Arrays');
  const p2 = makeProblem('102', 2, 'Phase 1', 'Arrays');
  const p3 = makeProblem('103', 3, 'Phase 1', 'Strings');
  const p4 = makeProblem('104', 4, 'Phase 2', 'Trees');
  const problems = [p1, p2, p3, p4];

  it('returns null when roadmap is empty', () => {
    expect(pickUpNextProblem([], new Map())).toBeNull();
  });

  it('prioritizes unsolved Revisit problems over earlier unsolved roadmap items', () => {
    const progress = new Map<ProblemId, UserProgressRecord>([
      ['103' as ProblemId, makeProgress('103', "Tried (couldn't think of logic)", 'Revisit')],
    ]);

    const next = pickUpNextProblem(problems, progress);
    expect(next?.problem.problemId).toBe('103');
    expect(next?.reason).toBe('revisit');
  });

  it('picks earliest unsolved problem in roadmap order when no unsolved revisits exist', () => {
    const progress = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
    ]);

    const next = pickUpNextProblem(problems, progress);
    expect(next?.problem.problemId).toBe('102');
    expect(next?.reason).toBe('next_in_roadmap');
  });

  it('surfaces solved Revisit/Can Revisit problem once all problems are Done', () => {
    const progress = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done', 'No Revisit Required')],
      ['102' as ProblemId, makeProgress('102', 'Done', 'Can Revisit')],
      ['103' as ProblemId, makeProgress('103', 'Done', 'No Revisit Required')],
      ['104' as ProblemId, makeProgress('104', 'Done', 'No Revisit Required')],
    ]);

    const next = pickUpNextProblem(problems, progress);
    expect(next?.problem.problemId).toBe('102');
    expect(next?.reason).toBe('revisit');
  });

  it('returns null when every problem is Done with no pending revisits', () => {
    const progress = new Map<ProblemId, UserProgressRecord>(
      problems.map((p) => [p.problemId, makeProgress(p.problemId, 'Done', 'No Revisit Required')]),
    );
    expect(pickUpNextProblem(problems, progress)).toBeNull();
  });

  it('detects Badge Unlocked milestones and Marked Done fallback accurately', () => {
    // 1st solved problem unlocks First Step milestone badge
    const firstSolve = detectCompletionMilestone(p1, problems, new Map(), 'Done');
    expect(firstSolve?.kind).toBe('milestone');
    expect(firstSolve?.badgeUnlock?.primaryBadge.id).toBe('milestone:1');

    // Topic completed (101 + 102 in Arrays) unlocks Arrays Master badge
    const beforeTopic = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
    ]);
    const topicMilestone = detectCompletionMilestone(p2, problems, beforeTopic, 'Done');
    expect(topicMilestone?.kind).toBe('topic');
    expect(topicMilestone?.badgeUnlock?.primaryBadge.title).toBe('Arrays Master');

    // Phase completed (101, 102, 103 in Phase 1) unlocks Phase 1 Master + Strings Master
    const beforePhase = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
      ['102' as ProblemId, makeProgress('102', 'Done')],
    ]);
    const phaseMilestone = detectCompletionMilestone(p3, problems, beforePhase, 'Done');
    expect(phaseMilestone?.kind).toBe('phase');
    expect(phaseMilestone?.badgeUnlock?.additionalCount).toBe(1);

    // Full roadmap completed unlocks Roadmap Finisher as highest priority
    const beforeRoadmap = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
      ['102' as ProblemId, makeProgress('102', 'Done')],
      ['103' as ProblemId, makeProgress('103', 'Done')],
    ]);
    const roadmapMilestone = detectCompletionMilestone(p4, problems, beforeRoadmap, 'Done');
    expect(roadmapMilestone?.kind).toBe('roadmap');
    expect(roadmapMilestone?.badgeUnlock?.primaryBadge.id).toBe('milestone:roadmap');

    // Non-threshold problem completion (e.g. 2nd solved of a 3-problem Arrays topic) -> lightweight Marked Done toast
    const biggerList = [
      p1,
      p2,
      makeProblem('105', 5, 'Phase 1', 'Arrays'),
      p3,
      p4,
    ];
    const nonThreshold = detectCompletionMilestone(p2, biggerList, beforeTopic, 'Done');
    expect(nonThreshold?.kind).toBe('problem');
    expect(nonThreshold?.subtitle).toBe('#2 Problem 2');
    expect(nonThreshold?.badgeUnlock).toBeUndefined();

    // Already Done -> no duplicate celebration
    const alreadyDone = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
    ]);
    expect(detectCompletionMilestone(p1, problems, alreadyDone, 'Done')).toBeNull();
  });
});
