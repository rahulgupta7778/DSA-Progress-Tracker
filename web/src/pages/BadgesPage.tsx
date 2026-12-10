import { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  CheckCircle2,
  Lock,
  Sparkles,
  Target,
  Trophy,
  X,
} from 'lucide-react';
import { useApp } from '../context/AppContext';
import type { BadgeCategory, BadgeProgress } from '../domain/badges';
import {
  BadgeMedalSvg,
  getTierBorderHex,
  getTierGlowRgba,
} from '../components/BadgeMedalSvg';

type CategoryFilter = 'ALL' | BadgeCategory;
type StatusFilter = 'ALL' | 'ACHIEVED' | 'LOCKED';

function getCategoryLabel(category: BadgeCategory): string {
  return category === 'MILESTONE' ? 'Solved Milestone' : 'Phase Mastery';
}

export function BadgesPage() {
  const { badgeSummary } = useApp();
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
    let milestoneTotal = 0;
    let milestoneUnlocked = 0;
    let phaseTotal = 0;
    let phaseUnlocked = 0;
    for (const b of badgeSummary.badges) {
      if (b.category === 'MILESTONE') {
        milestoneTotal += 1;
        if (b.isUnlocked) milestoneUnlocked += 1;
      } else {
        phaseTotal += 1;
        if (b.isUnlocked) phaseUnlocked += 1;
      }
    }
    return { milestoneTotal, milestoneUnlocked, phaseTotal, phaseUnlocked };
  }, [badgeSummary.badges]);

  const filteredBadges = useMemo(() => {
    return badgeSummary.badges.filter((badge) => {
      if (categoryFilter !== 'ALL' && badge.category !== categoryFilter) return false;
      if (statusFilter === 'ACHIEVED' && !badge.isUnlocked) return false;
      if (statusFilter === 'LOCKED' && badge.isUnlocked) return false;
      return true;
    });
  }, [badgeSummary.badges, categoryFilter, statusFilter]);

  const handleOpenPhaseProblems = (badge: BadgeProgress) => {
    setSelectedBadge(null);
    if (badge.filterPhase) {
      const params = new URLSearchParams({ phase: badge.filterPhase });
      navigate(`/problems?${params.toString()}`);
    } else {
      navigate('/problems');
    }
  };

  return (
    <div className="space-y-6" data-testid="badges-page">
      {/* Dark Premium Showcase Header */}
      <section
        className="relative overflow-hidden rounded-3xl border p-6 sm:p-7 text-slate-100"
        style={{
          background: 'linear-gradient(135deg, #090F1E 0%, #101B33 55%, #0D1629 100%)',
          borderColor: 'rgba(59, 130, 246, 0.28)',
        }}
      >
        <div
          className="pointer-events-none absolute -right-16 -top-16 h-56 w-56 rounded-full blur-3xl"
          style={{ background: 'radial-gradient(circle, rgba(59,130,246,0.28), transparent 70%)' }}
        />

        <div className="relative flex flex-col gap-5 lg:flex-row lg:items-center lg:justify-between">
          <div className="space-y-2">
            <div className="inline-flex items-center gap-2 rounded-full border border-blue-400/30 bg-blue-500/15 px-3 py-1 text-[11px] font-semibold uppercase tracking-wider text-blue-200">
              <Trophy className="h-3.5 w-3.5 text-amber-300" />
              Achievement Vault
            </div>
            <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight text-white">
              Roadmap Badges
            </h1>
            <p className="max-w-xl text-xs sm:text-sm text-slate-300">
              Achieved medals light up in full dark obsidian finish. Locked milestones stay dimmed with live progress until earned.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <div className="rounded-2xl border border-white/10 bg-white/5 px-4 py-3 min-w-[130px]">
              <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                Total Earned
              </p>
              <p
                className="mt-0.5 font-mono-code text-xl font-extrabold text-white"
                data-testid="badges-unlocked-counter"
              >
                {badgeSummary.unlockedCount}
                <span className="text-sm font-medium text-slate-400">
                  {' '}/ {badgeSummary.totalCount}
                </span>
              </p>
            </div>

            <div className="rounded-2xl border border-white/10 bg-white/5 px-4 py-3">
              <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                Milestones
              </p>
              <p className="mt-0.5 font-mono-code text-lg font-bold text-amber-300">
                {counts.milestoneUnlocked}/{counts.milestoneTotal}
              </p>
            </div>

            <div className="rounded-2xl border border-white/10 bg-white/5 px-4 py-3">
              <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                Phases
              </p>
              <p className="mt-0.5 font-mono-code text-lg font-bold text-blue-300">
                {counts.phaseUnlocked}/{counts.phaseTotal}
              </p>
            </div>
          </div>
        </div>

        {/* Collection Progress + Closest to Unlock */}
        {badgeSummary.totalCount > 0 && (
          <div className="relative mt-6 flex flex-col gap-4 border-t border-white/10 pt-5 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex-1 space-y-1.5">
              <div className="flex items-center justify-between text-xs">
                <span className="text-slate-300">Overall Vault Completion</span>
                <span className="font-mono-code font-bold text-white">
                  {badgeSummary.completionPercent}%
                </span>
              </div>
              <div className="h-2 w-full overflow-hidden rounded-full bg-white/10">
                <div
                  className="h-full rounded-full transition-all duration-500"
                  style={{
                    width: `${badgeSummary.completionPercent}%`,
                    background:
                      badgeSummary.unlockedCount === badgeSummary.totalCount
                        ? 'linear-gradient(90deg, #10B981, #F59E0B)'
                        : 'linear-gradient(90deg, #3B82F6, #06B6D4)',
                  }}
                />
              </div>
            </div>

            {badgeSummary.closestNextBadge && (
              <button
                type="button"
                onClick={() => setSelectedBadge(badgeSummary.closestNextBadge)}
                className="inline-flex items-center gap-2.5 self-start rounded-xl border border-blue-400/30 bg-blue-500/10 px-3.5 py-2 text-left transition-colors hover:bg-blue-500/20 cursor-pointer sm:self-center"
                data-testid="closest-badge-button"
              >
                <Target className="h-4 w-4 shrink-0 text-blue-300" />
                <div className="min-w-0">
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-blue-200">
                    Closest to Unlock
                  </p>
                  <p className="text-xs font-bold text-white truncate">
                    {badgeSummary.closestNextBadge.title}{' '}
                    <span className="font-mono-code font-normal text-slate-300">
                      ({badgeSummary.closestNextBadge.currentCount}/{badgeSummary.closestNextBadge.targetCount})
                    </span>
                  </p>
                </div>
              </button>
            )}
          </div>
        )}
      </section>

      {/* Zero-progress authentic guidance */}
      {badgeSummary.totalCount > 0 && badgeSummary.unlockedCount === 0 && (
        <div
          className="flex items-center gap-2.5 rounded-2xl border px-4 py-3 text-xs"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            color: 'var(--text-secondary)',
          }}
        >
          <Sparkles className="h-4 w-4 shrink-0" style={{ color: 'var(--accent-primary)' }} />
          <span>
            No badges achieved yet. Mark problems as{' '}
            <strong style={{ color: 'var(--text-primary)' }}>Done</strong> to unlock your first dark medal.
          </span>
        </div>
      )}

      {/* Filter Toolbar */}
      {badgeSummary.totalCount === 0 ? (
        <div
          className="rounded-2xl border border-dashed p-10 text-center text-sm"
          style={{
            borderColor: 'var(--border-strong)',
            color: 'var(--text-secondary)',
          }}
        >
          Roadmap badges will appear once master roadmap problems are loaded.
        </div>
      ) : (
        <>
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex flex-wrap items-center gap-2" role="tablist" aria-label="Badge categories">
              {(
                [
                  { id: 'ALL', label: `All Badges (${badgeSummary.totalCount})` },
                  { id: 'MILESTONE', label: `Milestones (${counts.milestoneTotal})` },
                  { id: 'PHASE', label: `Phases (${counts.phaseTotal})` },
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
                    className="rounded-xl px-3.5 py-2 text-xs font-semibold transition-colors cursor-pointer"
                    style={
                      active
                        ? {
                            backgroundColor: 'var(--accent-primary)',
                            color: '#ffffff',
                          }
                        : {
                            backgroundColor: 'var(--bg-surface)',
                            color: 'var(--text-secondary)',
                            border: '1px solid var(--border-subtle)',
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
              className="inline-flex self-start rounded-xl border p-1 text-xs"
              style={{
                backgroundColor: 'var(--bg-surface)',
                borderColor: 'var(--border-subtle)',
              }}
            >
              {(
                [
                  { id: 'ALL', label: 'All' },
                  { id: 'ACHIEVED', label: 'Achieved' },
                  { id: 'LOCKED', label: 'Locked' },
                ] as const
              ).map((opt) => {
                const active = statusFilter === opt.id;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => setStatusFilter(opt.id)}
                    className="rounded-lg px-3 py-1 font-semibold transition-colors cursor-pointer"
                    style={
                      active
                        ? {
                            backgroundColor: '#0F172A',
                            color: '#F8FAFC',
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

          {/* Square LeetCode-Style Badge Grid */}
          {filteredBadges.length === 0 ? (
            <div
              className="rounded-2xl border border-dashed p-10 text-center text-sm"
              style={{
                borderColor: 'var(--border-strong)',
                color: 'var(--text-secondary)',
              }}
            >
              {statusFilter === 'ACHIEVED'
                ? 'No badges achieved in this category yet.'
                : 'Every badge in this category is already achieved!'}
            </div>
          ) : (
            <div
              className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-4"
              data-testid="badges-grid"
            >
              {filteredBadges.map((badge) => (
                <SquareBadgeTile
                  key={badge.id}
                  badge={badge}
                  onClick={() => setSelectedBadge(badge)}
                />
              ))}
            </div>
          )}
        </>
      )}

      {selectedBadge && (
        <BadgeDetailModal
          badge={selectedBadge}
          onClose={() => setSelectedBadge(null)}
          onViewProblems={() => handleOpenPhaseProblems(selectedBadge)}
        />
      )}
    </div>
  );
}

function SquareBadgeTile({
  badge,
  onClick,
}: {
  badge: BadgeProgress;
  onClick: () => void;
}) {
  const percent = Math.round(badge.progressRatio * 100);
  const borderHex = getTierBorderHex(badge.tier);
  const glowRgba = getTierGlowRgba(badge.tier);

  if (badge.isUnlocked) {
    // ACHIEVED: Bold DARK obsidian metallic square tile
    return (
      <button
        type="button"
        onClick={onClick}
        className="group relative aspect-square flex flex-col items-center justify-between overflow-hidden rounded-2xl border p-4 text-center transition-all duration-200 hover:-translate-y-1 cursor-pointer"
        style={{
          background: 'linear-gradient(160deg, #0B1222 0%, #131E36 55%, #090E1B 100%)',
          borderColor: borderHex,
          boxShadow: `0 10px 28px -10px ${glowRgba}, inset 0 1px 0 rgba(255,255,255,0.08)`,
        }}
        data-testid={`badge-card-${badge.id}`}
      >
        {/* Top subtle metallic sheen */}
        <div
          className="pointer-events-none absolute inset-x-0 top-0 h-20 opacity-45"
          style={{
            background: `radial-gradient(ellipse at top, ${glowRgba}, transparent 75%)`,
          }}
        />

        {/* Top status row */}
        <div className="relative flex w-full items-center justify-between">
          <span
            className="rounded-md px-2 py-0.5 text-[9px] font-bold uppercase tracking-wider"
            style={{
              backgroundColor: 'rgba(255, 255, 255, 0.08)',
              color: '#CBD5E1',
            }}
          >
            {badge.category === 'PHASE' ? 'Phase' : 'Milestone'}
          </span>
          <span
            className="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold"
            style={{
              backgroundColor: 'rgba(16, 185, 129, 0.18)',
              color: '#34D399',
            }}
          >
            <CheckCircle2 className="h-3 w-3" />
            Earned
          </span>
        </div>

        {/* Center LeetCode-style Hexagonal Medal */}
        <div className="relative my-auto transition-transform duration-200 group-hover:scale-105">
          <BadgeMedalSvg badge={badge} size={96} />
        </div>

        {/* Bottom Title & Ratio */}
        <div className="relative w-full space-y-0.5">
          <h3 className="text-sm font-bold tracking-tight text-white truncate">
            {badge.title}
          </h3>
          <p className="text-[11px] text-slate-400 truncate">{badge.subtitle}</p>
        </div>
      </button>
    );
  }

  // LOCKED: Clearly DIM square tile with muted progress bar
  return (
    <button
      type="button"
      onClick={onClick}
      className="group relative aspect-square flex flex-col items-center justify-between overflow-hidden rounded-2xl border p-4 text-center opacity-55 transition-all duration-200 hover:opacity-80 cursor-pointer"
      style={{
        backgroundColor: 'var(--bg-surface-subtle)',
        borderColor: 'var(--border-subtle)',
      }}
      data-testid={`badge-card-${badge.id}`}
    >
      {/* Top muted row */}
      <div className="flex w-full items-center justify-between">
        <span
          className="rounded-md px-2 py-0.5 text-[9px] font-semibold uppercase tracking-wider"
          style={{
            backgroundColor: 'var(--bg-surface)',
            color: 'var(--text-secondary)',
          }}
        >
          {badge.category === 'PHASE' ? 'Phase' : 'Milestone'}
        </span>
        <span
          className="inline-flex items-center gap-1 text-[10px] font-mono-code font-medium"
          style={{ color: 'var(--text-secondary)' }}
        >
          <Lock className="h-2.5 w-2.5" />
          {percent}%
        </span>
      </div>

      {/* Center dimmed wireframe medal */}
      <div className="my-auto grayscale">
        <BadgeMedalSvg badge={badge} size={90} />
      </div>

      {/* Bottom dimmed title + thin progress bar */}
      <div className="w-full space-y-1.5">
        <h3
          className="text-xs sm:text-sm font-semibold truncate"
          style={{ color: 'var(--text-secondary)' }}
        >
          {badge.title}
        </h3>
        <div className="space-y-1">
          <div
            className="h-1.5 w-full overflow-hidden rounded-full"
            style={{ backgroundColor: 'var(--bg-surface)' }}
          >
            <div
              className="h-full rounded-full transition-all duration-300"
              style={{
                width: `${percent}%`,
                backgroundColor: 'var(--text-secondary)',
              }}
            />
          </div>
          <p
            className="font-mono-code text-[10px]"
            style={{ color: 'var(--text-secondary)' }}
          >
            {badge.currentCount} / {badge.targetCount} solved
          </p>
        </div>
      </div>
    </button>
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
  const percent = Math.round(badge.progressRatio * 100);
  const remaining = Math.max(0, badge.targetCount - badge.currentCount);
  const borderHex = getTierBorderHex(badge.tier);
  const glowRgba = getTierGlowRgba(badge.tier);
  const isUnlocked = badge.isUnlocked;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={badge.title}
    >
      <div
        className="w-full max-w-md overflow-hidden rounded-3xl border shadow-2xl"
        style={{
          background: isUnlocked
            ? 'linear-gradient(165deg, #0B1222 0%, #131E36 60%, #090E1B 100%)'
            : 'var(--bg-surface)',
          borderColor: isUnlocked ? borderHex : 'var(--border-subtle)',
          boxShadow: isUnlocked ? `0 24px 60px -12px ${glowRgba}` : undefined,
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="relative p-6 space-y-5">
          <button
            type="button"
            onClick={onClose}
            className="absolute right-4 top-4 inline-flex h-8 w-8 items-center justify-center rounded-xl border cursor-pointer"
            style={{
              borderColor: isUnlocked ? 'rgba(255,255,255,0.14)' : 'var(--border-subtle)',
              color: isUnlocked ? '#CBD5E1' : 'var(--text-secondary)',
            }}
            aria-label="Close badge details"
          >
            <X className="h-4 w-4" />
          </button>

          <div className="flex flex-col items-center text-center space-y-3 pt-2">
            <div className={isUnlocked ? '' : 'opacity-65 grayscale'}>
              <BadgeMedalSvg badge={badge} size={124} />
            </div>

            <div className="space-y-1">
              <span
                className="inline-block rounded-full px-2.5 py-0.5 text-[10px] font-bold uppercase tracking-wider"
                style={
                  isUnlocked
                    ? { backgroundColor: 'rgba(255,255,255,0.1)', color: borderHex }
                    : { backgroundColor: 'var(--bg-surface-subtle)', color: 'var(--text-secondary)' }
                }
              >
                {getCategoryLabel(badge.category)}
              </span>
              <h3
                className="text-xl font-extrabold tracking-tight"
                style={{ color: isUnlocked ? '#FFFFFF' : 'var(--text-primary)' }}
              >
                {badge.title}
              </h3>
              <p
                className="text-sm"
                style={{ color: isUnlocked ? '#94A3B8' : 'var(--text-secondary)' }}
              >
                {badge.subtitle}
              </p>
            </div>
          </div>

          <div
            className="rounded-2xl border p-4 space-y-2.5"
            style={
              isUnlocked
                ? {
                    backgroundColor: 'rgba(255, 255, 255, 0.05)',
                    borderColor: 'rgba(255, 255, 255, 0.1)',
                  }
                : {
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-subtle)',
                  }
            }
          >
            <div className="flex items-center justify-between text-xs">
              <span
                className="font-semibold"
                style={{ color: isUnlocked ? '#E2E8F0' : 'var(--text-primary)' }}
              >
                {isUnlocked ? 'Status: Achieved' : 'Status: Locked'}
              </span>
              <span
                className="font-mono-code font-bold"
                style={{ color: isUnlocked ? borderHex : 'var(--text-primary)' }}
              >
                {percent}%
              </span>
            </div>
            <div
              className="h-2.5 w-full overflow-hidden rounded-full"
              style={{ backgroundColor: isUnlocked ? 'rgba(255,255,255,0.1)' : 'var(--bg-surface)' }}
            >
              <div
                className="h-full rounded-full transition-all duration-500"
                style={{
                  width: `${percent}%`,
                  backgroundColor: isUnlocked ? borderHex : 'var(--accent-primary)',
                }}
              />
            </div>
            <div
              className="flex items-center justify-between text-xs"
              style={{ color: isUnlocked ? '#94A3B8' : 'var(--text-secondary)' }}
            >
              <span className="font-mono-code">
                {badge.currentCount} / {badge.targetCount} solved
              </span>
              <span>
                {isUnlocked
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
                borderColor: isUnlocked ? 'rgba(255,255,255,0.16)' : 'var(--border-strong)',
                color: isUnlocked ? '#CBD5E1' : 'var(--text-secondary)',
              }}
            >
              Close
            </button>
            {badge.filterPhase && (
              <button
                type="button"
                onClick={onViewProblems}
                className="inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold text-white cursor-pointer"
                style={{ backgroundColor: 'var(--accent-primary)' }}
                data-testid="badge-view-problems-button"
              >
                View Phase Problems
                <ArrowRight className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
