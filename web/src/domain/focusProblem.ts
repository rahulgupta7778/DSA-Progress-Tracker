import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from './models';
import type { ProblemId } from './bigintJson';
import {
  detectNewlyUnlockedBadges,
  type BadgeUnlockEvent,
} from './badges';

export type UpNextReason = 'revisit' | 'next_in_roadmap';

export interface UpNextSelection {
  problem: MasterProblem;
  reason: UpNextReason;
  currentStatus: ProblemStatus;
  currentRevisit: RevisitStatus;
}

export interface CompletionMilestone {
  kind: 'roadmap' | 'phase' | 'topic' | 'milestone' | 'problem';
  title: string;
  subtitle: string;
  badgeUnlock?: BadgeUnlockEvent;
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
 * Checks whether transitioning `problem` to `nextStatus === 'Done'` unlocks one or more
 * authentic roadmap badges (Solved Milestone, Topic Mastery, Phase Mastery, or Roadmap Finisher).
 * Falls back to a lightweight problem completion toast when no badge threshold is crossed.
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

  const badgeUnlock = detectNewlyUnlockedBadges(
    problem.problemId,
    masterProblems,
    progressMapBefore,
    nextStatus,
  );

  if (badgeUnlock) {
    const primary = badgeUnlock.primaryBadge;
    const kind: CompletionMilestone['kind'] =
      primary.id === 'milestone:roadmap'
        ? 'roadmap'
        : primary.category === 'PHASE'
          ? 'phase'
          : primary.category === 'TOPIC'
            ? 'topic'
            : 'milestone';

    const extraText =
      badgeUnlock.additionalCount > 0
        ? ` (+${badgeUnlock.additionalCount} more ${badgeUnlock.additionalCount === 1 ? 'badge' : 'badges'} unlocked)`
        : '';

    return {
      kind,
      title: `Badge Unlocked: ${primary.title}`,
      subtitle: `${primary.subtitle}${extraText}`,
      badgeUnlock,
    };
  }

  return {
    kind: 'problem',
    title: 'Marked Done',
    subtitle: `#${problem.serialNo} ${problem.problemName}`,
  };
}
