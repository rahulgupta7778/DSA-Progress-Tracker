import { useState } from 'react';
import { AlertTriangle, ChevronDown, ChevronUp, RotateCcw, Trash2 } from 'lucide-react';
import type { MasterProblem, QuarantinedOfflineEdit } from '../domain/models';
import type { ProblemId } from '../domain/bigintJson';

interface SupersededEditsBannerProps {
  edits: QuarantinedOfflineEdit[];
  masterProblems: MasterProblem[];
  onReapply: () => Promise<number>;
  onDiscard: () => Promise<void>;
}

export function SupersededEditsBanner({
  edits,
  masterProblems,
  onReapply,
  onDiscard,
}: SupersededEditsBannerProps) {
  const [expanded, setExpanded] = useState(false);
  const [busy, setBusy] = useState(false);
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);

  if (edits.length === 0) return null;

  const masterById = new Map<ProblemId, MasterProblem>(
    masterProblems.map((p) => [p.problemId, p]),
  );

  const handleReapply = async () => {
    setBusy(true);
    setFeedback(null);
    try {
      const count = await onReapply();
      setFeedback(`Re-applied ${count} offline edit(s) and queued for synchronization.`);
    } finally {
      setBusy(false);
    }
  };

  const handleDiscard = async () => {
    setBusy(true);
    setFeedback(null);
    try {
      await onDiscard();
      setConfirmDiscard(false);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div
      className="rounded-xl border p-4 shadow-xs"
      style={{
        backgroundColor: 'var(--status-tried-bg)',
        borderColor: 'var(--border-strong)',
        color: 'var(--status-tried-fg)',
      }}
      role="alert"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex items-start gap-3">
          <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0" />
          <div className="space-y-1">
            <p className="text-sm font-semibold">
              {edits.length} superseded offline edit{edits.length === 1 ? '' : 's'} preserved for review
            </p>
            <p className="text-xs opacity-90 max-w-2xl">
              Another device replaced your cloud progress while this browser was offline. To prevent
              old offline changes from accidentally resurrecting deleted progress, these edits were
              held safely instead of auto-uploading.
            </p>
            {feedback && <p className="text-xs font-medium">{feedback}</p>}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setExpanded((prev) => !prev)}
            className="inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-medium cursor-pointer"
            style={{
              borderColor: 'currentColor',
              backgroundColor: 'transparent',
            }}
          >
            {expanded ? (
              <>
                Hide details <ChevronUp className="h-3.5 w-3.5" />
              </>
            ) : (
              <>
                Inspect ({edits.length}) <ChevronDown className="h-3.5 w-3.5" />
              </>
            )}
          </button>

          <button
            type="button"
            onClick={() => void handleReapply()}
            disabled={busy}
            className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold text-white transition-opacity disabled:opacity-50 cursor-pointer"
            style={{ backgroundColor: 'var(--accent-primary)' }}
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Re-apply &amp; Sync
          </button>

          {!confirmDiscard ? (
            <button
              type="button"
              onClick={() => setConfirmDiscard(true)}
              disabled={busy}
              className="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-opacity disabled:opacity-50 cursor-pointer"
              style={{ borderColor: 'currentColor' }}
            >
              <Trash2 className="h-3.5 w-3.5" />
              Discard
            </button>
          ) : (
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => void handleDiscard()}
                disabled={busy}
                className="rounded-lg px-2.5 py-1.5 text-xs font-semibold text-white cursor-pointer"
                style={{ backgroundColor: 'var(--status-error-fg)' }}
              >
                Confirm Discard
              </button>
              <button
                type="button"
                onClick={() => setConfirmDiscard(false)}
                disabled={busy}
                className="rounded-lg border px-2 py-1.5 text-xs cursor-pointer"
                style={{ borderColor: 'currentColor' }}
              >
                Cancel
              </button>
            </div>
          )}
        </div>
      </div>

      {expanded && (
        <div
          className="mt-3 max-h-56 overflow-y-auto rounded-lg border p-3 text-xs space-y-2"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
            color: 'var(--text-primary)',
          }}
        >
          {edits.map((edit) => {
            const problem = masterById.get(edit.problemId);
            return (
              <div
                key={edit.problemId}
                className="flex flex-col gap-1 border-b pb-2 last:border-b-0 last:pb-0"
                style={{ borderColor: 'var(--border-subtle)' }}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold">
                    {problem
                      ? `${problem.serialNo}${problem.subSerialNo}. ${problem.problemName}`
                      : `Problem #${edit.problemId}`}
                  </span>
                  <span className="font-mono-code text-[11px]" style={{ color: 'var(--text-secondary)' }}>
                    Gen {edit.baseReplaceVersion} &rarr; {edit.supersededByReplaceVersion}
                  </span>
                </div>
                <div className="flex flex-wrap gap-3" style={{ color: 'var(--text-secondary)' }}>
                  <span>Status: <strong style={{ color: 'var(--text-primary)' }}>{edit.status}</strong></span>
                  <span>Revisit: <strong style={{ color: 'var(--text-primary)' }}>{edit.revisit}</strong></span>
                </div>
                {edit.notes.trim().length > 0 && (
                  <p
                    className="whitespace-pre-wrap rounded px-2 py-1 text-[11px]"
                    style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
                  >
                    {edit.notes}
                  </p>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
