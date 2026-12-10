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

  it('detects Problem, Topic, Phase, and Roadmap completion milestones accurately', () => {
    // Single problem
    const single = detectCompletionMilestone(p1, problems, new Map(), 'Done');
    expect(single?.kind).toBe('problem');
    expect(single?.subtitle).toBe('#1 Problem 1');

    // Topic completed (101 + 102 in Arrays)
    const beforeTopic = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
    ]);
    const topicMilestone = detectCompletionMilestone(p2, problems, beforeTopic, 'Done');
    expect(topicMilestone?.kind).toBe('topic');

    // Phase completed (101, 102, 103 in Phase 1)
    const beforePhase = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
      ['102' as ProblemId, makeProgress('102', 'Done')],
    ]);
    const phaseMilestone = detectCompletionMilestone(p3, problems, beforePhase, 'Done');
    expect(phaseMilestone?.kind).toBe('phase');

    // Full roadmap completed
    const beforeRoadmap = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
      ['102' as ProblemId, makeProgress('102', 'Done')],
      ['103' as ProblemId, makeProgress('103', 'Done')],
    ]);
    const roadmapMilestone = detectCompletionMilestone(p4, problems, beforeRoadmap, 'Done');
    expect(roadmapMilestone?.kind).toBe('roadmap');

    // Already Done -> no duplicate celebration
    const alreadyDone = new Map<ProblemId, UserProgressRecord>([
      ['101' as ProblemId, makeProgress('101', 'Done')],
    ]);
    expect(detectCompletionMilestone(p1, problems, alreadyDone, 'Done')).toBeNull();
  });
});
