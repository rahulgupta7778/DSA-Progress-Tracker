import { useEffect } from 'react';
import { Award, CheckCircle2, Sparkles, X } from 'lucide-react';
import type { CompletionMilestone } from '../domain/focusProblem';

interface CelebrationToastProps {
  milestone: CompletionMilestone | null;
  onDismiss: () => void;
}

export function CelebrationToast({ milestone, onDismiss }: CelebrationToastProps) {
  useEffect(() => {
    if (!milestone) return;
    const duration = milestone.kind === 'problem' ? 2800 : 4800;
    const timer = window.setTimeout(onDismiss, duration);
    return () => window.clearTimeout(timer);
  }, [milestone, onDismiss]);

  if (!milestone) return null;

  const isMajor = milestone.kind !== 'problem';

  return (
    <div
      className="fixed bottom-5 right-5 z-50 max-w-sm animate-dsa-toast"
      role="status"
      aria-live="polite"
      data-testid="celebration-toast"
    >
      <div
        className="flex items-start gap-3 rounded-2xl border px-4 py-3.5 shadow-lg"
        style={{
          backgroundColor: isMajor ? 'var(--accent-container)' : 'var(--bg-surface)',
          borderColor: isMajor ? 'var(--accent-primary)' : 'var(--status-done-fg)',
          color: isMajor ? 'var(--accent-on-container)' : 'var(--text-primary)',
        }}
      >
        <div
          className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-xl animate-dsa-pop"
          style={{
            backgroundColor: isMajor ? 'var(--accent-primary)' : 'var(--status-done-bg)',
            color: isMajor ? '#ffffff' : 'var(--status-done-fg)',
          }}
        >
          {milestone.kind === 'roadmap' || milestone.kind === 'phase' ? (
            <Award className="h-4 w-4" />
          ) : milestone.kind === 'topic' ? (
            <Sparkles className="h-4 w-4" />
          ) : (
            <CheckCircle2 className="h-4 w-4" />
          )}
        </div>

        <div className="min-w-0 flex-1">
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
