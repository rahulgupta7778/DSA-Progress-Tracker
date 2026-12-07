import {
  CheckCircle2,
  Download,
  ExternalLink,
  RefreshCw,
  Smartphone,
} from 'lucide-react';
import { useAndroidRelease } from '../context/AndroidReleaseContext';
import { formatApkSize } from '../data/androidReleaseService';

interface AndroidAppDownloadCardProps {
  variant?: 'full' | 'compact';
}

export function AndroidAppDownloadCard({ variant = 'full' }: AndroidAppDownloadCardProps) {
  const {
    releasesPageUrl,
    status,
    release,
    isChecking,
    downloadedVersion,
    hasUnseenUpdate,
    checkForUpdates,
    markDownloaded,
  } = useAndroidRelease();

  const sizeLabel = release ? formatApkSize(release.apkSizeBytes) : '';
  const publishedLabel = release?.publishedAtIso
    ? new Date(release.publishedAtIso).toLocaleDateString(undefined, {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
      })
    : null;

  if (variant === 'compact') {
    return (
      <div
        className="rounded-2xl border p-4 space-y-3"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: hasUnseenUpdate ? 'var(--accent-primary)' : 'var(--border-subtle)',
        }}
        data-testid="android-download-card-compact"
      >
        <div className="flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-primary)',
              }}
            >
              <Smartphone className="h-4 w-4" />
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <p className="text-xs font-semibold truncate">Android Mobile App</p>
                {release && (
                  <span
                    className="rounded-full px-2 py-0.5 text-[10px] font-mono-code font-medium"
                    style={{
                      backgroundColor: 'var(--accent-container)',
                      color: 'var(--accent-on-container)',
                    }}
                  >
                    {release.version}
                  </span>
                )}
              </div>
              <p className="text-[11px] truncate" style={{ color: 'var(--text-secondary)' }}>
                {release
                  ? `Official APK${sizeLabel ? ` · ${sizeLabel}` : ''} · Syncs with this account`
                  : 'Official Android APK · Syncs with this account'}
              </p>
            </div>
          </div>

          {release ? (
            <a
              href={release.apkDownloadUrl}
              download={release.apkFileName}
              rel="noopener noreferrer"
              onClick={markDownloaded}
              className="inline-flex shrink-0 items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold text-white"
              style={{ backgroundColor: 'var(--accent-primary)' }}
              data-testid="auth-download-apk-link"
            >
              <Download className="h-3.5 w-3.5" />
              Download APK
            </a>
          ) : (
            <a
              href={releasesPageUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex shrink-0 items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold text-white"
              style={{ backgroundColor: 'var(--accent-primary)' }}
              data-testid="auth-download-apk-fallback-link"
            >
              <Download className="h-3.5 w-3.5" />
              Get APK
            </a>
          )}
        </div>
      </div>
    );
  }

  return (
    <section
      id="android-app"
      className="rounded-2xl border p-6 space-y-4"
      style={{
        backgroundColor: 'var(--bg-surface)',
        borderColor: hasUnseenUpdate ? 'var(--accent-primary)' : 'var(--border-subtle)',
      }}
      data-testid="android-download-card-full"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Smartphone className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
          <h2 className="text-base font-semibold">Android Mobile App (APK)</h2>
          {release && hasUnseenUpdate && (
            <span
              className="rounded-full px-2.5 py-0.5 text-[11px] font-semibold"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-on-container)',
              }}
            >
              New Version Available
            </span>
          )}
          {release && !hasUnseenUpdate && downloadedVersion === release.version && (
            <span
              className="inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[11px] font-medium"
              style={{
                backgroundColor: 'var(--status-done-bg)',
                color: 'var(--status-done-fg)',
              }}
            >
              <CheckCircle2 className="h-3 w-3" />
              Downloaded {release.version}
            </span>
          )}
        </div>

        <button
          type="button"
          onClick={() => void checkForUpdates(true)}
          disabled={isChecking}
          className="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer disabled:opacity-45"
          style={{
            borderColor: 'var(--border-strong)',
            backgroundColor: 'var(--bg-surface-subtle)',
          }}
        >
          <RefreshCw className={`h-3.5 w-3.5 ${isChecking ? 'animate-spin' : ''}`} />
          {isChecking ? 'Checking...' : 'Check for Updates'}
        </button>
      </div>

      <p className="text-xs leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
        Download the Android app to track your DSA roadmap on mobile with automatic sync across
        devices.
      </p>

      {status === 'loading' && !release && (
        <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
          Checking for the latest Android APK...
        </p>
      )}

      {(status === 'fallback' || status === 'error') && !release && (
        <div
          className="rounded-xl border p-4 space-y-3"
          style={{
            backgroundColor: 'var(--bg-surface-subtle)',
            borderColor: 'var(--border-subtle)',
          }}
          data-testid="android-download-fallback-panel"
        >
          <div className="space-y-1">
            <p className="text-xs font-semibold" style={{ color: 'var(--text-primary)' }}>
              Official Android APK Ready
            </p>
            <p className="text-xs leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
              Download the latest signed APK directly from the official release page. Your progress,
              revisit queue, and personal notes stay automatically synced with your account.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2.5">
            <a
              href={releasesPageUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-xs font-semibold text-white transition-opacity hover:opacity-95"
              style={{ backgroundColor: 'var(--accent-primary)' }}
              data-testid="android-fallback-download-link"
            >
              <Download className="h-4 w-4" />
              Download Latest APK
              <ExternalLink className="h-3.5 w-3.5 opacity-80" />
            </a>
          </div>
        </div>
      )}

      {status === 'no_release_yet' && !release && (
        <div
          className="rounded-xl border p-4 text-xs space-y-1"
          style={{
            backgroundColor: 'var(--bg-surface-subtle)',
            borderColor: 'var(--border-subtle)',
            color: 'var(--text-secondary)',
          }}
        >
          <p className="font-semibold" style={{ color: 'var(--text-primary)' }}>
            No Android APK release available yet
          </p>
          <p>
            The direct download link will appear here automatically once a release is published.
          </p>
        </div>
      )}

      {release && (
        <div className="space-y-4">
          <dl className="grid grid-cols-1 gap-3 sm:grid-cols-2 text-sm">
            <div
              className="flex items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-subtle)',
              }}
            >
              <dt className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                Latest Version
              </dt>
              <dd className="text-xs font-mono-code font-semibold">{release.version}</dd>
            </div>

            <div
              className="flex items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-subtle)',
              }}
            >
              <dt className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                APK File
              </dt>
              <dd className="text-xs font-mono-code font-medium truncate">
                {release.apkFileName}
                {sizeLabel ? ` (${sizeLabel})` : ''}
              </dd>
            </div>

            {publishedLabel && (
              <div
                className="flex items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-subtle)',
                }}
              >
                <dt className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                  Published
                </dt>
                <dd className="text-xs font-medium">{publishedLabel}</dd>
              </div>
            )}

            <div
              className="flex items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-subtle)',
              }}
            >
              <dt className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                Last Downloaded Here
              </dt>
              <dd className="text-xs font-mono-code font-medium">
                {downloadedVersion ?? 'Not yet downloaded'}
              </dd>
            </div>
          </dl>

          <div
            className="rounded-xl border p-3.5 text-xs space-y-1"
            style={{
              backgroundColor: 'var(--status-tried-bg)',
              borderColor: 'var(--border-subtle)',
              color: 'var(--status-tried-fg)',
            }}
          >
            <p className="font-semibold">Updating from an older APK</p>
            <p>
              Install the downloaded APK directly on your Android phone. If Android reports a
              package conflict with an older version, uninstall the older app first and install the
              newer APK—your synced progress and notes stay safe.
            </p>
          </div>
        </div>
      )}

      {release && (
        <div className="flex flex-wrap items-center gap-2.5">
          <a
            href={release.apkDownloadUrl}
            download={release.apkFileName}
            rel="noopener noreferrer"
            onClick={markDownloaded}
            className="inline-flex items-center gap-2 rounded-xl px-4 py-2.5 text-xs font-semibold text-white transition-opacity hover:opacity-95"
            style={{ backgroundColor: 'var(--accent-primary)' }}
            data-testid="profile-download-apk-link"
          >
            <Download className="h-4 w-4" />
            Download Android APK ({release.version})
            {sizeLabel ? ` · ${sizeLabel}` : ''}
          </a>
        </div>
      )}
    </section>
  );
}
