import { sanitizeExternalUrl } from '../domain/validators';

export const DEFAULT_GITHUB_REPO = 'rahulgupta7778/DSA-Progress-Tracker';

export interface AndroidApkRelease {
  version: string;
  releaseName: string;
  publishedAtIso: string | null;
  releaseNotes: string;
  releasePageUrl: string;
  apkDownloadUrl: string;
  apkFileName: string;
  apkSizeBytes: number;
}

export type AndroidReleaseFetchStatus =
  | 'available'
  | 'no_release_yet'
  | 'fallback'
  | 'error';

export interface AndroidReleaseFetchResult {
  status: AndroidReleaseFetchStatus;
  release: AndroidApkRelease | null;
  errorMessage: string | null;
  checkedAtMs: number;
}

interface CachedReleasePayload {
  repo: string;
  checkedAtMs: number;
  status: AndroidReleaseFetchStatus;
  release: AndroidApkRelease | null;
}

interface GitHubReleaseAssetRaw {
  name?: unknown;
  browser_download_url?: unknown;
  size?: unknown;
}

interface GitHubReleaseRaw {
  tag_name?: unknown;
  name?: unknown;
  body?: unknown;
  html_url?: unknown;
  published_at?: unknown;
  draft?: unknown;
  assets?: unknown;
}

const CACHE_KEY = 'dsa_tracker_android_apk_cache_v1';
const COOLDOWN_UNTIL_KEY = 'dsa_tracker_android_apk_cooldown_until_v1';
const ACKNOWLEDGED_VERSION_KEY = 'dsa_tracker_android_apk_acknowledged_version_v1';
const DOWNLOADED_VERSION_KEY = 'dsa_tracker_android_apk_downloaded_version_v1';
const CACHE_TTL_MS = 30 * 60 * 1000; // 30 minutes
const RATE_LIMIT_COOLDOWN_MS = 15 * 60 * 1000; // 15 minutes

export function getConfiguredGithubRepo(): string {
  const fromEnv = (import.meta.env?.VITE_GITHUB_REPO as string | undefined)?.trim();
  if (fromEnv && /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/.test(fromEnv)) {
    return fromEnv;
  }
  return DEFAULT_GITHUB_REPO;
}

export function getGithubReleasesPageUrl(repo: string = getConfiguredGithubRepo()): string {
  return `https://github.com/${repo}/releases/latest`;
}

export function getGithubLatestReleaseApiUrl(repo: string = getConfiguredGithubRepo()): string {
  return `https://api.github.com/repos/${repo}/releases/latest`;
}

export function normalizeVersionTag(tag: string): string {
  return tag.trim().replace(/^v/i, '');
}

/**
 * Compares two semantic version strings (e.g., "v1.2.0" vs "v1.10.0").
 * Returns > 0 if `a` is newer than `b`, < 0 if older, 0 if equal.
 */
export function compareReleaseVersions(a: string, b: string): number {
  const normA = normalizeVersionTag(a);
  const normB = normalizeVersionTag(b);
  if (normA === normB) return 0;

  const parseNumericSegments = (v: string): number[] | null => {
    const core = v.split('-')[0] ?? '';
    const parts = core.split('.');
    if (parts.length === 0 || parts.some((p) => !/^\d+$/.test(p))) {
      return null;
    }
    return parts.map((p) => Number.parseInt(p, 10));
  };

  const segA = parseNumericSegments(normA);
  const segB = parseNumericSegments(normB);
  if (segA && segB) {
    const len = Math.max(segA.length, segB.length);
    for (let i = 0; i < len; i += 1) {
      const va = segA[i] ?? 0;
      const vb = segB[i] ?? 0;
      if (va !== vb) return va > vb ? 1 : -1;
    }
    // Same numeric core; compare full tag for pre-release suffixes
    return normA.localeCompare(normB);
  }

  return normA.localeCompare(normB);
}

/**
 * Returns true when a real APK release exists and the user has not yet
 * downloaded or dismissed this release version (or an even newer version).
 */
export function hasUnseenAndroidApkUpdate(
  release: AndroidApkRelease | null,
  acknowledgedVersion: string | null,
): boolean {
  if (!release) return false;
  if (!acknowledgedVersion || acknowledgedVersion.trim() === '') return true;
  if (normalizeVersionTag(release.version) === normalizeVersionTag(acknowledgedVersion)) {
    return false;
  }
  // Treat any different non-older tag as a new update so tag scheme changes still notify.
  return compareReleaseVersions(release.version, acknowledgedVersion) >= 0;
}

export function formatApkSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '';
  if (bytes < 1024 * 1024) {
    return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  }
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function parseGithubReleasePayload(raw: unknown): AndroidApkRelease | null {
  if (!raw || typeof raw !== 'object') return null;
  const data = raw as GitHubReleaseRaw;
  if (data.draft === true) return null;

  const version = typeof data.tag_name === 'string' ? data.tag_name.trim() : '';
  if (!version) return null;

  const assets = Array.isArray(data.assets) ? (data.assets as GitHubReleaseAssetRaw[]) : [];
  const apkAsset = assets.find((asset) => {
    const name = typeof asset?.name === 'string' ? asset.name.toLowerCase() : '';
    return name.endsWith('.apk') && typeof asset?.browser_download_url === 'string';
  });

  if (!apkAsset || typeof apkAsset.browser_download_url !== 'string') {
    return null;
  }

  const safeDownloadUrl = sanitizeExternalUrl(apkAsset.browser_download_url);
  if (!safeDownloadUrl || !safeDownloadUrl.startsWith('https://')) {
    return null;
  }

  const rawReleasePage = typeof data.html_url === 'string' ? data.html_url : '';
  const safeReleasePageUrl =
    sanitizeExternalUrl(rawReleasePage) ?? getGithubReleasesPageUrl();

  const releaseName =
    typeof data.name === 'string' && data.name.trim().length > 0
      ? data.name.trim()
      : `DSA Tracker ${version}`;

  const publishedAtIso =
    typeof data.published_at === 'string' && data.published_at.trim().length > 0
      ? data.published_at.trim()
      : null;

  const releaseNotes =
    typeof data.body === 'string' ? data.body.trim() : '';

  const apkFileName =
    typeof apkAsset.name === 'string' && apkAsset.name.trim().length > 0
      ? apkAsset.name.trim()
      : `DSA-Tracker-${version}.apk`;

  const apkSizeBytes =
    typeof apkAsset.size === 'number' && Number.isFinite(apkAsset.size) && apkAsset.size > 0
      ? apkAsset.size
      : 0;

  return {
    version,
    releaseName,
    publishedAtIso,
    releaseNotes,
    releasePageUrl: safeReleasePageUrl,
    apkDownloadUrl: safeDownloadUrl,
    apkFileName,
    apkSizeBytes,
  };
}

export function readAcknowledgedApkVersion(): string | null {
  try {
    return localStorage.getItem(ACKNOWLEDGED_VERSION_KEY);
  } catch {
    return null;
  }
}

export function writeAcknowledgedApkVersion(version: string): void {
  try {
    localStorage.setItem(ACKNOWLEDGED_VERSION_KEY, version);
  } catch {
    // Ignore storage quota / private-mode errors
  }
}

export function readDownloadedApkVersion(): string | null {
  try {
    return localStorage.getItem(DOWNLOADED_VERSION_KEY);
  } catch {
    return null;
  }
}

export function writeDownloadedApkVersion(version: string): void {
  try {
    localStorage.setItem(DOWNLOADED_VERSION_KEY, version);
    localStorage.setItem(ACKNOWLEDGED_VERSION_KEY, version);
  } catch {
    // Ignore storage quota / private-mode errors
  }
}

export function readLastKnownRelease(
  repo: string = getConfiguredGithubRepo(),
): AndroidApkRelease | null {
  try {
    const raw = localStorage.getItem(CACHE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CachedReleasePayload;
    if (parsed.repo !== repo || parsed.status !== 'available' || !parsed.release) {
      return null;
    }
    return parsed.release;
  } catch {
    return null;
  }
}

function readCachedRelease(repo: string, nowMs: number): AndroidReleaseFetchResult | null {
  try {
    const raw = localStorage.getItem(CACHE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CachedReleasePayload;
    if (
      parsed.repo !== repo ||
      typeof parsed.checkedAtMs !== 'number' ||
      nowMs - parsed.checkedAtMs > CACHE_TTL_MS
    ) {
      return null;
    }
    return {
      status: parsed.status,
      release: parsed.release,
      errorMessage: null,
      checkedAtMs: parsed.checkedAtMs,
    };
  } catch {
    return null;
  }
}

function readRateLimitCooldownUntil(): number {
  try {
    const raw = localStorage.getItem(COOLDOWN_UNTIL_KEY);
    if (!raw) return 0;
    const parsed = Number.parseInt(raw, 10);
    return Number.isFinite(parsed) ? parsed : 0;
  } catch {
    return 0;
  }
}

function writeRateLimitCooldown(untilMs: number): void {
  try {
    localStorage.setItem(COOLDOWN_UNTIL_KEY, String(untilMs));
  } catch {
    // Ignore storage quota / private-mode errors
  }
}

function clearRateLimitCooldown(): void {
  try {
    localStorage.removeItem(COOLDOWN_UNTIL_KEY);
  } catch {
    // Ignore storage errors
  }
}

function writeCachedRelease(repo: string, result: AndroidReleaseFetchResult): void {
  // Only cache found releases so newly published or newly publicized releases appear immediately.
  if (result.status !== 'available' || !result.release) return;
  try {
    const payload: CachedReleasePayload = {
      repo,
      checkedAtMs: result.checkedAtMs,
      status: result.status,
      release: result.release,
    };
    localStorage.setItem(CACHE_KEY, JSON.stringify(payload));
  } catch {
    // Ignore storage quota / private-mode errors
  }
}

function buildFallbackResult(repo: string, nowMs: number): AndroidReleaseFetchResult {
  const staleRelease = readLastKnownRelease(repo);
  if (staleRelease) {
    return {
      status: 'available',
      release: staleRelease,
      errorMessage: null,
      checkedAtMs: nowMs,
    };
  }
  return {
    status: 'fallback',
    release: null,
    errorMessage: null,
    checkedAtMs: nowMs,
  };
}

export async function fetchLatestAndroidApkRelease(options?: {
  repo?: string;
  forceRefresh?: boolean;
  fetchImpl?: typeof fetch;
  nowMs?: number;
}): Promise<AndroidReleaseFetchResult> {
  const repo = options?.repo ?? getConfiguredGithubRepo();
  const nowMs = options?.nowMs ?? Date.now();
  const fetchFn = options?.fetchImpl ?? (typeof fetch === 'function' ? fetch : null);

  if (!options?.forceRefresh) {
    const cached = readCachedRelease(repo, nowMs);
    if (cached) return cached;

    if (nowMs < readRateLimitCooldownUntil()) {
      return buildFallbackResult(repo, nowMs);
    }
  }

  if (!fetchFn) {
    return buildFallbackResult(repo, nowMs);
  }

  try {
    const response = await fetchFn(getGithubLatestReleaseApiUrl(repo), {
      headers: {
        Accept: 'application/vnd.github+json',
      },
      cache: 'no-store',
    });

    if (response.status === 404) {
      // Fallback to /releases in case only a prerelease exists (returns 404 if repo is private or empty)
      try {
        const listResp = await fetchFn(
          `https://api.github.com/repos/${repo}/releases?per_page=5`,
          {
            headers: { Accept: 'application/vnd.github+json' },
            cache: 'no-store',
          },
        );
        if (listResp.ok) {
          const listJson = (await listResp.json()) as unknown;
          if (Array.isArray(listJson)) {
            for (const entry of listJson) {
              const parsedEntry = parseGithubReleasePayload(entry);
              if (parsedEntry) {
                const found: AndroidReleaseFetchResult = {
                  status: 'available',
                  release: parsedEntry,
                  errorMessage: null,
                  checkedAtMs: nowMs,
                };
                writeCachedRelease(repo, found);
                return found;
              }
            }
          }
        }
      } catch {
        // Ignore fallback failure and treat as no public release available
      }

      return {
        status: 'no_release_yet',
        release: null,
        errorMessage: null,
        checkedAtMs: nowMs,
      };
    }

    if (!response.ok) {
      if (response.status === 403 || response.status === 429) {
        writeRateLimitCooldown(nowMs + RATE_LIMIT_COOLDOWN_MS);
      }
      return buildFallbackResult(repo, nowMs);
    }

    clearRateLimitCooldown();
    const json = (await response.json()) as unknown;
    const parsed = parseGithubReleasePayload(json);

    if (!parsed) {
      const noApkAsset: AndroidReleaseFetchResult = {
        status: 'no_release_yet',
        release: null,
        errorMessage: null,
        checkedAtMs: nowMs,
      };
      writeCachedRelease(repo, noApkAsset);
      return noApkAsset;
    }

    const result: AndroidReleaseFetchResult = {
      status: 'available',
      release: parsed,
      errorMessage: null,
      checkedAtMs: nowMs,
    };
    writeCachedRelease(repo, result);
    return result;
  } catch {
    return buildFallbackResult(repo, nowMs);
  }
}
