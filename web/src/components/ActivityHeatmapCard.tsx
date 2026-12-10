import { useMemo, useState } from 'react';
import { CalendarDays, Flame, Trophy, Zap } from 'lucide-react';
import {
  computeActivityConsistency,
  formatReadableDateIso,
  type ActivityHeatmapCell,
  type ActivityIntensity,
} from '../domain/activityHeatmap';
import type { ProblemId } from '../domain/bigintJson';
import type { UserProgressRecord } from '../domain/models';
import { AnimatedNumber } from './MotionPrimitives';

const DAY_LABELS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

function getIntensityCellStyle(intensity: ActivityIntensity, isFuture: boolean): React.CSSProperties {
  if (isFuture) {
    return {
      backgroundColor: 'transparent',
      border: '1px dashed var(--border-subtle)',
      opacity: 0.35,
    };
  }
  switch (intensity) {
    case 0:
      return {
        backgroundColor: 'var(--bg-surface-subtle)',
        border: '1px solid var(--border-subtle)',
      };
    case 1:
      return {
        backgroundColor: 'color-mix(in srgb, var(--status-done-fg) 26%, var(--bg-surface-subtle))',
        border: '1px solid color-mix(in srgb, var(--status-done-fg) 35%, transparent)',
      };
    case 2:
      return {
        backgroundColor: 'color-mix(in srgb, var(--status-done-fg) 50%, var(--bg-surface-subtle))',
        border: '1px solid color-mix(in srgb, var(--status-done-fg) 60%, transparent)',
      };
    case 3:
      return {
        backgroundColor: 'color-mix(in srgb, var(--status-done-fg) 75%, var(--bg-surface-subtle))',
        border: '1px solid color-mix(in srgb, var(--status-done-fg) 85%, transparent)',
      };
    case 4:
      return {
        backgroundColor: 'var(--status-done-fg)',
        border: '1px solid var(--status-done-fg)',
      };
  }
}

export function ActivityHeatmapCard({
  progressMap,
}: {
  progressMap: ReadonlyMap<ProblemId, UserProgressRecord>;
}) {
  const summary = useMemo(
    () => computeActivityConsistency(progressMap, { weeksToShow: 20 }),
    [progressMap],
  );
  const [selectedCell, setSelectedCell] = useState<ActivityHeatmapCell | null>(null);

  const hasActivity = summary.totalActiveDays > 0;

  return (
    <section
      className="dsa-surface-smooth rounded-2xl border p-6 space-y-5"
      style={{
        backgroundColor: 'var(--bg-surface)',
        borderColor: 'var(--border-subtle)',
      }}
      data-testid="activity-heatmap-card"
    >
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex items-center gap-2">
          <CalendarDays className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
          <div>
            <h2 className="text-sm font-semibold">Daily Activity &amp; Consistency</h2>
            <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
              {hasActivity
                ? `${summary.solvedInWindow} problem${summary.solvedInWindow === 1 ? '' : 's'} solved across ${summary.activeDaysInWindow} active day${summary.activeDaysInWindow === 1 ? '' : 's'} in the last 20 weeks`
                : 'Your real study streak and daily heatmap will populate automatically as you mark problems Done.'}
            </p>
          </div>
        </div>

        {/* Intensity Legend */}
        <div className="flex items-center gap-1.5 text-[11px]" style={{ color: 'var(--text-secondary)' }}>
          <span>Less</span>
          {([0, 1, 2, 3, 4] as ActivityIntensity[]).map((lvl) => (
            <span
              key={lvl}
              className="inline-block h-3 w-3 rounded-[3px]"
              style={getIntensityCellStyle(lvl, false)}
              aria-hidden="true"
            />
          ))}
          <span>More</span>
        </div>
      </div>

      {/* Consistency KPIs */}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        <div
          className="dsa-card-interactive rounded-xl border border-transparent p-3 space-y-1"
          style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
        >
          <div className="flex items-center gap-1.5 text-[11px] font-medium" style={{ color: 'var(--text-secondary)' }}>
            <Flame className="h-3.5 w-3.5" style={{ color: summary.currentStreakDays > 0 ? 'var(--status-tried-fg)' : 'var(--text-secondary)' }} />
            Current Streak
          </div>
          <div className="text-xl font-bold font-mono-code">
            <AnimatedNumber value={summary.currentStreakDays} />
            <span className="ml-1 text-xs font-normal" style={{ color: 'var(--text-secondary)' }}>
              {summary.currentStreakDays === 1 ? 'day' : 'days'}
            </span>
          </div>
        </div>

        <div
          className="dsa-card-interactive rounded-xl border border-transparent p-3 space-y-1"
          style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
        >
          <div className="flex items-center gap-1.5 text-[11px] font-medium" style={{ color: 'var(--text-secondary)' }}>
            <Trophy className="h-3.5 w-3.5" style={{ color: 'var(--accent-primary)' }} />
            Longest Streak
          </div>
          <div className="text-xl font-bold font-mono-code">
            <AnimatedNumber value={summary.longestStreakDays} />
            <span className="ml-1 text-xs font-normal" style={{ color: 'var(--text-secondary)' }}>
              {summary.longestStreakDays === 1 ? 'day' : 'days'}
            </span>
          </div>
        </div>

        <div
          className="dsa-card-interactive rounded-xl border border-transparent p-3 space-y-1"
          style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
        >
          <div className="flex items-center gap-1.5 text-[11px] font-medium" style={{ color: 'var(--text-secondary)' }}>
            <Zap className="h-3.5 w-3.5" style={{ color: 'var(--status-done-fg)' }} />
            Last 7 Days
          </div>
          <div className="text-xl font-bold font-mono-code">
            <AnimatedNumber value={summary.solvedLast7Days} />
            <span className="ml-1 text-xs font-normal" style={{ color: 'var(--text-secondary)' }}>
              solved
            </span>
          </div>
        </div>

        <div
          className="dsa-card-interactive rounded-xl border border-transparent p-3 space-y-1"
          style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
        >
          <div className="flex items-center gap-1.5 text-[11px] font-medium" style={{ color: 'var(--text-secondary)' }}>
            <CalendarDays className="h-3.5 w-3.5" style={{ color: 'var(--accent-primary)' }} />
            Active Days
          </div>
          <div className="text-xl font-bold font-mono-code">
            <AnimatedNumber value={summary.totalActiveDays} />
            <span className="ml-1 text-xs font-normal" style={{ color: 'var(--text-secondary)' }}>
              total
            </span>
          </div>
        </div>
      </div>

      {/* Heatmap Grid */}
      <div className="overflow-x-auto pb-1">
        <div className="inline-flex flex-col gap-1.5 min-w-max">
          {/* Month labels */}
          <div className="flex items-center gap-1.5 pl-9">
            {summary.weeks.map((week) => (
              <div
                key={week.weekIndex}
                className="w-3.5 text-[10px] font-medium leading-none"
                style={{ color: 'var(--text-secondary)' }}
              >
                {week.monthLabel ?? ''}
              </div>
            ))}
          </div>

          <div className="flex gap-1.5">
            {/* Weekday labels */}
            <div className="flex flex-col gap-1.5 pr-1 text-[10px]" style={{ color: 'var(--text-secondary)' }}>
              {DAY_LABELS.map((label, idx) => (
                <div key={label} className="h-3.5 leading-[14px] w-7 text-right">
                  {idx === 1 || idx === 3 || idx === 5 ? label : ''}
                </div>
              ))}
            </div>

            {/* Week columns */}
            {summary.weeks.map((week) => (
              <div key={week.weekIndex} className="flex flex-col gap-1.5">
                {week.days.map((cell, dayIdx) => {
                  const isSelected = selectedCell?.dateIso === cell.dateIso;
                  const titleText = cell.isFuture
                    ? ''
                    : cell.count === 0
                      ? `No problems solved on ${formatReadableDateIso(cell.dateIso)}`
                      : `${cell.count} problem${cell.count === 1 ? '' : 's'} solved on ${formatReadableDateIso(cell.dateIso)}`;
                  const waveDelayMs = Math.min(week.weekIndex * 14 + dayIdx * 12, 340);

                  return (
                    <button
                      key={cell.dateIso}
                      type="button"
                      disabled={cell.isFuture}
                      title={titleText}
                      aria-label={titleText || undefined}
                      onClick={() => !cell.isFuture && setSelectedCell(cell)}
                      onMouseEnter={() => !cell.isFuture && setSelectedCell(cell)}
                      className="dsa-heatmap-cell-btn animate-heatmap-cell relative h-3.5 w-3.5 rounded-[3px] focus:outline-none cursor-pointer disabled:cursor-default"
                      style={{
                        ...getIntensityCellStyle(cell.intensity, cell.isFuture),
                        animationDelay: `${waveDelayMs}ms`,
                        transform: isSelected ? 'scale(1.24)' : undefined,
                        outline:
                          isSelected || cell.isToday
                            ? '1.5px solid var(--accent-primary)'
                            : undefined,
                        outlineOffset: isSelected || cell.isToday ? '1px' : undefined,
                      }}
                    />
                  );
                })}
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Interactive footer / empty-state note */}
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs" style={{ color: 'var(--text-secondary)' }}>
        <span
          key={selectedCell?.dateIso ?? 'default'}
          className={selectedCell ? 'animate-page-enter' : undefined}
        >
          {selectedCell
            ? selectedCell.count === 0
              ? `No problems marked Done on ${formatReadableDateIso(selectedCell.dateIso)}.`
              : `${selectedCell.count} problem${selectedCell.count === 1 ? '' : 's'} marked Done on ${formatReadableDateIso(selectedCell.dateIso)}.`
            : hasActivity && summary.bestDay
              ? `Most active day: ${summary.bestDay.count} problem${summary.bestDay.count === 1 ? '' : 's'} on ${formatReadableDateIso(summary.bestDay.dateIso)}.`
              : 'No study activity recorded yet. Mark any problem as Done to start your consistency streak.'}
        </span>
        {summary.solvedToday > 0 && (
          <span
            className="animate-dsa-pop rounded-full px-2.5 py-0.5 text-[11px] font-semibold"
            style={{
              backgroundColor: 'var(--status-done-bg)',
              color: 'var(--status-done-fg)',
            }}
          >
            {summary.solvedToday} solved today
          </span>
        )}
      </div>
    </section>
  );
}
