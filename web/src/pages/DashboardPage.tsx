import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight,
  Award,
  BookmarkCheck,
  Check,
  CheckCircle2,
  ExternalLink,
  FileText,
  Flame,
  Layers,
  Loader2,
  Sparkles,
  Target,
} from 'lucide-react';
import { ActivityHeatmapCard } from '../components/ActivityHeatmapCard';
import { CelebrationToast } from '../components/CelebrationToast';
import { AnimatedNumber, AnimatedProgressBar } from '../components/MotionPrimitives';
import { DifficultyBadge, PlatformBadge } from '../components/PlatformDifficultyBadges';
import { useApp } from '../context/AppContext';
import { computeActivityConsistency } from '../domain/activityHeatmap';
import type { BucketProgress } from '../domain/analytics';
import {
  detectCompletionMilestone,
  pickUpNextProblem,
  type CompletionMilestone,
} from '../domain/focusProblem';
import { PROBLEM_STATUSES, type ProblemStatus } from '../domain/models';
import { sanitizeExternalUrl } from '../domain/validators';

export function DashboardPage() {
  const {
    profile,
    masterProblems,
    analytics,
    progressMap,
    masterProblemsLoading,
    masterProblemsError,
    reloadMasterProblems,
    updateProblemStatus,
  } = useApp();

  const [markingUpNext, setMarkingUpNext] = useState(false);
  const [celebration, setCelebration] = useState<CompletionMilestone | null>(null);

  const activitySummary = useMemo(
    () => computeActivityConsistency(progressMap, { weeksToShow: 20 }),
    [progressMap],
  );

  const upNext = useMemo(
    () => pickUpNextProblem(masterProblems, progressMap),
    [masterProblems, progressMap],
  );

  if (masterProblemsLoading && analytics.totalProblems === 0) {
    return (
      <div className="flex flex-col items-center justify-center py-20 gap-3">
        <Loader2 className="h-7 w-7 animate-spin" style={{ color: 'var(--accent-primary)' }} />
        <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
          Loading 502-problem DSA roadmap...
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

  const clampedPct = Math.min(100, Math.max(0, analytics.completionPercent));
  const pctLabel = clampedPct.toFixed(1);
  const upNextSafeUrl = upNext ? sanitizeExternalUrl(upNext.problem.problemUrl) : null;

  const handleMarkUpNextDone = async () => {
    if (!upNext || markingUpNext) return;
    setMarkingUpNext(true);
    try {
      const milestone = detectCompletionMilestone(
        upNext.problem,
        masterProblems,
        progressMap,
        'Done',
      );
      await updateProblemStatus(upNext.problem.problemId, 'Done');
      if (milestone) {
        setCelebration(milestone);
      }
    } finally {
      setMarkingUpNext(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Greeting + Quick Actions */}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            Welcome back, @{profile?.username}
          </h1>
          <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
            Track your progress across all {analytics.totalProblems} roadmap problems.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/problems"
            className="dsa-btn-tactile inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-white hover:opacity-95"
            style={{ backgroundColor: 'var(--accent-primary)' }}
          >
            Browse Problems
            <ArrowRight className="h-3.5 w-3.5" />
          </Link>
          <Link
            to="/revisit"
            className="dsa-btn-tactile inline-flex items-center gap-1.5 rounded-xl border px-4 py-2 text-xs font-semibold"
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

      {/* Hero Progress Ring Card + Up Next Smart Focus Card */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Hero Progress Card with Circular Completion Ring */}
        <section
          className="dsa-card-interactive animate-card-enter lg:col-span-7 rounded-2xl border p-6 relative overflow-hidden"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            backgroundImage: 'radial-gradient(circle at top right, var(--hero-glow), transparent 62%)',
            animationDelay: '30ms',
          }}
          data-testid="hero-progress-card"
        >
          <div className="flex flex-wrap items-center justify-between gap-3 mb-5">
            <div>
              <p
                className="text-[11px] font-semibold uppercase tracking-wider"
                style={{ color: 'var(--accent-primary)' }}
              >
                Overall Progress
              </p>
              <div className="mt-1 flex items-baseline gap-2">
                <span className="text-3xl sm:text-4xl font-bold font-mono-code">
                  <AnimatedNumber value={analytics.completedProblems} />
                </span>
                <span className="text-base font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                  / {analytics.totalProblems} solved
                </span>
              </div>
            </div>

            {/* Live Real Streak Pill */}
            <div
              className="inline-flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-xs font-semibold transition-colors"
              style={
                activitySummary.currentStreakDays > 0
                  ? {
                      backgroundColor: 'var(--accent-container)',
                      borderColor: 'var(--accent-primary)',
                      color: 'var(--accent-on-container)',
                    }
                  : {
                      backgroundColor: 'var(--bg-surface-subtle)',
                      borderColor: 'var(--border-subtle)',
                      color: 'var(--text-secondary)',
                    }
              }
              data-testid="hero-streak-pill"
            >
              <Flame
                className="h-3.5 w-3.5"
                style={{
                  color:
                    activitySummary.currentStreakDays > 0
                      ? 'var(--accent-primary)'
                      : 'var(--text-secondary)',
                }}
              />
              <span className="font-mono-code">
                <AnimatedNumber value={activitySummary.currentStreakDays} suffix="d streak" />
              </span>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row items-center gap-6">
            <HeroCompletionRing percent={clampedPct} pctLabel={pctLabel} />

            <div className="grid w-full flex-1 grid-cols-3 gap-2.5 text-xs">
              <div
                className="dsa-surface-smooth rounded-xl border p-3"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-subtle)',
                }}
              >
                <div style={{ color: 'var(--text-secondary)' }}>Remaining</div>
                <div className="mt-1 text-xl font-bold font-mono-code">
                  <AnimatedNumber value={analytics.remainingProblems} />
                </div>
              </div>
              <div
                className="dsa-surface-smooth rounded-xl border p-3"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-subtle)',
                }}
              >
                <div style={{ color: 'var(--text-secondary)' }}>Attempted</div>
                <div className="mt-1 text-xl font-bold font-mono-code">
                  <AnimatedNumber value={analytics.attemptedProblems} />
                </div>
              </div>
              <div
                className="dsa-surface-smooth rounded-xl border p-3"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-subtle)',
                }}
              >
                <div style={{ color: 'var(--text-secondary)' }}>With Notes</div>
                <div className="mt-1 text-xl font-bold font-mono-code">
                  <AnimatedNumber value={analytics.notesCount} />
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* Up Next Smart Focus Card */}
        <section
          className="dsa-card-interactive animate-card-enter lg:col-span-5 rounded-2xl border p-6 flex flex-col justify-between gap-4 overflow-hidden"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: upNext ? 'var(--border-strong)' : 'var(--border-subtle)',
            animationDelay: '90ms',
          }}
          data-testid="up-next-card"
        >
          {upNext ? (
            <div
              key={upNext.problem.problemId}
              className="animate-upnext-enter flex flex-1 flex-col justify-between gap-4"
            >
              <div className="space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="inline-flex items-center gap-1.5">
                    <Sparkles className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
                    <span
                      className="text-[11px] font-semibold uppercase tracking-wider"
                      style={{ color: 'var(--accent-primary)' }}
                    >
                      Up Next
                    </span>
                  </div>
                  <span
                    className="rounded-full px-2.5 py-0.5 text-[11px] font-semibold"
                    style={
                      upNext.reason === 'revisit'
                        ? {
                            backgroundColor: 'var(--status-tried-bg)',
                            color: 'var(--status-tried-fg)',
                          }
                        : {
                            backgroundColor: 'var(--accent-container)',
                            color: 'var(--accent-on-container)',
                          }
                    }
                  >
                    {upNext.reason === 'revisit' ? 'Flagged for Revisit' : 'Next in Roadmap'}
                  </span>
                </div>

                <div>
                  <p className="text-xs font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                    #{upNext.problem.serialNo} &bull; {upNext.problem.phase}
                  </p>
                  <h2 className="mt-1 text-base font-bold leading-snug line-clamp-2">
                    {upNext.problem.problemName}
                  </h2>
                  <p className="mt-0.5 text-xs truncate" style={{ color: 'var(--text-secondary)' }}>
                    {upNext.problem.topic}
                    {upNext.problem.subtopic ? ` · ${upNext.problem.subtopic}` : ''}
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <PlatformBadge platform={upNext.problem.platform} />
                  <DifficultyBadge difficulty={upNext.problem.difficulty} />
                  {upNext.currentStatus !== 'Not Attempted' && (
                    <span
                      className="inline-flex items-center rounded-md px-2 py-0.5 text-[11px] font-semibold"
                      style={getStatusChipStyle(upNext.currentStatus)}
                    >
                      {upNext.currentStatus}
                    </span>
                  )}
                </div>
              </div>

              <div className="flex flex-wrap items-center gap-2 pt-1">
                {upNextSafeUrl && (
                  <a
                    href={upNextSafeUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="dsa-btn-tactile inline-flex flex-1 items-center justify-center gap-1.5 rounded-xl px-3.5 py-2.5 text-xs font-semibold text-white hover:opacity-95"
                    style={{ backgroundColor: 'var(--accent-primary)' }}
                    data-testid="up-next-open-link"
                  >
                    Open Problem
                    <ExternalLink className="h-3.5 w-3.5" />
                  </a>
                )}

                {upNext.currentStatus !== 'Done' && (
                  <button
                    type="button"
                    disabled={markingUpNext}
                    onClick={() => void handleMarkUpNextDone()}
                    className="dsa-btn-tactile inline-flex items-center justify-center gap-1.5 rounded-xl border px-3.5 py-2.5 text-xs font-semibold cursor-pointer disabled:opacity-50"
                    style={{
                      backgroundColor: 'var(--status-done-bg)',
                      borderColor: 'transparent',
                      color: 'var(--status-done-fg)',
                    }}
                    data-testid="up-next-mark-done-btn"
                  >
                    <Check className={`h-3.5 w-3.5 ${markingUpNext ? 'animate-dsa-pop' : ''}`} />
                    {markingUpNext ? 'Saving...' : 'Mark Done'}
                  </button>
                )}
              </div>
            </div>
          ) : (
            <div className="flex flex-1 flex-col items-center justify-center text-center py-4 space-y-2">
              <div
                className="flex h-11 w-11 items-center justify-center rounded-2xl"
                style={{
                  backgroundColor: 'var(--status-done-bg)',
                  color: 'var(--status-done-fg)',
                }}
              >
                <Award className="h-5 w-5" />
              </div>
              <p className="text-sm font-semibold">
                {analytics.totalProblems > 0
                  ? 'All Roadmap Problems Completed'
                  : 'No Problems Available Yet'}
              </p>
              <p className="text-xs max-w-xs" style={{ color: 'var(--text-secondary)' }}>
                {analytics.totalProblems > 0
                  ? 'Every problem in your roadmap is marked Done with no pending revisits.'
                  : 'Your next focus problem will appear here once the roadmap loads.'}
              </p>
            </div>
          )}
        </section>
      </div>

      {/* 4 Compact Summary KPIs */}
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <div
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-5 flex flex-col justify-between"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '130ms',
          }}
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
              Completed
            </span>
            <CheckCircle2 className="h-4 w-4" style={{ color: 'var(--status-done-fg)' }} />
          </div>
          <div className="mt-3 text-3xl font-bold font-mono-code">
            <AnimatedNumber value={analytics.statusCounts['Done']} />
          </div>
          <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
            Marked Done
          </p>
        </div>

        <div
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-5 flex flex-col justify-between"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '175ms',
          }}
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
              Revisit Queue
            </span>
            <BookmarkCheck className="h-4 w-4" style={{ color: 'var(--status-tried-fg)' }} />
          </div>
          <div className="mt-3 text-3xl font-bold font-mono-code">
            <AnimatedNumber value={analytics.revisitActionableCount} />
          </div>
          <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
            {analytics.revisitCounts['Revisit']} Revisit &bull; {analytics.revisitCounts['Can Revisit']} Can Revisit
          </p>
        </div>

        <div
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-5 flex flex-col justify-between"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '220ms',
          }}
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
              In Progress
            </span>
            <Target className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
          </div>
          <div className="mt-3 text-3xl font-bold font-mono-code">
            <AnimatedNumber value={analytics.attemptedProblems - analytics.completedProblems} />
          </div>
          <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
            Tried, Logic, or Code Done
          </p>
        </div>

        <div
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-5 flex flex-col justify-between"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '265ms',
          }}
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
              Personal Notes
            </span>
            <FileText className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
          </div>
          <div className="mt-3 text-3xl font-bold font-mono-code">
            <AnimatedNumber value={analytics.notesCount} />
          </div>
          <p className="mt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
            Problems with notes
          </p>
        </div>
      </div>

      {/* Real Daily Activity Heatmap & Consistency Tracker */}
      <ActivityHeatmapCard progressMap={progressMap} />

      {/* Exact 5-Status Breakdown */}
      <section
        className="dsa-surface-smooth rounded-2xl border p-6 space-y-4"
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
                className="dsa-card-interactive rounded-xl border p-3.5 space-y-2"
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
                  <span className="text-2xl font-bold font-mono-code">
                    <AnimatedNumber value={count} />
                  </span>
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

      <CelebrationToast milestone={celebration} onDismiss={() => setCelebration(null)} />
    </div>
  );
}

function HeroCompletionRing({ percent, pctLabel }: { percent: number; pctLabel: string }) {
  const size = 112;
  const strokeWidth = 10;
  const radius = (size - strokeWidth) / 2;
  const circumference = 2 * Math.PI * radius;
  const [renderedPercent, setRenderedPercent] = useState(0);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.requestAnimationFrame !== 'function') {
      setRenderedPercent(percent);
      return;
    }
    let raf2 = 0;
    const raf1 = window.requestAnimationFrame(() => {
      raf2 = window.requestAnimationFrame(() => {
        setRenderedPercent(percent);
      });
    });
    return () => {
      window.cancelAnimationFrame(raf1);
      if (raf2) window.cancelAnimationFrame(raf2);
    };
  }, [percent]);

  const dashOffset = circumference * (1 - renderedPercent / 100);

  return (
    <div
      className="relative flex shrink-0 items-center justify-center"
      style={{ width: size, height: size }}
      aria-label={`Overall completion ${pctLabel}%`}
    >
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-90">
        <defs>
          <linearGradient id="cobaltRingGradient" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="var(--accent-primary)" />
            <stop offset="100%" stopColor="var(--accent-secondary)" />
          </linearGradient>
        </defs>
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="var(--bg-surface-subtle)"
          strokeWidth={strokeWidth}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={percent >= 100 ? 'var(--status-done-fg)' : 'url(#cobaltRingGradient)'}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          style={{ transition: 'stroke-dashoffset 720ms cubic-bezier(0.22, 1, 0.36, 1)' }}
        />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center">
        <span className="text-xl font-bold font-mono-code leading-none">
          <AnimatedNumber value={percent} decimals={1} durationMs={650} suffix="%" />
        </span>
        <span className="mt-1 text-[10px] font-medium uppercase tracking-wider" style={{ color: 'var(--text-secondary)' }}>
          Done
        </span>
      </div>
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
      className="dsa-surface-smooth rounded-2xl border p-6 space-y-4"
      style={{
        backgroundColor: 'var(--bg-surface)',
        borderColor: 'var(--border-subtle)',
      }}
    >
      <h2 className="text-sm font-semibold">{title}</h2>
      <div className={twoColumn ? 'grid grid-cols-1 gap-4 md:grid-cols-2' : 'space-y-3.5'}>
        {buckets.map((bucket, idx) => (
          <div key={bucket.label} className="space-y-1.5">
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="font-medium truncate">{bucket.label}</span>
              <span className="shrink-0 font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                {bucket.done}/{bucket.total} ({bucket.completionPercent.toFixed(0)}%)
              </span>
            </div>
            <AnimatedProgressBar
              percent={bucket.completionPercent}
              delayMs={Math.min(idx * 25, 250)}
            />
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
