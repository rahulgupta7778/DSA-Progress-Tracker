import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import {
  BookmarkCheck,
  HardDriveDownload,
  LayoutDashboard,
  ListChecks,
  LogOut,
  Menu,
  Monitor,
  Moon,
  ShieldAlert,
  Smartphone,
  Sun,
  Trophy,
  User,
  X,
} from 'lucide-react';
import { useAndroidRelease } from '../context/AndroidReleaseContext';
import { useApp, type LogoutPreflightSummary } from '../context/AppContext';
import { useTheme } from '../context/ThemeContext';
import { AndroidUpdateBanner } from './AndroidUpdateBanner';
import { BrandLogo } from './BrandLogo';
import { SyncStatusPill } from './SyncStatusPill';
import { SupersededEditsBanner } from './SupersededEditsBanner';

export function AppLayout() {
  const {
    profile,
    masterProblems,
    quarantinedEdits,
    analytics,
    badgeSummary,
    syncStatus,
    authExpiredMessage,
    syncNow,
    getLogoutPreflight,
    confirmSignOut,
    reapplySupersededOfflineEdits,
    discardSupersededOfflineEdits,
  } = useApp();
  const { mode, cycleMode } = useTheme();
  const { release: androidRelease, hasUnseenUpdate } = useAndroidRelease();
  const location = useLocation();

  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [logoutModal, setLogoutModal] = useState<LogoutPreflightSummary | null>(null);
  const [logoutBusy, setLogoutBusy] = useState(false);
  const [logoutError, setLogoutError] = useState<string | null>(null);

  useEffect(() => {
    if (!logoutModal && !mobileNavOpen) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      if (logoutModal && !logoutBusy) {
        setLogoutModal(null);
      } else if (mobileNavOpen) {
        setMobileNavOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [logoutModal, logoutBusy, mobileNavOpen]);

  const openLogoutModal = async () => {
    setLogoutError(null);
    const summary = await getLogoutPreflight();
    setLogoutModal(summary);
  };

  const executeLogout = async (syncBeforeSignOut: boolean) => {
    setLogoutBusy(true);
    setLogoutError(null);
    try {
      const result = await confirmSignOut({ syncBeforeSignOut });
      if (result.completed) {
        setLogoutModal(null);
      } else if (result.warning) {
        setLogoutError(result.warning);
      }
    } finally {
      setLogoutBusy(false);
    }
  };

  const navItems = [
    { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard },
    { to: '/problems', label: 'Problems', icon: ListChecks, badge: `${analytics.completedProblems}/${analytics.totalProblems || 502}` },
    {
      to: '/revisit',
      label: 'Revisit Queue',
      icon: BookmarkCheck,
      badge: analytics.revisitActionableCount > 0 ? String(analytics.revisitActionableCount) : undefined,
    },
    {
      to: '/badges',
      label: 'Badges',
      icon: Trophy,
      badge: badgeSummary.totalCount > 0 ? `${badgeSummary.unlockedCount}/${badgeSummary.totalCount}` : undefined,
    },
    { to: '/backup', label: 'Backup & Restore', icon: HardDriveDownload },
    { to: '/profile', label: 'Profile', icon: User },
  ];

  const ThemeIcon = mode === 'dark' ? Moon : mode === 'light' ? Sun : Monitor;
  const themeLabel = mode === 'dark' ? 'Dark' : mode === 'light' ? 'Light' : 'System';

  const SidebarContent = ({ onNavigate }: { onNavigate?: () => void }) => (
    <div className="flex h-full flex-col">
      {/* Brand */}
      <div
        className="flex items-center gap-2.5 border-b px-5 py-4"
        style={{ borderColor: 'var(--border-subtle)' }}
      >
        <BrandLogo size="md" />
        <div className="min-w-0">
          <div className="text-sm font-bold tracking-tight">DSA Tracker</div>
          <div className="truncate text-xs" style={{ color: 'var(--text-secondary)' }}>
            @{profile?.username ?? 'account'}
          </div>
        </div>
      </div>

      {/* Navigation links */}
      <nav className="flex-1 space-y-1 p-3" aria-label="Main navigation">
        {navItems.map((item) => {
          const Icon = item.icon;
          return (
            <NavLink
              key={item.to}
              to={item.to}
              onClick={onNavigate}
              className={({ isActive }) =>
                `group relative flex items-center justify-between gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition-all duration-200 ${
                  isActive ? '' : 'hover:bg-[var(--bg-surface-subtle)]'
                }`
              }
              style={({ isActive }) =>
                isActive
                  ? {
                      backgroundColor: 'var(--accent-container)',
                      color: 'var(--accent-on-container)',
                    }
                  : {
                      color: 'var(--text-secondary)',
                    }
              }
            >
              {({ isActive }) => (
                <>
                  <span
                    aria-hidden="true"
                    className="absolute left-0 top-1/2 -translate-y-1/2 w-[3px] rounded-r-full transition-all duration-200"
                    style={{
                      height: isActive ? '20px' : '0px',
                      opacity: isActive ? 1 : 0,
                      backgroundColor: 'var(--accent-primary)',
                    }}
                  />
                  <span className="flex items-center gap-2.5">
                    <Icon
                      className={`h-4 w-4 shrink-0 transition-transform duration-200 ${
                        isActive ? 'scale-105' : 'group-hover:scale-105'
                      }`}
                    />
                    {item.label}
                  </span>
                  {item.badge && (
                    <span
                      className="rounded-full px-2 py-0.5 text-[11px] font-mono-code font-medium transition-colors duration-200"
                      style={{
                        backgroundColor: 'var(--bg-surface)',
                        color: 'var(--text-secondary)',
                      }}
                    >
                      {item.badge}
                    </span>
                  )}
                </>
              )}
            </NavLink>
          );
        })}
      </nav>

      {/* Bottom controls */}
      <div
        className="border-t p-3 space-y-2"
        style={{ borderColor: 'var(--border-subtle)' }}
      >
        <NavLink
          to="/profile#android-app"
          onClick={onNavigate}
          className="flex w-full items-center justify-between rounded-lg border px-3 py-2 text-xs font-medium transition-colors"
          style={{
            borderColor: hasUnseenUpdate ? 'var(--accent-primary)' : 'var(--border-subtle)',
            backgroundColor: hasUnseenUpdate ? 'var(--accent-container)' : 'var(--bg-surface-subtle)',
            color: hasUnseenUpdate ? 'var(--accent-on-container)' : 'var(--text-primary)',
          }}
        >
          <span className="inline-flex items-center gap-2">
            <Smartphone className="h-3.5 w-3.5" />
            Android APK
          </span>
          <span
            className="font-mono-code text-[11px]"
            style={{ color: hasUnseenUpdate ? 'var(--accent-primary)' : 'var(--text-secondary)' }}
          >
            {hasUnseenUpdate ? 'New' : androidRelease?.version ?? 'Get'}
          </span>
        </NavLink>

        <button
          type="button"
          onClick={cycleMode}
          className="dsa-btn-tactile flex w-full items-center justify-between rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer"
          style={{
            borderColor: 'var(--border-subtle)',
            backgroundColor: 'var(--bg-surface-subtle)',
            color: 'var(--text-primary)',
          }}
        >
          <span className="inline-flex items-center gap-2">
            <ThemeIcon key={mode} className="h-3.5 w-3.5 animate-dsa-pop" />
            Theme
          </span>
          <span style={{ color: 'var(--text-secondary)' }}>{themeLabel}</span>
        </button>

        <button
          type="button"
          onClick={() => void openLogoutModal()}
          className="dsa-btn-tactile flex w-full items-center gap-2 rounded-lg px-3 py-2 text-xs font-medium transition-colors cursor-pointer"
          style={{ color: 'var(--status-error-fg)' }}
        >
          <LogOut className="h-3.5 w-3.5" />
          Sign Out
        </button>

        <p
          className="pt-1 text-center text-[11px]"
          style={{ color: 'var(--text-secondary)' }}
        >
          Developed by Rahul Gupta
        </p>
      </div>
    </div>
  );

  return (
    <div className="dsa-surface-smooth flex min-h-screen" style={{ backgroundColor: 'var(--bg-canvas)' }}>
      {/* Desktop sidebar */}
      <aside
        className="dsa-surface-smooth hidden lg:fixed lg:inset-y-0 lg:flex lg:w-64 lg:flex-col border-r"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <SidebarContent />
      </aside>

      {/* Mobile slide-over nav */}
      {mobileNavOpen && (
        <div
          className="animate-backdrop-in fixed inset-0 z-50 flex lg:hidden bg-black/40 backdrop-blur-[1px]"
          onClick={() => setMobileNavOpen(false)}
        >
          <div
            className="animate-drawer-left relative flex w-72 max-w-[85vw] flex-col border-r shadow-xl"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
            onClick={(e) => e.stopPropagation()}
          >
            <button
              type="button"
              onClick={() => setMobileNavOpen(false)}
              className="absolute right-3 top-3.5 inline-flex h-8 w-8 items-center justify-center rounded-lg"
              style={{ color: 'var(--text-secondary)' }}
              aria-label="Close navigation menu"
            >
              <X className="h-4 w-4" />
            </button>
            <SidebarContent onNavigate={() => setMobileNavOpen(false)} />
          </div>
        </div>
      )}

      {/* Main area */}
      <div className="flex flex-1 flex-col lg:pl-64 min-w-0">
        {/* Top bar */}
        <header
          className="dsa-surface-smooth sticky top-0 z-30 flex items-center justify-between gap-4 border-b px-4 py-3 sm:px-6"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileNavOpen(true)}
              className="inline-flex h-9 w-9 items-center justify-center rounded-lg border lg:hidden cursor-pointer"
              style={{
                borderColor: 'var(--border-subtle)',
                color: 'var(--text-primary)',
              }}
              aria-label="Open navigation menu"
            >
              <Menu className="h-4 w-4" />
            </button>
            <div className="flex items-center gap-2 lg:hidden min-w-0">
              <BrandLogo size="sm" />
              <div className="text-sm font-semibold truncate">DSA Tracker</div>
            </div>
            <div className="hidden lg:flex items-center gap-2 text-xs" style={{ color: 'var(--text-secondary)' }}>
              <span className="font-mono-code">
                {analytics.completedProblems}/{analytics.totalProblems || 502} Done
              </span>
            </div>
          </div>

          <SyncStatusPill
            snapshot={syncStatus}
            onSyncNow={() => void syncNow(false)}
          />
        </header>

        {/* Main content */}
        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-6 space-y-5">
          {authExpiredMessage && (
            <div
              className="flex flex-wrap items-center justify-between gap-3 rounded-xl border p-4 text-sm"
              style={{
                backgroundColor: 'var(--status-error-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-error-fg)',
              }}
              role="alert"
            >
              <div className="flex items-center gap-2.5">
                <ShieldAlert className="h-5 w-5 shrink-0" />
                <span>{authExpiredMessage}</span>
              </div>
              <button
                type="button"
                onClick={() => void openLogoutModal()}
                className="rounded-lg px-3 py-1.5 text-xs font-semibold text-white cursor-pointer"
                style={{ backgroundColor: 'var(--status-error-fg)' }}
              >
                Sign In Again
              </button>
            </div>
          )}

          <SupersededEditsBanner
            edits={quarantinedEdits}
            masterProblems={masterProblems}
            onReapply={reapplySupersededOfflineEdits}
            onDiscard={discardSupersededOfflineEdits}
          />

          <AndroidUpdateBanner />

          <div key={location.pathname} className="animate-page-enter">
            <Outlet />
          </div>
        </main>
      </div>

      {/* Safe Logout Confirmation Modal */}
      {logoutModal && (
        <div
          className="animate-backdrop-in fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[1px]"
          onClick={() => !logoutBusy && setLogoutModal(null)}
          role="dialog"
          aria-modal="true"
          aria-labelledby="logout-confirm-title"
        >
          <div
            className="animate-modal-in w-full max-w-md rounded-2xl border p-6 shadow-xl space-y-4"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
            onClick={(e) => e.stopPropagation()}
          >
            <h3 id="logout-confirm-title" className="text-base font-semibold">
              Sign out of DSA Tracker?
            </h3>

            {logoutModal.pendingCount > 0 || logoutModal.quarantinedCount > 0 ? (
              <div
                className="rounded-xl border p-3.5 text-xs space-y-1.5"
                style={{
                  backgroundColor: 'var(--status-tried-bg)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--status-tried-fg)',
                }}
              >
                <p className="font-semibold">Unsynchronized local changes detected</p>
                {logoutModal.pendingCount > 0 && (
                  <p>
                    &bull; {logoutModal.pendingCount} pending progress edit
                    {logoutModal.pendingCount === 1 ? '' : 's'} have not been synced yet.
                  </p>
                )}
                {logoutModal.quarantinedCount > 0 && (
                  <p>
                    &bull; {logoutModal.quarantinedCount} superseded offline edit
                    {logoutModal.quarantinedCount === 1 ? '' : 's'} are waiting for review.
                  </p>
                )}
                <p>
                  Signing out clears this browser&apos;s local cache for your privacy. Sync first to
                  avoid losing unsaved edits.
                </p>
              </div>
            ) : (
              <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
                All progress is synchronized. Signing out will clear your cached progress from this
                browser.
              </p>
            )}

            {logoutError && (
              <p className="text-xs font-medium" style={{ color: 'var(--status-error-fg)' }}>
                {logoutError}
              </p>
            )}

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <button
                type="button"
                disabled={logoutBusy}
                onClick={() => setLogoutModal(null)}
                className="rounded-lg border px-3.5 py-2 text-xs font-medium cursor-pointer"
                style={{
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              >
                Cancel
              </button>

              {logoutModal.pendingCount > 0 && logoutModal.isOnline && (
                <button
                  type="button"
                  disabled={logoutBusy}
                  onClick={() => void executeLogout(true)}
                  className="rounded-lg px-3.5 py-2 text-xs font-semibold text-white cursor-pointer disabled:opacity-50"
                  style={{ backgroundColor: 'var(--accent-primary)' }}
                >
                  {logoutBusy ? 'Syncing...' : 'Sync & Sign Out'}
                </button>
              )}

              <button
                type="button"
                disabled={logoutBusy}
                onClick={() => void executeLogout(false)}
                className="rounded-lg px-3.5 py-2 text-xs font-semibold text-white cursor-pointer disabled:opacity-50"
                style={{ backgroundColor: 'var(--status-error-fg)' }}
              >
                {logoutModal.pendingCount > 0 || logoutModal.quarantinedCount > 0
                  ? 'Discard Local & Sign Out'
                  : 'Sign Out'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
