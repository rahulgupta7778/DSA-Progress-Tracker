import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from './models';
import type { ProblemId } from './bigintJson';

export type ProblemSortOption =
  | 'ORIGINAL'
  | 'NAME_ASC'
  | 'DIFFICULTY_ASC'
  | 'DIFFICULTY_DESC';

export interface ProblemFilterCriteria {
  search: string;
  phase: string;
  topic: string;
  subtopic: string;
  difficulty: string;
  platform: string;
  status: string;
  revisit: string;
  onlyWithNotes: boolean;
  sortBy: ProblemSortOption;
}

export const DEFAULT_PROBLEM_FILTERS: ProblemFilterCriteria = {
  search: '',
  phase: '',
  topic: '',
  subtopic: '',
  difficulty: '',
  platform: '',
  status: '',
  revisit: '',
  onlyWithNotes: false,
  sortBy: 'ORIGINAL',
};

export function parseDifficultyRank(raw: string): number {
  const num = Number.parseInt(raw.trim(), 10);
  if (Number.isFinite(num)) return num;
  switch (raw.trim().toLowerCase()) {
    case 'easy':
      return 1;
    case 'medium':
      return 3;
    case 'hard':
      return 5;
    default:
      return 99;
  }
}

export function filterAndSortProblems(
  masterProblems: MasterProblem[],
  progressMap: Map<ProblemId, UserProgressRecord>,
  criteria: ProblemFilterCriteria,
): MasterProblem[] {
  const query = criteria.search.trim().toLowerCase();
  const normalizedQuery = query.startsWith('#') ? query.slice(1).trim() : query;

  const filtered = masterProblems.filter((problem) => {
    const record = progressMap.get(problem.problemId);
    const status: ProblemStatus = record?.status ?? DEFAULT_PROBLEM_STATUS;
    const revisit: RevisitStatus = record?.revisit ?? DEFAULT_REVISIT_STATUS;
    const notes = record?.notes ?? '';

    if (criteria.phase && problem.phase !== criteria.phase) return false;
    if (criteria.topic && problem.topic !== criteria.topic) return false;
    if (criteria.subtopic && problem.subtopic !== criteria.subtopic) return false;
    if (criteria.difficulty && problem.difficulty !== criteria.difficulty) return false;
    if (criteria.platform && problem.platform !== criteria.platform) return false;
    if (criteria.status && status !== criteria.status) return false;
    if (criteria.revisit && revisit !== criteria.revisit) return false;
    if (criteria.onlyWithNotes && notes.trim().length === 0) return false;

    if (normalizedQuery) {
      const serialText = String(problem.serialNo);
      const isExactHashSerialQuery = query.startsWith('#') && /^\d+$/.test(normalizedQuery);
      if (isExactHashSerialQuery) {
        if (serialText !== normalizedQuery) return false;
      } else {
        const matches =
          problem.problemName.toLowerCase().includes(normalizedQuery) ||
          problem.topic.toLowerCase().includes(normalizedQuery) ||
          problem.subtopic.toLowerCase().includes(normalizedQuery) ||
          problem.phase.toLowerCase().includes(normalizedQuery) ||
          serialText.includes(normalizedQuery) ||
          notes.toLowerCase().includes(normalizedQuery);
        if (!matches) return false;
      }
    }

    return true;
  });

  if (criteria.sortBy === 'ORIGINAL') {
    return filtered;
  }

  return [...filtered].sort((a, b) => {
    if (criteria.sortBy === 'NAME_ASC') {
      const nameCmp = a.problemName.localeCompare(b.problemName, undefined, {
        sensitivity: 'base',
      });
      return nameCmp !== 0 ? nameCmp : a.orderIndex - b.orderIndex;
    }
    const rankA = parseDifficultyRank(a.difficulty);
    const rankB = parseDifficultyRank(b.difficulty);
    if (criteria.sortBy === 'DIFFICULTY_ASC') {
      return rankA !== rankB ? rankA - rankB : a.orderIndex - b.orderIndex;
    }
    return rankB !== rankA ? rankB - rankA : a.orderIndex - b.orderIndex;
  });
}
