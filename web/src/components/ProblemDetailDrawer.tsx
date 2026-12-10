import { useEffect, useState } from 'react';
import { Check, ExternalLink, FileText, X } from 'lucide-react';
import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  PROBLEM_STATUSES,
  REVISIT_STATUSES,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
  type UserProgressRecord,
} from '../domain/models';
import { sanitizeExternalUrl } from '../domain/validators';
import { DifficultyBadge, PlatformBadge } from './PlatformDifficultyBadges';

interface ProblemDetailDrawerProps {
  problem: MasterProblem | null;
  progress: UserProgressRecord | undefined;
  onClose: () => void;
  onChangeStatus: (status: ProblemStatus) => Promise<void>;
  onChangeRevisit: (revisit: RevisitStatus) => Promise<void>;
  onSaveNotes: (notes: string) => Promise<void>;
}

export function ProblemDetailDrawer({
  problem,
  progress,
  onClose,
  onChangeStatus,
  onChangeRevisit,
  onSaveNotes,
}: ProblemDetailDrawerProps) {
  const [notesDraft, setNotesDraft] = useState<string>('');
  const [savingNotes, setSavingNotes] = useState(false);
  const [notesSavedFeedback, setNotesSavedFeedback] = useState(false);

  const persistedNotes = progress?.notes ?? '';
  const currentStatus = progress?.status ?? DEFAULT_PROBLEM_STATUS;
  const currentRevisit = progress?.revisit ?? DEFAULT_REVISIT_STATUS;

  useEffect(() => {
    setNotesDraft(persistedNotes);
    setNotesSavedFeedback(false);
  }, [problem?.problemId, persistedNotes]);

  useEffect(() => {
    if (!problem) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [problem, onClose]);

  if (!problem) return null;

  const safeUrl = sanitizeExternalUrl(problem.problemUrl);
  const hasUnsavedNotes = notesDraft !== persistedNotes;

  const handleSaveNotes = async () => {
    setSavingNotes(true);
    try {
      await onSaveNotes(notesDraft);
      setNotesSavedFeedback(true);
      setTimeout(() => setNotesSavedFeedback(false), 2000);
    } finally {
      setSavingNotes(false);
    }
  };

  return (
    <div
      className="animate-backdrop-in fixed inset-0 z-50 flex justify-end bg-black/40 backdrop-blur-[1px]"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={problem.problemName}
    >
      <div
        className="animate-drawer-right flex h-full w-full max-w-xl flex-col border-l shadow-xl"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div
          className="flex items-start justify-between gap-4 border-b px-6 py-4"
          style={{ borderColor: 'var(--border-subtle)' }}
        >
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2 text-xs" style={{ color: 'var(--text-secondary)' }}>
              <span className="font-mono-code font-medium">#{problem.serialNo}</span>
              <span>&bull;</span>
              <span>{problem.phase}</span>
            </div>
            <h2 className="mt-1 text-lg font-semibold leading-snug">{problem.problemName}</h2>
            <p className="mt-0.5 text-xs" style={{ color: 'var(--text-secondary)' }}>
              {problem.topic}
              {problem.subtopic ? ` / ${problem.subtopic}` : ''}
            </p>
            <div className="mt-2 flex flex-wrap items-center gap-1.5">
              <PlatformBadge platform={problem.platform} />
              <DifficultyBadge difficulty={problem.difficulty} />
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border cursor-pointer"
            style={{
              borderColor: 'var(--border-subtle)',
              color: 'var(--text-secondary)',
            }}
            aria-label="Close problem details"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Content */}
        <div className="flex-1 overflow-y-auto px-6 py-5 space-y-6">
          {safeUrl ? (
            <div>
              <a
                href={safeUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="dsa-btn-tactile inline-flex items-center gap-2 rounded-lg px-3.5 py-2 text-sm font-medium text-white hover:opacity-95"
                style={{ backgroundColor: 'var(--accent-primary)' }}
              >
                Open on {problem.platform}
                <ExternalLink className="h-4 w-4" />
              </a>
            </div>
          ) : (
            <div
              className="rounded-lg border px-3 py-2 text-xs"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-subtle)',
                color: 'var(--text-secondary)',
              }}
            >
              No external problem link is provided for this roadmap item.
            </div>
          )}

          {/* Status & Revisit controls */}
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="drawer-status-select"
                className="block text-xs font-semibold uppercase tracking-wide mb-1.5"
                style={{ color: 'var(--text-secondary)' }}
              >
                Status
              </label>
              <select
                id="drawer-status-select"
                value={currentStatus}
                onChange={(e) => void onChangeStatus(e.target.value as ProblemStatus)}
                className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              >
                {PROBLEM_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {status}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label
                htmlFor="drawer-revisit-select"
                className="block text-xs font-semibold uppercase tracking-wide mb-1.5"
                style={{ color: 'var(--text-secondary)' }}
              >
                Revisit Flag
              </label>
              <select
                id="drawer-revisit-select"
                value={currentRevisit}
                onChange={(e) => void onChangeRevisit(e.target.value as RevisitStatus)}
                className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              >
                {REVISIT_STATUSES.map((revisit) => (
                  <option key={revisit} value={revisit}>
                    {revisit}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Personal Notes */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <label
                htmlFor="drawer-notes-textarea"
                className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide"
                style={{ color: 'var(--text-secondary)' }}
              >
                <FileText className="h-3.5 w-3.5" />
                Personal Notes
              </label>
              {notesSavedFeedback && (
                <span
                  className="animate-dsa-pop inline-flex items-center gap-1 text-xs font-medium"
                  style={{ color: 'var(--status-done-fg)' }}
                >
                  <Check className="h-3.5 w-3.5" /> Saved &amp; queued
                </span>
              )}
            </div>

            <textarea
              id="drawer-notes-textarea"
              value={notesDraft}
              onChange={(e) => setNotesDraft(e.target.value)}
              onKeyDown={(e) => {
                if ((e.metaKey || e.ctrlKey) && e.key === 'Enter' && hasUnsavedNotes) {
                  e.preventDefault();
                  void handleSaveNotes();
                }
              }}
              rows={10}
              placeholder="Write your approach, time/space complexity, edge cases, or mistakes to revisit..."
              className="w-full rounded-lg border p-3 text-sm leading-relaxed focus:outline-none resize-y"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-strong)',
                color: 'var(--text-primary)',
              }}
            />

            <div className="flex items-center justify-between gap-2">
              <span className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                Tip: Press Ctrl/Cmd + Enter to save notes.
              </span>
              <div className="flex items-center gap-2">
                {hasUnsavedNotes && (
                  <button
                    type="button"
                    onClick={() => setNotesDraft(persistedNotes)}
                    className="rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer"
                    style={{
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-secondary)',
                    }}
                  >
                    Reset
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => void handleSaveNotes()}
                  disabled={savingNotes || !hasUnsavedNotes}
                  className="rounded-lg px-4 py-1.5 text-xs font-semibold text-white transition-opacity disabled:opacity-45 cursor-pointer disabled:cursor-not-allowed"
                  style={{ backgroundColor: 'var(--accent-primary)' }}
                >
                  {savingNotes ? 'Saving...' : 'Save Notes'}
                </button>
              </div>
            </div>
          </div>

          {/* Metadata footer */}
          <div
            className="rounded-lg border p-3 text-xs space-y-1"
            style={{
              backgroundColor: 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-subtle)',
              color: 'var(--text-secondary)',
            }}
          >
            {problem.subSerialNo.trim().length > 0 && (
              <div className="flex justify-between gap-2">
                <span>Topic Question #</span>
                <span className="font-mono-code">{problem.subSerialNo}</span>
              </div>
            )}
            <div className="flex justify-between gap-2">
              <span>Problem ID (64-bit)</span>
              <span className="font-mono-code">{problem.problemId}</span>
            </div>
            {progress?.updatedAtIso && (
              <div className="flex justify-between gap-2">
                <span>Last Updated</span>
                <span>{new Date(progress.updatedAtIso).toLocaleString()}</span>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
