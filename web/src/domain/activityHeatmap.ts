import type { ProblemId } from './bigintJson';
import type { UserProgressRecord } from './models';

export type ActivityIntensity = 0 | 1 | 2 | 3 | 4;

export interface ActivityHeatmapCell {
  dateIso: string; // YYYY-MM-DD in local calendar
  count: number;
  intensity: ActivityIntensity;
  isToday: boolean;
  isFuture: boolean;
}

export interface ActivityHeatmapWeek {
  weekIndex: number;
  monthLabel: string | null;
  days: ActivityHeatmapCell[]; // 7 slots: Sun (0) .. Sat (6)
}

export interface ActivityBestDay {
  dateIso: string;
  count: number;
}

export interface ActivityConsistencySummary {
  weeks: ActivityHeatmapWeek[];
  windowDays: number;
  currentStreakDays: number;
  longestStreakDays: number;
  totalActiveDays: number;
  activeDaysInWindow: number;
  solvedInWindow: number;
  solvedLast7Days: number;
  solvedToday: number;
  bestDay: ActivityBestDay | null;
}

const MONTH_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

export function toLocalDateIso(epochMs: number): string {
  const d = new Date(epochMs);
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function localDateIsoToDayNumber(dateIso: string): number {
  const [year, month, day] = dateIso.split('-').map((p) => Number.parseInt(p, 10));
  if (
    year === undefined ||
    month === undefined ||
    day === undefined ||
    !Number.isFinite(year) ||
    !Number.isFinite(month) ||
    !Number.isFinite(day)
  ) {
    return 0;
  }
  return Math.floor(Date.UTC(year, month - 1, day) / 86_400_000);
}

export function dayNumberToDateIso(dayNumber: number): string {
  const d = new Date(dayNumber * 86_400_000);
  const year = d.getUTCFullYear();
  const month = String(d.getUTCMonth() + 1).padStart(2, '0');
  const day = String(d.getUTCDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function formatReadableDateIso(dateIso: string): string {
  const [year, month, day] = dateIso.split('-').map((p) => Number.parseInt(p, 10));
  if (
    year === undefined ||
    month === undefined ||
    day === undefined ||
    !Number.isFinite(year) ||
    !Number.isFinite(month) ||
    !Number.isFinite(day)
  ) {
    return dateIso;
  }
  const monthName = MONTH_SHORT[month - 1] ?? '';
  return `${monthName} ${day}, ${year}`;
}

export function activityIntensityForCount(count: number): ActivityIntensity {
  if (count <= 0) return 0;
  if (count === 1) return 1;
  if (count === 2) return 2;
  if (count <= 4) return 3;
  return 4;
}

/**
 * Pure consistency & daily activity heatmap calculator.
 *
 * Strict authentic-data guarantees:
 * - Only real progress records with status === 'Done' and updatedAtMs > 0 are counted.
 * - Zero dummy or placeholder entries are ever generated.
 * - Current streak counts consecutive local days with >= 1 solved problem ending today
 *   (or yesterday if today has no solved problems yet).
 */
export function computeActivityConsistency(
  progressByProblemId: ReadonlyMap<ProblemId, UserProgressRecord>,
  options?: {
    weeksToShow?: number;
    nowMs?: number;
  },
): ActivityConsistencySummary {
  const weeksToShow = Math.max(4, Math.min(52, options?.weeksToShow ?? 20));
  const nowMs = options?.nowMs ?? Date.now();
  const todayIso = toLocalDateIso(nowMs);
  const todayDayNum = localDateIsoToDayNumber(todayIso);

  const countsByDayNum = new Map<number, number>();
  for (const record of progressByProblemId.values()) {
    if (record.status !== 'Done') continue;
    if (!Number.isFinite(record.updatedAtMs) || record.updatedAtMs <= 0) continue;
    const dayIso = toLocalDateIso(record.updatedAtMs);
    const dayNum = localDateIsoToDayNumber(dayIso);
    if (dayNum <= 0 || dayNum > todayDayNum) continue;
    countsByDayNum.set(dayNum, (countsByDayNum.get(dayNum) ?? 0) + 1);
  }

  // All-time active days, best day, and longest streak
  const sortedActiveDays = Array.from(countsByDayNum.keys()).sort((a, b) => a - b);
  let longestStreakDays = 0;
  let runningStreak = 0;
  let prevDay: number | null = null;
  let bestDay: ActivityBestDay | null = null;

  for (const dayNum of sortedActiveDays) {
    const count = countsByDayNum.get(dayNum) ?? 0;
    if (prevDay !== null && dayNum === prevDay + 1) {
      runningStreak += 1;
    } else {
      runningStreak = 1;
    }
    if (runningStreak > longestStreakDays) {
      longestStreakDays = runningStreak;
    }
    prevDay = dayNum;

    if (!bestDay || count > bestDay.count || (count === bestDay.count && dayNum > localDateIsoToDayNumber(bestDay.dateIso))) {
      bestDay = {
        dateIso: dayNumberToDateIso(dayNum),
        count,
      };
    }
  }

  // Current streak: anchored at today if active today, else yesterday if active yesterday.
  let currentStreakDays = 0;
  let cursor = countsByDayNum.has(todayDayNum)
    ? todayDayNum
    : countsByDayNum.has(todayDayNum - 1)
      ? todayDayNum - 1
      : null;

  while (cursor !== null && countsByDayNum.has(cursor)) {
    currentStreakDays += 1;
    cursor -= 1;
  }

  const solvedToday = countsByDayNum.get(todayDayNum) ?? 0;
  let solvedLast7Days = 0;
  for (let d = todayDayNum - 6; d <= todayDayNum; d += 1) {
    solvedLast7Days += countsByDayNum.get(d) ?? 0;
  }

  // Align grid to Sunday (0) .. Saturday (6)
  const todayUtcDate = new Date(todayDayNum * 86_400_000);
  const todayDow = todayUtcDate.getUTCDay(); // 0 = Sunday .. 6 = Saturday
  const startOfCurrentWeekDayNum = todayDayNum - todayDow;
  const gridStartDayNum = startOfCurrentWeekDayNum - (weeksToShow - 1) * 7;

  const weeks: ActivityHeatmapWeek[] = [];
  let activeDaysInWindow = 0;
  let solvedInWindow = 0;
  let windowDays = 0;
  let lastLabeledMonth = -1;

  for (let w = 0; w < weeksToShow; w += 1) {
    const days: ActivityHeatmapCell[] = [];
    let monthLabel: string | null = null;

    for (let dow = 0; dow < 7; dow += 1) {
      const cellDayNum = gridStartDayNum + w * 7 + dow;
      const cellIso = dayNumberToDateIso(cellDayNum);
      const isFuture = cellDayNum > todayDayNum;
      const count = isFuture ? 0 : (countsByDayNum.get(cellDayNum) ?? 0);

      if (!isFuture) {
        windowDays += 1;
        if (count > 0) {
          activeDaysInWindow += 1;
          solvedInWindow += count;
        }
      }

      const cellDate = new Date(cellDayNum * 86_400_000);
      const monthIdx = cellDate.getUTCMonth();
      if (dow === 0 && monthIdx !== lastLabeledMonth) {
        monthLabel = MONTH_SHORT[monthIdx] ?? null;
        lastLabeledMonth = monthIdx;
      }

      days.push({
        dateIso: cellIso,
        count,
        intensity: isFuture ? 0 : activityIntensityForCount(count),
        isToday: cellDayNum === todayDayNum,
        isFuture,
      });
    }

    weeks.push({
      weekIndex: w,
      monthLabel,
      days,
    });
  }

  return {
    weeks,
    windowDays,
    currentStreakDays,
    longestStreakDays,
    totalActiveDays: sortedActiveDays.length,
    activeDaysInWindow,
    solvedInWindow,
    solvedLast7Days,
    solvedToday,
    bestDay,
  };
}
