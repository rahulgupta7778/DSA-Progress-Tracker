import { useEffect, useRef, useState } from 'react';

function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return true;
  }
  try {
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  } catch {
    return false;
  }
}

interface AnimatedNumberProps {
  value: number;
  decimals?: number;
  durationMs?: number;
  className?: string;
  suffix?: string;
}

/**
 * Smooth cubic-ease-out animated numeric counter for KPIs, streaks, and completion percentages.
 * Honors `prefers-reduced-motion` and degrades safely in SSR / jsdom environments.
 */
export function AnimatedNumber({
  value,
  decimals = 0,
  durationMs = 520,
  className,
  suffix = '',
}: AnimatedNumberProps) {
  const safeTarget = Number.isFinite(value) ? value : 0;
  const reduced = prefersReducedMotion();
  const [displayValue, setDisplayValue] = useState<number>(() => (reduced ? safeTarget : 0));
  const currentRef = useRef<number>(reduced ? safeTarget : 0);

  useEffect(() => {
    if (reduced || typeof window === 'undefined' || typeof window.requestAnimationFrame !== 'function') {
      currentRef.current = safeTarget;
      setDisplayValue(safeTarget);
      return;
    }

    const from = currentRef.current;
    const delta = safeTarget - from;
    if (Math.abs(delta) < 0.001) {
      currentRef.current = safeTarget;
      setDisplayValue(safeTarget);
      return;
    }

    let rafId = 0;
    const start = performance.now();

    const step = (now: number) => {
      const elapsed = now - start;
      const progress = Math.min(1, elapsed / durationMs);
      // Cubic ease-out for crisp, restrained deceleration
      const eased = 1 - Math.pow(1 - progress, 3);
      const next = from + delta * eased;
      currentRef.current = next;
      setDisplayValue(next);
      if (progress < 1) {
        rafId = window.requestAnimationFrame(step);
      } else {
        currentRef.current = safeTarget;
        setDisplayValue(safeTarget);
      }
    };

    rafId = window.requestAnimationFrame(step);
    return () => {
      if (rafId) window.cancelAnimationFrame(rafId);
    };
  }, [safeTarget, durationMs, reduced]);

  const formatted =
    decimals > 0
      ? displayValue.toFixed(decimals)
      : String(Math.round(displayValue));

  return (
    <span className={className}>
      {formatted}
      {suffix}
    </span>
  );
}

interface AnimatedProgressBarProps {
  percent: number;
  delayMs?: number;
  heightClass?: string;
  completeColor?: string;
  fillColor?: string;
}

/**
 * Smooth mount-animated horizontal progress bar that sweeps from 0% to target width.
 */
export function AnimatedProgressBar({
  percent,
  delayMs = 0,
  heightClass = 'h-2',
  completeColor = 'var(--status-done-fg)',
  fillColor = 'var(--accent-primary)',
}: AnimatedProgressBarProps) {
  const clamped = Math.min(100, Math.max(0, Number.isFinite(percent) ? percent : 0));
  const reduced = prefersReducedMotion();
  const [mountedWidth, setMountedWidth] = useState<number>(() => (reduced ? clamped : 0));

  useEffect(() => {
    if (reduced || typeof window === 'undefined' || typeof window.requestAnimationFrame !== 'function') {
      setMountedWidth(clamped);
      return;
    }
    let raf2 = 0;
    const raf1 = window.requestAnimationFrame(() => {
      raf2 = window.requestAnimationFrame(() => {
        setMountedWidth(clamped);
      });
    });
    return () => {
      window.cancelAnimationFrame(raf1);
      if (raf2) window.cancelAnimationFrame(raf2);
    };
  }, [clamped, reduced]);

  return (
    <div
      className={`${heightClass} w-full overflow-hidden rounded-full`}
      style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
    >
      <div
        className="h-full rounded-full"
        style={{
          width: `${mountedWidth}%`,
          backgroundColor: clamped >= 100 ? completeColor : fillColor,
          transition: reduced
            ? 'none'
            : `width 650ms cubic-bezier(0.22, 1, 0.36, 1) ${delayMs}ms, background-color 240ms ease`,
        }}
      />
    </div>
  );
}
