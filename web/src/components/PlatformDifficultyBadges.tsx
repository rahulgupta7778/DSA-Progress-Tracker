import type React from 'react';

function getPlatformColors(platform: string): { backgroundColor: string; color: string } {
  const normalized = platform.trim().toLowerCase();
  if (normalized.includes('leetcode')) {
    return { backgroundColor: 'var(--plat-lc-bg)', color: 'var(--plat-lc-fg)' };
  }
  if (normalized.includes('geeksforgeeks') || normalized === 'gfg') {
    return { backgroundColor: 'var(--plat-gfg-bg)', color: 'var(--plat-gfg-fg)' };
  }
  if (normalized.includes('codeforces')) {
    return { backgroundColor: 'var(--plat-cf-bg)', color: 'var(--plat-cf-fg)' };
  }
  if (normalized.includes('cses') || normalized.includes('interviewbit')) {
    return { backgroundColor: 'var(--plat-cses-bg)', color: 'var(--plat-cses-fg)' };
  }
  if (normalized.includes('hackerrank') || normalized.includes('hackerearth')) {
    return { backgroundColor: 'var(--plat-hr-bg)', color: 'var(--plat-hr-fg)' };
  }
  if (normalized.includes('naukri') || normalized.includes('coding ninjas') || normalized.includes('code360')) {
    return { backgroundColor: 'var(--plat-naukri-bg)', color: 'var(--plat-naukri-fg)' };
  }
  return { backgroundColor: 'var(--plat-other-bg)', color: 'var(--plat-other-fg)' };
}

function getDifficultyColors(difficulty: string): {
  backgroundColor: string;
  color: string;
  dotColor: string;
} {
  const trimmed = difficulty.trim();
  switch (trimmed) {
    case '1':
      return {
        backgroundColor: 'var(--diff-1-bg)',
        color: 'var(--diff-1-fg)',
        dotColor: 'var(--diff-1-dot)',
      };
    case '2':
      return {
        backgroundColor: 'var(--diff-2-bg)',
        color: 'var(--diff-2-fg)',
        dotColor: 'var(--diff-2-dot)',
      };
    case '3':
      return {
        backgroundColor: 'var(--diff-3-bg)',
        color: 'var(--diff-3-fg)',
        dotColor: 'var(--diff-3-dot)',
      };
    case '4':
      return {
        backgroundColor: 'var(--diff-4-bg)',
        color: 'var(--diff-4-fg)',
        dotColor: 'var(--diff-4-dot)',
      };
    case '5':
      return {
        backgroundColor: 'var(--diff-5-bg)',
        color: 'var(--diff-5-fg)',
        dotColor: 'var(--diff-5-dot)',
      };
    default:
      return {
        backgroundColor: 'var(--bg-surface-subtle)',
        color: 'var(--text-secondary)',
        dotColor: 'var(--text-secondary)',
      };
  }
}

export function PlatformBadge({
  platform,
  className = '',
}: {
  platform: string;
  className?: string;
}) {
  const label = platform.trim() || 'Unknown';
  const style: React.CSSProperties = getPlatformColors(label);
  return (
    <span
      className={`inline-flex items-center rounded-md px-2 py-0.5 text-[11px] font-semibold tracking-tight whitespace-nowrap ${className}`.trim()}
      style={style}
    >
      {label}
    </span>
  );
}

export function DifficultyBadge({
  difficulty,
  compact = false,
  className = '',
}: {
  difficulty: string;
  compact?: boolean;
  className?: string;
}) {
  const trimmed = difficulty.trim();
  const colors = getDifficultyColors(trimmed);
  const label = trimmed ? (compact ? `L${trimmed}` : `Difficulty ${trimmed}`) : '—';

  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-md px-2 py-0.5 text-[11px] font-mono-code font-semibold whitespace-nowrap ${className}`.trim()}
      style={{
        backgroundColor: colors.backgroundColor,
        color: colors.color,
      }}
      title={trimmed ? `Difficulty ${trimmed}` : 'Difficulty unavailable'}
    >
      <span
        className="h-1.5 w-1.5 rounded-full shrink-0"
        style={{ backgroundColor: colors.dotColor }}
        aria-hidden="true"
      />
      {label}
    </span>
  );
}
