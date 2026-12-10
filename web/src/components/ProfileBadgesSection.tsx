import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  Award,
  CheckCircle2,
  Compass,
  Layers,
  Lock,
  Sparkles,
  Target,
  Trophy,
  X,
} from 'lucide-react';
import type {
  BadgeCategory,
  BadgeCollectionSummary,
  BadgeProgress,
  BadgeTier,
} from '../domain/badges';

type CategoryFilter = 'ALL' | BadgeCategory;
type StatusFilter = 'ALL' | 'UNLOCKED' | 'IN_PROGRESS';

interface ProfileBadgesSectionProps {
  summary: BadgeCollectionSummary;
}

function getCategoryLabel(category: BadgeCategory): string {
  switch (category) {
    case 'MILESTONE':
      return 'Solved Milestone';
    case 'PHASE':
      return 'Phase Mastery';
    case 'TOPIC':
      return 'Topic Mastery';
  }
}

function getTierPalette(tier: BadgeTier, unlocked: boolean): {
  ring: string;
  emblemBg: string;
  emblemFg: string;
  barFill: string;
  pillBg: string;
  pillFg: string;
} {
  if (!unlocked) {
    return {
      ring: 'var(--border-subtle)',
      emblemBg: 'var(--bg-surface)',
      emblemFg: 'var(--text-secondary)',
      barFill: 'var(--accent-primary)',
      pillBg: 'var(--bg-surface)',
      pillFg: 'var(--text-secondary)',
    };
  }

  switch (tier) {
    case 'GOLD':
      return {
        ring: '#d97706',
        emblemBg: 'rgba(245, 158, 11, 0.16)',
        emblemFg: '#d97706',
        barFill: '#d97706',
        pillBg: 'rgba(245, 158, 11, 0.16)',
        pillFg: '#d97706',
      };
    case 'EMERALD':
      return {
        ring: 'var(--status-done-fg)',
        emblemBg: 'var(--status-done-bg)',
        emblemFg: 'var(--status-done-fg)',
        barFill: 'var(--status-done-fg)',
        pillBg: 'var(--status-done-bg)',
        pillFg: 'var(--status-done-fg)',
      };
    case 'COBALT':
      return {
        ring: 'var(--accent-primary)',
        emblemBg: 'var(--accent-container)',
        emblemFg: 'var(--accent-on-container)',
        barFill: 'var(--accent-primary)',
        pillBg: 'var(--accent-container)',
        pillFg: 'var(--accent-on-container)',
      };
    case 'BRONZE':
      return {
        ring: '#c26d2d',
        emblemBg: 'rgba(194, 109, 45, 0.16)',
        emblemFg: '#c26d2d',
        barFill: '#c26d2d',
        pillBg: 'rgba(194, 109, 45, 0.16)',
        pillFg: '#c26d2d',
      };
  }
}

function BadgeIcon({
  badge,
  className = 'h-5 w-5',
}: {
  badge: BadgeProgress;
  className?: string;
}) {
  if (badge.id === 'milestone:roadmap') {
    return <Trophy className={className} />;
  }
  switch (badge.category) {
    case 'MILESTONE':
      return <Award className={className} />;
    case 'PHASE':
      return <Layers className={className} />;
    case 'TOPIC':
      return <Compass className={className} />;
  }
}

export function ProfileBadgesSection({ summary }: ProfileBadgesSectionProps) {
  const navigate = useNavigate();
  const [categoryFilter, setCategoryFilter] = useState<CategoryFilter>('ALL');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [selectedBadge, setSelectedBadge] = useState<BadgeProgress | null>(null);

  useEffect(() => {
    if (!selectedBadge) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSelectedBadge(null);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [selectedBadge]);

  const counts = useMemo(() => {
    let milestone = 0;
    let phase = 0;
    let topic = 0;
    for (const b of summary.badges) {
      if (b.category === 'MILESTONE') milestone += 1;
      else if (b.category === 'PHASE') phase += 1;
      else topic += 1;
    }
    return { milestone, phase, topic };
  }, [summary.badges]);

  const filteredBadges = useMemo(() => {
    return summary.badges.filter((badge) => {
      if (categoryFilter !== 'ALL' && badge.category !== categoryFilter) return false;
      if (statusFilter === 'UNLOCKED' && !badge.isUnlocked) return false;
      if (statusFilter === 'IN_PROGRESS' && badge.isUnlocked) return false;
      return true;
    });
  }, [summary.badges, categoryFilter, statusFilter]);

  const handleOpenFilteredProblems = (badge: BadgeProgress) => {
    const params = new URLSearchParams();
    if (badge.filterPhase) params.set('phase', badge.filterPhase);
    if (badge.filterTopic) params.set('topic', badge.filterTopic);
    const qs = params.toString();
    setSelectedBadge(null);
    navigate(qs ? `/problems?${qs}` : '/problems');
  };

  return (
    <section
      id="badges"
      className="rounded-2xl border p-6 space-y-5"
      style={{
        backgroundColor: 'var(--bg-surface)',
        borderColor: 'var(--border-subtle)',
      }}
      data-testid="profile-badges-section"
    >
      {/* Header & Trophy Summary */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2.5">
            <span
              className="inline-flex h-8 w-8 items-center justify-center rounded-xl"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-on-container)',
              }}
            >
              <Trophy className="h-4 w-4" />
            </span>
            <h2 className="text-base font-bold tracking-tight">Badges &amp; Milestones</h2>
            <span
              className="rounded-full px-2.5 py-0.5 font-mono-code text-xs font-semibold"
              style={{
                backgroundColor:
                  summary.unlockedCount > 0 ? 'var(--status-done-bg)' : 'var(--bg-surface-subtle)',
                color:
                  summary.unlockedCount > 0 ? 'var(--status-done-fg)' : 'var(--text-secondary)',
              }}
              data-testid="badges-unlocked-counter"
            >
              {summary.unlockedCount} / {summary.totalCount} Unlocked
            </span>
          </div>
          <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
            Earned automatically from your authentic solved problems across milestones, all 9 phases, and all 23 topics.
          </p>
        </div>

        {/* Closest to Unlock quick chip */}
        {summary.closestNextBadge && (
          <button
            type="button"
            onClick={() => setSelectedBadge(summary.closestNextBadge)}
            className="inline-flex items-center gap-2 self-start rounded-xl border px-3 py-2 text-left transition-colors hover:border-[var(--accent-primary)] cursor-pointer sm:self-center"
            style={{
              backgroundColor: 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-subtle)',
            }}
            data-testid="closest-badge-button"
          >
            <Target className="h-4 w-4 shrink-0" style={{ color: 'var(--accent-primary)' }} />
            <div className="min-w-0">
              <p className="text-[10px] font-semibold uppercase tracking-wide" style={{ color: 'var(--text-secondary)' }}>
                Closest to Unlock
              </p>
              <p className="text-xs font-semibold truncate">
                {summary.closestNextBadge.title}{' '}
                <span className="font-mono-code font-normal" style={{ color: 'var(--text-secondary)' }}>
                  ({summary.closestNextBadge.currentCount}/{summary.closestNextBadge.targetCount})
                </span>
              </p>
            </div>
          </button>
        )}
      </div>

      {/* Overall Badge Completion Bar */}
      {summary.totalCount > 0 && (
        <div className="space-y-1.5">
          <div className="flex items-center justify-between text-xs">
            <span style={{ color: 'var(--text-secondary)' }}>Collection Progress</span>
            <span className="font-mono-code font-semibold">{summary.completionPercent}%</span>
          </div>
          <div
            className="h-2 w-full overflow-hidden rounded-full"
            style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
          >
            <div
              className="h-full rounded-full transition-all duration-500"
              style={{
                width: `${summary.completionPercent}%`,
                backgroundColor:
                  summary.unlockedCount === summary.totalCount
                    ? 'var(--status-done-fg)'
                    : 'var(--accent-primary)',
              }}
            />
          </div>
        </div>
      )}

      {/* Zero-progress authentic guidance banner */}
      {summary.totalCount > 0 && summary.unlockedCount === 0 && (
        <div
          className="flex items-center gap-2.5 rounded-xl border px-3.5 py-2.5 text-xs"
          style={{
            backgroundColor: 'var(--bg-surface-subtle)',
            borderColor: 'var(--border-subtle)',
            color: 'var(--text-secondary)',
          }}
        >
          <Sparkles className="h-4 w-4 shrink-0" style={{ color: 'var(--accent-primary)' }} />
          <span>
            No badges unlocked yet. Mark problems as <strong style={{ color: 'var(--text-primary)' }}>Done</strong> to start unlocking your roadmap milestones.
          </span>
        </div>
      )}

      {/* Empty roadmap state */}
      {summary.totalCount === 0 ? (
        <div
          className="rounded-xl border border-dashed p-6 text-center text-xs"
          style={{
            borderColor: 'var(--border-strong)',
            color: 'var(--text-secondary)',
          }}
        >
          Roadmap badges will appear once master roadmap problems are loaded.
        </div>
      ) : (
        <>
          {/* Filter Controls */}
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex flex-wrap items-center gap-1.5" role="tablist" aria-label="Badge categories">
              {(
                [
                  { id: 'ALL', label: `All (${summary.totalCount})` },
                  { id: 'MILESTONE', label: `Milestones (${counts.milestone})` },
                  { id: 'PHASE', label: `Phases (${counts.phase})` },
                  { id: 'TOPIC', label: `Topics (${counts.topic})` },
                ] as const
              ).map((tab) => {
                const active = categoryFilter === tab.id;
                return (
                  <button
                    key={tab.id}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    onClick={() => setCategoryFilter(tab.id)}
                    className="rounded-xl px-3 py-1.5 text-xs font-semibold transition-colors cursor-pointer"
                    style={
                      active
                        ? {
                            backgroundColor: 'var(--accent-primary)',
                            color: '#ffffff',
                          }
                        : {
                            backgroundColor: 'var(--bg-surface-subtle)',
                            color: 'var(--text-secondary)',
                          }
                    }
                    data-testid={`badge-category-${tab.id.toLowerCase()}`}
                  >
                    {tab.label}
                  </button>
                );
              })}
            </div>

            <div
              className="inline-flex self-start rounded-xl border p-0.5 text-xs"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-subtle)',
              }}
            >
              {(
                [
                  { id: 'ALL', label: 'All' },
                  { id: 'UNLOCKED', label: 'Unlocked' },
                  { id: 'IN_PROGRESS', label: 'In Progress' },
                ] as const
              ).map((opt) => {
                const active = statusFilter === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => setStatusFilter(opt.id)}
                    className="rounded-lg px-2.5 py-1 font-medium transition-colors cursor-pointer"
                    style={
                      active
                        ? {
                            backgroundColor: 'var(--bg-surface)',
                            color: 'var(--text-primary)',
                            boxShadow: '0 1px 2px rgba(0, 0, 0, 0.08)',
                          }
                        : {
                            color: 'var(--text-secondary)',
                          }
                    }
                    data-testid={`badge-status-${opt.id.toLowerCase()}`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>
          </div>

          {/* Badge Grid */}
          {filteredBadges.length === 0 ? (
            <div
              className="rounded-xl border border-dashed p-6 text-center text-xs"
              style={{
                borderColor: 'var(--border-strong)',
                color: 'var(--text-secondary)',
              }}
            >
              {statusFilter === 'UNLOCKED'
                ? 'No badges unlocked in this category yet.'
                : 'Every badge in this category is already unlocked!'}
            </div>
          ) : (
            <div
              className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3"
              data-testid="badges-grid"
            >
              {filteredBadges.map((badge) => {
                const palette = getTierPalette(badge.tier, badge.isUnlocked);
                const percent = Math.round(badge.progressRatio * 100);
                const remaining = Math.max(0, badge.targetCount - badge.currentCount);

                return (
                  <button
                    key={badge.id}
                    type="button"
                    onClick={() => setSelectedBadge(badge)}
                    className="group flex flex-col justify-between gap-3 rounded-2xl border p-4 text-left transition-all hover:border-[var(--accent-primary)] cursor-pointer"
                    style={{
                      backgroundColor: badge.isUnlocked
                        ? 'var(--bg-surface)'
                        : 'var(--bg-surface-subtle)',
                      borderColor: palette.ring,
                    }}
                    data-testid={`badge-card-${badge.id}`}
                  >
                    <div className="flex items-start gap-3">
                      <div
                        className="relative flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border"
                        style={{
                          backgroundColor: palette.emblemBg,
                          borderColor: palette.ring,
                          color: palette.emblemFg,
                          opacity: badge.isUnlocked ? 1 : 0.72,
                        }}
                      >
                        <BadgeIcon badge={badge} className="h-5 w-5" />
                        {badge.isUnlocked ? (
                          <span
                            className="absolute -bottom-1 -right-1 flex h-4 w-4 items-center justify-center rounded-full"
                            style={{
                              backgroundColor: 'var(--status-done-fg)',
                              color: '#ffffff',
                            }}
                          >
                            <CheckCircle2 className="h-3 w-3" />
                          </span>
                        ) : (
                          <span
                            className="absolute -bottom-1 -right-1 flex h-4 w-4 items-center justify-center rounded-full border"
                            style={{
                              backgroundColor: 'var(--bg-surface)',
                              borderColor: 'var(--border-subtle)',
                              color: 'var(--text-secondary)',
                            }}
                          >
                            <Lock className="h-2.5 w-2.5" />
                          </span>
                        )}
                      </div>

                      <div className="min-w-0 flex-1">
                        <div className="flex items-center justify-between gap-2">
                          <span
                            className="rounded-md px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide"
                            style={{
                              backgroundColor: palette.pillBg,
                              color: palette.pillFg,
                            }}
                          >
                            {getCategoryLabel(badge.category)}
                          </span>
                          <span
                            className="font-mono-code text-[11px] font-semibold"
                            style={{
                              color: badge.isUnlocked
                                ? palette.emblemFg
                                : 'var(--text-secondary)',
                            }}
                          >
                            {percent}%
                          </span>
                        </div>

                        <h3 className="mt-1.5 text-sm font-bold leading-snug truncate">
                          {badge.title}
                        </h3>
                        <p
                          className="mt-0.5 text-xs leading-snug line-clamp-2"
                          style={{ color: 'var(--text-secondary)' }}
                        >
                          {badge.subtitle}
                        </p>
                      </div>
                    </div>

                    {/* Live Progress Bar */}
                    <div className="space-y-1.5">
                      <div
                        className="h-1.5 w-full overflow-hidden rounded-full"
                        style={{
                          backgroundColor: badge.isUnlocked
                            ? 'var(--bg-surface-subtle)'
                            : 'var(--bg-surface)',
                        }}
                      >
                        <div
                          className="h-full rounded-full transition-all duration-500"
                          style={{
                            width: `${percent}%`,
                            backgroundColor: palette.barFill,
                          }}
                        />
                      </div>
                      <div className="flex items-center justify-between text-[11px]">
                        <span className="font-mono-code font-medium" style={{ color: 'var(--text-secondary)' }}>
                          {badge.currentCount} / {badge.targetCount} solved
                        </span>
                        <span
                          className="font-semibold"
                          style={{
                            color: badge.isUnlocked
                              ? 'var(--status-done-fg)'
                              : 'var(--text-secondary)',
                          }}
                        >
                          {badge.isUnlocked ? 'Unlocked' : `${remaining} left`}
                        </span>
                      </div>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </>
      )}

      {/* Badge Detail Modal */}
      {selectedBadge && (
        <BadgeDetailModal
          badge={selectedBadge}
          onClose={() => setSelectedBadge(null)}
          onViewProblems={() => handleOpenFilteredProblems(selectedBadge)}
        />
      )}
    </section>
  );
}

function BadgeDetailModal({
  badge,
  onClose,
  onViewProblems,
}: {
  badge: BadgeProgress;
  onClose: () => void;
  onViewProblems: () => void;
}) {
  const palette = getTierPalette(badge.tier, badge.isUnlocked);
  const percent = Math.round(badge.progressRatio * 100);
  const remaining = Math.max(0, badge.targetCount - badge.currentCount);
  const canFilterProblems = Boolean(badge.filterPhase || badge.filterTopic);

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[1px]"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={badge.title}
    >
      <div
        className="w-full max-w-md rounded-2xl border p-6 shadow-2xl space-y-5"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: palette.ring,
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-3.5">
            <div
              className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl border"
              style={{
                backgroundColor: palette.emblemBg,
                borderColor: palette.ring,
                color: palette.emblemFg,
              }}
            >
              <BadgeIcon badge={badge} className="h-7 w-7" />
            </div>
            <div>
              <span
                className="inline-block rounded-md px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide"
                style={{
                  backgroundColor: palette.pillBg,
                  color: palette.pillFg,
                }}
              >
                {getCategoryLabel(badge.category)}
              </span>
              <h3 className="mt-1 text-lg font-bold leading-snug">{badge.title}</h3>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="inline-flex h-8 w-8 items-center justify-center rounded-lg border cursor-pointer"
            style={{
              borderColor: 'var(--border-subtle)',
              color: 'var(--text-secondary)',
            }}
            aria-label="Close badge details"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <p className="text-sm leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
          {badge.subtitle}
        </p>

        <div
          className="rounded-xl border p-4 space-y-2.5"
          style={{
            backgroundColor: 'var(--bg-surface-subtle)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex items-center justify-between text-xs">
            <span className="font-semibold">
              {badge.isUnlocked ? 'Status: Unlocked' : 'Status: In Progress'}
            </span>
            <span className="font-mono-code font-bold">{percent}%</span>
          </div>
          <div
            className="h-2.5 w-full overflow-hidden rounded-full"
            style={{ backgroundColor: 'var(--bg-surface)' }}
          >
            <div
              className="h-full rounded-full transition-all duration-500"
              style={{
                width: `${percent}%`,
                backgroundColor: palette.barFill,
              }}
            />
          </div>
          <div className="flex items-center justify-between text-xs" style={{ color: 'var(--text-secondary)' }}>
            <span className="font-mono-code">
              {badge.currentCount} / {badge.targetCount} solved
            </span>
            <span>
              {badge.isUnlocked
                ? 'All criteria completed'
                : `${remaining} more ${remaining === 1 ? 'problem' : 'problems'} to unlock`}
            </span>
          </div>
        </div>

        <div className="flex items-center justify-end gap-2.5">
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl border px-4 py-2 text-xs font-semibold cursor-pointer"
            style={{
              borderColor: 'var(--border-strong)',
              color: 'var(--text-secondary)',
            }}
          >
            Close
          </button>
          {canFilterProblems && (
            <button
              type="button"
              onClick={onViewProblems}
              className="inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-white cursor-pointer"
              style={{ backgroundColor: 'var(--accent-primary)' }}
              data-testid="badge-view-problems-button"
            >
              View Problems
              <ArrowRight className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
