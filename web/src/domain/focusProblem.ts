import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from './models';
import type { ProblemId } from './bigintJson';

export type UpNextReason = 'revisit' | 'next_in_roadmap';

export interface UpNextSelection {
  problem: MasterProblem;
  reason: UpNextReason;
  currentStatus: ProblemStatus;
  currentRevisit: RevisitStatus;
}

export interface CompletionMilestone {
  kind: 'roadmap' | 'phase' | 'topic' | 'problem';
  title: string;
  subtitle: string;
}

/**
 * Deterministically selects the user's next real problem from the authentic roadmap:
 * 1. First unsolved problem flagged "Revisit"
 * 2. First unsolved problem in original roadmap order
 * 3. First problem flagged "Revisit" or "Can Revisit" (when all problems are Done)
 * Returns null if the roadmap is empty or 100% solved with no pending revisits.
 */
export function pickUpNextProblem(
  masterProblems: readonly MasterProblem[],
  progressMap: ReadonlyMap<ProblemId, UserProgressRecord>,
): UpNextSelection | null {
  if (masterProblems.length === 0) return null;

  // 1. Unsolved problem explicitly flagged for Revisit
  for (const problem of masterProblems) {
    const rec = progressMap.get(problem.problemId);
    const status = rec?.status ?? DEFAULT_PROBLEM_STATUS;
    const revisit = rec?.revisit ?? DEFAULT_REVISIT_STATUS;
    if (status !== 'Done' && revisit === 'Revisit') {
      return { problem, reason: 'revisit', currentStatus: status, currentRevisit: revisit };
    }
  }

  // 2. Earliest unsolved problem in authentic roadmap order
  for (const problem of masterProblems) {
    const rec = progressMap.get(problem.problemId);
    const status = rec?.status ?? DEFAULT_PROBLEM_STATUS;
    const revisit = rec?.revisit ?? DEFAULT_REVISIT_STATUS;
    if (status !== 'Done') {
      return { problem, reason: 'next_in_roadmap', currentStatus: status, currentRevisit: revisit };
    }
  }

  // 3. All problems Done — surface next problem still flagged for Revisit / Can Revisit
  for (const problem of masterProblems) {
    const rec = progressMap.get(problem.problemId);
    const status = rec?.status ?? DEFAULT_PROBLEM_STATUS;
    const revisit = rec?.revisit ?? DEFAULT_REVISIT_STATUS;
    if (revisit === 'Revisit' || revisit === 'Can Revisit') {
      return { problem, reason: 'revisit', currentStatus: status, currentRevisit: revisit };
    }
  }

  return null;
}

/**
 * Checks whether transitioning `problem` to `nextStatus === 'Done'` completes an authentic
 * Topic, Phase, or the full roadmap. Returns null if not transitioning newly to Done.
 */
export function detectCompletionMilestone(
  problem: MasterProblem,
  masterProblems: readonly MasterProblem[],
  progressMapBefore: ReadonlyMap<ProblemId, UserProgressRecord>,
  nextStatus: ProblemStatus,
): CompletionMilestone | null {
  if (nextStatus !== 'Done') return null;
  const previousStatus = progressMapBefore.get(problem.problemId)?.status ?? DEFAULT_PROBLEM_STATUS;
  if (previousStatus === 'Done') return null;

  const isDoneAfter = (p: MasterProblem): boolean =>
    p.problemId === problem.problemId ||
    (progressMapBefore.get(p.problemId)?.status ?? DEFAULT_PROBLEM_STATUS) === 'Done';

  if (masterProblems.length > 0 && masterProblems.every(isDoneAfter)) {
    return {
      kind: 'roadmap',
      title: 'Roadmap Complete!',
      subtitle: `All ${masterProblems.length} problems marked Done.`,
    };
  }

  if (problem.phase) {
    const phaseProblems = masterProblems.filter((p) => p.phase === problem.phase);
    if (phaseProblems.length > 0 && phaseProblems.every(isDoneAfter)) {
      return {
        kind: 'phase',
        title: 'Phase Mastered!',
        subtitle: `Completed all ${phaseProblems.length} problems in ${problem.phase}.`,
      };
    }
  }

  if (problem.topic) {
    const topicProblems = masterProblems.filter(
      (p) => p.phase === problem.phase && p.topic === problem.topic,
    );
    if (topicProblems.length > 1 && topicProblems.every(isDoneAfter)) {
      return {
        kind: 'topic',
        title: 'Topic Completed!',
        subtitle: `Finished all ${topicProblems.length} problems in ${problem.topic}.`,
      };
    }
  }

  return {
    kind: 'problem',
    title: 'Marked Done',
    subtitle: `#${problem.serialNo}${problem.subSerialNo} ${problem.problemName}`,
  };
}
