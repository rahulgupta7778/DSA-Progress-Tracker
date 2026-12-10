import React, { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import {
  AlertCircle,
  CheckCircle2,
  KeyRound,
  Loader2,
  RefreshCw,
  Shield,
  UserCheck,
} from 'lucide-react';
import { AndroidAppDownloadCard } from '../components/AndroidAppDownloadCard';
import { useApp } from '../context/AppContext';
import {
  normalizeUsername,
  validateCloudPassword,
  validateDateOfBirthIso,
  validateUsername,
} from '../domain/validators';

export function ProfilePage() {
  const { profile, syncStatus, syncNow, updateUsername, changePasswordWithDob } = useApp();
  const location = useLocation();

  // Edit username state
  const [usernameInput, setUsernameInput] = useState(profile?.username ?? '');
  const [usernameBusy, setUsernameBusy] = useState(false);
  const [usernameError, setUsernameError] = useState<string | null>(null);
  const [usernameSuccess, setUsernameSuccess] = useState<string | null>(null);

  // Change password (DOB-verified) state
  const [confirmDob, setConfirmDob] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordBusy, setPasswordBusy] = useState(false);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [passwordSuccess, setPasswordSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (profile?.username) {
      setUsernameInput(profile.username);
    }
  }, [profile?.username]);

  useEffect(() => {
    if (location.hash === '#android-app') {
      document.getElementById('android-app')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }, [location.hash]);

  const handleSaveUsername = async (e: React.FormEvent) => {
    e.preventDefault();
    setUsernameError(null);
    setUsernameSuccess(null);

    const normalized = normalizeUsername(usernameInput);
    const err = validateUsername(normalized);
    if (err) {
      setUsernameError(err);
      return;
    }
    if (normalized === profile?.username) {
      setUsernameSuccess('Username is already up to date.');
      return;
    }

    setUsernameBusy(true);
    try {
      await updateUsername(normalized);
      setUsernameSuccess('Username updated and synchronized across connected devices.');
    } catch (e2) {
      setUsernameError(e2 instanceof Error ? e2.message : 'Unable to update username.');
    } finally {
      setUsernameBusy(false);
    }
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setPasswordError(null);
    setPasswordSuccess(null);

    const dobErr = validateDateOfBirthIso(confirmDob);
    if (dobErr) {
      setPasswordError(dobErr);
      return;
    }
    const pwdErr = validateCloudPassword(newPassword);
    if (pwdErr) {
      setPasswordError(pwdErr);
      return;
    }
    if (newPassword !== confirmPassword) {
      setPasswordError('New password and confirmation do not match.');
      return;
    }

    setPasswordBusy(true);
    try {
      await changePasswordWithDob(confirmDob.trim(), newPassword);
      setConfirmDob('');
      setNewPassword('');
      setConfirmPassword('');
      setPasswordSuccess('Password updated successfully.');
    } catch (e2) {
      setPasswordError(e2 instanceof Error ? e2.message : 'Unable to change password.');
    } finally {
      setPasswordBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Profile &amp; Sync Settings</h1>
        <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
          Account details and synchronization status shared with your Android DSA Tracker app.
        </p>
      </div>

      {/* Account Overview + Sync Diagnostics */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <section
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '30ms',
          }}
        >
          <div className="flex items-center gap-2">
            <UserCheck className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
            <h2 className="text-base font-semibold">Account Information</h2>
          </div>

          <dl className="space-y-3 text-sm">
            <ProfileRow label="Username" value={`@${profile?.username ?? '—'}`} />
            <ProfileRow label="Email" value={profile?.email ?? '—'} />
            <ProfileRow label="Date of Birth" value={profile?.dateOfBirth || 'Not set'} />
          </dl>
        </section>

        <section
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '80ms',
          }}
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <Shield className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
              <h2 className="text-base font-semibold">Real-Time Synchronization</h2>
            </div>

            <button
              type="button"
              onClick={() => void syncNow(true)}
              disabled={syncStatus.isSyncing || !syncStatus.isOnline}
              className="dsa-btn-tactile inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer disabled:opacity-45"
              style={{
                borderColor: 'var(--border-strong)',
                backgroundColor: 'var(--bg-surface-subtle)',
              }}
            >
              <RefreshCw className={`h-3.5 w-3.5 ${syncStatus.isSyncing ? 'animate-spin' : ''}`} />
              Full Reconcile
            </button>
          </div>

          <dl className="space-y-3 text-sm">
            <ProfileRow label="Sync Status" value={syncStatus.status} />
            <ProfileRow label="Realtime Channel" value={syncStatus.realtimeState} />
            <ProfileRow label="Pending Uploads" value={String(syncStatus.pendingCount)} mono />
            <ProfileRow
              label="Last Synced"
              value={
                syncStatus.lastSyncedAtMs
                  ? new Date(syncStatus.lastSyncedAtMs).toLocaleString()
                  : 'Not yet synced'
              }
            />
          </dl>
        </section>
      </div>

      {/* Edit Username & Change Password */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <section
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '130ms',
          }}
        >
          <h2 className="text-base font-semibold">Edit Username</h2>
          <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
            Updates your profile username across all connected devices.
          </p>

          <form onSubmit={(e) => void handleSaveUsername(e)} className="space-y-3">
            <div>
              <label htmlFor="profile-username-input" className="block text-xs font-medium mb-1.5">
                Username
              </label>
              <input
                id="profile-username-input"
                type="text"
                required
                value={usernameInput}
                onChange={(e) => setUsernameInput(e.target.value)}
                className="w-full rounded-lg border px-3.5 py-2 text-sm focus:outline-none"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              />
            </div>

            {usernameError && (
              <div
                className="flex items-start gap-2 rounded-lg p-2.5 text-xs"
                style={{
                  backgroundColor: 'var(--status-error-bg)',
                  color: 'var(--status-error-fg)',
                }}
              >
                <AlertCircle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <span>{usernameError}</span>
              </div>
            )}

            {usernameSuccess && (
              <div
                className="flex items-start gap-2 rounded-lg p-2.5 text-xs"
                style={{
                  backgroundColor: 'var(--status-done-bg)',
                  color: 'var(--status-done-fg)',
                }}
              >
                <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <span>{usernameSuccess}</span>
              </div>
            )}

            <button
              type="submit"
              disabled={usernameBusy}
              className="inline-flex items-center gap-2 rounded-xl px-4 py-2 text-xs font-semibold text-white cursor-pointer disabled:opacity-50"
              style={{ backgroundColor: 'var(--accent-primary)' }}
            >
              {usernameBusy && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
              {usernameBusy ? 'Saving...' : 'Save Username'}
            </button>
          </form>
        </section>

        <section
          className="dsa-card-interactive animate-card-enter rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            animationDelay: '180ms',
          }}
        >
          <div className="flex items-center gap-2">
            <KeyRound className="h-4 w-4" style={{ color: 'var(--accent-primary)' }} />
            <h2 className="text-base font-semibold">Change Password</h2>
          </div>
          <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
            Confirm your registered Date of Birth to update your account password.
          </p>

          <form onSubmit={(e) => void handleChangePassword(e)} className="space-y-3">
            <div>
              <label htmlFor="pwd-confirm-dob" className="block text-xs font-medium mb-1">
                Registered Date of Birth
              </label>
              <input
                id="pwd-confirm-dob"
                type="date"
                required
                value={confirmDob}
                onChange={(e) => setConfirmDob(e.target.value)}
                className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="pwd-new" className="block text-xs font-medium mb-1">
                  New Password
                </label>
                <input
                  id="pwd-new"
                  type="password"
                  required
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="Min. 6 characters"
                  className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <div>
                <label htmlFor="pwd-confirm" className="block text-xs font-medium mb-1">
                  Confirm New Password
                </label>
                <input
                  id="pwd-confirm"
                  type="password"
                  required
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="Repeat password"
                  className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>
            </div>

            {passwordError && (
              <div
                className="flex items-start gap-2 rounded-lg p-2.5 text-xs"
                style={{
                  backgroundColor: 'var(--status-error-bg)',
                  color: 'var(--status-error-fg)',
                }}
              >
                <AlertCircle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <span>{passwordError}</span>
              </div>
            )}

            {passwordSuccess && (
              <div
                className="flex items-start gap-2 rounded-lg p-2.5 text-xs"
                style={{
                  backgroundColor: 'var(--status-done-bg)',
                  color: 'var(--status-done-fg)',
                }}
              >
                <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                <span>{passwordSuccess}</span>
              </div>
            )}

            <button
              type="submit"
              disabled={passwordBusy || !syncStatus.isOnline}
              className="inline-flex items-center gap-2 rounded-xl px-4 py-2 text-xs font-semibold text-white cursor-pointer disabled:opacity-50"
              style={{ backgroundColor: 'var(--accent-primary)' }}
            >
              {passwordBusy && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
              {passwordBusy ? 'Updating Password...' : 'Update Password'}
            </button>
          </form>
        </section>
      </div>

      {/* Android Mobile App (APK) Download & Update Status */}
      <AndroidAppDownloadCard variant="full" />

      {/* About Application */}
      <section
        className="dsa-surface-smooth rounded-2xl border p-6 space-y-4"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <h2 className="text-base font-semibold">About Application</h2>
        <dl className="space-y-3 text-sm">
          <ProfileRow label="Application" value="DSA Tracker" />
          <ProfileRow label="Developed by" value="Rahul Gupta" />
        </dl>
      </section>
    </div>
  );
}

function ProfileRow({
  label,
  value,
  mono = false,
}: {
  label: string;
  value: string;
  mono?: boolean;
}) {
  return (
    <div
      className="flex items-center justify-between gap-4 border-b pb-2.5 last:border-b-0 last:pb-0"
      style={{ borderColor: 'var(--border-subtle)' }}
    >
      <dt className="text-xs" style={{ color: 'var(--text-secondary)' }}>
        {label}
      </dt>
      <dd className={`text-xs font-medium truncate ${mono ? 'font-mono-code' : ''}`}>{value}</dd>
    </div>
  );
}
