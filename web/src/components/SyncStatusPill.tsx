import {
  AlertCircle,
  CheckCircle2,
  CloudOff,
  Loader2,
  RefreshCw,
  ShieldAlert,
  Wifi,
} from 'lucide-react';
import type { SyncStatusSnapshot } from '../domain/models';

interface SyncStatusPillProps {
  snapshot: SyncStatusSnapshot;
  onSyncNow: () => void;
  compact?: boolean;
}

export function SyncStatusPill({
  snapshot,
  onSyncNow,
  compact = false,
}: SyncStatusPillProps) {
  const { status, realtimeState, pendingCount, isSyncing, lastSyncedAtMs } = snapshot;

  const isReconnecting = status === 'SYNCED' && realtimeState === 'RECONNECTING';

  let label = 'Synced';
  let bg = 'var(--status-done-bg)';
  let fg = 'var(--status-done-fg)';
  let Icon = CheckCircle2;
  let spinIcon = false;

  if (status === 'SYNCING') {
    label = 'Syncing...';
    bg = 'var(--accent-container)';
    fg = 'var(--accent-on-container)';
    Icon = Loader2;
    spinIcon = true;
  } else if (status === 'AUTH_EXPIRED') {
    label = 'Session expired';
    bg = 'var(--status-error-bg)';
    fg = 'var(--status-error-fg)';
    Icon = ShieldAlert;
  } else if (status === 'OFFLINE') {
    label = pendingCount > 0 ? `Offline (${pendingCount} queued)` : 'Offline';
    bg = 'var(--bg-surface-subtle)';
    fg = 'var(--text-secondary)';
    Icon = CloudOff;
  } else if (status === 'SYNC_FAILED') {
    label = 'Sync failed';
    bg = 'var(--status-error-bg)';
    fg = 'var(--status-error-fg)';
    Icon = AlertCircle;
  } else if (status === 'PENDING_CHANGES') {
    label = pendingCount > 0 ? `${pendingCount} pending` : 'Connecting...';
    bg = 'var(--status-tried-bg)';
    fg = 'var(--status-tried-fg)';
    Icon = RefreshCw;
  } else if (isReconnecting) {
    label = 'Reconnecting...';
    bg = 'var(--status-tried-bg)';
    fg = 'var(--status-tried-fg)';
    Icon = RefreshCw;
    spinIcon = true;
  }

  const lastSyncedLabel = lastSyncedAtMs
    ? new Date(lastSyncedAtMs).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    : null;

  return (
    <div className="flex items-center gap-2">
      <div
        role="status"
        aria-live="polite"
        className="inline-flex items-center gap-2 rounded-full px-3 py-1.5 text-xs font-medium transition-colors"
        style={{ backgroundColor: bg, color: fg }}
        title={
          snapshot.errorMessage
            ? snapshot.errorMessage
            : lastSyncedLabel
              ? `Last synced at ${lastSyncedLabel} • Realtime: ${realtimeState}`
              : `Realtime: ${realtimeState}`
        }
      >
        <Icon className={`h-3.5 w-3.5 shrink-0 ${spinIcon ? 'animate-spin' : ''}`} />
        <span>{label}</span>
        {!compact && realtimeState === 'CONNECTED' && status === 'SYNCED' && (
          <span
            className="inline-flex items-center gap-1.5 border-l pl-2 opacity-85"
            style={{ borderColor: 'currentColor' }}
          >
            <span
              className="animate-sync-pulse inline-block h-1.5 w-1.5 rounded-full"
              style={{ backgroundColor: 'currentColor' }}
              aria-hidden="true"
            />
            <Wifi className="h-3 w-3" />
            Live
          </span>
        )}
      </div>

      <button
        type="button"
        onClick={onSyncNow}
        disabled={isSyncing || !snapshot.isOnline}
        className="dsa-btn-tactile inline-flex h-8 w-8 items-center justify-center rounded-lg border disabled:opacity-45 cursor-pointer disabled:cursor-not-allowed"
        style={{
          borderColor: 'var(--border-subtle)',
          backgroundColor: 'var(--bg-surface)',
          color: 'var(--text-secondary)',
        }}
        title="Sync now"
        aria-label="Sync now"
      >
        <RefreshCw className={`h-3.5 w-3.5 ${isSyncing ? 'animate-spin' : ''}`} />
      </button>
    </div>
  );
}
