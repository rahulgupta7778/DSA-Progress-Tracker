import { useMemo, useState } from 'react';
import { ExternalLink, FileText, Filter, RotateCcw, Search } from 'lucide-react';
import { useApp } from '../context/AppContext';
import {
  DEFAULT_PROBLEM_STATUS,
  DEFAULT_REVISIT_STATUS,
  PROBLEM_STATUSES,
  REVISIT_STATUSES,
  type MasterProblem,
  type ProblemStatus,
  type RevisitStatus,
} from '../domain/models';
import type { ProblemId } from '../domain/bigintJson';
import { formatDifficultyLabel } from '../domain/analytics';
import { sanitizeExternalUrl } from '../domain/validators';
import { ProblemDetailDrawer } from '../components/ProblemDetailDrawer';

export function ProblemsPage() {
  const {
    masterProblems,
    progressMap,
    updateProblemStatus,
    updateProblemRevisit,
    updateProblemNotes,
  } = useApp();

  const [search, setSearch] = useState('');
  const [phaseFilter, setPhaseFilter] = useState('');
  const [topicFilter, setTopicFilter] = useState('');
  const [subtopicFilter, setSubtopicFilter] = useState('');
  const [difficultyFilter, setDifficultyFilter] = useState('');
  const [platformFilter, setPlatformFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [revisitFilter, setRevisitFilter] = useState('');
  const [onlyWithNotes, setOnlyWithNotes] = useState(false);

  const [selectedProblemId, setSelectedProblemId] = useState<ProblemId | null>(null);

  const filterOptions = useMemo(() => {
    const phases = new Set<string>();
    const topics = new Set<string>();
    const subtopics = new Set<string>();
    const difficulties = new Set<string>();
    const platforms = new Set<string>();

    for (const p of masterProblems) {
      if (p.phase) phases.add(p.phase);
      if (!phaseFilter || p.phase === phaseFilter) {
        if (p.topic) topics.add(p.topic);
      }
      if ((!phaseFilter || p.phase === phaseFilter) && (!topicFilter || p.topic === topicFilter)) {
        if (p.subtopic) subtopics.add(p.subtopic);
      }
      if (p.difficulty) difficulties.add(p.difficulty);
      if (p.platform) platforms.add(p.platform);
    }

    return {
      phases: Array.from(phases),
      topics: Array.from(topics),
      subtopics: Array.from(subtopics),
      difficulties: Array.from(difficulties).sort(),
      platforms: Array.from(platforms).sort(),
    };
  }, [masterProblems, phaseFilter, topicFilter]);

  const filteredProblems = useMemo(() => {
    const query = search.trim().toLowerCase();

    return masterProblems.filter((problem) => {
      const record = progressMap.get(problem.problemId);
      const status = record?.status ?? DEFAULT_PROBLEM_STATUS;
      const revisit = record?.revisit ?? DEFAULT_REVISIT_STATUS;
      const notes = record?.notes ?? '';

      if (phaseFilter && problem.phase !== phaseFilter) return false;
      if (topicFilter && problem.topic !== topicFilter) return false;
      if (subtopicFilter && problem.subtopic !== subtopicFilter) return false;
      if (difficultyFilter && problem.difficulty !== difficultyFilter) return false;
      if (platformFilter && problem.platform !== platformFilter) return false;
      if (statusFilter && status !== statusFilter) return false;
      if (revisitFilter && revisit !== revisitFilter) return false;
      if (onlyWithNotes && notes.trim().length === 0) return false;

      if (query) {
        const serialText = `${problem.serialNo}${problem.subSerialNo}`.toLowerCase();
        const matches =
          problem.problemName.toLowerCase().includes(query) ||
          problem.topic.toLowerCase().includes(query) ||
          problem.subtopic.toLowerCase().includes(query) ||
          problem.phase.toLowerCase().includes(query) ||
          serialText.includes(query) ||
          notes.toLowerCase().includes(query);
        if (!matches) return false;
      }

      return true;
    });
  }, [
    masterProblems,
    progressMap,
    search,
    phaseFilter,
    topicFilter,
    subtopicFilter,
    difficultyFilter,
    platformFilter,
    statusFilter,
    revisitFilter,
    onlyWithNotes,
  ]);

  const activeFiltersCount = [
    search.trim(),
    phaseFilter,
    topicFilter,
    subtopicFilter,
    difficultyFilter,
    platformFilter,
    statusFilter,
    revisitFilter,
    onlyWithNotes ? 'notes' : '',
  ].filter(Boolean).length;

  const clearFilters = () => {
    setSearch('');
    setPhaseFilter('');
    setTopicFilter('');
    setSubtopicFilter('');
    setDifficultyFilter('');
    setPlatformFilter('');
    setStatusFilter('');
    setRevisitFilter('');
    setOnlyWithNotes(false);
  };

  const selectedProblem: MasterProblem | null = useMemo(
    () => masterProblems.find((p) => p.problemId === selectedProblemId) ?? null,
    [masterProblems, selectedProblemId],
  );

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">DSA Problem Roadmap</h1>
          <p className="text-sm mt-0.5" style={{ color: 'var(--text-secondary)' }}>
            Showing <strong style={{ color: 'var(--text-primary)' }}>{filteredProblems.length}</strong>{' '}
            of {masterProblems.length} problems. Edits save locally immediately and sync in real time.
          </p>
        </div>

        {activeFiltersCount > 0 && (
          <button
            type="button"
            onClick={clearFilters}
            className="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-strong)',
              color: 'var(--text-primary)',
            }}
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Clear {activeFiltersCount} filter{activeFiltersCount === 1 ? '' : 's'}
          </button>
        )}
      </div>

      {/* Search & Filter Toolbar */}
      <div
        className="rounded-2xl border p-4 space-y-3"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative flex-1 min-w-[240px]">
            <Search
              className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2"
              style={{ color: 'var(--text-secondary)' }}
            />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search problem name, #serial, topic, subtopic, or personal notes..."
              className="w-full rounded-lg border py-2 pl-9 pr-3 text-sm focus:outline-none"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-strong)',
                color: 'var(--text-primary)',
              }}
            />
          </div>

          <label className="inline-flex items-center gap-2 rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer select-none"
            style={{
              backgroundColor: onlyWithNotes ? 'var(--accent-container)' : 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-strong)',
              color: onlyWithNotes ? 'var(--accent-on-container)' : 'var(--text-primary)',
            }}
          >
            <input
              type="checkbox"
              checked={onlyWithNotes}
              onChange={(e) => setOnlyWithNotes(e.target.checked)}
              className="rounded"
            />
            Has Notes
          </label>
        </div>

        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 md:grid-cols-4 xl:grid-cols-7">
          <FilterSelect
            label="All Phases"
            value={phaseFilter}
            onChange={(v) => {
              setPhaseFilter(v);
              setTopicFilter('');
              setSubtopicFilter('');
            }}
            options={filterOptions.phases.map((p) => ({ value: p, label: p }))}
          />
          <FilterSelect
            label="All Topics"
            value={topicFilter}
            onChange={(v) => {
              setTopicFilter(v);
              setSubtopicFilter('');
            }}
            options={filterOptions.topics.map((t) => ({ value: t, label: t }))}
          />
          <FilterSelect
            label="All Subtopics"
            value={subtopicFilter}
            onChange={setSubtopicFilter}
            options={filterOptions.subtopics.map((s) => ({ value: s, label: s }))}
          />
          <FilterSelect
            label="All Difficulties"
            value={difficultyFilter}
            onChange={setDifficultyFilter}
            options={filterOptions.difficulties.map((d) => ({
              value: d,
              label: formatDifficultyLabel(d),
            }))}
          />
          <FilterSelect
            label="All Platforms"
            value={platformFilter}
            onChange={setPlatformFilter}
            options={filterOptions.platforms.map((p) => ({ value: p, label: p }))}
          />
          <FilterSelect
            label="All Statuses"
            value={statusFilter}
            onChange={setStatusFilter}
            options={PROBLEM_STATUSES.map((s) => ({ value: s, label: s }))}
          />
          <FilterSelect
            label="All Revisit"
            value={revisitFilter}
            onChange={setRevisitFilter}
            options={REVISIT_STATUSES.map((r) => ({ value: r, label: r }))}
          />
        </div>
      </div>

      {/* Problems Table (Desktop) / Cards (Mobile) */}
      {filteredProblems.length === 0 ? (
        <div
          className="rounded-2xl border p-12 text-center space-y-2"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <Filter className="mx-auto h-6 w-6" style={{ color: 'var(--text-secondary)' }} />
          <p className="text-sm font-medium">No problems match your current filters</p>
          <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
            Try clearing one or more filters or broadening your search query.
          </p>
        </div>
      ) : (
        <div
          className="overflow-hidden rounded-2xl border"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-left text-sm">
              <thead>
                <tr
                  className="border-b text-xs font-semibold uppercase tracking-wide"
                  style={{
                    backgroundColor: 'var(--bg-surface-subtle)',
                    borderColor: 'var(--border-subtle)',
                    color: 'var(--text-secondary)',
                  }}
                >
                  <th className="px-4 py-3 w-16">#</th>
                  <th className="px-4 py-3 min-w-[240px]">Problem</th>
                  <th className="px-4 py-3 hidden md:table-cell">Topic / Phase</th>
                  <th className="px-4 py-3 hidden xl:table-cell">Diff</th>
                  <th className="px-4 py-3 w-52">Status</th>
                  <th className="px-4 py-3 w-44">Revisit</th>
                  <th className="px-4 py-3 w-24 text-right">Notes</th>
                </tr>
              </thead>
              <tbody>
                {filteredProblems.map((problem) => {
                  const record = progressMap.get(problem.problemId);
                  const status = record?.status ?? DEFAULT_PROBLEM_STATUS;
                  const revisit = record?.revisit ?? DEFAULT_REVISIT_STATUS;
                  const hasNotes = Boolean(record?.notes && record.notes.trim().length > 0);
                  const safeUrl = sanitizeExternalUrl(problem.problemUrl);

                  return (
                    <tr
                      key={problem.problemId}
                      className="border-b last:border-b-0 transition-colors"
                      style={{ borderColor: 'var(--border-subtle)' }}
                    >
                      <td
                        className="px-4 py-3 font-mono-code text-xs align-middle"
                        style={{ color: 'var(--text-secondary)' }}
                      >
                        {problem.serialNo}
                        {problem.subSerialNo}
                      </td>

                      <td className="px-4 py-3 align-middle">
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => setSelectedProblemId(problem.problemId)}
                            className="text-left font-medium hover:underline cursor-pointer"
                          >
                            {problem.problemName}
                          </button>
                          {safeUrl && (
                            <a
                              href={safeUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="shrink-0 opacity-65 hover:opacity-100"
                              style={{ color: 'var(--accent-primary)' }}
                              title={`Open on ${problem.platform}`}
                              aria-label={`Open ${problem.problemName} on ${problem.platform}`}
                            >
                              <ExternalLink className="h-3.5 w-3.5" />
                            </a>
                          )}
                        </div>
                        <div className="mt-0.5 text-[11px] md:hidden" style={{ color: 'var(--text-secondary)' }}>
                          {problem.topic} &bull; {problem.platform} &bull; L{problem.difficulty}
                        </div>
                      </td>

                      <td className="px-4 py-3 hidden md:table-cell align-middle">
                        <div className="text-xs font-medium">{problem.topic}</div>
                        <div className="text-[11px]" style={{ color: 'var(--text-secondary)' }}>
                          {problem.phase}
                          {problem.subtopic ? ` • ${problem.subtopic}` : ''}
                        </div>
                      </td>

                      <td className="px-4 py-3 hidden xl:table-cell align-middle">
                        <span
                          className="inline-block rounded-md px-2 py-0.5 text-[11px] font-medium"
                          style={{
                            backgroundColor: 'var(--bg-surface-subtle)',
                            color: 'var(--text-secondary)',
                          }}
                        >
                          {problem.platform} &bull; L{problem.difficulty}
                        </span>
                      </td>

                      <td className="px-4 py-3 align-middle">
                        <select
                          aria-label={`Status for ${problem.problemName}`}
                          value={status}
                          onChange={(e) =>
                            void updateProblemStatus(
                              problem.problemId,
                              e.target.value as ProblemStatus,
                            )
                          }
                          className="w-full rounded-lg border px-2.5 py-1.5 text-xs font-medium focus:outline-none cursor-pointer"
                          style={statusSelectStyle(status)}
                        >
                          {PROBLEM_STATUSES.map((s) => (
                            <option key={s} value={s}>
                              {s}
                            </option>
                          ))}
                        </select>
                      </td>

                      <td className="px-4 py-3 align-middle">
                        <select
                          aria-label={`Revisit flag for ${problem.problemName}`}
                          value={revisit}
                          onChange={(e) =>
                            void updateProblemRevisit(
                              problem.problemId,
                              e.target.value as RevisitStatus,
                            )
                          }
                          className="w-full rounded-lg border px-2.5 py-1.5 text-xs focus:outline-none cursor-pointer"
                          style={{
                            backgroundColor:
                              revisit === 'Revisit' || revisit === 'Can Revisit'
                                ? 'var(--status-tried-bg)'
                                : 'var(--bg-surface-subtle)',
                            borderColor: 'var(--border-strong)',
                            color:
                              revisit === 'Revisit' || revisit === 'Can Revisit'
                                ? 'var(--status-tried-fg)'
                                : 'var(--text-primary)',
                          }}
                        >
                          {REVISIT_STATUSES.map((r) => (
                            <option key={r} value={r}>
                              {r}
                            </option>
                          ))}
                        </select>
                      </td>

                      <td className="px-4 py-3 text-right align-middle">
                        <button
                          type="button"
                          onClick={() => setSelectedProblemId(problem.problemId)}
                          className="inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs font-medium cursor-pointer"
                          style={
                            hasNotes
                              ? {
                                  backgroundColor: 'var(--accent-container)',
                                  borderColor: 'transparent',
                                  color: 'var(--accent-on-container)',
                                }
                              : {
                                  backgroundColor: 'transparent',
                                  borderColor: 'var(--border-subtle)',
                                  color: 'var(--text-secondary)',
                                }
                          }
                        >
                          <FileText className="h-3.5 w-3.5" />
                          {hasNotes ? 'View' : 'Add'}
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <ProblemDetailDrawer
        problem={selectedProblem}
        progress={selectedProblem ? progressMap.get(selectedProblem.problemId) : undefined}
        onClose={() => setSelectedProblemId(null)}
        onChangeStatus={async (s) => {
          if (selectedProblem) await updateProblemStatus(selectedProblem.problemId, s);
        }}
        onChangeRevisit={async (r) => {
          if (selectedProblem) await updateProblemRevisit(selectedProblem.problemId, r);
        }}
        onSaveNotes={async (notes) => {
          if (selectedProblem) await updateProblemNotes(selectedProblem.problemId, notes);
        }}
      />
    </div>
  );
}

function FilterSelect({
  label,
  value,
  onChange,
  options,
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  options: Array<{ value: string; label: string }>;
}) {
  return (
    <select
      aria-label={label}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className="w-full rounded-lg border px-2.5 py-1.5 text-xs focus:outline-none cursor-pointer"
      style={{
        backgroundColor: value ? 'var(--accent-container)' : 'var(--bg-surface-subtle)',
        borderColor: 'var(--border-strong)',
        color: value ? 'var(--accent-on-container)' : 'var(--text-primary)',
      }}
    >
      <option value="">{label}</option>
      {options.map((opt) => (
        <option key={opt.value} value={opt.value}>
          {opt.label}
        </option>
      ))}
    </select>
  );
}

function statusSelectStyle(status: ProblemStatus): React.CSSProperties {
  if (status === 'Done') {
    return {
      backgroundColor: 'var(--status-done-bg)',
      borderColor: 'transparent',
      color: 'var(--status-done-fg)',
    };
  }
  if (status === 'Code Done (but has error)') {
    return {
      backgroundColor: 'var(--status-error-bg)',
      borderColor: 'transparent',
      color: 'var(--status-error-fg)',
    };
  }
  if (status === "Tried (couldn't think of logic)" || status === "Logic Done (couldn't code)") {
    return {
      backgroundColor: 'var(--status-tried-bg)',
      borderColor: 'transparent',
      color: 'var(--status-tried-fg)',
    };
  }
  return {
    backgroundColor: 'var(--bg-surface-subtle)',
    borderColor: 'var(--border-strong)',
    color: 'var(--text-primary)',
  };
}
