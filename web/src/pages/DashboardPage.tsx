import { Link } from 'react-router-dom';
import {
  ArrowRight,
  BookmarkCheck,
  CheckCircle2,
  FileText,
  Layers,
  Loader2,
  Target,
} from 'lucide-react';
import { ActivityHeatmapCard } from '../components/ActivityHeatmapCard';
import { useApp } from '../context/AppContext';
import { PROBLEM_STATUSES, type ProblemStatus } from '../domain/models';
import type { BucketProgress } from '../domain/analytics';

export function DashboardPage() {
  const {
    profile,
    analytics,
    progressMap,
    masterProblemsLoading,
    masterProblemsError,
    reloadMasterProblems,
  } = useApp();

  if (masterProblemsLoading && analytics.totalProblems === 0) {
    return (
      <div className="flex flex-col items-center justify-center py-20 gap-3">
        <Loader2 className="h-7 w-7 animate-spin" style={{ color: 'var(--accent-primary)' }} />
        <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
          Loading 502-problem DSA roadmap from Supabase...
        </p>
      </div>
    );
  }

  if (masterProblemsError && analytics.totalProblems === 0) {
    return (
      <div
        className="rounded-2xl border p-6 space-y-3"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <p className="text-sm font-semibold">Unable to load master roadmap</p>
        <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
          {masterProblemsError}
        </p>
        <button
          type="button"
          onClick={() => void reloadMasterProblems()}
          className="rounded-lg px-4 py-2 text-xs font-semibold text-white cursor-pointer"
          style={{ backgroundColor: 'var(--accent-primary)' }}
        >
          Retry
        </button>
      </div>
    );
  }

  const pct = analytics.completionPercent.toFixed(1);

  return (
    <div className="space-y-6">
      {/* Greeting + Quick Actions */}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            Welcome back, @{profile?.username}
          </h1>
          <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
            Live progress analytics across all {analytics.totalProblems} roadmap problems.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/problems"
            className="inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-white"
            style={{ backgroundColor: 'var(--accent-primary)' }}
          >
            Browse Problems
            <ArrowRight className="h-3.5 w-3.5" />
          </Link>
          <Link
            to="/revisit"
            className="inline-flex items-center gap-1.5 rounded-xl border px-4 py-2 text-xs font-semibold"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-strong)',
              color: 'var(--text-primary)',
            }}
          >
            Revisit Queue ({analytics.revisitActionableCount})
          </Link>
        </div>
      </div>

      {/* Hero KPI + Top Cards */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="lg:col-span-6 rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                Overall Mastery
              </p>
              <div className="mt-1 flex items-baseline gap-2">
                <span className="text-4xl font-bold font-mono-code">
                  {analytics.completedProblems}
                </span>
                <span className="text-lg font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                  / {analytics.totalProblems}
                </span>
              </div>
            </div>
            <span
              className="rounded-full px-3 py-1 text-sm font-mono-code font-semibold"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-on-container)',
              }}
            >
              {pct}%
            </span>
          </div>

          <div
            className="h-3 w-full overflow-hidden rounded-full"
            style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
          >
            <div
              className="h-full rounded-full transition-all duration-300"
              style={{
                width: `${Math.min(100, Math.max(0, analytics.completionPercent))}%`,
                backgroundColor: 'var(--accent-primary)',
              }}
            />
          </div>

          <div className="grid grid-cols-3 gap-3 pt-1 text-xs">
            <div
              className="rounded-xl p-3"
              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
            >
              <div style={{ color: 'var(--text-secondary)' }}>Remaining</div>
              <div className="mt-0.5 text-lg font-bold font-mono-code">
                {analytics.remainingProblems}
              </div>
            </div>
            <div
              className="rounded-xl p-3"
              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
            >
              <div style={{ color: 'var(--text-secondary)' }}>Attempted</div>
              <div className="mt-0.5 text-lg font-bold font-mono-code">
                {analytics.attemptedProblems}
              </div>
            </div>
            <div
              className="rounded-xl p-3"
              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
            >
              <div style={{ color: 'var(--text-secondary)' }}>With Notes</div>
              <div className="mt-0.5 text-lg font-bold font-mono-code">
                {analytics.notesCount}
              </div>
            </div>
          </div>
        </div>

        {/* Summary KPI trio */}
        <div className="lg:col-span-6 grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div
            className="rounded-2xl border p-5 flex flex-col justify-between"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                Completed (Done)
              </span>
              <CheckCircle2 className="h-4 w-4" style={{ color: 'var(--status-done-fg)' }} />
            </div>
            <div className="mt-3 text-3xl font-bold font-mono-code">
              {analytics.statusCounts['Done']}
            </div>
            <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
              Solved end-to-end across all phases
            </p>
          </div>

          <div
            className="rounded-2xl border p-5 flex flex-col justify-between"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                Revisit Queue
              </span>
              <BookmarkCheck className="h-4 w-4" style={{ color: 'var(--status-tried-fg)' }} />
            </div>
            <div className="mt-3 text-3xl font-bold font-mono-code">
              {analytics.revisitActionableCount}
            </div>
            <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
              {analytics.revisitCounts['Revisit']} Revisit &bull; {analytics.revisitCounts['Can Revisit']} Can Revisit
            </p>
          </div>

          <div
            className="rounded-2xl border p-5 flex flex-col justify-between"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                In Progress
              </span>
              <Target className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
            </div>
            <div className="mt-3 text-3xl font-bold font-mono-code">
              {analytics.attemptedProblems - analytics.completedProblems}
            </div>
            <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
              Tried, Logic Done, or Code Done with error
            </p>
          </div>

          <div
            className="rounded-2xl border p-5 flex flex-col justify-between"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                Personal Notes
              </span>
              <FileText className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
            </div>
            <div className="mt-3 text-3xl font-bold font-mono-code">
              {analytics.notesCount}
            </div>
            <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
              Problems with saved notes synced across devices
            </p>
          </div>
        </div>
      </div>

      {/* Real Daily Activity Heatmap & Consistency Tracker */}
      <ActivityHeatmapCard progressMap={progressMap} />

      {/* Exact 5-Status Breakdown */}
      <section
        className="rounded-2xl border p-6 space-y-4"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <div className="flex items-center gap-2">
          <Layers className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
          <h2 className="text-sm font-semibold">Status Distribution</h2>
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
          {PROBLEM_STATUSES.map((status) => {
            const count = analytics.statusCounts[status];
            const ratio =
              analytics.totalProblems > 0 ? ((count / analytics.totalProblems) * 100).toFixed(1) : '0.0';
            const style = getStatusChipStyle(status);
            return (
              <div
                key={status}
                className="rounded-xl border p-3.5 space-y-2"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-subtle)',
                }}
              >
                <span
                  className="inline-block rounded-md px-2 py-0.5 text-[11px] font-semibold"
                  style={style}
                >
                  {status}
                </span>
                <div className="flex items-baseline justify-between">
                  <span className="text-2xl font-bold font-mono-code">{count}</span>
                  <span className="text-xs font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                    {ratio}%
                  </span>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      {/* Phase & Difficulty/Platform Breakdowns */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="lg:col-span-7">
          <BucketListCard title="Phase Progress" buckets={analytics.phaseProgress} />
        </div>
        <div className="lg:col-span-5 space-y-6">
          <BucketListCard title="Difficulty Breakdown" buckets={analytics.difficultyProgress} />
          <BucketListCard title="Platform Breakdown" buckets={analytics.platformProgress} />
        </div>
      </div>

      {/* Topic Breakdown */}
      <BucketListCard title="Topic Breakdown" buckets={analytics.topicProgress} twoColumn />
    </div>
  );
}

function BucketListCard({
  title,
  buckets,
  twoColumn = false,
}: {
  title: string;
  buckets: BucketProgress[];
  twoColumn?: boolean;
}) {
  return (
    <section
      className="rounded-2xl border p-6 space-y-4"
      style={{
        backgroundColor: 'var(--bg-surface)',
        borderColor: 'var(--border-subtle)',
      }}
    >
      <h2 className="text-sm font-semibold">{title}</h2>
      <div className={twoColumn ? 'grid grid-cols-1 gap-4 md:grid-cols-2' : 'space-y-3.5'}>
        {buckets.map((bucket) => (
          <div key={bucket.label} className="space-y-1.5">
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="font-medium truncate">{bucket.label}</span>
              <span className="shrink-0 font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                {bucket.done}/{bucket.total} ({bucket.completionPercent.toFixed(0)}%)
              </span>
            </div>
            <div
              className="h-2 w-full overflow-hidden rounded-full"
              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
            >
              <div
                className="h-full rounded-full transition-all duration-300"
                style={{
                  width: `${Math.min(100, Math.max(0, bucket.completionPercent))}%`,
                  backgroundColor:
                    bucket.completionPercent >= 100
                      ? 'var(--status-done-fg)'
                      : 'var(--accent-primary)',
                }}
              />
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}

export function getStatusChipStyle(status: ProblemStatus): {
  backgroundColor: string;
  color: string;
} {
  switch (status) {
    case 'Done':
      return {
        backgroundColor: 'var(--status-done-bg)',
        color: 'var(--status-done-fg)',
      };
    case 'Code Done (but has error)':
      return {
        backgroundColor: 'var(--status-error-bg)',
        color: 'var(--status-error-fg)',
      };
    case "Tried (couldn't think of logic)":
    case "Logic Done (couldn't code)":
      return {
        backgroundColor: 'var(--status-tried-bg)',
        color: 'var(--status-tried-fg)',
      };
    default:
      return {
        backgroundColor: 'var(--bg-surface)',
        color: 'var(--text-secondary)',
      };
  }
}
