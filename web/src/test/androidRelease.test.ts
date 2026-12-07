import { beforeEach, describe, expect, it } from 'vitest';
import {
  compareReleaseVersions,
  DEFAULT_GITHUB_REPO,
  fetchLatestAndroidApkRelease,
  formatApkSize,
  hasUnseenAndroidApkUpdate,
  parseGithubReleasePayload,
  readAcknowledgedApkVersion,
  readDownloadedApkVersion,
  writeAcknowledgedApkVersion,
  writeDownloadedApkVersion,
} from '../data/androidReleaseService';

describe('Android APK Release Service & Update Notification Logic', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('parses an authentic GitHub Release payload with an HTTPS APK asset', () => {
    const parsed = parseGithubReleasePayload({
      tag_name: 'v1.0.2',
      name: 'DSA Tracker Android v1.0.2',
      body: 'Fixed Profile screen crash.\n\n---\nSHA-256: abc',
      html_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/tag/v1.0.2`,
      published_at: '2026-12-07T08:00:00Z',
      draft: false,
      assets: [
        {
          name: 'checksums.txt',
          browser_download_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/v1.0.2/checksums.txt`,
          size: 128,
        },
        {
          name: 'DSA-Tracker-v1.0.2.apk',
          browser_download_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/v1.0.2/DSA-Tracker-v1.0.2.apk`,
          size: 18_874_368,
        },
      ],
    });

    expect(parsed).not.toBeNull();
    expect(parsed?.version).toBe('v1.0.2');
    expect(parsed?.apkFileName).toBe('DSA-Tracker-v1.0.2.apk');
    expect(parsed?.apkSizeBytes).toBe(18_874_368);
    expect(formatApkSize(parsed!.apkSizeBytes)).toBe('18.0 MB');
  });

  it('rejects draft releases, missing APK assets, and non-HTTPS download URLs', () => {
    expect(
      parseGithubReleasePayload({
        tag_name: 'v1.0.0',
        draft: true,
        assets: [
          {
            name: 'app.apk',
            browser_download_url: 'https://github.com/org/repo/releases/download/v1.0.0/app.apk',
          },
        ],
      }),
    ).toBeNull();

    expect(
      parseGithubReleasePayload({
        tag_name: 'v1.0.0',
        draft: false,
        assets: [
          {
            name: 'app.apk',
            browser_download_url: 'javascript:alert(1)',
          },
        ],
      }),
    ).toBeNull();

    expect(
      parseGithubReleasePayload({
        tag_name: 'v1.0.0',
        draft: false,
        assets: [
          {
            name: 'source.zip',
            browser_download_url: 'https://github.com/org/repo/archive/v1.0.0.zip',
          },
        ],
      }),
    ).toBeNull();
  });

  it('compares semantic versions accurately and notifies whenever a newer APK is published', () => {
    expect(compareReleaseVersions('v1.0.1', 'v1.0.0')).toBeGreaterThan(0);
    expect(compareReleaseVersions('v1.10.0', 'v1.2.0')).toBeGreaterThan(0);
    expect(compareReleaseVersions('v1.2.0', '1.2.0')).toBe(0);
    expect(compareReleaseVersions('v1.0.0', 'v1.0.1')).toBeLessThan(0);

    const v1 = parseGithubReleasePayload({
      tag_name: 'v1.0.0',
      html_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/tag/v1.0.0`,
      assets: [
        {
          name: 'DSA-Tracker-v1.0.0.apk',
          browser_download_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/v1.0.0/DSA-Tracker-v1.0.0.apk`,
          size: 10_000_000,
        },
      ],
    });
    const v2 = parseGithubReleasePayload({
      tag_name: 'v1.0.1',
      html_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/tag/v1.0.1`,
      assets: [
        {
          name: 'DSA-Tracker-v1.0.1.apk',
          browser_download_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/v1.0.1/DSA-Tracker-v1.0.1.apk`,
          size: 10_500_000,
        },
      ],
    });

    // First time seeing v1.0.0 -> notify
    expect(hasUnseenAndroidApkUpdate(v1, null)).toBe(true);

    // After user downloads or dismisses v1.0.0 -> no banner for v1.0.0
    writeDownloadedApkVersion('v1.0.0');
    expect(readDownloadedApkVersion()).toBe('v1.0.0');
    expect(readAcknowledgedApkVersion()).toBe('v1.0.0');
    expect(hasUnseenAndroidApkUpdate(v1, readAcknowledgedApkVersion())).toBe(false);

    // When v1.0.1 is released -> notify again automatically!
    expect(hasUnseenAndroidApkUpdate(v2, readAcknowledgedApkVersion())).toBe(true);

    // Dismissing v1.0.1 hides it until v1.0.2+
    writeAcknowledgedApkVersion('v1.0.1');
    expect(hasUnseenAndroidApkUpdate(v2, readAcknowledgedApkVersion())).toBe(false);
  });

  it('returns clean empty state on HTTP 404 without fabricating any release data', async () => {
    const fakeFetch = (async () =>
      new Response(JSON.stringify({ message: 'Not Found' }), {
        status: 404,
      })) as typeof fetch;

    const result = await fetchLatestAndroidApkRelease({
      repo: DEFAULT_GITHUB_REPO,
      forceRefresh: true,
      fetchImpl: fakeFetch,
      nowMs: 1_760_000_000_000,
    });

    expect(result.status).toBe('no_release_yet');
    expect(result.release).toBeNull();
    expect(result.errorMessage).toBeNull();
  });

  it('returns clean fallback status without error message on HTTP 403 rate limit and preserves last cached release', async () => {
    const rateLimitedFetch = (async () =>
      new Response(JSON.stringify({ message: 'API rate limit exceeded' }), {
        status: 403,
      })) as typeof fetch;

    // Cold cache + 403 -> silent fallback status, no scary error message
    const coldResult = await fetchLatestAndroidApkRelease({
      repo: DEFAULT_GITHUB_REPO,
      forceRefresh: true,
      fetchImpl: rateLimitedFetch,
      nowMs: 1_760_000_000_000,
    });
    expect(coldResult.status).toBe('fallback');
    expect(coldResult.release).toBeNull();
    expect(coldResult.errorMessage).toBeNull();

    // Populate cache with a real release, then expire TTL and hit 403 -> keeps cached release seamlessly
    const okFetch = (async () =>
      new Response(
        JSON.stringify({
          tag_name: 'v1.0.5',
          name: 'DSA Tracker v1.0.5',
          html_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/tag/v1.0.5`,
          draft: false,
          assets: [
            {
              name: 'DSA-Tracker-v1.0.5.apk',
              browser_download_url: `https://github.com/${DEFAULT_GITHUB_REPO}/releases/download/v1.0.5/DSA-Tracker-v1.0.5.apk`,
              size: 14_000_000,
            },
          ],
        }),
        { status: 200 },
      )) as typeof fetch;

    const okResult = await fetchLatestAndroidApkRelease({
      repo: DEFAULT_GITHUB_REPO,
      forceRefresh: true,
      fetchImpl: okFetch,
      nowMs: 1_760_000_000_000,
    });
    expect(okResult.status).toBe('available');

    const staleFallback = await fetchLatestAndroidApkRelease({
      repo: DEFAULT_GITHUB_REPO,
      forceRefresh: true,
      fetchImpl: rateLimitedFetch,
      nowMs: 1_760_003_600_000,
    });
    expect(staleFallback.status).toBe('available');
    expect(staleFallback.release?.version).toBe('v1.0.5');
    expect(staleFallback.errorMessage).toBeNull();
  });
});
