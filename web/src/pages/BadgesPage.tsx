import { useEffect, useMemo, useState, type MouseEvent } from 'react';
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
import { useTheme } from '../context/ThemeContext';
import type { BadgeCategory, BadgeProgress } from '../domain/badges';
import { BadgeMedalSvg, getTierVisual } from '../components/BadgeMedalSvg';

type CategoryFilter = 'ALL' | BadgeCategory;
type StatusFilter = 'ALL' | 'ACHIEVED' | 'LOCKED';

function getCategoryLabel(category: BadgeCategory): string {
  return category === 'MILESTONE' ? 'Solved Milestone' : 'Phase Mastery';
}

export function BadgesPage() {
  const { badgeSummary } = useApp();
  const { resolvedTheme } = useTheme();
  const isDark = resolvedTheme === 'dark';
  const navigate = useNavigate();

  const [categoryFilter, setCategoryFilter] = useState<CategoryFilter>('ALL');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [selectedBadge, setSelectedBadge] = useState<BadgeProgress | null>(null);
  const [barMounted, setBarMounted] = useState(false);

  useEffect(() => {
    const id = window.requestAnimationFrame(() => setBarMounted(true));
    return () => window.cancelAnimationFrame(id);
  }, []);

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
      {/* Theme-Native Showcase Header */}
      <section
        className="relative overflow-hidden rounded-3xl border p-6 sm:p-7 animate-badge-enter"
        style={
          isDark
            ? {
                background: 'linear-gradient(135deg, #090F1E 0%, #101B33 55%, #0D1629 100%)',
                borderColor: 'rgba(59, 130, 246, 0.28)',
                color: '#F1F5F9',
              }
            : {
                background: 'linear-gradient(135deg, #FFFFFF 0%, #F7FAFF 60%, #EEF4FF 100%)',
                borderColor: 'var(--border-subtle)',
                boxShadow: '0 8px 30px -16px rgba(26, 85, 213, 0.14)',
                color: 'var(--text-primary)',
              }
        }
      >
        <div
          className="pointer-events-none absolute -right-16 -top-16 h-56 w-56 rounded-full blur-3xl"
          style={{
            background: isDark
              ? 'radial-gradient(circle, rgba(59,130,246,0.28), transparent 70%)'
              : 'radial-gradient(circle, rgba(245,158,11,0.14), rgba(26,85,213,0.08) 45%, transparent 72%)',
          }}
        />

        <div className="relative flex flex-col gap-5 lg:flex-row lg:items-center lg:justify-between">
          <div className="space-y-2">
            <div
              className="inline-flex items-center gap-2 rounded-full border px-3 py-1 text-[11px] font-semibold uppercase tracking-wider"
              style={
                isDark
                  ? {
                      borderColor: 'rgba(96, 165, 250, 0.30)',
                      backgroundColor: 'rgba(59, 130, 246, 0.15)',
                      color: '#BFDBFE',
                    }
                  : {
                      borderColor: '#DBEAFE',
                      backgroundColor: '#EFF6FF',
                      color: '#1D4ED8',
                    }
              }
            >
              <Trophy className="h-3.5 w-3.5" style={{ color: isDark ? '#FCD34D' : '#D97706' }} />
              Achievement Vault
            </div>
            <h1
              className="text-2xl sm:text-3xl font-extrabold tracking-tight"
              style={{ color: isDark ? '#FFFFFF' : 'var(--text-primary)' }}
            >
              Roadmap Badges
            </h1>
            <p
              className="max-w-xl text-xs sm:text-sm"
              style={{ color: isDark ? '#CBD5E1' : 'var(--text-secondary)' }}
            >
              Achieved medals shine in full metallic finish. Locked milestones stay dimmed with live progress until earned.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <div
              className="rounded-2xl border px-4 py-3 min-w-[130px]"
              style={
                isDark
                  ? { borderColor: 'rgba(255,255,255,0.10)', backgroundColor: 'rgba(255,255,255,0.05)' }
                  : { borderColor: 'var(--border-subtle)', backgroundColor: '#FFFFFF' }
              }
            >
              <p
                className="text-[10px] font-semibold uppercase tracking-wider"
                style={{ color: isDark ? '#94A3B8' : 'var(--text-secondary)' }}
              >
                Total Earned
              </p>
              <p
                className="mt-0.5 font-mono-code text-xl font-extrabold"
                style={{ color: isDark ? '#FFFFFF' : 'var(--text-primary)' }}
                data-testid="badges-unlocked-counter"
              >
                {badgeSummary.unlockedCount}
                <span
                  className="text-sm font-medium"
                  style={{ color: isDark ? '#94A3B8' : 'var(--text-secondary)' }}
                >
                  {' '}/ {badgeSummary.totalCount}
                </span>
              </p>
            </div>

            <div
              className="rounded-2xl border px-4 py-3"
              style={
                isDark
                  ? { borderColor: 'rgba(255,255,255,0.10)', backgroundColor: 'rgba(255,255,255,0.05)' }
                  : { borderColor: 'var(--border-subtle)', backgroundColor: '#FFFFFF' }
              }
            >
              <p
                className="text-[10px] font-semibold uppercase tracking-wider"
                style={{ color: isDark ? '#94A3B8' : 'var(--text-secondary)' }}
              >
                Milestones
              </p>
              <p
                className="mt-0.5 font-mono-code text-lg font-bold"
                style={{ color: isDark ? '#FCD34D' : '#B45309' }}
              >
                {counts.milestoneUnlocked}/{counts.milestoneTotal}
              </p>
            </div>

            <div
              className="rounded-2xl border px-4 py-3"
              style={
                isDark
                  ? { borderColor: 'rgba(255,255,255,0.10)', backgroundColor: 'rgba(255,255,255,0.05)' }
                  : { borderColor: 'var(--border-subtle)', backgroundColor: '#FFFFFF' }
              }
            >
              <p
                className="text-[10px] font-semibold uppercase tracking-wider"
                style={{ color: isDark ? '#94A3B8' : 'var(--text-secondary)' }}
              >
                Phases
              </p>
              <p
                className="mt-0.5 font-mono-code text-lg font-bold"
                style={{ color: isDark ? '#93C5FD' : '#1D4ED8' }}
              >
                {counts.phaseUnlocked}/{counts.phaseTotal}
              </p>
            </div>
          </div>
        </div>

        {/* Collection Progress + Closest to Unlock */}
        {badgeSummary.totalCount > 0 && (
          <div
            className="relative mt-6 flex flex-col gap-4 border-t pt-5 sm:flex-row sm:items-center sm:justify-between"
            style={{ borderColor: isDark ? 'rgba(255,255,255,0.10)' : 'var(--border-subtle)' }}
          >
            <div className="flex-1 space-y-1.5">
              <div className="flex items-center justify-between text-xs">
                <span style={{ color: isDark ? '#CBD5E1' : 'var(--text-secondary)' }}>
                  Overall Vault Completion
                </span>
                <span
                  className="font-mono-code font-bold"
                  style={{ color: isDark ? '#FFFFFF' : 'var(--text-primary)' }}
                >
                  {badgeSummary.completionPercent}%
                </span>
              </div>
              <div
                className="h-2 w-full overflow-hidden rounded-full"
                style={{
                  backgroundColor: isDark ? 'rgba(255,255,255,0.10)' : 'var(--bg-surface-subtle)',
                }}
              >
                <div
                  className="h-full rounded-full transition-all duration-700 ease-out"
                  style={{
                    width: barMounted ? `${badgeSummary.completionPercent}%` : '0%',
                    background:
                      badgeSummary.unlockedCount === badgeSummary.totalCount
                        ? 'linear-gradient(90deg, #10B981, #F59E0B)'
                        : 'linear-gradient(90deg, #1A55D5, #0EA5E9)',
                  }}
                />
              </div>
            </div>

            {badgeSummary.closestNextBadge && (
              <button
                type="button"
                onClick={() => setSelectedBadge(badgeSummary.closestNextBadge)}
                className="inline-flex items-center gap-2.5 self-start rounded-xl border px-3.5 py-2 text-left transition-all duration-200 hover:-translate-y-0.5 cursor-pointer sm:self-center"
                style={
                  isDark
                    ? {
                        borderColor: 'rgba(96, 165, 250, 0.30)',
                        backgroundColor: 'rgba(59, 130, 246, 0.12)',
                      }
                    : {
                        borderColor: '#C7DCFF',
                        backgroundColor: '#FFFFFF',
                      }
                }
                data-testid="closest-badge-button"
              >
                <Target
                  className="h-4 w-4 shrink-0"
                  style={{ color: isDark ? '#93C5FD' : 'var(--accent-primary)' }}
                />
                <div className="min-w-0">
                  <p
                    className="text-[10px] font-semibold uppercase tracking-wider"
                    style={{ color: isDark ? '#BFDBFE' : 'var(--accent-primary)' }}
                  >
                    Closest to Unlock
                  </p>
                  <p
                    className="text-xs font-bold truncate"
                    style={{ color: isDark ? '#FFFFFF' : 'var(--text-primary)' }}
                  >
                    {badgeSummary.closestNextBadge.title}{' '}
                    <span
                      className="font-mono-code font-normal"
                      style={{ color: isDark ? '#CBD5E1' : 'var(--text-secondary)' }}
                    >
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
            <strong style={{ color: 'var(--text-primary)' }}>Done</strong> to unlock your first medal.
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
                            backgroundColor: 'var(--accent-primary)',
                            color: '#FFFFFF',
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
              {filteredBadges.map((badge, index) => (
                <SquareBadgeTile
                  key={badge.id}
                  badge={badge}
                  index={index}
                  isDark={isDark}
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
          isDark={isDark}
          onClose={() => setSelectedBadge(null)}
          onViewProblems={() => handleOpenPhaseProblems(selectedBadge)}
        />
      )}
    </div>
  );
}

function SquareBadgeTile({
  badge,
  index,
  isDark,
  onClick,
}: {
  badge: BadgeProgress;
  index: number;
  isDark: boolean;
  onClick: () => void;
}) {
  const percent = Math.round(badge.progressRatio * 100);
  const tier = getTierVisual(badge.tier);
  const entranceDelayMs = Math.min(index * 42, 420);
  const shimmerDelayMs = (index % 6) * 580;

  // Interactive 3D perspective tilt + specular cursor spotlight for achieved badges
  const [tilt, setTilt] = useState<{ rx: number; ry: number; px: number; py: number; hovering: boolean }>({
    rx: 0,
    ry: 0,
    px: 50,
    py: 30,
    hovering: false,
  });

  const handleMouseMove = (e: MouseEvent<HTMLButtonElement>) => {
    const rect = e.currentTarget.getBoundingClientRect();
    const nx = (e.clientX - rect.left) / rect.width;
    const ny = (e.clientY - rect.top) / rect.height;
    setTilt({
      rx: (0.5 - ny) * 14,
      ry: (nx - 0.5) * 14,
      px: Math.round(nx * 100),
      py: Math.round(ny * 100),
      hovering: true,
    });
  };

  const handleMouseLeave = () => {
    setTilt({ rx: 0, ry: 0, px: 50, py: 30, hovering: false });
  };

  if (badge.isUnlocked) {
    return (
      <div
        className="animate-badge-enter"
        style={{ animationDelay: `${entranceDelayMs}ms` }}
      >
        <button
          type="button"
          onClick={onClick}
          onMouseMove={handleMouseMove}
          onMouseLeave={handleMouseLeave}
          className="group relative aspect-square w-full flex flex-col items-center justify-between overflow-hidden rounded-2xl border p-4 text-center cursor-pointer active:scale-[0.97]"
          style={
            isDark
              ? {
                  background: 'linear-gradient(160deg, #0B1222 0%, #131E36 55%, #090E1B 100%)',
                  borderColor: tier.rimMid,
                  boxShadow: tilt.hovering
                    ? `0 18px 36px -10px ${tier.glow}, inset 0 1px 0 rgba(255,255,255,0.14)`
                    : `0 10px 28px -10px ${tier.glow}, inset 0 1px 0 rgba(255,255,255,0.08)`,
                  transform: tilt.hovering
                    ? `perspective(680px) rotateX(${tilt.rx.toFixed(2)}deg) rotateY(${tilt.ry.toFixed(2)}deg) translateY(-4px)`
                    : 'perspective(680px) rotateX(0deg) rotateY(0deg) translateY(0px)',
                  transition: tilt.hovering
                    ? 'transform 90ms ease-out, box-shadow 200ms ease'
                    : 'transform 320ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 260ms ease',
                  willChange: 'transform',
                }
              : {
                  background: `linear-gradient(180deg, ${tier.lightCardTop} 0%, #FFFFFF 58%)`,
                  borderColor: tier.lightBorder,
                  boxShadow: tilt.hovering
                    ? `0 18px 34px -12px ${tier.lightShadow}, 0 6px 14px -4px rgba(15, 23, 42, 0.08)`
                    : `0 10px 24px -12px ${tier.lightShadow}, 0 2px 6px -2px rgba(15, 23, 42, 0.06)`,
                  transform: tilt.hovering
                    ? `perspective(680px) rotateX(${tilt.rx.toFixed(2)}deg) rotateY(${tilt.ry.toFixed(2)}deg) translateY(-4px)`
                    : 'perspective(680px) rotateX(0deg) rotateY(0deg) translateY(0px)',
                  transition: tilt.hovering
                    ? 'transform 90ms ease-out, box-shadow 200ms ease'
                    : 'transform 320ms cubic-bezier(0.22, 1, 0.36, 1), box-shadow 260ms ease',
                  willChange: 'transform',
                }
          }
          data-testid={`badge-card-${badge.id}`}
        >
          {/* Dynamic specular hover spotlight */}
          <div
            className="pointer-events-none absolute inset-0 transition-opacity duration-200"
            style={{
              opacity: tilt.hovering ? 1 : 0,
              background: isDark
                ? `radial-gradient(circle 130px at ${tilt.px}% ${tilt.py}%, rgba(255,255,255,0.14), transparent 72%)`
                : `radial-gradient(circle 140px at ${tilt.px}% ${tilt.py}%, ${tier.lightTagBg}, transparent 72%)`,
            }}
          />

          {/* Top subtle metallic sheen */}
          <div
            className="pointer-events-none absolute inset-x-0 top-0 h-20"
            style={{
              opacity: isDark ? 0.45 : 0.65,
              background: isDark
                ? `radial-gradient(ellipse at top, ${tier.glow}, transparent 75%)`
                : `radial-gradient(ellipse at top, ${tier.lightTagBg}, transparent 75%)`,
            }}
          />

          {/* Top status row */}
          <div className="relative flex w-full items-center justify-between">
            <span
              className="rounded-md px-2 py-0.5 text-[9px] font-bold uppercase tracking-wider"
              style={
                isDark
                  ? { backgroundColor: 'rgba(255, 255, 255, 0.08)', color: '#CBD5E1' }
                  : { backgroundColor: tier.lightTagBg, color: tier.lightAccentFg }
              }
            >
              {badge.category === 'PHASE' ? 'Phase' : 'Milestone'}
            </span>
            <span
              className="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold"
              style={
                isDark
                  ? { backgroundColor: 'rgba(16, 185, 129, 0.18)', color: '#34D399' }
                  : { backgroundColor: 'var(--status-done-bg)', color: 'var(--status-done-fg)' }
              }
            >
              <CheckCircle2 className="h-3 w-3" />
              Earned
            </span>
          </div>

          {/* Center LeetCode-style Hexagonal Medal with subtle hover lift */}
          <div className="relative my-auto transition-transform duration-300 ease-out group-hover:scale-108">
            <BadgeMedalSvg
              badge={badge}
              size={96}
              isDark={isDark}
              animateSheen
              shimmerDelayMs={shimmerDelayMs}
            />
          </div>

          {/* Bottom Title & Subtitle */}
          <div className="relative w-full space-y-0.5">
            <h3
              className="text-sm font-bold tracking-tight truncate"
              style={{ color: isDark ? '#FFFFFF' : 'var(--text-primary)' }}
            >
              {badge.title}
            </h3>
            <p
              className="text-[11px] truncate"
              style={{ color: isDark ? '#94A3B8' : 'var(--text-secondary)' }}
            >
              {badge.subtitle}
            </p>
          </div>
        </button>
      </div>
    );
  }

  // LOCKED: Calm, dimmed square tile with staggered entrance only (no shimmer/tilt)
  return (
    <div
      className="animate-badge-enter"
      style={{ animationDelay: `${entranceDelayMs}ms` }}
    >
      <button
        type="button"
        onClick={onClick}
        className="group relative aspect-square w-full flex flex-col items-center justify-between overflow-hidden rounded-2xl border p-4 text-center transition-all duration-200 hover:opacity-85 active:scale-[0.98] cursor-pointer"
        style={{
          backgroundColor: isDark ? 'var(--bg-surface-subtle)' : '#F1F5FB',
          borderColor: isDark ? 'var(--border-subtle)' : '#DDE5F2',
          opacity: isDark ? 0.55 : 0.68,
        }}
        data-testid={`badge-card-${badge.id}`}
      >
        {/* Top muted row */}
        <div className="flex w-full items-center justify-between">
          <span
            className="rounded-md px-2 py-0.5 text-[9px] font-semibold uppercase tracking-wider"
            style={{
              backgroundColor: isDark ? 'var(--bg-surface)' : '#E5ECF7',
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

        {/* Center dimmed frosted medal */}
        <div className="my-auto">
          <BadgeMedalSvg badge={badge} size={90} isDark={isDark} animateSheen={false} />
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
              style={{ backgroundColor: isDark ? 'var(--bg-surface)' : '#DCE5F3' }}
            >
              <div
                className="h-full rounded-full transition-all duration-500"
                style={{
                  width: `${percent}%`,
                  backgroundColor: isDark ? '#94A3B8' : '#64748B',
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
    </div>
  );
}

function BadgeDetailModal({
  badge,
  isDark,
  onClose,
  onViewProblems,
}: {
  badge: BadgeProgress;
  isDark: boolean;
  onClose: () => void;
  onViewProblems: () => void;
}) {
  const percent = Math.round(badge.progressRatio * 100);
  const remaining = Math.max(0, badge.targetCount - badge.currentCount);
  const tier = getTierVisual(badge.tier);
  const isUnlocked = badge.isUnlocked;
  const darkUnlocked = isUnlocked && isDark;

  const [barReady, setBarReady] = useState(false);
  useEffect(() => {
    const id = window.requestAnimationFrame(() => setBarReady(true));
    return () => window.cancelAnimationFrame(id);
  }, [badge.id]);

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={badge.title}
    >
      <div
        className="w-full max-w-md overflow-hidden rounded-3xl border shadow-2xl animate-dsa-toast"
        style={
          darkUnlocked
            ? {
                background: 'linear-gradient(165deg, #0B1222 0%, #131E36 60%, #090E1B 100%)',
                borderColor: tier.rimMid,
                boxShadow: `0 24px 60px -12px ${tier.glow}`,
              }
            : isUnlocked
              ? {
                  background: `linear-gradient(180deg, ${tier.lightCardTop} 0%, #FFFFFF 45%)`,
                  borderColor: tier.lightBorder,
                  boxShadow: `0 24px 54px -16px ${tier.lightShadow}`,
                }
              : {
                  backgroundColor: 'var(--bg-surface)',
                  borderColor: 'var(--border-subtle)',
                }
        }
        onClick={(e) => e.stopPropagation()}
      >
        <div className="relative p-6 space-y-5">
          <button
            type="button"
            onClick={onClose}
            className="absolute right-4 top-4 inline-flex h-8 w-8 items-center justify-center rounded-xl border cursor-pointer"
            style={{
              borderColor: darkUnlocked ? 'rgba(255,255,255,0.14)' : 'var(--border-subtle)',
              color: darkUnlocked ? '#CBD5E1' : 'var(--text-secondary)',
            }}
            aria-label="Close badge details"
          >
            <X className="h-4 w-4" />
          </button>

          <div className="flex flex-col items-center text-center space-y-3 pt-2">
            {/* Achieved: 3D collector flip-in + gentle floating levitation + showcase sparkle burst */}
            <div className={isUnlocked ? 'animate-badge-float' : undefined}>
              <div className={isUnlocked ? 'animate-badge-flip-in' : undefined}>
                <BadgeMedalSvg
                  badge={badge}
                  size={124}
                  isDark={isDark}
                  animateSheen={isUnlocked}
                  showcaseBurst={isUnlocked}
                />
              </div>
            </div>

            <div className="space-y-1">
              <span
                className="inline-block rounded-full px-2.5 py-0.5 text-[10px] font-bold uppercase tracking-wider"
                style={
                  darkUnlocked
                    ? { backgroundColor: 'rgba(255,255,255,0.1)', color: tier.rimMid }
                    : isUnlocked
                      ? { backgroundColor: tier.lightTagBg, color: tier.lightAccentFg }
                      : { backgroundColor: 'var(--bg-surface-subtle)', color: 'var(--text-secondary)' }
                }
              >
                {getCategoryLabel(badge.category)}
              </span>
              <h3
                className="text-xl font-extrabold tracking-tight"
                style={{ color: darkUnlocked ? '#FFFFFF' : 'var(--text-primary)' }}
              >
                {badge.title}
              </h3>
              <p
                className="text-sm"
                style={{ color: darkUnlocked ? '#94A3B8' : 'var(--text-secondary)' }}
              >
                {badge.subtitle}
              </p>
            </div>
          </div>

          <div
            className="rounded-2xl border p-4 space-y-2.5"
            style={
              darkUnlocked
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
                style={{ color: darkUnlocked ? '#E2E8F0' : 'var(--text-primary)' }}
              >
                {isUnlocked ? 'Status: Achieved' : 'Status: Locked'}
              </span>
              <span
                className="font-mono-code font-bold"
                style={{
                  color: darkUnlocked
                    ? tier.rimMid
                    : isUnlocked
                      ? tier.lightAccentFg
                      : 'var(--text-primary)',
                }}
              >
                {percent}%
              </span>
            </div>
            <div
              className="h-2.5 w-full overflow-hidden rounded-full"
              style={{
                backgroundColor: darkUnlocked ? 'rgba(255,255,255,0.1)' : 'var(--bg-surface)',
              }}
            >
              <div
                className="h-full rounded-full transition-all duration-700 ease-out"
                style={{
                  width: barReady ? `${percent}%` : '0%',
                  backgroundColor: isUnlocked ? tier.rimMid : 'var(--accent-primary)',
                }}
              />
            </div>
            <div
              className="flex items-center justify-between text-xs"
              style={{ color: darkUnlocked ? '#94A3B8' : 'var(--text-secondary)' }}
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
                borderColor: darkUnlocked ? 'rgba(255,255,255,0.16)' : 'var(--border-strong)',
                color: darkUnlocked ? '#CBD5E1' : 'var(--text-secondary)',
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
