import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  PROBLEM_STATUSES,
  REVISIT_STATUSES,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from './models';
import type { ProblemId } from './bigintJson';

export interface BucketProgress {
  label: string;
  total: number;
  done: number;
  attempted: number;
  revisitNeeded: number;
  completionPercent: number;
}

export interface DashboardAnalytics {
  totalProblems: number;
  completedProblems: number;
  remainingProblems: number;
  attemptedProblems: number;
  completionPercent: number;
  statusCounts: Record<ProblemStatus, number>;
  revisitCounts: Record<RevisitStatus, number>;
  revisitActionableCount: number;
  notesCount: number;
  phaseProgress: BucketProgress[];
  topicProgress: BucketProgress[];
  difficultyProgress: BucketProgress[];
  platformProgress: BucketProgress[];
}

export function computeDashboardAnalytics(
  masterProblems: readonly MasterProblem[],
  progressByProblemId: ReadonlyMap<ProblemId, UserProgressRecord>,
): DashboardAnalytics {
  const statusCounts = Object.fromEntries(
    PROBLEM_STATUSES.map((s) => [s, 0]),
  ) as Record<ProblemStatus, number>;

  const revisitCounts = Object.fromEntries(
    REVISIT_STATUSES.map((r) => [r, 0]),
  ) as Record<RevisitStatus, number>;

  const phaseMap = new Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>();
  const topicMap = new Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>();
  const difficultyMap = new Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>();
  const platformMap = new Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>();

  let completedProblems = 0;
  let attemptedProblems = 0;
  let notesCount = 0;

  for (const problem of masterProblems) {
    const record = progressByProblemId.get(problem.problemId);
    const status: ProblemStatus = record?.status ?? DEFAULT_PROBLEM_STATUS;
    const revisit: RevisitStatus = record?.revisit ?? DEFAULT_REVISIT_STATUS;
    const hasNotes = Boolean(record?.notes && record.notes.trim().length > 0);

    statusCounts[status] += 1;
    revisitCounts[revisit] += 1;

    const isDone = status === 'Done';
    const isAttempted = status !== 'Not Attempted';
    const needsRevisit = revisit === 'Revisit' || revisit === 'Can Revisit';

    if (isDone) completedProblems += 1;
    if (isAttempted) attemptedProblems += 1;
    if (hasNotes) notesCount += 1;

    bumpBucket(phaseMap, problem.phase, isDone, isAttempted, needsRevisit);
    bumpBucket(topicMap, problem.topic, isDone, isAttempted, needsRevisit);
    bumpBucket(difficultyMap, formatDifficultyLabel(problem.difficulty), isDone, isAttempted, needsRevisit);
    bumpBucket(platformMap, problem.platform, isDone, isAttempted, needsRevisit);
  }

  const totalProblems = masterProblems.length;
  const remainingProblems = Math.max(0, totalProblems - completedProblems);
  const completionPercent = totalProblems > 0 ? (completedProblems / totalProblems) * 100 : 0;
  const revisitActionableCount = revisitCounts['Revisit'] + revisitCounts['Can Revisit'];

  return {
    totalProblems,
    completedProblems,
    remainingProblems,
    attemptedProblems,
    completionPercent,
    statusCounts,
    revisitCounts,
    revisitActionableCount,
    notesCount,
    phaseProgress: toBucketList(phaseMap),
    topicProgress: toBucketList(topicMap),
    difficultyProgress: toBucketList(difficultyMap),
    platformProgress: toBucketList(platformMap),
  };
}

export function formatDifficultyLabel(raw: string): string {
  const trimmed = raw.trim();
  switch (trimmed) {
    case '1':
      return 'Level 1 (Easy)';
    case '2':
      return 'Level 2 (Easy-Med)';
    case '3':
      return 'Level 3 (Medium)';
    case '4':
      return 'Level 4 (Med-Hard)';
    case '5':
      return 'Level 5 (Hard)';
    default:
      return trimmed || 'Unrated';
  }
}

function bumpBucket(
  map: Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>,
  key: string,
  isDone: boolean,
  isAttempted: boolean,
  needsRevisit: boolean,
): void {
  const existing = map.get(key) ?? { total: 0, done: 0, attempted: 0, revisitNeeded: 0 };
  existing.total += 1;
  if (isDone) existing.done += 1;
  if (isAttempted) existing.attempted += 1;
  if (needsRevisit) existing.revisitNeeded += 1;
  map.set(key, existing);
}

function toBucketList(
  map: Map<string, { total: number; done: number; attempted: number; revisitNeeded: number }>,
): BucketProgress[] {
  return Array.from(map.entries()).map(([label, counts]) => ({
    label,
    total: counts.total,
    done: counts.done,
    attempted: counts.attempted,
    revisitNeeded: counts.revisitNeeded,
    completionPercent: counts.total > 0 ? (counts.done / counts.total) * 100 : 0,
  }));
}
