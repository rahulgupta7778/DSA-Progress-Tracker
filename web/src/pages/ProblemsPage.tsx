import React, { useCallback, useDeferredValue, useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AlignJustify,
  ArrowUpDown,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
  FileText,
  Filter,
  List,
  RotateCcw,
  Search,
  X,
} from 'lucide-react';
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
import {
  filterAndSortProblems,
  type ProblemSortOption,
} from '../domain/problemFilters';
import {
  detectCompletionMilestone,
  type CompletionMilestone,
} from '../domain/focusProblem';
import { ProblemDetailDrawer } from '../components/ProblemDetailDrawer';
import { DifficultyBadge, PlatformBadge } from '../components/PlatformDifficultyBadges';
import { CelebrationToast } from '../components/CelebrationToast';

type PageSizeOption = 50 | 100 | 0; // 0 = All
type RowDensity = 'comfortable' | 'compact';

const DENSITY_STORAGE_KEY = 'dsa_tracker_table_density';

function loadInitialDensity(): RowDensity {
  try {
    return window.localStorage.getItem(DENSITY_STORAGE_KEY) === 'compact'
      ? 'compact'
      : 'comfortable';
  } catch {
    return 'comfortable';
  }
}

const SORT_LABELS: Record<ProblemSortOption, string> = {
  ORIGINAL: 'Original Order',
  NAME_ASC: 'Name (A–Z)',
  DIFFICULTY_ASC: 'Difficulty (1 → 5)',
  DIFFICULTY_DESC: 'Difficulty (5 → 1)',
};

export function ProblemsPage() {
  const {
    masterProblems,
    progressMap,
    updateProblemStatus,
    updateProblemRevisit,
    updateProblemNotes,
  } = useApp();

  const [searchParams] = useSearchParams();
  const [search, setSearch] = useState('');
  const deferredSearch = useDeferredValue(search);
  const [phaseFilter, setPhaseFilter] = useState(() => searchParams.get('phase') ?? '');
  const [topicFilter, setTopicFilter] = useState(() => searchParams.get('topic') ?? '');
  const [subtopicFilter, setSubtopicFilter] = useState('');
  const [difficultyFilter, setDifficultyFilter] = useState('');
  const [platformFilter, setPlatformFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [revisitFilter, setRevisitFilter] = useState('');
  const [onlyWithNotes, setOnlyWithNotes] = useState(false);
  const [sortBy, setSortBy] = useState<ProblemSortOption>('ORIGINAL');

  const [pageSize, setPageSize] = useState<PageSizeOption>(50);
  const [page, setPage] = useState(1);
  const [selectedProblemId, setSelectedProblemId] = useState<ProblemId | null>(null);
  const [density, setDensity] = useState<RowDensity>(loadInitialDensity);
  const [milestone, setMilestone] = useState<CompletionMilestone | null>(null);
  const [recentlyDoneId, setRecentlyDoneId] = useState<ProblemId | null>(null);
  const searchInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    try {
      window.localStorage.setItem(DENSITY_STORAGE_KEY, density);
    } catch {
      // Ignore storage quota / privacy mode errors
    }
  }, [density]);

  // Press `/` anywhere outside form inputs to jump straight to problem search
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== '/' || e.metaKey || e.ctrlKey || e.altKey) return;
      const target = e.target as HTMLElement | null;
      if (
        target &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.tagName === 'SELECT' ||
          target.isContentEditable)
      ) {
        return;
      }
      e.preventDefault();
      searchInputRef.current?.focus();
      searchInputRef.current?.select();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  useEffect(() => {
    if (!recentlyDoneId) return;
    const timer = window.setTimeout(() => setRecentlyDoneId(null), 900);
    return () => window.clearTimeout(timer);
  }, [recentlyDoneId]);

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

  const filteredProblems = useMemo(
    () =>
      filterAndSortProblems(masterProblems, progressMap, {
        search: deferredSearch,
        phase: phaseFilter,
        topic: topicFilter,
        subtopic: subtopicFilter,
        difficulty: difficultyFilter,
        platform: platformFilter,
        status: statusFilter,
        revisit: revisitFilter,
        onlyWithNotes,
        sortBy,
      }),
    [
      masterProblems,
      progressMap,
      deferredSearch,
      phaseFilter,
      topicFilter,
      subtopicFilter,
      difficultyFilter,
      platformFilter,
      statusFilter,
      revisitFilter,
      onlyWithNotes,
      sortBy,
    ],
  );

  // Reset pagination whenever filters, search, sort, or page size change
  useEffect(() => {
    setPage(1);
  }, [
    deferredSearch,
    phaseFilter,
    topicFilter,
    subtopicFilter,
    difficultyFilter,
    platformFilter,
    statusFilter,
    revisitFilter,
    onlyWithNotes,
    sortBy,
    pageSize,
  ]);

  const totalPages = pageSize === 0 ? 1 : Math.max(1, Math.ceil(filteredProblems.length / pageSize));
  const safePage = Math.min(page, totalPages);
  const pageStartIndex = pageSize === 0 ? 0 : (safePage - 1) * pageSize;
  const visibleProblems = useMemo(
    () =>
      pageSize === 0
        ? filteredProblems
        : filteredProblems.slice(pageStartIndex, pageStartIndex + pageSize),
    [filteredProblems, pageSize, pageStartIndex],
  );

  const activeFilterChips = useMemo(() => {
    const chips: Array<{ key: string; label: string; onClear: () => void }> = [];
    if (search.trim()) {
      chips.push({ key: 'search', label: `Search: "${search.trim()}"`, onClear: () => setSearch('') });
    }
    if (phaseFilter) {
      chips.push({
        key: 'phase',
        label: `Phase: ${phaseFilter}`,
        onClear: () => {
          setPhaseFilter('');
          setTopicFilter('');
          setSubtopicFilter('');
        },
      });
    }
    if (topicFilter) {
      chips.push({
        key: 'topic',
        label: `Topic: ${topicFilter}`,
        onClear: () => {
          setTopicFilter('');
          setSubtopicFilter('');
        },
      });
    }
    if (subtopicFilter) {
      chips.push({
        key: 'subtopic',
        label: `Subtopic: ${subtopicFilter}`,
        onClear: () => setSubtopicFilter(''),
      });
    }
    if (difficultyFilter) {
      chips.push({
        key: 'difficulty',
        label: formatDifficultyLabel(difficultyFilter),
        onClear: () => setDifficultyFilter(''),
      });
    }
    if (platformFilter) {
      chips.push({
        key: 'platform',
        label: `Platform: ${platformFilter}`,
        onClear: () => setPlatformFilter(''),
      });
    }
    if (statusFilter) {
      chips.push({
        key: 'status',
        label: `Status: ${statusFilter}`,
        onClear: () => setStatusFilter(''),
      });
    }
    if (revisitFilter) {
      chips.push({
        key: 'revisit',
        label: `Revisit: ${revisitFilter}`,
        onClear: () => setRevisitFilter(''),
      });
    }
    if (onlyWithNotes) {
      chips.push({
        key: 'notes',
        label: 'Has Notes',
        onClear: () => setOnlyWithNotes(false),
      });
    }
    if (sortBy !== 'ORIGINAL') {
      chips.push({
        key: 'sort',
        label: `Sort: ${SORT_LABELS[sortBy]}`,
        onClear: () => setSortBy('ORIGINAL'),
      });
    }
    return chips;
  }, [
    search,
    phaseFilter,
    topicFilter,
    subtopicFilter,
    difficultyFilter,
    platformFilter,
    statusFilter,
    revisitFilter,
    onlyWithNotes,
    sortBy,
  ]);

  const clearFilters = useCallback(() => {
    setSearch('');
    setPhaseFilter('');
    setTopicFilter('');
    setSubtopicFilter('');
    setDifficultyFilter('');
    setPlatformFilter('');
    setStatusFilter('');
    setRevisitFilter('');
    setOnlyWithNotes(false);
    setSortBy('ORIGINAL');
  }, []);

  const handleOpenProblem = useCallback((id: ProblemId) => {
    setSelectedProblemId(id);
  }, []);

  const handleChangeStatus = useCallback(
    (id: ProblemId, nextStatus: ProblemStatus) => {
      if (nextStatus === 'Done') {
        setRecentlyDoneId(id);
      }
      const targetProblem = masterProblems.find((p) => p.problemId === id);
      if (targetProblem) {
        const detected = detectCompletionMilestone(
          targetProblem,
          masterProblems,
          progressMap,
          nextStatus,
        );
        if (detected) {
          setMilestone(detected);
        }
      }
      void updateProblemStatus(id, nextStatus);
    },
    [masterProblems, progressMap, updateProblemStatus],
  );

  const handleChangeRevisit = useCallback(
    (id: ProblemId, nextRevisit: RevisitStatus) => {
      void updateProblemRevisit(id, nextRevisit);
    },
    [updateProblemRevisit],
  );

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

        {activeFilterChips.length > 0 && (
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
            Clear all ({activeFilterChips.length})
          </button>
        )}
      </div>

      {/* Search, Sort & Filter Toolbar */}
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
              ref={searchInputRef}
              type="search"
              aria-label="Search problems"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search problem name, #serial, topic, subtopic, or personal notes..."
              className="w-full rounded-lg border py-2 pl-9 pr-10 text-sm focus:outline-none"
              style={{
                backgroundColor: 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-strong)',
                color: 'var(--text-primary)',
              }}
            />
            {!search && (
              <kbd
                aria-hidden="true"
                className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 hidden sm:inline-flex items-center rounded border px-1.5 py-0.5 font-mono-code text-[10px] font-medium"
                style={{
                  backgroundColor: 'var(--bg-surface)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-secondary)',
                }}
              >
                /
              </kbd>
            )}
          </div>

          <div className="inline-flex items-center gap-1.5">
            <ArrowUpDown className="h-3.5 w-3.5 shrink-0" style={{ color: 'var(--text-secondary)' }} />
            <select
              aria-label="Sort problems"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as ProblemSortOption)}
              className="rounded-lg border px-2.5 py-2 text-xs font-medium focus:outline-none cursor-pointer"
              style={{
                backgroundColor:
                  sortBy !== 'ORIGINAL' ? 'var(--accent-container)' : 'var(--bg-surface-subtle)',
                borderColor: 'var(--border-strong)',
                color:
                  sortBy !== 'ORIGINAL' ? 'var(--accent-on-container)' : 'var(--text-primary)',
              }}
            >
              {(Object.keys(SORT_LABELS) as ProblemSortOption[]).map((key) => (
                <option key={key} value={key}>
                  Sort: {SORT_LABELS[key]}
                </option>
              ))}
            </select>
          </div>

          <label
            className="inline-flex items-center gap-2 rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer select-none"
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

          <div
            className="inline-flex items-center rounded-lg border p-0.5"
            role="group"
            aria-label="Table row density"
            style={{
              backgroundColor: 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-strong)',
            }}
          >
            <button
              type="button"
              onClick={() => setDensity('comfortable')}
              aria-pressed={density === 'comfortable'}
              title="Comfortable row spacing"
              className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-medium cursor-pointer transition-colors"
              style={
                density === 'comfortable'
                  ? { backgroundColor: 'var(--bg-surface)', color: 'var(--text-primary)' }
                  : { color: 'var(--text-secondary)' }
              }
            >
              <List className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Comfy</span>
            </button>
            <button
              type="button"
              onClick={() => setDensity('compact')}
              aria-pressed={density === 'compact'}
              title="Compact row spacing"
              className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-medium cursor-pointer transition-colors"
              style={
                density === 'compact'
                  ? { backgroundColor: 'var(--bg-surface)', color: 'var(--text-primary)' }
                  : { color: 'var(--text-secondary)' }
              }
            >
              <AlignJustify className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Compact</span>
            </button>
          </div>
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

        {/* Individual removable filter chips */}
        {activeFilterChips.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 pt-1">
            {activeFilterChips.map((chip) => (
              <button
                key={chip.key}
                type="button"
                onClick={chip.onClear}
                className="animate-dsa-pop dsa-btn-tactile inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium cursor-pointer hover:opacity-85"
                style={{
                  backgroundColor: 'var(--accent-container)',
                  color: 'var(--accent-on-container)',
                }}
                aria-label={`Remove filter ${chip.label}`}
              >
                <span>{chip.label}</span>
                <X className="h-3 w-3" />
              </button>
            ))}
          </div>
        )}
      </div>

      {/* Problems Table */}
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
                  <th className="px-4 py-3 hidden xl:table-cell">Platform &amp; Diff</th>
                  <th className="px-4 py-3 w-52">Status</th>
                  <th className="px-4 py-3 w-44">Revisit</th>
                  <th className="px-4 py-3 w-24 text-right">Notes</th>
                </tr>
              </thead>
              <tbody>
                {visibleProblems.map((problem) => {
                  const record = progressMap.get(problem.problemId);
                  const status = record?.status ?? DEFAULT_PROBLEM_STATUS;
                  const revisit = record?.revisit ?? DEFAULT_REVISIT_STATUS;
                  const hasNotes = Boolean(record?.notes && record.notes.trim().length > 0);
                  return (
                    <ProblemTableRow
                      key={problem.problemId}
                      problem={problem}
                      status={status}
                      revisit={revisit}
                      hasNotes={hasNotes}
                      compact={density === 'compact'}
                      justCompleted={recentlyDoneId === problem.problemId}
                      onOpen={handleOpenProblem}
                      onChangeStatus={handleChangeStatus}
                      onChangeRevisit={handleChangeRevisit}
                    />
                  );
                })}
              </tbody>
            </table>
          </div>

          {/* Pagination Footer */}
          <div
            className="flex flex-wrap items-center justify-between gap-3 border-t px-4 py-3 text-xs"
            style={{
              backgroundColor: 'var(--bg-surface-subtle)',
              borderColor: 'var(--border-subtle)',
              color: 'var(--text-secondary)',
            }}
          >
            <div className="flex items-center gap-2">
              <span>
                Showing{' '}
                <strong style={{ color: 'var(--text-primary)' }}>
                  {pageStartIndex + 1}–{Math.min(pageStartIndex + visibleProblems.length, filteredProblems.length)}
                </strong>{' '}
                of <strong style={{ color: 'var(--text-primary)' }}>{filteredProblems.length}</strong>
              </span>
              <span aria-hidden="true">&bull;</span>
              <label className="inline-flex items-center gap-1.5">
                <span>Rows:</span>
                <select
                  aria-label="Problems per page"
                  value={pageSize}
                  onChange={(e) => setPageSize(Number(e.target.value) as PageSizeOption)}
                  className="rounded-md border px-2 py-1 text-xs cursor-pointer"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                >
                  <option value={50}>50</option>
                  <option value={100}>100</option>
                  <option value={0}>All ({filteredProblems.length})</option>
                </select>
              </label>
            </div>

            {pageSize !== 0 && totalPages > 1 && (
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={safePage <= 1}
                  onClick={() => setPage((p) => Math.max(1, p - 1))}
                  className="inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 font-medium disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                >
                  <ChevronLeft className="h-3.5 w-3.5" />
                  Prev
                </button>
                <span className="font-mono-code">
                  Page {safePage} / {totalPages}
                </span>
                <button
                  type="button"
                  disabled={safePage >= totalPages}
                  onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
                  className="inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 font-medium disabled:opacity-40 cursor-pointer disabled:cursor-not-allowed"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--text-primary)',
                  }}
                >
                  Next
                  <ChevronRight className="h-3.5 w-3.5" />
                </button>
              </div>
            )}
          </div>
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
            if (detected) {
              setMilestone(detected);
              setRecentlyDoneId(selectedProblem.problemId);
            }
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

interface ProblemTableRowProps {
  problem: MasterProblem;
  status: ProblemStatus;
  revisit: RevisitStatus;
  hasNotes: boolean;
  compact: boolean;
  justCompleted: boolean;
  onOpen: (id: ProblemId) => void;
  onChangeStatus: (id: ProblemId, status: ProblemStatus) => void;
  onChangeRevisit: (id: ProblemId, revisit: RevisitStatus) => void;
}

const ProblemTableRow = React.memo(function ProblemTableRow({
  problem,
  status,
  revisit,
  hasNotes,
  compact,
  justCompleted,
  onOpen,
  onChangeStatus,
  onChangeRevisit,
}: ProblemTableRowProps) {
  const safeUrl = sanitizeExternalUrl(problem.problemUrl);
  const cellPad = compact ? 'px-4 py-1.5' : 'px-4 py-3';

  return (
    <tr
      className={`border-b last:border-b-0 transition-colors hover:bg-[var(--bg-surface-subtle)] ${
        justCompleted ? 'animate-row-done-flash' : ''
      }`}
      style={{ borderColor: 'var(--border-subtle)' }}
    >
      <td
        className={`${cellPad} font-mono-code text-xs align-middle`}
        style={{ color: 'var(--text-secondary)' }}
      >
        {problem.serialNo}
      </td>

      <td className={`${cellPad} align-middle`}>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => onOpen(problem.problemId)}
            className={`text-left font-medium hover:underline cursor-pointer ${
              compact ? 'text-xs' : 'text-sm'
            }`}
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
        <div className="mt-1 flex flex-wrap items-center gap-1.5 xl:hidden">
          <span className="text-[11px] md:hidden" style={{ color: 'var(--text-secondary)' }}>
            {problem.topic}
          </span>
          <PlatformBadge platform={problem.platform} />
          <DifficultyBadge difficulty={problem.difficulty} compact />
        </div>
      </td>

      <td className={`${cellPad} hidden md:table-cell align-middle`}>
        <div className="text-xs font-medium">{problem.topic}</div>
        <div className="text-[11px]" style={{ color: 'var(--text-secondary)' }}>
          {problem.phase}
          {problem.subtopic ? ` • ${problem.subtopic}` : ''}
        </div>
      </td>

      <td className={`${cellPad} hidden xl:table-cell align-middle`}>
        <div className="flex flex-wrap items-center gap-1.5">
          <PlatformBadge platform={problem.platform} />
          <DifficultyBadge difficulty={problem.difficulty} compact />
        </div>
      </td>

      <td className={`${cellPad} align-middle`}>
        <div className="flex items-center gap-1.5">
          {status === 'Done' && (
            <CheckCircle2
              key={`done-${problem.problemId}-${justCompleted ? 'pop' : 'idle'}`}
              className={`h-4 w-4 shrink-0 ${justCompleted ? 'animate-dsa-pop' : ''}`}
              style={{ color: 'var(--status-done-fg)' }}
              aria-hidden="true"
            />
          )}
          <select
            aria-label={`Status for ${problem.problemName}`}
            value={status}
            onChange={(e) => onChangeStatus(problem.problemId, e.target.value as ProblemStatus)}
            className={`w-full rounded-lg border px-2.5 text-xs font-medium focus:outline-none cursor-pointer transition-colors ${
              compact ? 'py-1' : 'py-1.5'
            }`}
            style={statusSelectStyle(status)}
          >
            {PROBLEM_STATUSES.map((s) => (
              <option key={s} value={s}>
                {s}
              </option>
            ))}
          </select>
        </div>
      </td>

      <td className={`${cellPad} align-middle`}>
        <select
          aria-label={`Revisit flag for ${problem.problemName}`}
          value={revisit}
          onChange={(e) => onChangeRevisit(problem.problemId, e.target.value as RevisitStatus)}
          className={`w-full rounded-lg border px-2.5 text-xs focus:outline-none cursor-pointer transition-colors ${
            compact ? 'py-1' : 'py-1.5'
          }`}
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

      <td className={`${cellPad} text-right align-middle`}>
        <button
          type="button"
          onClick={() => onOpen(problem.problemId)}
          className={`inline-flex items-center gap-1 rounded-lg border px-2.5 text-xs font-medium cursor-pointer ${
            compact ? 'py-1' : 'py-1.5'
          }`}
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
});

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
