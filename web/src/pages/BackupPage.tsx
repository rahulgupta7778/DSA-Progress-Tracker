import React, { useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  CheckCircle2,
  Download,
  FileJson,
  Info,
  Loader2,
  ShieldCheck,
  Upload,
} from 'lucide-react';
import { useApp } from '../context/AppContext';
import type { BackupRestorePreview, RestoreMode } from '../domain/backupCodec';
import type { PreparedWebBackupExport, WebBackupRestoreOutcome } from '../data/webBackupEngine';

export function BackupPage() {
  const {
    profile,
    syncStatus,
    prepareBackupExport,
    validateBackupJson,
    restoreBackupFromPreview,
  } = useApp();

  // Export state
  const [includeDob, setIncludeDob] = useState(false);
  const [exportBusy, setExportBusy] = useState(false);
  const [exportResult, setExportResult] = useState<PreparedWebBackupExport | null>(null);
  const [exportError, setExportError] = useState<string | null>(null);

  // Import & restore state
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [selectedFileName, setSelectedFileName] = useState<string | null>(null);
  const [validating, setValidating] = useState(false);
  const [validationError, setValidationError] = useState<string | null>(null);
  const [preview, setPreview] = useState<BackupRestorePreview | null>(null);

  // Confirmation modal state
  const [confirmMode, setConfirmMode] = useState<RestoreMode | null>(null);
  const [restoreBusy, setRestoreBusy] = useState(false);
  const [restoreOutcome, setRestoreOutcome] = useState<WebBackupRestoreOutcome | null>(null);

  useEffect(() => {
    if (!confirmMode) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !restoreBusy) {
        setConfirmMode(null);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [confirmMode, restoreBusy]);

  const handleExport = async () => {
    setExportBusy(true);
    setExportError(null);
    setExportResult(null);
    try {
      const prepared = await prepareBackupExport(includeDob);
      triggerJsonDownload(prepared.suggestedFileName, prepared.jsonContent);
      setExportResult(prepared);
    } catch (err) {
      setExportError(err instanceof Error ? err.message : 'Unable to export backup.');
    } finally {
      setExportBusy(false);
    }
  };

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setSelectedFileName(file.name);
    setValidationError(null);
    setPreview(null);
    setRestoreOutcome(null);
    setValidating(true);

    try {
      const text = await file.text();
      const result = await validateBackupJson(text);
      if (result.kind === 'invalid') {
        setValidationError(result.errorMessage);
      } else {
        setPreview(result.preview);
      }
    } catch {
      setValidationError('Unable to read the selected file.');
    } finally {
      setValidating(false);
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
    }
  };

  const handleConfirmedRestore = async () => {
    if (!preview || !confirmMode) return;
    setRestoreBusy(true);
    setRestoreOutcome(null);
    try {
      const outcome = await restoreBackupFromPreview(preview, confirmMode);
      setRestoreOutcome(outcome);
      if (outcome.kind === 'success') {
        setConfirmMode(null);
      }
    } finally {
      setRestoreBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Manual Backup &amp; Restore</h1>
        <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
          100% compatible with Android Phase 10 JSON backups (Format Version 1, lossless 64-bit
          problem IDs).
        </p>
      </div>

      {/* Export & Import grid */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        {/* Export Card */}
        <section
          className="rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex items-center gap-2.5">
            <div
              className="flex h-9 w-9 items-center justify-center rounded-xl"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-on-container)',
              }}
            >
              <Download className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-base font-semibold">Export JSON Backup</h2>
              <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                Downloads your personal progress, notes, and revisit statuses
              </p>
            </div>
          </div>

          <div
            className="rounded-xl border p-3.5 text-xs space-y-1.5"
            style={{
              backgroundColor: 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-subtle)',
              color: 'var(--text-secondary)',
            }}
          >
            <p className="font-medium" style={{ color: 'var(--text-primary)' }}>
              Privacy &amp; Security Notice
            </p>
            <p>
              Exported backup files are <strong>not encrypted</strong> — they are plain-text JSON
              containing your username, problem statuses, revisit flags, and personal notes. Store
              exported files in a private location. Passwords, auth tokens, and API keys are{' '}
              <strong>never</strong> included.
            </p>
          </div>

          <label className="flex items-start gap-2.5 rounded-xl border p-3 text-xs cursor-pointer"
            style={{
              borderColor: 'var(--border-subtle)',
              backgroundColor: 'var(--bg-surface-subtle)',
            }}
          >
            <input
              type="checkbox"
              checked={includeDob}
              onChange={(e) => setIncludeDob(e.target.checked)}
              className="mt-0.5 rounded"
            />
            <span>
              <strong className="block">Include Date of Birth ({profile?.dateOfBirth || 'not set'})</strong>
              <span style={{ color: 'var(--text-secondary)' }}>
                Optional. Leave unchecked to omit your date of birth from the exported JSON file.
              </span>
            </span>
          </label>

          <button
            type="button"
            onClick={() => void handleExport()}
            disabled={exportBusy}
            className="inline-flex items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer"
            style={{ backgroundColor: 'var(--accent-primary)' }}
          >
            {exportBusy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Download className="h-4 w-4" />}
            {exportBusy ? 'Syncing & Preparing Backup...' : 'Export Backup (.json)'}
          </button>

          {exportError && (
            <div
              className="flex items-start gap-2 rounded-xl border p-3 text-xs"
              style={{
                backgroundColor: 'var(--status-error-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-error-fg)',
              }}
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{exportError}</span>
            </div>
          )}

          {exportResult && (
            <div
              className="rounded-xl border p-3.5 text-xs space-y-1.5"
              style={{
                backgroundColor: 'var(--status-done-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-done-fg)',
              }}
            >
              <div className="flex items-center gap-1.5 font-semibold">
                <CheckCircle2 className="h-4 w-4" />
                Exported {exportResult.suggestedFileName}
              </div>
              <p>
                {exportResult.recordCount} progress record(s) &bull; Snapshot:{' '}
                <span className="font-mono-code">{exportResult.syncSnapshotState}</span>
              </p>
              {exportResult.syncWarningMessage && (
                <p className="opacity-90">{exportResult.syncWarningMessage}</p>
              )}
            </div>
          )}
        </section>

        {/* Import Card */}
        <section
          className="rounded-2xl border p-6 space-y-4"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex items-center gap-2.5">
            <div
              className="flex h-9 w-9 items-center justify-center rounded-xl"
              style={{
                backgroundColor: 'var(--accent-container)',
                color: 'var(--accent-on-container)',
              }}
            >
              <Upload className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-base font-semibold">Import &amp; Validate Backup</h2>
              <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                Restore backups exported from either DSA Tracker Android or Web
              </p>
            </div>
          </div>

          <input
            ref={fileInputRef}
            type="file"
            accept=".json,application/json"
            onChange={(e) => void handleFileChange(e)}
            className="hidden"
          />

          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            disabled={validating}
            className="flex w-full flex-col items-center justify-center gap-2 rounded-xl border-2 border-dashed p-6 text-center transition-colors cursor-pointer"
            style={{
              borderColor: 'var(--border-strong)',
              backgroundColor: 'var(--bg-surface-subtle)',
            }}
          >
            {validating ? (
              <Loader2 className="h-6 w-6 animate-spin" style={{ color: 'var(--accent-primary)' }} />
            ) : (
              <FileJson className="h-6 w-6" style={{ color: 'var(--accent-primary)' }} />
            )}
            <span className="text-sm font-medium">
              {validating
                ? 'Running 12-point backup validation...'
                : selectedFileName
                  ? `Selected: ${selectedFileName} (click to choose another)`
                  : 'Choose a DSA Tracker JSON backup file'}
            </span>
            <span className="text-xs" style={{ color: 'var(--text-secondary)' }}>
              Validated strictly against your active Supabase session &amp; 502-problem roadmap
            </span>
          </button>

          {validationError && (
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
              <span>{validationError}</span>
            </div>
          )}

          {restoreOutcome && (
            <div
              className="rounded-xl border p-3.5 text-xs space-y-1"
              style={
                restoreOutcome.kind === 'success'
                  ? {
                      backgroundColor: 'var(--status-done-bg)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--status-done-fg)',
                    }
                  : {
                      backgroundColor: 'var(--status-error-bg)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--status-error-fg)',
                    }
              }
            >
              {restoreOutcome.kind === 'success' ? (
                <>
                  <div className="flex items-center gap-1.5 font-semibold">
                    <CheckCircle2 className="h-4 w-4" />
                    {restoreOutcome.mode === 'MERGE' ? 'Merge Restore' : 'Replace Restore'} completed
                  </div>
                  <p>
                    Applied {restoreOutcome.appliedCount} record(s) ({restoreOutcome.addedCount} added,{' '}
                    {restoreOutcome.updatedCount} updated, {restoreOutcome.skippedOlderOrIdenticalCount}{' '}
                    older/identical skipped).
                    {restoreOutcome.newReplaceVersion
                      ? ` Replacement generation is now #${restoreOutcome.newReplaceVersion}.`
                      : ''}
                  </p>
                </>
              ) : (
                <p className="font-medium">{restoreOutcome.message}</p>
              )}
            </div>
          )}
        </section>
      </div>

      {/* Validation Preview Card */}
      {preview && (
        <section
          className="rounded-2xl border p-6 space-y-5"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <ShieldCheck className="h-5 w-5" style={{ color: 'var(--accent-primary)' }} />
              <h2 className="text-base font-semibold">Backup Restore Preview</h2>
            </div>

            <span
              className="rounded-full px-3 py-1 text-xs font-semibold"
              style={
                preview.canProceedWithRestore
                  ? {
                      backgroundColor: 'var(--status-done-bg)',
                      color: 'var(--status-done-fg)',
                    }
                  : {
                      backgroundColor: 'var(--status-error-bg)',
                      color: 'var(--status-error-fg)',
                    }
              }
            >
              {preview.accountIdentityMatch === 'EXACT_CLOUD_MATCH'
                ? 'Verified: Exact Supabase Account Match'
                : preview.accountIdentityMatch === 'LOCAL_USERNAME_MATCH'
                  ? 'Verified: Local Username Match'
                  : preview.accountIdentityMatch === 'CLOUD_SESSION_EXPIRED'
                    ? 'Blocked: Cloud Session Expired'
                    : 'Blocked: Different Account'}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 text-xs">
            <PreviewStat label="Backup Account" value={`@${preview.backupUsername}`} />
            <PreviewStat
              label="Created At"
              value={new Date(preview.backupCreatedAtIso).toLocaleString()}
            />
            <PreviewStat
              label="Format / Schema"
              value={`v${preview.backupFormatVersion} • DB v${preview.databaseSchemaVersion}`}
            />
            <PreviewStat label="Snapshot State" value={preview.syncSnapshotState} />
            <PreviewStat label="Total Records" value={String(preview.totalProgressRecords)} />
            <PreviewStat label="Matched Valid" value={String(preview.matchedProblemCount)} />
            <PreviewStat label="Unmatched IDs" value={String(preview.unmatchedProblemCount)} />
            <PreviewStat label="Invalid / Dupes" value={String(preview.invalidRecordCount)} />
          </div>

          {preview.issues.length > 0 && (
            <div
              className="max-h-40 overflow-y-auto rounded-xl border p-3 text-xs space-y-1"
              style={{
                backgroundColor: 'var(--status-tried-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-tried-fg)',
              }}
            >
              <p className="font-semibold">
                {preview.issues.length} validation warning(s) — invalid/unmatched entries will be skipped:
              </p>
              {preview.issues.map((issue, idx) => (
                <p key={`${issue.recordIndex}-${idx}`}>
                  &bull; [{issue.type}] {issue.message}
                </p>
              ))}
            </div>
          )}

          {!preview.canProceedWithRestore ? (
            <div
              className="rounded-xl border p-3.5 text-xs"
              style={{
                backgroundColor: 'var(--status-error-bg)',
                borderColor: 'var(--border-strong)',
                color: 'var(--status-error-fg)',
              }}
            >
              Restore is blocked because this backup does not match your authenticated Supabase
              account (<span className="font-semibold">@{preview.currentAccountUsername}</span>).
            </div>
          ) : (
            <div className="flex flex-wrap items-center gap-3 pt-1">
              <button
                type="button"
                disabled={!syncStatus.isOnline || restoreBusy}
                onClick={() => setConfirmMode('MERGE')}
                className="rounded-xl px-4 py-2.5 text-sm font-semibold text-white cursor-pointer disabled:opacity-45"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                Merge Restore (Recommended)
              </button>

              <button
                type="button"
                disabled={!syncStatus.isOnline || restoreBusy}
                onClick={() => setConfirmMode('REPLACE')}
                className="rounded-xl border px-4 py-2.5 text-sm font-semibold cursor-pointer disabled:opacity-45"
                style={{
                  borderColor: 'var(--status-error-fg)',
                  color: 'var(--status-error-fg)',
                }}
              >
                Replace Restore (Overwrite All)
              </button>

              {!syncStatus.isOnline && (
                <span className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                  Connect to the internet to run cloud-confirmed restore.
                </span>
              )}
            </div>
          )}
        </section>
      )}

      {/* Honest Browser Storage Privacy Notice */}
      <div
        className="flex items-start gap-3 rounded-2xl border p-4 text-xs"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
          color: 'var(--text-secondary)',
        }}
      >
        <Info className="mt-0.5 h-4 w-4 shrink-0" style={{ color: 'var(--accent-primary)' }} />
        <p>
          <strong style={{ color: 'var(--text-primary)' }}>Offline Browser Storage Notice:</strong>{' '}
          Your problem progress and notes are cached in this browser&apos;s IndexedDB for offline
          access and instant startup. Standard browser storage is not automatically encrypted at
          rest. On shared or public computers, always sign out when finished to purge your local
          cache.
        </p>
      </div>

      {/* Explicit Restore Confirmation Modal */}
      {confirmMode && preview && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
          onClick={() => !restoreBusy && setConfirmMode(null)}
          role="dialog"
          aria-modal="true"
          aria-labelledby="restore-confirm-title"
        >
          <div
            className="w-full max-w-md rounded-2xl border p-6 shadow-xl space-y-4"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-subtle)',
            }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start gap-2.5">
              <AlertTriangle
                className="mt-0.5 h-5 w-5 shrink-0"
                style={{
                  color:
                    confirmMode === 'REPLACE'
                      ? 'var(--status-error-fg)'
                      : 'var(--accent-primary)',
                }}
              />
              <div>
                <h3 id="restore-confirm-title" className="text-base font-semibold">
                  Confirm {confirmMode === 'MERGE' ? 'Merge Restore' : 'Replace Restore'}
                </h3>
                <p className="mt-1 text-xs leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
                  {confirmMode === 'MERGE'
                    ? `Merge ${preview.matchedProblemCount} validated record(s) into your current cloud and local progress. Newer updates are preserved and conflicting personal notes are merged losslessly without deleting existing work.`
                    : `Replace ALL cloud and local progress for @${preview.currentAccountUsername} with ${preview.matchedProblemCount} validated record(s) from this backup. Problems not present in the backup will be reset, your replacement generation will increment atomically, and all other Android/Web devices will reconcile automatically.`}
                </p>
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                disabled={restoreBusy}
                onClick={() => setConfirmMode(null)}
                className="rounded-lg border px-3.5 py-2 text-xs font-medium cursor-pointer"
                style={{ borderColor: 'var(--border-strong)' }}
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={restoreBusy}
                onClick={() => void handleConfirmedRestore()}
                className="inline-flex items-center gap-1.5 rounded-lg px-4 py-2 text-xs font-semibold text-white cursor-pointer disabled:opacity-50"
                style={{
                  backgroundColor:
                    confirmMode === 'REPLACE'
                      ? 'var(--status-error-fg)'
                      : 'var(--accent-primary)',
                }}
              >
                {restoreBusy && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                {restoreBusy
                  ? 'Restoring...'
                  : confirmMode === 'MERGE'
                    ? 'Confirm Merge'
                    : 'Confirm Replace All'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function PreviewStat({ label, value }: { label: string; value: string }) {
  return (
    <div
      className="rounded-xl p-3"
      style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
    >
      <div className="text-[11px]" style={{ color: 'var(--text-secondary)' }}>
        {label}
      </div>
      <div className="mt-0.5 font-semibold truncate">{value}</div>
    </div>
  );
}

function triggerJsonDownload(fileName: string, content: string): void {
  const blob = new Blob([content], { type: 'application/json;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
