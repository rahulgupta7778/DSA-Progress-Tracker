import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { AlertCircle, ArrowLeft, CheckCircle2, Eye, EyeOff, Loader2 } from 'lucide-react';
import { AndroidAppDownloadCard } from '../components/AndroidAppDownloadCard';
import { BrandLogo } from '../components/BrandLogo';
import { useApp } from '../context/AppContext';
import {
  normalizeEmail,
  normalizeUsername,
  validateCloudPassword,
  validateDateOfBirthIso,
  validateEmail,
  validateUsername,
} from '../domain/validators';

type AuthTab = 'signin' | 'signup' | 'forgot';

export function AuthPage() {
  const {
    isConfigured,
    signIn,
    signUp,
    requestPasswordReset,
    completePasswordRecovery,
    cancelPasswordRecovery,
    isPasswordRecoveryMode,
    accessNotice,
    clearAccessNotice,
  } = useApp();
  const [searchParams] = useSearchParams();
  const initialMode = searchParams.get('mode') === 'signup' ? 'signup' : 'signin';
  const [tab, setTab] = useState<AuthTab>(initialMode);

  useEffect(() => {
    const requested = searchParams.get('mode');
    if (requested === 'signup') {
      setTab('signup');
    } else if (requested === 'signin') {
      setTab('signin');
    }
  }, [searchParams]);

  // Sign In fields (Email, Password)
  const [loginEmail, setLoginEmail] = useState('');
  const [loginPassword, setLoginPassword] = useState('');

  // Forgot Password / Recovery fields
  const [resetEmail, setResetEmail] = useState('');
  const [newRecoveryPassword, setNewRecoveryPassword] = useState('');
  const [confirmRecoveryPassword, setConfirmRecoveryPassword] = useState('');

  // Create Account fields (strictly Username, Email, Password, Date of Birth — NO Full Name!)
  const [regUsername, setRegUsername] = useState('');
  const [regEmail, setRegEmail] = useState('');
  const [regPassword, setRegPassword] = useState('');
  const [regDob, setRegDob] = useState('');

  const [showPassword, setShowPassword] = useState(false);
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [infoMessage, setInfoMessage] = useState<string | null>(null);

  const switchTab = (next: AuthTab) => {
    setTab(next);
    setErrorMessage(null);
    setInfoMessage(null);
    clearAccessNotice();
    if (next === 'forgot' && !resetEmail && loginEmail) {
      setResetEmail(loginEmail);
    }
  };

  const handleSignIn = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setInfoMessage(null);
    clearAccessNotice();

    const emailErr = validateEmail(loginEmail);
    if (emailErr) {
      setErrorMessage(emailErr);
      return;
    }
    if (!loginPassword) {
      setErrorMessage('Password is required.');
      return;
    }

    setBusy(true);
    try {
      await signIn({
        email: normalizeEmail(loginEmail),
        password: loginPassword,
      });
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Unable to sign in right now.');
    } finally {
      setBusy(false);
    }
  };

  const handleSignUp = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setInfoMessage(null);
    clearAccessNotice();

    const usernameErr = validateUsername(regUsername);
    if (usernameErr) {
      setErrorMessage(usernameErr);
      return;
    }
    const emailErr = validateEmail(regEmail);
    if (emailErr) {
      setErrorMessage(emailErr);
      return;
    }
    const passwordErr = validateCloudPassword(regPassword);
    if (passwordErr) {
      setErrorMessage(passwordErr);
      return;
    }
    const dobErr = validateDateOfBirthIso(regDob);
    if (dobErr) {
      setErrorMessage(dobErr);
      return;
    }

    setBusy(true);
    try {
      const outcome = await signUp({
        username: normalizeUsername(regUsername),
        email: normalizeEmail(regEmail),
        password: regPassword,
        dateOfBirthIso: regDob.trim(),
      });
      if (outcome.kind === 'email_verification_required') {
        setInfoMessage(outcome.message);
        setLoginEmail(outcome.email);
        setTab('signin');
      }
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Unable to create account right now.');
    } finally {
      setBusy(false);
    }
  };

  const handleRequestPasswordReset = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setInfoMessage(null);
    clearAccessNotice();

    const emailErr = validateEmail(resetEmail);
    if (emailErr) {
      setErrorMessage(emailErr);
      return;
    }

    setBusy(true);
    try {
      await requestPasswordReset(normalizeEmail(resetEmail));
      setInfoMessage(
        'If an approved account exists for that email, a password reset link has been sent. Check your inbox and spam folder.',
      );
      setLoginEmail(normalizeEmail(resetEmail));
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Unable to send reset email right now.');
    } finally {
      setBusy(false);
    }
  };

  const handleCompletePasswordRecovery = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);
    setInfoMessage(null);

    const passwordErr = validateCloudPassword(newRecoveryPassword);
    if (passwordErr) {
      setErrorMessage(passwordErr);
      return;
    }
    if (newRecoveryPassword !== confirmRecoveryPassword) {
      setErrorMessage('Passwords do not match.');
      return;
    }

    setBusy(true);
    try {
      await completePasswordRecovery(newRecoveryPassword);
      setNewRecoveryPassword('');
      setConfirmRecoveryPassword('');
      setInfoMessage('Password updated successfully. You can now sign in with your new password.');
      setTab('signin');
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Unable to update password right now.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div
      className="flex min-h-screen items-center justify-center p-4"
      style={{ backgroundColor: 'var(--bg-canvas)' }}
    >
      <div className="w-full max-w-md space-y-5">
        {!isPasswordRecoveryMode && (
          <div>
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 text-xs font-medium transition-opacity hover:opacity-80"
              style={{ color: 'var(--text-secondary)' }}
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              Back to Home
            </Link>
          </div>
        )}

        {/* Brand header */}
        <div className="text-center space-y-2.5">
          <Link to="/" className="inline-block">
            <BrandLogo size="lg" className="mx-auto" />
          </Link>
          <h1 className="text-2xl font-bold tracking-tight">DSA Tracker</h1>
          <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
            Your DSA Journey, Organized.
          </p>
        </div>

        {!isConfigured && (
          <div
            className="rounded-xl border p-4 text-xs space-y-2"
            style={{
              backgroundColor: 'var(--status-error-bg)',
              borderColor: 'var(--border-strong)',
              color: 'var(--status-error-fg)',
            }}
          >
            <p className="font-semibold">Supabase environment variables missing</p>
            <p>
              Copy <code className="font-mono-code">web/.env.example</code> to{' '}
              <code className="font-mono-code">web/.env</code> and set{' '}
              <code className="font-mono-code">VITE_SUPABASE_URL</code> and{' '}
              <code className="font-mono-code">VITE_SUPABASE_ANON_KEY</code> from your existing
              Android DSA Tracker Supabase project, then restart the Vite dev server.
            </p>
          </div>
        )}

        {/* Auth card */}
        <div
          className="rounded-2xl border p-6 shadow-xs space-y-5"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          {/* Tabs (hidden during active password recovery link flow) */}
          {!isPasswordRecoveryMode && (
            <div
              className="grid grid-cols-2 rounded-xl p-1"
              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
            >
              <button
                type="button"
                onClick={() => switchTab('signin')}
                className="rounded-lg py-2 text-sm font-medium transition-colors cursor-pointer"
                style={
                  tab === 'signin' || tab === 'forgot'
                    ? {
                        backgroundColor: 'var(--bg-surface)',
                        color: 'var(--text-primary)',
                      }
                    : { color: 'var(--text-secondary)' }
                }
              >
                Sign In
              </button>
              <button
                type="button"
                onClick={() => switchTab('signup')}
                className="rounded-lg py-2 text-sm font-medium transition-colors cursor-pointer"
                style={
                  tab === 'signup'
                    ? {
                        backgroundColor: 'var(--bg-surface)',
                        color: 'var(--text-primary)',
                      }
                    : { color: 'var(--text-secondary)' }
                }
              >
                Create Account
              </button>
            </div>
          )}

          {(errorMessage || accessNotice) && (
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
              <span>{errorMessage ?? accessNotice}</span>
            </div>
          )}

          {infoMessage && (
            <div
              className="flex items-start gap-2 rounded-xl border p-3 text-xs"
              style={{
                backgroundColor: 'var(--status-done-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-done-fg)',
              }}
            >
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{infoMessage}</span>
            </div>
          )}

          {isPasswordRecoveryMode ? (
            <form onSubmit={(e) => void handleCompletePasswordRecovery(e)} className="space-y-4">
              <div className="space-y-1">
                <h2 className="text-base font-semibold">Set a New Password</h2>
                <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                  Enter a new password for your DSA Tracker account.
                </p>
              </div>

              <div>
                <label htmlFor="recovery-new-password" className="block text-xs font-medium mb-1.5">
                  New Password
                </label>
                <div className="relative">
                  <input
                    id="recovery-new-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    required
                    value={newRecoveryPassword}
                    onChange={(e) => setNewRecoveryPassword(e.target.value)}
                    placeholder="At least 6 characters"
                    className="w-full rounded-lg border px-3.5 py-2.5 pr-10 text-sm focus:outline-none"
                    style={{
                      backgroundColor: 'var(--bg-surface-subtle)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-primary)',
                    }}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((p) => !p)}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 cursor-pointer"
                    style={{ color: 'var(--text-secondary)' }}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                  >
                    {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
              </div>

              <div>
                <label htmlFor="recovery-confirm-password" className="block text-xs font-medium mb-1.5">
                  Confirm New Password
                </label>
                <input
                  id="recovery-confirm-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="new-password"
                  required
                  value={confirmRecoveryPassword}
                  onChange={(e) => setConfirmRecoveryPassword(e.target.value)}
                  placeholder="Re-enter your new password"
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <button
                type="submit"
                disabled={busy || !isConfigured}
                className="flex w-full items-center justify-center gap-2 rounded-xl py-2.5 text-sm font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer disabled:cursor-not-allowed"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                {busy && <Loader2 className="h-4 w-4 animate-spin" />}
                {busy ? 'Updating Password...' : 'Update Password'}
              </button>

              <button
                type="button"
                onClick={() => void cancelPasswordRecovery()}
                className="w-full py-1.5 text-xs font-medium cursor-pointer"
                style={{ color: 'var(--text-secondary)' }}
              >
                Cancel and return to Sign In
              </button>
            </form>
          ) : tab === 'forgot' ? (
            <form onSubmit={(e) => void handleRequestPasswordReset(e)} className="space-y-4">
              <div className="space-y-1">
                <h2 className="text-base font-semibold">Reset Password</h2>
                <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                  Enter your registered email address and we will send you a secure reset link.
                </p>
              </div>

              <div>
                <label htmlFor="reset-email" className="block text-xs font-medium mb-1.5">
                  Email
                </label>
                <input
                  id="reset-email"
                  type="email"
                  autoComplete="email"
                  required
                  value={resetEmail}
                  onChange={(e) => setResetEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <button
                type="submit"
                disabled={busy || !isConfigured}
                className="flex w-full items-center justify-center gap-2 rounded-xl py-2.5 text-sm font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer disabled:cursor-not-allowed"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                {busy && <Loader2 className="h-4 w-4 animate-spin" />}
                {busy ? 'Sending Reset Link...' : 'Send Reset Link'}
              </button>

              <button
                type="button"
                onClick={() => switchTab('signin')}
                className="w-full py-1.5 text-xs font-medium cursor-pointer"
                style={{ color: 'var(--text-secondary)' }}
              >
                Back to Sign In
              </button>
            </form>
          ) : tab === 'signin' ? (
            <form onSubmit={(e) => void handleSignIn(e)} className="space-y-4">
              <div>
                <label htmlFor="signin-email" className="block text-xs font-medium mb-1.5">
                  Email
                </label>
                <input
                  id="signin-email"
                  type="email"
                  autoComplete="email"
                  required
                  value={loginEmail}
                  onChange={(e) => setLoginEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <div>
                <div className="flex items-center justify-between mb-1.5">
                  <label htmlFor="signin-password" className="block text-xs font-medium">
                    Password
                  </label>
                  <button
                    type="button"
                    onClick={() => switchTab('forgot')}
                    className="text-xs font-medium hover:underline cursor-pointer"
                    style={{ color: 'var(--accent-primary)' }}
                  >
                    Forgot password?
                  </button>
                </div>
                <div className="relative">
                  <input
                    id="signin-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    required
                    value={loginPassword}
                    onChange={(e) => setLoginPassword(e.target.value)}
                    placeholder="Enter your password"
                    className="w-full rounded-lg border px-3.5 py-2.5 pr-10 text-sm focus:outline-none"
                    style={{
                      backgroundColor: 'var(--bg-surface-subtle)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-primary)',
                    }}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((p) => !p)}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 cursor-pointer"
                    style={{ color: 'var(--text-secondary)' }}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                  >
                    {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
              </div>

              <button
                type="submit"
                disabled={busy || !isConfigured}
                className="flex w-full items-center justify-center gap-2 rounded-xl py-2.5 text-sm font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer disabled:cursor-not-allowed"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                {busy && <Loader2 className="h-4 w-4 animate-spin" />}
                {busy ? 'Signing In...' : 'Sign In'}
              </button>
            </form>
          ) : (
            <form onSubmit={(e) => void handleSignUp(e)} className="space-y-4">
              <div>
                <label htmlFor="signup-username" className="block text-xs font-medium mb-1.5">
                  Username
                </label>
                <input
                  id="signup-username"
                  type="text"
                  autoComplete="username"
                  required
                  value={regUsername}
                  onChange={(e) => setRegUsername(e.target.value)}
                  placeholder="3–30 letters, numbers, . _ -"
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <div>
                <label htmlFor="signup-email" className="block text-xs font-medium mb-1.5">
                  Email
                </label>
                <input
                  id="signup-email"
                  type="email"
                  autoComplete="email"
                  required
                  value={regEmail}
                  onChange={(e) => setRegEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
              </div>

              <div>
                <label htmlFor="signup-password" className="block text-xs font-medium mb-1.5">
                  Password
                </label>
                <div className="relative">
                  <input
                    id="signup-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="new-password"
                    required
                    value={regPassword}
                    onChange={(e) => setRegPassword(e.target.value)}
                    placeholder="At least 6 characters"
                    className="w-full rounded-lg border px-3.5 py-2.5 pr-10 text-sm focus:outline-none"
                    style={{
                      backgroundColor: 'var(--bg-surface-subtle)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-primary)',
                    }}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((p) => !p)}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 cursor-pointer"
                    style={{ color: 'var(--text-secondary)' }}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                  >
                    {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
              </div>

              <div>
                <label htmlFor="signup-dob" className="block text-xs font-medium mb-1.5">
                  Date of Birth
                </label>
                <input
                  id="signup-dob"
                  type="date"
                  required
                  value={regDob}
                  onChange={(e) => setRegDob(e.target.value)}
                  className="w-full rounded-lg border px-3.5 py-2.5 text-sm focus:outline-none"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                />
                <p className="mt-1 text-[11px]" style={{ color: 'var(--text-secondary)' }}>
                  Used to verify identity when changing your password across Android and Web.
                </p>
              </div>

              <button
                type="submit"
                disabled={busy || !isConfigured}
                className="flex w-full items-center justify-center gap-2 rounded-xl py-2.5 text-sm font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer disabled:cursor-not-allowed"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                {busy && <Loader2 className="h-4 w-4 animate-spin" />}
                {busy ? 'Creating Account...' : 'Create Account'}
              </button>

              <p className="text-[11px] text-center" style={{ color: 'var(--text-secondary)' }}>
                Access is invite-only. Only administrator-approved emails can create an account.
              </p>
            </form>
          )}
        </div>

        <AndroidAppDownloadCard variant="compact" />

        <p className="text-center text-xs" style={{ color: 'var(--text-secondary)' }}>
          Developed by Rahul Gupta
        </p>
      </div>
    </div>
  );
}
