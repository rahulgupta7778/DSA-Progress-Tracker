/**
 * Authentic curriculum metadata derived directly from the bundled master DSA roadmap
 * (`app/src/main/assets/dsa_roadmap.json`). Contains zero fabricated progress or dummy items.
 */

export interface AuthenticPhaseOverview {
  readonly index: number;
  readonly name: string;
  readonly problemCount: number;
  readonly topicCount: number;
}

export interface AuthenticPlatformCount {
  readonly platform: string;
  readonly count: number;
}

export interface AuthenticDifficultyCount {
  readonly level: '1' | '2' | '3' | '4' | '5';
  readonly count: number;
}

export const AUTHENTIC_ROADMAP_TOTAL_PROBLEMS = 502;
export const AUTHENTIC_ROADMAP_TOTAL_PHASES = 9;
export const AUTHENTIC_ROADMAP_TOTAL_TOPICS = 23;

export const AUTHENTIC_PHASES: readonly AuthenticPhaseOverview[] = [
  {
    index: 1,
    name: 'PHASE 1 : FUNDAMENTALS & LINEAR DATA STRUCTURES',
    problemCount: 64,
    topicCount: 4,
  },
  {
    index: 2,
    name: 'PHASE 2 : SEARCHING ALGORITHM',
    problemCount: 37,
    topicCount: 1,
  },
  {
    index: 3,
    name: 'PHASE 3 : ALGORITHMIC THINKING',
    problemCount: 19,
    topicCount: 2,
  },
  {
    index: 4,
    name: 'PHASE 4 : OBJECT ORIENTED CONCEPTS',
    problemCount: 6,
    topicCount: 1,
  },
  {
    index: 5,
    name: 'PHASE 5 : ADVANCED LINEAR DATA STRUCTURES',
    problemCount: 81,
    topicCount: 3,
  },
  {
    index: 6,
    name: 'PHASE 6 - HIERARCHIAL DATA STRUCTURES',
    problemCount: 57,
    topicCount: 3,
  },
  {
    index: 7,
    name: 'PHASE 7 : CORE DATA STRUCTURES AND TECHNIQUES',
    problemCount: 84,
    topicCount: 5,
  },
  {
    index: 8,
    name: 'PHASE 8 : STANDARD ALGORITHMS',
    problemCount: 77,
    topicCount: 2,
  },
  {
    index: 9,
    name: 'PHASE 9 : EXHAUSTIVE SEARCH & OPTIMISATION',
    problemCount: 77,
    topicCount: 2,
  },
];

export const AUTHENTIC_PLATFORM_COUNTS: readonly AuthenticPlatformCount[] = [
  { platform: 'LeetCode', count: 341 },
  { platform: 'GeeksforGeeks', count: 147 },
  { platform: 'CSES', count: 1 },
  { platform: 'HackerRank', count: 1 },
  { platform: 'Naukri', count: 1 },
];

export const AUTHENTIC_DIFFICULTY_COUNTS: readonly AuthenticDifficultyCount[] = [
  { level: '1', count: 42 },
  { level: '2', count: 111 },
  { level: '3', count: 187 },
  { level: '4', count: 112 },
  { level: '5', count: 50 },
];
