import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { AndroidReleaseProvider } from './context/AndroidReleaseContext';
import { AppProvider, useApp } from './context/AppContext';
import { ThemeProvider } from './context/ThemeContext';
import { AppLayout } from './components/AppLayout';
import { AuthPage } from './pages/AuthPage';
import { LandingPage } from './pages/LandingPage';
import { DashboardPage } from './pages/DashboardPage';
import { ProblemsPage } from './pages/ProblemsPage';
import { RevisitPage } from './pages/RevisitPage';
import { BackupPage } from './pages/BackupPage';
import { BadgesPage } from './pages/BadgesPage';
import { ProfilePage } from './pages/ProfilePage';

function AppRoutes() {
  const { isInitializing, profile, isPasswordRecoveryMode, accessNotice } = useApp();

  if (isInitializing) {
    return (
      <div
        className="flex min-h-screen flex-col items-center justify-center gap-3"
        style={{ backgroundColor: 'var(--bg-canvas)' }}
      >
        <Loader2 className="h-7 w-7 animate-spin" style={{ color: 'var(--accent-primary)' }} />
        <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
          Restoring session...
        </p>
      </div>
    );
  }

  if (isPasswordRecoveryMode) {
    return (
      <Routes>
        <Route path="/auth" element={<AuthPage />} />
        <Route path="*" element={<Navigate to="/auth" replace />} />
      </Routes>
    );
  }

  if (!profile) {
    return (
      <Routes>
        <Route
          path="/"
          element={accessNotice ? <Navigate to="/auth" replace /> : <LandingPage />}
        />
        <Route path="/auth" element={<AuthPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    );
  }

  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/dashboard" element={<DashboardPage />} />
        <Route path="/problems" element={<ProblemsPage />} />
        <Route path="/revisit" element={<RevisitPage />} />
        <Route path="/badges" element={<BadgesPage />} />
        <Route path="/backup" element={<BackupPage />} />
        <Route path="/profile" element={<ProfilePage />} />
        <Route path="*" element={<Navigate to="/dashboard" replace />} />
      </Route>
    </Routes>
  );
}

export function App() {
  return (
    <ThemeProvider>
      <AndroidReleaseProvider>
        <AppProvider>
          <BrowserRouter>
            <AppRoutes />
          </BrowserRouter>
        </AppProvider>
      </AndroidReleaseProvider>
    </ThemeProvider>
  );
}

export default App;
