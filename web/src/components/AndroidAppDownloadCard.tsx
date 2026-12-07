import {
  AlertCircle,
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
    errorMessage,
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
                  : 'Download the Android APK from GitHub Releases'}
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
              className="inline-flex shrink-0 items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-medium"
              style={{
                borderColor: 'var(--border-strong)',
                color: 'var(--text-primary)',
              }}
            >
              Releases
              <ExternalLink className="h-3 w-3" />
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
        Download the native Android APK to use DSA Tracker offline-first on your phone with instant
        two-way Supabase sync. Whenever a newer APK version is published, a notification banner will
        automatically alert you here on Web.
      </p>

      {status === 'loading' && !release && (
        <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
          Checking GitHub Releases for the latest Android APK...
        </p>
      )}

      {status === 'error' && errorMessage && (
        <div
          className="flex items-start gap-2 rounded-xl border p-3 text-xs"
          style={{
            backgroundColor: 'var(--status-error-bg)',
            borderColor: 'var(--border-strong)',
            color: 'var(--status-error-fg)',
          }}
          role="alert"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <span>{errorMessage}</span>
        </div>
      )}

      {status === 'no_release_yet' && !release && (
        <div
          className="rounded-xl border p-4 text-xs space-y-2"
          style={{
            backgroundColor: 'var(--bg-surface-subtle)',
            borderColor: 'var(--border-subtle)',
            color: 'var(--text-secondary)',
          }}
        >
          <p className="font-semibold" style={{ color: 'var(--text-primary)' }}>
            No public Android APK release found yet
          </p>
          <p>
            Once an APK release is published to a public GitHub Release (for example by running the{' '}
            <code className="font-mono-code">Build &amp; Publish Android APK Release</code> workflow),
            the direct download button and update notifications will appear here automatically.
            Note: GitHub hides releases on private repositories from web browsers.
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
              newer APK—your synced progress and notes stay safe in Supabase.
            </p>
          </div>
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2.5">
        {release && (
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
        )}

        <a
          href={release?.releasePageUrl ?? releasesPageUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex items-center gap-1.5 rounded-xl border px-3.5 py-2.5 text-xs font-medium"
          style={{
            borderColor: 'var(--border-strong)',
            color: 'var(--text-primary)',
          }}
        >
          View GitHub Releases
          <ExternalLink className="h-3.5 w-3.5" />
        </a>
      </div>
    </section>
  );
}
