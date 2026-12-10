import { useMemo, useState } from 'react';
import { BookmarkCheck, ExternalLink, FileText, Search } from 'lucide-react';
import { useApp } from '../context/AppContext';
import {
  DEFAULT_PROBLEM_STATUS,
  PROBLEM_STATUSES,
  REVISIT_STATUSES,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
} from '../domain/models';
import type { ProblemId } from '../domain/bigintJson';
import { sanitizeExternalUrl } from '../domain/validators';
import {
  detectCompletionMilestone,
  type CompletionMilestone,
} from '../domain/focusProblem';
import { ProblemDetailDrawer } from '../components/ProblemDetailDrawer';
import { DifficultyBadge, PlatformBadge } from '../components/PlatformDifficultyBadges';
import { CelebrationToast } from '../components/CelebrationToast';

type QueueTab = 'all' | 'Revisit' | 'Can Revisit';

export function RevisitPage() {
  const {
    masterProblems,
    progressMap,
    updateProblemStatus,
    updateProblemRevisit,
    updateProblemNotes,
  } = useApp();

  const [tab, setTab] = useState<QueueTab>('all');
  const [search, setSearch] = useState('');
  const [selectedProblemId, setSelectedProblemId] = useState<ProblemId | null>(null);
  const [milestone, setMilestone] = useState<CompletionMilestone | null>(null);

  const revisitProblems = useMemo(() => {
    const query = search.trim().toLowerCase();
    return masterProblems.filter((problem) => {
      const record = progressMap.get(problem.problemId);
      const revisit = record?.revisit;
      if (revisit !== 'Revisit' && revisit !== 'Can Revisit') return false;
      if (tab !== 'all' && revisit !== tab) return false;
      if (query) {
        const notes = record?.notes ?? '';
        return (
          problem.problemName.toLowerCase().includes(query) ||
          problem.topic.toLowerCase().includes(query) ||
          notes.toLowerCase().includes(query)
        );
      }
      return true;
    });
  }, [masterProblems, progressMap, tab, search]);

  const counts = useMemo(() => {
    let revisitCount = 0;
    let canRevisitCount = 0;
    for (const p of masterProblems) {
      const r = progressMap.get(p.problemId)?.revisit;
      if (r === 'Revisit') revisitCount += 1;
      else if (r === 'Can Revisit') canRevisitCount += 1;
    }
    return { total: revisitCount + canRevisitCount, revisitCount, canRevisitCount };
  }, [masterProblems, progressMap]);

  const selectedProblem: MasterProblem | null = useMemo(
    () => masterProblems.find((p) => p.problemId === selectedProblemId) ?? null,
    [masterProblems, selectedProblemId],
  );

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">Revisit Queue</h1>
        <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
          Problems flagged for spaced repetition (<strong style={{ color: 'var(--text-primary)' }}>Revisit</strong> or{' '}
          <strong style={{ color: 'var(--text-primary)' }}>Can Revisit</strong>).
        </p>
      </div>

      {/* Tabs + Search */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div
          className="inline-flex rounded-xl p-1"
          style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
        >
          {(
            [
              { key: 'all', label: `All (${counts.total})` },
              { key: 'Revisit', label: `Revisit (${counts.revisitCount})` },
              { key: 'Can Revisit', label: `Can Revisit (${counts.canRevisitCount})` },
            ] as const
          ).map((item) => (
            <button
              key={item.key}
              type="button"
              onClick={() => setTab(item.key)}
              className="rounded-lg px-3.5 py-1.5 text-xs font-medium cursor-pointer transition-all duration-200"
              style={
                tab === item.key
                  ? { backgroundColor: 'var(--bg-surface)', color: 'var(--text-primary)' }
                  : { color: 'var(--text-secondary)' }
              }
            >
              {item.label}
            </button>
          ))}
        </div>

        <div className="relative min-w-[240px] flex-1 max-w-sm">
          <Search
            className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2"
            style={{ color: 'var(--text-secondary)' }}
          />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Filter revisit queue..."
            className="w-full rounded-lg border py-2 pl-9 pr-3 text-sm focus:outline-none"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-strong)',
              color: 'var(--text-primary)',
            }}
          />
        </div>
      </div>

      {revisitProblems.length === 0 ? (
        <div
          className="rounded-2xl border p-12 text-center space-y-2"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <BookmarkCheck className="mx-auto h-7 w-7" style={{ color: 'var(--status-done-fg)' }} />
          <p className="text-sm font-semibold">Your revisit queue is clear</p>
          <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
            Flag any problem as Revisit or Can Revisit from the Problems page (or Android app) and
            it will appear here immediately.
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3">
          {revisitProblems.map((problem, idx) => {
            const record = progressMap.get(problem.problemId);
            const status = record?.status ?? DEFAULT_PROBLEM_STATUS;
            const revisit = record?.revisit ?? 'Revisit';
            const notes = record?.notes ?? '';
            const safeUrl = sanitizeExternalUrl(problem.problemUrl);

            return (
              <div
                key={problem.problemId}
                className="dsa-card-interactive animate-card-enter rounded-2xl border p-4 flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between"
                style={{
                  backgroundColor: 'var(--bg-surface)',
                  borderColor: 'var(--border-subtle)',
                  animationDelay: `${Math.min(idx * 30, 240)}ms`,
                }}
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2 text-xs" style={{ color: 'var(--text-secondary)' }}>
                    <span className="font-mono-code">#{problem.serialNo}</span>
                    <span>&bull;</span>
                    <span>{problem.topic}</span>
                    <PlatformBadge platform={problem.platform} />
                    <DifficultyBadge difficulty={problem.difficulty} compact />
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() => setSelectedProblemId(problem.problemId)}
                      className="text-left text-sm font-semibold hover:underline cursor-pointer"
                    >
                      {problem.problemName}
                    </button>
                    {safeUrl && (
                      <a
                        href={safeUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        style={{ color: 'var(--accent-primary)' }}
                        aria-label={`Open ${problem.problemName}`}
                      >
                        <ExternalLink className="h-3.5 w-3.5" />
                      </a>
                    )}
                  </div>
                  {notes.trim().length > 0 && (
                    <p
                      className="text-xs line-clamp-2 whitespace-pre-wrap"
                      style={{ color: 'var(--text-secondary)' }}
                    >
                      {notes}
                    </p>
                  )}
                </div>

                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  <select
                    aria-label={`Status for ${problem.problemName}`}
                    value={status}
                    onChange={(e) => {
                      const nextStatus = e.target.value as ProblemStatus;
                      const detected = detectCompletionMilestone(
                        problem,
                        masterProblems,
                        progressMap,
                        nextStatus,
                      );
                      if (detected) setMilestone(detected);
                      void updateProblemStatus(problem.problemId, nextStatus);
                    }}
                    className="rounded-lg border px-2.5 py-1.5 text-xs font-medium focus:outline-none cursor-pointer"
                    style={
                      status === 'Done'
                        ? {
                            backgroundColor: 'var(--status-done-bg)',
                            borderColor: 'transparent',
                            color: 'var(--status-done-fg)',
                          }
                        : {
                            backgroundColor: 'var(--bg-surface-subtle)',
                            borderColor: 'var(--border-strong)',
                            color: 'var(--text-primary)',
                          }
                    }
                  >
                    {PROBLEM_STATUSES.map((s) => (
                      <option key={s} value={s}>
                        {s}
                      </option>
                    ))}
                  </select>

                  <select
                    aria-label={`Revisit flag for ${problem.problemName}`}
                    value={revisit}
                    onChange={(e) =>
                      void updateProblemRevisit(problem.problemId, e.target.value as RevisitStatus)
                    }
                    className="rounded-lg border px-2.5 py-1.5 text-xs font-medium focus:outline-none cursor-pointer"
                    style={{
                      backgroundColor: 'var(--status-tried-bg)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--status-tried-fg)',
                    }}
                  >
                    {REVISIT_STATUSES.map((r) => (
                      <option key={r} value={r}>
                        {r}
                      </option>
                    ))}
                  </select>

                  <button
                    type="button"
                    onClick={() => setSelectedProblemId(problem.problemId)}
                    className="inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-medium cursor-pointer"
                    style={{
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-primary)',
                    }}
                  >
                    <FileText className="h-3.5 w-3.5" />
                    Notes
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      <ProblemDetailDrawer
        problem={selectedProblem}
        progress={selectedProblem ? progressMap.get(selectedProblem.problemId) : undefined}
        onClose={() => setSelectedProblemId(null)}
        onChangeStatus={async (s) => {
          if (selectedProblem) {
            const detected = detectCompletionMilestone(
              selectedProblem,
              masterProblems,
              progressMap,
              s,
            );
            if (detected) setMilestone(detected);
            await updateProblemStatus(selectedProblem.problemId, s);
          }
        }}
        onChangeRevisit={async (r) => {
          if (selectedProblem) await updateProblemRevisit(selectedProblem.problemId, r);
        }}
        onSaveNotes={async (notes) => {
          if (selectedProblem) await updateProblemNotes(selectedProblem.problemId, notes);
        }}
      />

      <CelebrationToast milestone={milestone} onDismiss={() => setMilestone(null)} />
    </div>
  );
}
