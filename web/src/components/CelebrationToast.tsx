import { useEffect } from 'react';
import { CheckCircle2, X } from 'lucide-react';
import type { CompletionMilestone } from '../domain/focusProblem';
import { BadgeMedalSvg, getTierBorderHex, getTierGlowRgba } from './BadgeMedalSvg';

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

  if (primaryBadge && badgeUnlock) {
    const borderHex = getTierBorderHex(primaryBadge.tier);
    const glowRgba = getTierGlowRgba(primaryBadge.tier);
    const categoryLabel =
      primaryBadge.category === 'PHASE' ? 'Phase Mastery' : 'Solved Milestone';

    return (
      <div
        className="fixed bottom-5 right-5 z-50 max-w-sm animate-dsa-toast"
        role="status"
        aria-live="polite"
        data-testid="celebration-toast"
      >
        <div
          className="flex items-center gap-3 rounded-2xl border px-3.5 py-3 text-white shadow-2xl"
          style={{
            background: 'linear-gradient(155deg, #0B1222 0%, #131E36 60%, #090E1B 100%)',
            borderColor: borderHex,
            boxShadow: `0 16px 36px -8px ${glowRgba}`,
          }}
        >
          <div className="shrink-0 animate-dsa-pop">
            <BadgeMedalSvg badge={primaryBadge} size={50} />
          </div>

          <div className="min-w-0 flex-1">
            <div className="mb-0.5 flex flex-wrap items-center gap-1.5">
              <span
                className="rounded-md px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wider"
                style={{
                  backgroundColor: 'rgba(255,255,255,0.1)',
                  color: borderHex,
                }}
              >
                {categoryLabel}
              </span>
              {badgeUnlock.additionalCount > 0 && (
                <span className="rounded-md bg-blue-500/20 px-1.5 py-0.5 text-[9px] font-semibold text-blue-200">
                  +{badgeUnlock.additionalCount} more
                </span>
              )}
            </div>
            <p className="text-xs font-bold text-white truncate">{milestone.title}</p>
            <p className="mt-0.5 text-[11px] leading-snug text-slate-300 line-clamp-2">
              {milestone.subtitle}
            </p>
          </div>

          <button
            type="button"
            onClick={onDismiss}
            className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg text-slate-400 hover:text-white cursor-pointer"
            aria-label="Dismiss notification"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>
    );
  }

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
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--status-done-fg)',
          color: 'var(--text-primary)',
        }}
      >
        <div
          className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-xl animate-dsa-pop"
          style={{
            backgroundColor: 'var(--status-done-bg)',
            color: 'var(--status-done-fg)',
          }}
        >
          <CheckCircle2 className="h-4 w-4" />
        </div>

        <div className="min-w-0 flex-1">
          <p className="text-xs font-bold">{milestone.title}</p>
          <p
            className="mt-0.5 text-xs leading-snug line-clamp-2"
            style={{ color: 'var(--text-secondary)' }}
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
