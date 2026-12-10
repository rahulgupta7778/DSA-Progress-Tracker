import { useEffect } from 'react';
import { Award, CheckCircle2, Compass, Layers, Sparkles, Trophy, X } from 'lucide-react';
import type { CompletionMilestone } from '../domain/focusProblem';

interface CelebrationToastProps {
  milestone: CompletionMilestone | null;
  onDismiss: () => void;
}

export function CelebrationToast({ milestone, onDismiss }: CelebrationToastProps) {
  useEffect(() => {
    if (!milestone) return;
    const duration = milestone.kind === 'problem' ? 2800 : 5200;
    const timer = window.setTimeout(onDismiss, duration);
    return () => window.clearTimeout(timer);
  }, [milestone, onDismiss]);

  if (!milestone) return null;

  const badgeUnlock = milestone.badgeUnlock;
  const primaryBadge = badgeUnlock?.primaryBadge;
  const isMajor = milestone.kind !== 'problem';

  const badgeCategoryLabel = primaryBadge
    ? primaryBadge.category === 'MILESTONE'
      ? 'Solved Milestone'
      : primaryBadge.category === 'PHASE'
        ? 'Phase Mastery'
        : 'Topic Mastery'
    : null;

  const iconBg = primaryBadge
    ? primaryBadge.tier === 'GOLD'
      ? '#d97706'
      : primaryBadge.tier === 'EMERALD'
        ? 'var(--status-done-fg)'
        : primaryBadge.tier === 'BRONZE'
          ? '#c26d2d'
          : 'var(--accent-primary)'
    : isMajor
      ? 'var(--accent-primary)'
      : 'var(--status-done-bg)';

  return (
    <div
      className="fixed bottom-5 right-5 z-50 max-w-sm animate-dsa-toast"
      role="status"
      aria-live="polite"
      data-testid="celebration-toast"
    >
      <div
        className="flex items-start gap-3 rounded-2xl border px-4 py-3.5 shadow-xl"
        style={{
          backgroundColor: isMajor ? 'var(--accent-container)' : 'var(--bg-surface)',
          borderColor: primaryBadge ? iconBg : isMajor ? 'var(--accent-primary)' : 'var(--status-done-fg)',
          color: isMajor ? 'var(--accent-on-container)' : 'var(--text-primary)',
        }}
      >
        <div
          className="mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-xl animate-dsa-pop"
          style={{
            backgroundColor: iconBg,
            color: isMajor ? '#ffffff' : 'var(--status-done-fg)',
          }}
        >
          {milestone.kind === 'roadmap' ? (
            <Trophy className="h-4 w-4" />
          ) : milestone.kind === 'phase' ? (
            <Layers className="h-4 w-4" />
          ) : milestone.kind === 'topic' ? (
            <Compass className="h-4 w-4" />
          ) : milestone.kind === 'milestone' ? (
            <Award className="h-4 w-4" />
          ) : primaryBadge ? (
            <Sparkles className="h-4 w-4" />
          ) : (
            <CheckCircle2 className="h-4 w-4" />
          )}
        </div>

        <div className="min-w-0 flex-1">
          {badgeCategoryLabel && (
            <div className="mb-1 flex flex-wrap items-center gap-1.5">
              <span
                className="rounded-md px-1.5 py-0.5 text-[10px] font-bold uppercase tracking-wide"
                style={{
                  backgroundColor: iconBg,
                  color: '#ffffff',
                }}
              >
                {badgeCategoryLabel}
              </span>
              {badgeUnlock && badgeUnlock.additionalCount > 0 && (
                <span
                  className="rounded-md px-1.5 py-0.5 text-[10px] font-semibold"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    color: 'var(--text-primary)',
                  }}
                >
                  +{badgeUnlock.additionalCount} more unlocked
                </span>
              )}
            </div>
          )}
          <p className="text-xs font-bold">{milestone.title}</p>
          <p
            className="mt-0.5 text-xs leading-snug line-clamp-2"
            style={{ color: isMajor ? 'var(--accent-on-container)' : 'var(--text-secondary)' }}
          >
            {milestone.subtitle}
          </p>
        </div>

        <button
          type="button"
          onClick={onDismiss}
          className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-md opacity-70 hover:opacity-100 cursor-pointer"
          aria-label="Dismiss notification"
        >
          <X className="h-3.5 w-3.5" />
        </button>
      </div>
    </div>
  );
}
