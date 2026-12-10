import {
  DEFAULT_PROBLEM_STATUS,
  type MasterProblem,
  type ProblemStatus,
  type UserProgressRecord,
} from './models';
import type { ProblemId } from './bigintJson';

export type BadgeCategory = 'MILESTONE' | 'PHASE' | 'TOPIC';

export type BadgeTier = 'BRONZE' | 'COBALT' | 'EMERALD' | 'GOLD';

export interface BadgeProgress {
  readonly id: string;
  readonly category: BadgeCategory;
  readonly tier: BadgeTier;
  readonly title: string;
  readonly subtitle: string;
  readonly currentCount: number;
  readonly targetCount: number;
  readonly progressRatio: number;
  readonly isUnlocked: boolean;
  readonly filterPhase: string | null;
  readonly filterTopic: string | null;
}

export interface BadgeCollectionSummary {
  readonly badges: readonly BadgeProgress[];
  readonly unlockedCount: number;
  readonly totalCount: number;
  readonly completionPercent: number;
  readonly closestNextBadge: BadgeProgress | null;
}

export interface BadgeUnlockEvent {
  readonly primaryBadge: BadgeProgress;
  readonly unlockedBadges: readonly BadgeProgress[];
  readonly additionalCount: number;
}

export const EMPTY_BADGE_SUMMARY: BadgeCollectionSummary = {
  badges: [],
  unlockedCount: 0,
  totalCount: 0,
  completionPercent: 0,
  closestNextBadge: null,
};

interface FixedMilestoneSpec {
  readonly threshold: number;
  readonly title: string;
  readonly subtitle: string;
  readonly tier: BadgeTier;
}

const FIXED_SOLVED_MILESTONES: readonly FixedMilestoneSpec[] = [
  {
    threshold: 1,
    title: 'First Step',
    subtitle: 'Solve your first DSA problem',
    tier: 'BRONZE',
  },
  {
    threshold: 10,
    title: 'Momentum',
    subtitle: 'Solve 10 roadmap problems',
    tier: 'BRONZE',
  },
  {
    threshold: 25,
    title: 'Quarter Century',
    subtitle: 'Solve 25 roadmap problems',
    tier: 'COBALT',
  },
  {
    threshold: 50,
    title: 'Half Century',
    subtitle: 'Solve 50 roadmap problems',
    tier: 'COBALT',
  },
  {
    threshold: 100,
    title: 'Centurion',
    subtitle: 'Solve 100 roadmap problems',
    tier: 'EMERALD',
  },
  {
    threshold: 250,
    title: 'Halfway Summit',
    subtitle: 'Solve 250 roadmap problems',
    tier: 'EMERALD',
  },
];

function slugify(raw: string): string {
  return raw
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
}

function toTitleCasePhrase(raw: string): string {
  const minor = new Set(['and', 'of', 'the', 'in', 'to', '&']);
  return raw
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .map((word, index) => {
      if (!word) return word;
      if (index > 0 && minor.has(word)) return word;
      return word.charAt(0).toUpperCase() + word.slice(1);
    })
    .join(' ');
}

/**
 * Formats an authentic roadmap phase header such as
 * "PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES" or
 * "PHASE 6 - HIERARCHIAL DATA STRUCTURES" into a clean subtitle.
 */
export function formatPhaseSubtitle(rawPhase: string): string {
  const cleaned = rawPhase.trim();
  const match = /^phase\s*\d+\s*[:\-–—]\s*(.+)$/i.exec(cleaned);
  if (match && match[1]) {
    return toTitleCasePhrase(match[1]);
  }
  return toTitleCasePhrase(cleaned);
}

function countSolvedProblems(
  masterProblems: readonly MasterProblem[],
  progressMap: ReadonlyMap<ProblemId, UserProgressRecord>,
  extraDoneProblemId?: ProblemId,
): number {
  let solved = 0;
  for (const problem of masterProblems) {
    const isDone =
      problem.problemId === extraDoneProblemId ||
      (progressMap.get(problem.problemId)?.status ?? DEFAULT_PROBLEM_STATUS) === 'Done';
    if (isDone) solved += 1;
  }
  return solved;
}

/**
 * Pure deterministic badge evaluator backed exclusively by authentic roadmap
 * items and real user progress records. Zero fabricated counts or mock unlocks.
 */
export function evaluateBadgeCollection(
  masterProblems: readonly MasterProblem[],
  progressMap: ReadonlyMap<ProblemId, UserProgressRecord>,
  extraDoneProblemId?: ProblemId,
): BadgeCollectionSummary {
  const totalProblems = masterProblems.length;
  if (totalProblems === 0) {
    return EMPTY_BADGE_SUMMARY;
  }

  const totalSolved = countSolvedProblems(masterProblems, progressMap, extraDoneProblemId);
  const badges: BadgeProgress[] = [];

  // 1. Solved Count Milestones (1, 10, 25, 50, 100, 250, 502)
  for (const spec of FIXED_SOLVED_MILESTONES) {
    if (spec.threshold < totalProblems) {
      const clampedCurrent = Math.min(totalSolved, spec.threshold);
      badges.push({
        id: `milestone:${spec.threshold}`,
        category: 'MILESTONE',
        tier: spec.tier,
        title: spec.title,
        subtitle: spec.subtitle,
        currentCount: clampedCurrent,
        targetCount: spec.threshold,
        progressRatio: Math.min(1, clampedCurrent / spec.threshold),
        isUnlocked: totalSolved >= spec.threshold,
        filterPhase: null,
        filterTopic: null,
      });
    }
  }

  // Final roadmap finisher milestone (502 in the full authentic roadmap)
  const clampedRoadmapCurrent = Math.min(totalSolved, totalProblems);
  badges.push({
    id: 'milestone:roadmap',
    category: 'MILESTONE',
    tier: 'GOLD',
    title: 'Roadmap Finisher',
    subtitle: `Solve all ${totalProblems} roadmap problems`,
    currentCount: clampedRoadmapCurrent,
    targetCount: totalProblems,
    progressRatio: Math.min(1, clampedRoadmapCurrent / totalProblems),
    isUnlocked: totalSolved >= totalProblems,
    filterPhase: null,
    filterTopic: null,
  });

  // 2. Phase Mastery Badges (derived dynamically in original roadmap order)
  const phaseOrder: string[] = [];
  const phaseStats = new Map<string, { total: number; done: number }>();

  // 3. Topic Mastery Badges (derived dynamically in original roadmap order)
  const topicOrder: string[] = [];
  const topicStats = new Map<string, { phase: string; topic: string; total: number; done: number }>();

  for (const problem of masterProblems) {
    const isDone =
      problem.problemId === extraDoneProblemId ||
      (progressMap.get(problem.problemId)?.status ?? DEFAULT_PROBLEM_STATUS) === 'Done';

    if (problem.phase.trim().length > 0) {
      let entry = phaseStats.get(problem.phase);
      if (!entry) {
        entry = { total: 0, done: 0 };
        phaseStats.set(problem.phase, entry);
        phaseOrder.push(problem.phase);
      }
      entry.total += 1;
      if (isDone) entry.done += 1;
    }

    if (problem.topic.trim().length > 0) {
      const topicKey = `${problem.phase}::${problem.topic}`;
      let entry = topicStats.get(topicKey);
      if (!entry) {
        entry = { phase: problem.phase, topic: problem.topic, total: 0, done: 0 };
        topicStats.set(topicKey, entry);
        topicOrder.push(topicKey);
      }
      entry.total += 1;
      if (isDone) entry.done += 1;
    }
  }

  phaseOrder.forEach((rawPhase, idx) => {
    const stats = phaseStats.get(rawPhase);
    if (!stats || stats.total === 0) return;
    const phaseNumber = idx + 1;
    badges.push({
      id: `phase:${phaseNumber}:${slugify(rawPhase)}`,
      category: 'PHASE',
      tier: 'COBALT',
      title: `Phase ${phaseNumber} Master`,
      subtitle: formatPhaseSubtitle(rawPhase),
      currentCount: stats.done,
      targetCount: stats.total,
      progressRatio: Math.min(1, stats.done / stats.total),
      isUnlocked: stats.done >= stats.total,
      filterPhase: rawPhase,
      filterTopic: null,
    });
  });

  topicOrder.forEach((topicKey) => {
    const stats = topicStats.get(topicKey);
    if (!stats || stats.total === 0) return;
    badges.push({
      id: `topic:${slugify(stats.topic)}`,
      category: 'TOPIC',
      tier: 'EMERALD',
      title: `${stats.topic} Master`,
      subtitle: `Complete all ${stats.total} ${stats.topic} problems`,
      currentCount: stats.done,
      targetCount: stats.total,
      progressRatio: Math.min(1, stats.done / stats.total),
      isUnlocked: stats.done >= stats.total,
      filterPhase: stats.phase || null,
      filterTopic: stats.topic,
    });
  });

  const unlockedCount = badges.filter((b) => b.isUnlocked).length;
  const totalCount = badges.length;
  const completionPercent = totalCount > 0 ? Math.round((unlockedCount / totalCount) * 100) : 0;

  // Closest locked badge: highest progressRatio, tie-broken by fewest remaining problems
  let closestNextBadge: BadgeProgress | null = null;
  for (const badge of badges) {
    if (badge.isUnlocked || badge.targetCount <= 0) continue;
    if (!closestNextBadge) {
      closestNextBadge = badge;
      continue;
    }
    if (badge.progressRatio > closestNextBadge.progressRatio) {
      closestNextBadge = badge;
    } else if (badge.progressRatio === closestNextBadge.progressRatio) {
      const remCurrent = badge.targetCount - badge.currentCount;
      const remBest = closestNextBadge.targetCount - closestNextBadge.currentCount;
      if (remCurrent < remBest) {
        closestNextBadge = badge;
      }
    }
  }

  return {
    badges,
    unlockedCount,
    totalCount,
    completionPercent,
    closestNextBadge,
  };
}

function badgePriorityRank(badge: BadgeProgress): number {
  if (badge.id === 'milestone:roadmap') return 4;
  if (badge.category === 'PHASE') return 3;
  if (badge.category === 'MILESTONE') return 2;
  return 1;
}

/**
 * Computes any badges newly unlocked by transitioning `problemId` from a non-Done status
 * to `Done`. Returns null if no badge threshold is crossed.
 */
export function detectNewlyUnlockedBadges(
  problemId: ProblemId,
  masterProblems: readonly MasterProblem[],
  progressMapBefore: ReadonlyMap<ProblemId, UserProgressRecord>,
  nextStatus: ProblemStatus,
): BadgeUnlockEvent | null {
  if (nextStatus !== 'Done' || masterProblems.length === 0) return null;

  const previousStatus = progressMapBefore.get(problemId)?.status ?? DEFAULT_PROBLEM_STATUS;
  if (previousStatus === 'Done') return null;

  const before = evaluateBadgeCollection(masterProblems, progressMapBefore);
  const beforeUnlockedIds = new Set(
    before.badges.filter((b) => b.isUnlocked).map((b) => b.id),
  );

  const after = evaluateBadgeCollection(masterProblems, progressMapBefore, problemId);
  const newlyUnlocked = after.badges.filter(
    (b) => b.isUnlocked && !beforeUnlockedIds.has(b.id),
  );

  if (newlyUnlocked.length === 0) return null;

  const sorted = [...newlyUnlocked].sort((a, b) => {
    const rankDiff = badgePriorityRank(b) - badgePriorityRank(a);
    if (rankDiff !== 0) return rankDiff;
    return b.targetCount - a.targetCount;
  });

  const primaryBadge = sorted[0];
  if (!primaryBadge) return null;

  return {
    primaryBadge,
    unlockedBadges: sorted,
    additionalCount: sorted.length - 1,
  };
}
