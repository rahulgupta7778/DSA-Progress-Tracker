import React, {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import type { ProblemId } from '../domain/bigintJson';
import {
  computeDashboardAnalytics,
  type DashboardAnalytics,
} from '../domain/analytics';
import {
  evaluateBadgeCollection,
  type BadgeCollectionSummary,
} from '../domain/badges';
import type {
  BackupRestorePreview,
  BackupValidationResult,
  RestoreMode,
} from '../domain/backupCodec';
import {
  SYNC_DIRTY_FIELDS,
  type MasterProblem,
  type ProblemStatus,
  type QuarantinedOfflineEdit,
  type RevisitStatus,
  type SyncStatusSnapshot,
  type UserProfile,
  type UserProgressRecord,
} from '../domain/models';
import { OfflineStorage } from '../data/offlineDb';
import {
  CloudAccessRevokedError,
  CloudAuthExpiredError,
  SupabaseCloudGatewayImpl,
  mapSupabaseErrorMessage,
  type SignUpOutcome,
} from '../data/supabaseGateway';
import {
  WebBackupEngine,
  type PreparedWebBackupExport,
  type WebBackupRestoreOutcome,
} from '../data/webBackupEngine';
import { WebSyncEngine, type SyncRunOutcome } from '../data/webSyncEngine';
import { getSupabaseClient, isSupabaseConfigured } from '../lib/supabaseClient';

export interface LogoutPreflightSummary {
  pendingCount: number;
  quarantinedCount: number;
  isOnline: boolean;
}

interface AppContextValue {
  isConfigured: boolean;
  isInitializing: boolean;
  profile: UserProfile | null;
  masterProblems: MasterProblem[];
  masterProblemsLoading: boolean;
  masterProblemsError: string | null;
  progressMap: Map<ProblemId, UserProgressRecord>;
  quarantinedEdits: QuarantinedOfflineEdit[];
  analytics: DashboardAnalytics;
  badgeSummary: BadgeCollectionSummary;
  syncStatus: SyncStatusSnapshot;
  authExpiredMessage: string | null;
  accessNotice: string | null;
  clearAccessNotice: () => void;
  isPasswordRecoveryMode: boolean;

  signUp: (params: {
    username: string;
    email: string;
    password: string;
    dateOfBirthIso: string;
  }) => Promise<SignUpOutcome>;
  signIn: (params: { email: string; password: string }) => Promise<UserProfile>;
  requestPasswordReset: (email: string) => Promise<void>;
  completePasswordRecovery: (newPassword: string) => Promise<void>;
  cancelPasswordRecovery: () => Promise<void>;
  getLogoutPreflight: () => Promise<LogoutPreflightSummary>;
  confirmSignOut: (options: { syncBeforeSignOut: boolean }) => Promise<{
    completed: boolean;
    warning?: string;
  }>;

  updateProblemStatus: (problemId: ProblemId, status: ProblemStatus) => Promise<void>;
  updateProblemRevisit: (problemId: ProblemId, revisit: RevisitStatus) => Promise<void>;
  updateProblemNotes: (problemId: ProblemId, notes: string) => Promise<void>;
  syncNow: (fullPull?: boolean) => Promise<SyncRunOutcome>;
  reloadMasterProblems: () => Promise<void>;

  updateUsername: (newUsername: string) => Promise<void>;
  changePasswordWithDob: (confirmedDobIso: string, newPassword: string) => Promise<void>;

  reapplySupersededOfflineEdits: () => Promise<number>;
  discardSupersededOfflineEdits: () => Promise<void>;

  prepareBackupExport: (includeDateOfBirth: boolean) => Promise<PreparedWebBackupExport>;
  validateBackupJson: (rawJson: string) => Promise<BackupValidationResult>;
  restoreBackupFromPreview: (
    preview: BackupRestorePreview,
    mode: RestoreMode,
  ) => Promise<WebBackupRestoreOutcome>;
}

const DEFAULT_SYNC_SNAPSHOT: SyncStatusSnapshot = {
  status: 'PENDING_CHANGES',
  isOnline: typeof navigator === 'undefined' ? true : navigator.onLine,
  isSyncing: false,
  realtimeState: 'DISCONNECTED',
  pendingCount: 0,
  failedCount: 0,
  supersededOfflineEditCount: 0,
  reconciledReplaceVersion: '0',
  lastSyncedAtMs: null,
  errorMessage: null,
  authExpired: false,
};

const AppContext = createContext<AppContextValue | null>(null);

export function AppProvider({ children }: { children: React.ReactNode }) {
  const configured = isSupabaseConfigured();

  const storageRef = useRef<OfflineStorage | null>(null);
  const gatewayRef = useRef<SupabaseCloudGatewayImpl | null>(null);
  const syncEngineRef = useRef<WebSyncEngine | null>(null);
  const backupEngineRef = useRef<WebBackupEngine | null>(null);
  const activeUserIdRef = useRef<string | null>(null);

  if (!storageRef.current) {
    storageRef.current = new OfflineStorage();
  }
  if (configured && !gatewayRef.current) {
    const client = getSupabaseClient();
    gatewayRef.current = new SupabaseCloudGatewayImpl(client);
    syncEngineRef.current = new WebSyncEngine({
      storage: storageRef.current,
      gateway: gatewayRef.current,
    });
    backupEngineRef.current = new WebBackupEngine({
      storage: storageRef.current,
      gateway: gatewayRef.current,
      syncEngine: syncEngineRef.current,
    });
  }

  const [isInitializing, setIsInitializing] = useState<boolean>(configured);
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [masterProblems, setMasterProblems] = useState<MasterProblem[]>([]);
  const [masterProblemsLoading, setMasterProblemsLoading] = useState<boolean>(false);
  const [masterProblemsError, setMasterProblemsError] = useState<string | null>(null);
  const [progressMap, setProgressMap] = useState<Map<ProblemId, UserProgressRecord>>(
    () => new Map(),
  );
  const [quarantinedEdits, setQuarantinedEdits] = useState<QuarantinedOfflineEdit[]>([]);
  const [syncStatus, setSyncStatus] = useState<SyncStatusSnapshot>(DEFAULT_SYNC_SNAPSHOT);
  const [authExpiredMessage, setAuthExpiredMessage] = useState<string | null>(null);
  const [accessNotice, setAccessNotice] = useState<string | null>(null);
  const [isPasswordRecoveryMode, setIsPasswordRecoveryMode] = useState<boolean>(() => {
    if (typeof window === 'undefined') return false;
    const hash = window.location.hash ?? '';
    const search = window.location.search ?? '';
    return hash.includes('type=recovery') || search.includes('type=recovery');
  });

  const clearAccessNotice = useCallback(() => {
    setAccessNotice(null);
  }, []);

  const forceRevokeSession = useCallback(async (uid: string | null, reason: string) => {
    await syncEngineRef.current?.stop();
    try {
      await gatewayRef.current?.signOut();
    } catch {
      // Best-effort sign-out; proceed to wipe local data regardless.
    }
    if (uid && storageRef.current) {
      try {
        await storageRef.current.clearUserOfflineData(uid);
      } catch {
        // Best-effort local IndexedDB cleanup.
      }
    }
    activeUserIdRef.current = null;
    setProfile(null);
    setProgressMap(new Map());
    setQuarantinedEdits([]);
    setSyncStatus(DEFAULT_SYNC_SNAPSHOT);
    setAuthExpiredMessage(null);
    setAccessNotice(reason);
  }, []);

  const loadLocalStateForUser = useCallback(async (userId: string) => {
    const storage = storageRef.current;
    if (!storage) return;
    const [pMap, quarantined] = await Promise.all([
      storage.getProgressMapForUser(userId),
      storage.getQuarantinedEditsForUser(userId),
    ]);
    if (activeUserIdRef.current !== userId) return;
    setProgressMap(pMap);
    setQuarantinedEdits(quarantined);
    if (syncEngineRef.current) {
      const snapshot = await syncEngineRef.current.getStatusSnapshot(userId);
      if (activeUserIdRef.current === userId) {
        setSyncStatus(snapshot);
      }
    }
  }, []);

  const loadMasterProblems = useCallback(async () => {
    const storage = storageRef.current;
    const gateway = gatewayRef.current;
    if (!storage) return;

    setMasterProblemsLoading(true);
    setMasterProblemsError(null);
    try {
      const cached = await storage.getAllMasterProblems();
      if (cached.length > 0) {
        setMasterProblems(cached);
      }

      if (gateway && (typeof navigator === 'undefined' || navigator.onLine)) {
        const remote = await gateway.fetchAllMasterProblems();
        if (remote.length > 0) {
          await storage.saveMasterProblems(remote);
          setMasterProblems(remote);
        }
      }
    } catch (err) {
      setMasterProblemsError(mapSupabaseErrorMessage(err));
    } finally {
      setMasterProblemsLoading(false);
    }
  }, []);

  const activateAuthenticatedUser = useCallback(
    async (userProfile: UserProfile) => {
      activeUserIdRef.current = userProfile.id;
      setProfile(userProfile);
      setAuthExpiredMessage(null);
      setAccessNotice(null);

      await Promise.all([loadMasterProblems(), loadLocalStateForUser(userProfile.id)]);

      if (syncEngineRef.current) {
        await syncEngineRef.current.startForUser(userProfile);
        if (typeof navigator === 'undefined' || navigator.onLine) {
          void syncEngineRef.current.synchronizeUser(userProfile.id, {
            forceRetry: false,
            fullPull: false,
          });
        }
      }
    },
    [loadLocalStateForUser, loadMasterProblems],
  );

  // Attach WebSyncEngine listeners
  useEffect(() => {
    const engine = syncEngineRef.current;
    if (!engine) return;
    engine.setListeners({
      onDataChanged: () => {
        const uid = activeUserIdRef.current;
        if (uid) {
          void loadLocalStateForUser(uid);
        }
      },
      onProfileChanged: (updatedProfile) => {
        if (activeUserIdRef.current === updatedProfile.id) {
          setProfile(updatedProfile);
        }
      },
      onSyncStatusChanged: (snapshot) => {
        setSyncStatus(snapshot);
        if (!snapshot.authExpired) {
          setAuthExpiredMessage(null);
        }
      },
      onAuthExpired: (reason, options) => {
        if (options?.revoked) {
          void forceRevokeSession(activeUserIdRef.current, reason);
        } else {
          setAuthExpiredMessage(reason);
        }
      },
    });
    return () => {
      engine.setListeners(null);
    };
  }, [loadLocalStateForUser, forceRevokeSession]);

  // Initial session hydration + Supabase Auth state listener
  useEffect(() => {
    if (!configured || !gatewayRef.current || !storageRef.current) {
      setIsInitializing(false);
      return;
    }

    let cancelled = false;
    const client = getSupabaseClient();
    const gateway = gatewayRef.current;
    const storage = storageRef.current;

    const bootstrap = async () => {
      try {
        const activeUid = await gateway.getActiveAuthUserId();
        if (!activeUid) {
          if (!cancelled) {
            activeUserIdRef.current = null;
            setProfile(null);
          }
          return;
        }

        // Try live profile verification first; if offline, gracefully restore cached IndexedDB profile.
        let resolvedProfile: UserProfile | null = null;
        try {
          resolvedProfile = await gateway.getLiveSessionProfile();
        } catch (err) {
          if (err instanceof CloudAccessRevokedError) {
            if (!cancelled) {
              await forceRevokeSession(activeUid, err.message);
            }
            return;
          }
          const cachedMeta = await storage.getSyncMeta(activeUid);
          const isOnline = typeof navigator === 'undefined' ? true : navigator.onLine;
          if (!isOnline && cachedMeta) {
            resolvedProfile = {
              id: cachedMeta.userId,
              email: cachedMeta.email,
              username: cachedMeta.username,
              fullName: cachedMeta.fullName,
              dateOfBirth: cachedMeta.dateOfBirth,
              progressReplaceVersion: cachedMeta.reconciledReplaceVersion,
              progressReplacedAtIso: cachedMeta.progressReplacedAtIso,
            };
          } else {
            throw err;
          }
        }

        if (!cancelled && resolvedProfile) {
          await activateAuthenticatedUser(resolvedProfile);
        }
      } catch (err) {
        if (!cancelled) {
          const activeUid = activeUserIdRef.current ?? (await gateway.getActiveAuthUserId().catch(() => null));
          if (err instanceof CloudAuthExpiredError) {
            await forceRevokeSession(activeUid, err.message);
          } else {
            activeUserIdRef.current = null;
            setProfile(null);
          }
        }
      } finally {
        if (!cancelled) {
          setIsInitializing(false);
        }
      }
    };

    void bootstrap();

    const { data: authSub } = client.auth.onAuthStateChange((event) => {
      if (event === 'PASSWORD_RECOVERY') {
        setIsPasswordRecoveryMode(true);
        setIsInitializing(false);
        return;
      }
      if (event === 'SIGNED_OUT') {
        activeUserIdRef.current = null;
        setProfile(null);
        setProgressMap(new Map());
        setQuarantinedEdits([]);
        setSyncStatus(DEFAULT_SYNC_SNAPSHOT);
        setAuthExpiredMessage(null);
        setIsPasswordRecoveryMode(false);
        void syncEngineRef.current?.stop();
      }
    });

    return () => {
      cancelled = true;
      authSub.subscription.unsubscribe();
      void syncEngineRef.current?.stop();
    };
  }, [configured, activateAuthenticatedUser, forceRevokeSession]);

  const signUp = useCallback(
    async (params: {
      username: string;
      email: string;
      password: string;
      dateOfBirthIso: string;
    }): Promise<SignUpOutcome> => {
      const gateway = gatewayRef.current;
      if (!gateway) {
        throw new Error('Supabase environment variables are not configured.');
      }
      const outcome = await gateway.signUp(params);
      if (outcome.kind === 'authenticated') {
        await activateAuthenticatedUser(outcome.profile);
      }
      return outcome;
    },
    [activateAuthenticatedUser],
  );

  const signIn = useCallback(
    async (params: { email: string; password: string }): Promise<UserProfile> => {
      const gateway = gatewayRef.current;
      if (!gateway) {
        throw new Error('Supabase environment variables are not configured.');
      }
      const signedInProfile = await gateway.signIn(params);
      setIsPasswordRecoveryMode(false);
      await activateAuthenticatedUser(signedInProfile);
      return signedInProfile;
    },
    [activateAuthenticatedUser],
  );

  const requestPasswordReset = useCallback(async (email: string): Promise<void> => {
    const gateway = gatewayRef.current;
    if (!gateway) {
      throw new Error('Supabase environment variables are not configured.');
    }
    const redirectTo =
      typeof window !== 'undefined' && window.location.origin
        ? `${window.location.origin}/auth`
        : undefined;
    await gateway.sendPasswordResetEmail(email, redirectTo);
  }, []);

  const completePasswordRecovery = useCallback(
    async (newPassword: string): Promise<void> => {
      const gateway = gatewayRef.current;
      if (!gateway) {
        throw new Error('Supabase environment variables are not configured.');
      }
      await gateway.completePasswordRecovery(newPassword);
      setIsPasswordRecoveryMode(false);
      if (typeof window !== 'undefined' && window.location.hash) {
        window.history.replaceState(null, '', window.location.pathname + window.location.search);
      }
      const liveProfile = await gateway.getLiveSessionProfile().catch(() => null);
      if (liveProfile) {
        await activateAuthenticatedUser(liveProfile);
      }
    },
    [activateAuthenticatedUser],
  );

  const cancelPasswordRecovery = useCallback(async (): Promise<void> => {
    setIsPasswordRecoveryMode(false);
    if (typeof window !== 'undefined' && window.location.hash) {
      window.history.replaceState(null, '', window.location.pathname + window.location.search);
    }
    try {
      await gatewayRef.current?.signOut();
    } catch {
      // Ignore best-effort sign-out failure when exiting recovery screen.
    }
    activeUserIdRef.current = null;
    setProfile(null);
  }, []);

  const getLogoutPreflight = useCallback(async (): Promise<LogoutPreflightSummary> => {
    const uid = activeUserIdRef.current;
    const storage = storageRef.current;
    const isOnline = typeof navigator === 'undefined' ? true : navigator.onLine;
    if (!uid || !storage) {
      return { pendingCount: 0, quarantinedCount: 0, isOnline };
    }
    const [pending, quarantined] = await Promise.all([
      storage.getPendingMutationsForUser(uid),
      storage.getQuarantinedEditsForUser(uid),
    ]);
    return {
      pendingCount: pending.length,
      quarantinedCount: quarantined.length,
      isOnline,
    };
  }, []);

  const confirmSignOut = useCallback(
    async (options: {
      syncBeforeSignOut: boolean;
    }): Promise<{ completed: boolean; warning?: string }> => {
      const uid = activeUserIdRef.current;
      const gateway = gatewayRef.current;
      const storage = storageRef.current;
      const engine = syncEngineRef.current;

      if (options.syncBeforeSignOut && uid && engine) {
        const outcome = await engine.synchronizeUser(uid, { forceRetry: true, fullPull: false });
        if (outcome.kind !== 'success') {
          return {
            completed: false,
            warning:
              outcome.kind === 'offline'
                ? 'Still offline — could not upload pending changes before signing out.'
                : outcome.kind === 'auth_expired'
                  ? outcome.reason
                  : outcome.message,
          };
        }
        const remaining = await storage?.getPendingMutationsForUser(uid);
        if (remaining && remaining.length > 0) {
          return {
            completed: false,
            warning: `${remaining.length} pending change(s) could not be uploaded yet.`,
          };
        }
      }

      await engine?.stop();
      try {
        await gateway?.signOut();
      } catch {
        // Proceed with local cleanup even if network signOut fails.
      }
      if (uid && storage) {
        await storage.clearUserOfflineData(uid);
      }

      activeUserIdRef.current = null;
      setProfile(null);
      setProgressMap(new Map());
      setQuarantinedEdits([]);
      setSyncStatus(DEFAULT_SYNC_SNAPSHOT);
      setAuthExpiredMessage(null);
      return { completed: true };
    },
    [],
  );

  const updateProblemStatus = useCallback(
    async (problemId: ProblemId, status: ProblemStatus) => {
      const uid = activeUserIdRef.current;
      const engine = syncEngineRef.current;
      if (!uid || !engine) return;
      await engine.recordLocalEdit({
        userId: uid,
        problemId,
        status,
        dirtyField: SYNC_DIRTY_FIELDS.STATUS,
      });
    },
    [],
  );

  const updateProblemRevisit = useCallback(
    async (problemId: ProblemId, revisit: RevisitStatus) => {
      const uid = activeUserIdRef.current;
      const engine = syncEngineRef.current;
      if (!uid || !engine) return;
      await engine.recordLocalEdit({
        userId: uid,
        problemId,
        revisit,
        dirtyField: SYNC_DIRTY_FIELDS.REVISIT,
      });
    },
    [],
  );

  const updateProblemNotes = useCallback(async (problemId: ProblemId, notes: string) => {
    const uid = activeUserIdRef.current;
    const engine = syncEngineRef.current;
    if (!uid || !engine) return;
    await engine.recordLocalEdit({
      userId: uid,
      problemId,
      notes,
      dirtyField: SYNC_DIRTY_FIELDS.NOTES,
    });
  }, []);

  const syncNow = useCallback(async (fullPull = false): Promise<SyncRunOutcome> => {
    const uid = activeUserIdRef.current;
    const engine = syncEngineRef.current;
    if (!uid || !engine) {
      return { kind: 'transient_failure', message: 'No active account.' };
    }
    return engine.synchronizeUser(uid, { forceRetry: true, fullPull });
  }, []);

  const updateUsername = useCallback(async (newUsername: string) => {
    const uid = activeUserIdRef.current;
    const engine = syncEngineRef.current;
    if (!uid || !engine) throw new Error('Not signed in.');
    await engine.updateUsername(uid, newUsername);
  }, []);

  const changePasswordWithDob = useCallback(
    async (confirmedDobIso: string, newPassword: string) => {
      const gateway = gatewayRef.current;
      if (!gateway) throw new Error('Supabase is not configured.');
      await gateway.verifyDobAndChangePassword(confirmedDobIso, newPassword);
    },
    [],
  );

  const reapplySupersededOfflineEdits = useCallback(async (): Promise<number> => {
    const uid = activeUserIdRef.current;
    const engine = syncEngineRef.current;
    if (!uid || !engine) return 0;
    return engine.reapplyQuarantinedOfflineEdits(uid);
  }, []);

  const discardSupersededOfflineEdits = useCallback(async (): Promise<void> => {
    const uid = activeUserIdRef.current;
    const engine = syncEngineRef.current;
    if (!uid || !engine) return;
    await engine.discardQuarantinedOfflineEdits(uid);
  }, []);

  const prepareBackupExport = useCallback(
    async (includeDateOfBirth: boolean): Promise<PreparedWebBackupExport> => {
      if (!profile || !backupEngineRef.current) {
        throw new Error('You must be signed in to export a backup.');
      }
      return backupEngineRef.current.prepareBackupExport({
        profile,
        includeDateOfBirth,
      });
    },
    [profile],
  );

  const validateBackupJson = useCallback(
    async (rawJson: string): Promise<BackupValidationResult> => {
      if (!profile || !backupEngineRef.current) {
        return { kind: 'invalid', errorMessage: 'You must be signed in to validate a backup.' };
      }
      return backupEngineRef.current.validateBackupJson({
        profile,
        rawJson,
      });
    },
    [profile],
  );

  const restoreBackupFromPreview = useCallback(
    async (
      preview: BackupRestorePreview,
      mode: RestoreMode,
    ): Promise<WebBackupRestoreOutcome> => {
      if (!profile || !backupEngineRef.current) {
        return { kind: 'failure', message: 'You must be signed in to restore a backup.' };
      }
      const outcome = await backupEngineRef.current.restoreFromPreview({
        profile,
        preview,
        mode,
      });
      await loadLocalStateForUser(profile.id);
      if (outcome.kind === 'success' && outcome.newReplaceVersion) {
        setProfile((prev) =>
          prev ? { ...prev, progressReplaceVersion: outcome.newReplaceVersion! } : prev,
        );
      }
      return outcome;
    },
    [profile, loadLocalStateForUser],
  );

  const analytics = useMemo(
    () => computeDashboardAnalytics(masterProblems, progressMap),
    [masterProblems, progressMap],
  );

  const badgeSummary = useMemo(
    () => evaluateBadgeCollection(masterProblems, progressMap),
    [masterProblems, progressMap],
  );

  const value = useMemo<AppContextValue>(
    () => ({
      isConfigured: configured,
      isInitializing,
      profile,
      masterProblems,
      masterProblemsLoading,
      masterProblemsError,
      progressMap,
      quarantinedEdits,
      analytics,
      badgeSummary,
      syncStatus,
      authExpiredMessage,
      accessNotice,
      clearAccessNotice,
      isPasswordRecoveryMode,
      signUp,
      signIn,
      requestPasswordReset,
      completePasswordRecovery,
      cancelPasswordRecovery,
      getLogoutPreflight,
      confirmSignOut,
      updateProblemStatus,
      updateProblemRevisit,
      updateProblemNotes,
      syncNow,
      reloadMasterProblems: loadMasterProblems,
      updateUsername,
      changePasswordWithDob,
      reapplySupersededOfflineEdits,
      discardSupersededOfflineEdits,
      prepareBackupExport,
      validateBackupJson,
      restoreBackupFromPreview,
    }),
    [
      configured,
      isInitializing,
      profile,
      masterProblems,
      masterProblemsLoading,
      masterProblemsError,
      progressMap,
      quarantinedEdits,
      analytics,
      badgeSummary,
      syncStatus,
      authExpiredMessage,
      accessNotice,
      clearAccessNotice,
      isPasswordRecoveryMode,
      signUp,
      signIn,
      requestPasswordReset,
      completePasswordRecovery,
      cancelPasswordRecovery,
      getLogoutPreflight,
      confirmSignOut,
      updateProblemStatus,
      updateProblemRevisit,
      updateProblemNotes,
      syncNow,
      loadMasterProblems,
      updateUsername,
      changePasswordWithDob,
      reapplySupersededOfflineEdits,
      discardSupersededOfflineEdits,
      prepareBackupExport,
      validateBackupJson,
      restoreBackupFromPreview,
    ],
  );

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
}

export function useApp(): AppContextValue {
  const ctx = useContext(AppContext);
  if (!ctx) {
    throw new Error('useApp must be used inside AppProvider');
  }
  return ctx;
}
