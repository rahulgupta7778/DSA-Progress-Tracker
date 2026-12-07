import { Download, ExternalLink, Smartphone, X } from 'lucide-react';
import { useAndroidRelease } from '../context/AndroidReleaseContext';
import { formatApkSize } from '../data/androidReleaseService';

function extractConciseNotes(body: string): string | null {
  if (!body.trim()) return null;
  const beforeDivider = body.split(/\n---+\n/)[0]?.trim() ?? '';
  const firstLine = beforeDivider
    .split('\n')
    .map((line) => line.replace(/^[#*\-\s]+/, '').trim())
    .find((line) => line.length > 0);
  if (!firstLine) return null;
  return firstLine.length > 180 ? `${firstLine.slice(0, 177)}...` : firstLine;
}

export function AndroidUpdateBanner() {
  const {
    release,
    hasUnseenUpdate,
    isUpgradeFromPreviousDownload,
    downloadedVersion,
    markDownloaded,
    dismissUpdateNotification,
  } = useAndroidRelease();

  if (!hasUnseenUpdate || !release) {
    return null;
  }

  const sizeLabel = formatApkSize(release.apkSizeBytes);
  const summaryNote = extractConciseNotes(release.releaseNotes);

  return (
    <div
      className="rounded-xl border p-4 text-sm space-y-3"
      style={{
        backgroundColor: 'var(--accent-container)',
        borderColor: 'var(--accent-primary)',
        color: 'var(--accent-on-container)',
      }}
      role="status"
      aria-live="polite"
      data-testid="android-apk-update-banner"
    >
      <div className="flex items-start justify-between gap-3">
        <div className="flex items-start gap-2.5 min-w-0">
          <Smartphone className="mt-0.5 h-5 w-5 shrink-0" style={{ color: 'var(--accent-primary)' }} />
          <div className="space-y-1 min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <p className="font-semibold">
                {isUpgradeFromPreviousDownload
                  ? `New Android APK update available (${release.version})`
                  : `Android App APK ${release.version} is available`}
              </p>
              <span
                className="rounded-full px-2 py-0.5 text-[11px] font-mono-code font-semibold"
                style={{
                  backgroundColor: 'var(--bg-surface)',
                  color: 'var(--accent-primary)',
                }}
              >
                {release.version}
              </span>
            </div>

            <p className="text-xs leading-relaxed">
              {isUpgradeFromPreviousDownload && downloadedVersion
                ? `You previously downloaded ${downloadedVersion}. Uninstall the older APK if Android reports a conflict, then install ${release.version}. Your cloud-synced progress remains safe in Supabase.`
                : `Download the Android APK to track your DSA roadmap on mobile with real-time sync. If you already have an older build installed, uninstall it first if prompted, then install ${release.version}.`}
            </p>

            {summaryNote && (
              <p className="text-xs opacity-90">
                <span className="font-semibold">What&apos;s new:</span> {summaryNote}
              </p>
            )}
          </div>
        </div>

        <button
          type="button"
          onClick={dismissUpdateNotification}
          className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-lg cursor-pointer"
          style={{ color: 'var(--accent-on-container)' }}
          aria-label="Dismiss Android APK update notification"
          title="Dismiss until next version"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      <div className="flex flex-wrap items-center gap-2 pl-7">
        <a
          href={release.apkDownloadUrl}
          download={release.apkFileName}
          rel="noopener noreferrer"
          onClick={markDownloaded}
          className="inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-semibold text-white transition-opacity hover:opacity-95"
          style={{ backgroundColor: 'var(--accent-primary)' }}
          data-testid="android-banner-download-link"
        >
          <Download className="h-3.5 w-3.5" />
          Download APK{sizeLabel ? ` (${sizeLabel})` : ''}
        </a>

        <a
          href={release.releasePageUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex items-center gap-1.5 rounded-lg border px-3 py-2 text-xs font-medium"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-strong)',
            color: 'var(--text-primary)',
          }}
        >
          Release Notes
          <ExternalLink className="h-3 w-3" />
        </a>
      </div>
    </div>
  );
}
