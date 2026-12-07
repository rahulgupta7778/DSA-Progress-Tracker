import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import {
  fetchLatestAndroidApkRelease,
  getConfiguredGithubRepo,
  getGithubReleasesPageUrl,
  hasUnseenAndroidApkUpdate,
  readAcknowledgedApkVersion,
  readDownloadedApkVersion,
  readLastKnownRelease,
  writeAcknowledgedApkVersion,
  writeDownloadedApkVersion,
  type AndroidApkRelease,
  type AndroidReleaseFetchStatus,
} from '../data/androidReleaseService';

interface AndroidReleaseContextValue {
  repo: string;
  releasesPageUrl: string;
  status: AndroidReleaseFetchStatus | 'loading';
  release: AndroidApkRelease | null;
  errorMessage: string | null;
  isChecking: boolean;
  downloadedVersion: string | null;
  acknowledgedVersion: string | null;
  hasUnseenUpdate: boolean;
  isUpgradeFromPreviousDownload: boolean;
  checkForUpdates: (forceRefresh?: boolean) => Promise<void>;
  markDownloaded: () => void;
  dismissUpdateNotification: () => void;
}

const AndroidReleaseContext = createContext<AndroidReleaseContextValue | null>(null);

export function AndroidReleaseProvider({ children }: { children: React.ReactNode }) {
  const repo = useMemo(() => getConfiguredGithubRepo(), []);
  const releasesPageUrl = useMemo(() => getGithubReleasesPageUrl(repo), [repo]);

  const initialCachedRelease = useMemo(() => readLastKnownRelease(repo), [repo]);
  const [status, setStatus] = useState<AndroidReleaseFetchStatus | 'loading'>(() =>
    initialCachedRelease ? 'available' : 'loading',
  );
  const [release, setRelease] = useState<AndroidApkRelease | null>(initialCachedRelease);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isChecking, setIsChecking] = useState(false);
  const [downloadedVersion, setDownloadedVersion] = useState<string | null>(() =>
    readDownloadedApkVersion(),
  );
  const [acknowledgedVersion, setAcknowledgedVersion] = useState<string | null>(() =>
    readAcknowledgedApkVersion(),
  );

  const checkForUpdates = useCallback(
    async (forceRefresh = false) => {
      setIsChecking(true);
      try {
        const result = await fetchLatestAndroidApkRelease({
          repo,
          forceRefresh,
        });
        setStatus(result.status);
        setRelease(result.release);
        setErrorMessage(result.errorMessage);
      } finally {
        setIsChecking(false);
      }
    },
    [repo],
  );

  useEffect(() => {
    // Skip automatic live network requests in automated unit tests
    if (import.meta.env?.MODE === 'test') {
      setStatus('no_release_yet');
      return;
    }

    void checkForUpdates(false);

    const handleReconnect = () => {
      if (typeof navigator !== 'undefined' && navigator.onLine === false) return;
      void checkForUpdates(false);
    };

    window.addEventListener('online', handleReconnect);
    return () => {
      window.removeEventListener('online', handleReconnect);
    };
  }, [checkForUpdates]);

  const markDownloaded = useCallback(() => {
    if (!release) return;
    writeDownloadedApkVersion(release.version);
    setDownloadedVersion(release.version);
    setAcknowledgedVersion(release.version);
  }, [release]);

  const dismissUpdateNotification = useCallback(() => {
    if (!release) return;
    writeAcknowledgedApkVersion(release.version);
    setAcknowledgedVersion(release.version);
  }, [release]);

  const hasUnseenUpdate = useMemo(
    () => hasUnseenAndroidApkUpdate(release, acknowledgedVersion),
    [release, acknowledgedVersion],
  );

  const isUpgradeFromPreviousDownload = Boolean(
    release && downloadedVersion && downloadedVersion !== release.version,
  );

  const value = useMemo<AndroidReleaseContextValue>(
    () => ({
      repo,
      releasesPageUrl,
      status,
      release,
      errorMessage,
      isChecking,
      downloadedVersion,
      acknowledgedVersion,
      hasUnseenUpdate,
      isUpgradeFromPreviousDownload,
      checkForUpdates,
      markDownloaded,
      dismissUpdateNotification,
    }),
    [
      repo,
      releasesPageUrl,
      status,
      release,
      errorMessage,
      isChecking,
      downloadedVersion,
      acknowledgedVersion,
      hasUnseenUpdate,
      isUpgradeFromPreviousDownload,
      checkForUpdates,
      markDownloaded,
      dismissUpdateNotification,
    ],
  );

  return (
    <AndroidReleaseContext.Provider value={value}>
      {children}
    </AndroidReleaseContext.Provider>
  );
}

export function useAndroidRelease(): AndroidReleaseContextValue {
  const ctx = useContext(AndroidReleaseContext);
  if (!ctx) {
    throw new Error('useAndroidRelease must be used inside AndroidReleaseProvider');
  }
  return ctx;
}
