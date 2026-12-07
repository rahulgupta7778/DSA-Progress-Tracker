import { Link } from 'react-router-dom';
import {
  ArrowRight,
  BookmarkCheck,
  CheckCircle2,
  Compass,
  Download,
  Flame,
  HardDriveDownload,
  Layers,
  Monitor,
  Moon,
  RefreshCw,
  ShieldCheck,
  SlidersHorizontal,
  Smartphone,
  Sun,
} from 'lucide-react';
import { AndroidAppDownloadCard } from '../components/AndroidAppDownloadCard';
import { BrandLogo } from '../components/BrandLogo';
import { DifficultyBadge, PlatformBadge } from '../components/PlatformDifficultyBadges';
import { useAndroidRelease } from '../context/AndroidReleaseContext';
import { useTheme } from '../context/ThemeContext';
import {
  AUTHENTIC_DIFFICULTY_COUNTS,
  AUTHENTIC_PHASES,
  AUTHENTIC_PLATFORM_COUNTS,
  AUTHENTIC_ROADMAP_TOTAL_PHASES,
  AUTHENTIC_ROADMAP_TOTAL_PROBLEMS,
  AUTHENTIC_ROADMAP_TOTAL_TOPICS,
} from '../domain/roadmapOverviewData';

const FEATURES = [
  {
    icon: Compass,
    title: 'Smart "Up Next" Focus',
    description:
      'Skip decision fatigue. Home automatically surfaces your next Revisit item or earliest unsolved roadmap problem with one-click launch and Mark Done.',
  },
  {
    icon: Flame,
    title: 'Daily Activity Heatmap',
    description:
      'Track real daily solving consistency with a GitHub-style contribution calendar, active day totals, and current & longest streaks.',
  },
  {
    icon: BookmarkCheck,
    title: 'Revisit Queue',
    description:
      'Flag tricky problems as Revisit or Can Revisit so they stay organized in a dedicated spaced-repetition queue until mastered.',
  },
  {
    icon: SlidersHorizontal,
    title: 'Fast Filtering & Ergonomics',
    description:
      'Filter by phase, topic, subtopic, platform, difficulty (1–5), status, or notes. Press / to search instantly and toggle Comfortable or Compact rows.',
  },
  {
    icon: RefreshCw,
    title: 'Web & Android Sync',
    description:
      'Every status update, revisit flag, and personal note saves locally immediately for offline speed and syncs seamlessly across devices.',
  },
  {
    icon: HardDriveDownload,
    title: 'Portable JSON Backups',
    description:
      'Export your complete progress and personal approach notes anytime as clean JSON, with safe previewed merge or replace restore.',
  },
] as const;

const TRACKING_STAGES = [
  { label: 'Not Attempted', tone: 'neutral' },
  { label: 'Tried', tone: 'tried' },
  { label: 'Logic Done', tone: 'accent' },
  { label: 'Code Done', tone: 'error' },
  { label: 'Done', tone: 'done' },
] as const;

export function LandingPage() {
  const { mode, cycleMode } = useTheme();
  const { release, markDownloaded } = useAndroidRelease();

  const maxDiffCount = Math.max(...AUTHENTIC_DIFFICULTY_COUNTS.map((d) => d.count));

  const ThemeIcon = mode === 'dark' ? Moon : mode === 'light' ? Sun : Monitor;
  const themeLabel =
    mode === 'dark' ? 'Dark theme' : mode === 'light' ? 'Light theme' : 'System theme';

  return (
    <div
      className="min-h-screen flex flex-col selection:bg-[var(--accent-container)] selection:text-[var(--accent-on-container)]"
      style={{ backgroundColor: 'var(--bg-canvas)', color: 'var(--text-primary)' }}
      data-testid="landing-page"
    >
      {/* Sticky Glassmorphic Navbar */}
      <header
        className="sticky top-0 z-40 border-b backdrop-blur-md"
        style={{
          backgroundColor: 'color-mix(in srgb, var(--bg-canvas) 84%, transparent)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-4 py-3.5 sm:px-6 lg:px-8">
          <Link to="/" className="flex items-center gap-2.5 group">
            <BrandLogo size="sm" />
            <div className="leading-tight">
              <span className="block text-sm font-bold tracking-tight">DSA Tracker</span>
              <span
                className="hidden sm:block text-[11px]"
                style={{ color: 'var(--text-secondary)' }}
              >
                Your DSA Journey, Organized.
              </span>
            </div>
          </Link>

          <nav
            className="hidden md:flex items-center gap-6 text-xs font-medium"
            aria-label="Landing sections"
            style={{ color: 'var(--text-secondary)' }}
          >
            <a href="#features" className="transition-colors hover:text-[var(--text-primary)]">
              Features
            </a>
            <a href="#curriculum" className="transition-colors hover:text-[var(--text-primary)]">
              9-Phase Curriculum
            </a>
            <a href="#mobile-app" className="transition-colors hover:text-[var(--text-primary)]">
              Android App
            </a>
          </nav>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={cycleMode}
              title={`Theme: ${themeLabel} (click to switch)`}
              aria-label={`Switch color theme (currently ${themeLabel})`}
              className="inline-flex h-9 w-9 items-center justify-center rounded-xl border transition-colors cursor-pointer"
              style={{
                backgroundColor: 'var(--bg-surface)',
                borderColor: 'var(--border-subtle)',
                color: 'var(--text-secondary)',
              }}
            >
              <ThemeIcon className="h-4 w-4" />
            </button>

            <Link
              to="/auth"
              className="inline-flex items-center rounded-xl border px-3.5 py-2 text-xs font-semibold transition-colors"
              style={{
                backgroundColor: 'var(--bg-surface)',
                borderColor: 'var(--border-strong)',
                color: 'var(--text-primary)',
              }}
              data-testid="landing-nav-signin"
            >
              Sign In
            </Link>

            <Link
              to="/auth?mode=signup"
              className="hidden sm:inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold text-white transition-opacity hover:opacity-95 shadow-sm"
              style={{
                background: 'linear-gradient(135deg, var(--accent-primary), var(--accent-secondary))',
              }}
              data-testid="landing-nav-signup"
            >
              Create Account
              <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </div>
        </div>
      </header>

      <main className="flex-1">
        {/* Hero Section */}
        <section className="relative overflow-hidden border-b" style={{ borderColor: 'var(--border-subtle)' }}>
          {/* Ambient Midnight Cobalt radial glow + developer dot grid */}
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-0 landing-grid-bg opacity-45"
          />
          <div
            aria-hidden="true"
            className="pointer-events-none absolute -top-28 left-1/2 h-[420px] w-[760px] -translate-x-1/2 rounded-full blur-3xl"
            style={{
              background:
                'radial-gradient(ellipse at center, var(--hero-glow) 0%, transparent 72%)',
            }}
          />

          <div className="relative mx-auto max-w-6xl px-4 py-14 sm:px-6 sm:py-20 lg:px-8 lg:py-24">
            <div className="grid grid-cols-1 items-center gap-12 lg:grid-cols-12 lg:gap-10">
              {/* Left Hero Copy */}
              <div className="lg:col-span-6 space-y-6">
                <div
                  className="inline-flex items-center gap-2 rounded-full border px-3.5 py-1.5 text-xs font-semibold"
                  style={{
                    backgroundColor: 'var(--accent-container)',
                    borderColor: 'var(--border-strong)',
                    color: 'var(--accent-on-container)',
                  }}
                >
                  <span
                    className="h-2 w-2 rounded-full animate-pulse"
                    style={{ backgroundColor: 'var(--accent-secondary)' }}
                    aria-hidden="true"
                  />
                  <span>
                    {AUTHENTIC_ROADMAP_TOTAL_PROBLEMS} Problems &bull; {AUTHENTIC_ROADMAP_TOTAL_PHASES} Phases &bull; Web &amp; Android
                  </span>
                </div>

                <h1 className="text-4xl font-extrabold tracking-tight leading-[1.08] sm:text-5xl lg:text-[52px]">
                  Master Data Structures &amp; Algorithms,{' '}
                  <span className="landing-gradient-text">One Phase at a Time.</span>
                </h1>

                <p
                  className="max-w-xl text-base leading-relaxed sm:text-[17px]"
                  style={{ color: 'var(--text-secondary)' }}
                >
                  A focused, distraction-free workspace built around a structured{' '}
                  <strong style={{ color: 'var(--text-primary)' }}>
                    {AUTHENTIC_ROADMAP_TOTAL_PROBLEMS}-problem DSA roadmap
                  </strong>
                  . Track five granular solving stages, manage spaced-repetition revisits, write
                  personal approach notes, and stay in sync between Web and Android.
                </p>

                {/* Primary CTAs */}
                <div className="flex flex-wrap items-center gap-3 pt-1">
                  <Link
                    to="/auth"
                    className="inline-flex items-center gap-2 rounded-xl px-5 py-3 text-sm font-semibold text-white transition-all hover:opacity-95 shadow-md"
                    style={{
                      background:
                        'linear-gradient(135deg, var(--accent-primary), var(--accent-secondary))',
                    }}
                    data-testid="landing-hero-signin"
                  >
                    Sign In to Workspace
                    <ArrowRight className="h-4 w-4" />
                  </Link>

                  <Link
                    to="/auth?mode=signup"
                    className="inline-flex items-center gap-2 rounded-xl border px-5 py-3 text-sm font-semibold transition-colors"
                    style={{
                      backgroundColor: 'var(--bg-surface)',
                      borderColor: 'var(--border-strong)',
                      color: 'var(--text-primary)',
                    }}
                    data-testid="landing-hero-signup"
                  >
                    Create Account
                  </Link>

                  {release ? (
                    <a
                      href={release.apkDownloadUrl}
                      download={release.apkFileName}
                      rel="noopener noreferrer"
                      onClick={markDownloaded}
                      className="inline-flex items-center gap-1.5 rounded-xl border px-4 py-3 text-xs font-semibold transition-colors"
                      style={{
                        backgroundColor: 'var(--bg-surface-subtle)',
                        borderColor: 'var(--border-subtle)',
                        color: 'var(--accent-primary)',
                      }}
                    >
                      <Download className="h-3.5 w-3.5" />
                      Android APK ({release.version})
                    </a>
                  ) : (
                    <a
                      href="#mobile-app"
                      className="inline-flex items-center gap-1.5 rounded-xl border px-4 py-3 text-xs font-semibold transition-colors"
                      style={{
                        backgroundColor: 'var(--bg-surface-subtle)',
                        borderColor: 'var(--border-subtle)',
                        color: 'var(--text-secondary)',
                      }}
                    >
                      <Smartphone className="h-3.5 w-3.5" />
                      Android App
                    </a>
                  )}
                </div>

                {/* Compact Trust/Scope Line */}
                <div
                  className="flex flex-wrap items-center gap-x-5 gap-y-2 pt-2 text-xs"
                  style={{ color: 'var(--text-secondary)' }}
                >
                  <span className="inline-flex items-center gap-1.5">
                    <CheckCircle2 className="h-3.5 w-3.5" style={{ color: 'var(--status-done-fg)' }} />
                    Offline-first local cache
                  </span>
                  <span className="inline-flex items-center gap-1.5">
                    <ShieldCheck className="h-3.5 w-3.5" style={{ color: 'var(--accent-primary)' }} />
                    Invite-only private workspace
                  </span>
                  <span className="inline-flex items-center gap-1.5">
                    <Layers className="h-3.5 w-3.5" style={{ color: 'var(--accent-secondary)' }} />
                    Original curated links preserved
                  </span>
                </div>
              </div>

              {/* Right Column: Authentic Curriculum Blueprint Card */}
              <div className="lg:col-span-6">
                <div
                  className="relative overflow-hidden rounded-3xl border p-6 shadow-xl space-y-5"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-strong)',
                    backgroundImage:
                      'radial-gradient(circle at 90% 8%, var(--hero-glow) 0%, transparent 55%)',
                  }}
                  data-testid="landing-blueprint-card"
                >
                  {/* Card Top Bar */}
                  <div
                    className="flex items-center justify-between gap-3 border-b pb-4"
                    style={{ borderColor: 'var(--border-subtle)' }}
                  >
                    <div className="flex items-center gap-3">
                      <BrandLogo size="md" />
                      <div>
                        <p className="text-sm font-bold tracking-tight">Master DSA Roadmap</p>
                        <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
                          Authentic curriculum composition
                        </p>
                      </div>
                    </div>
                    <span
                      className="rounded-full px-3 py-1 text-xs font-mono-code font-bold"
                      style={{
                        backgroundColor: 'var(--accent-container)',
                        color: 'var(--accent-on-container)',
                      }}
                    >
                      {AUTHENTIC_ROADMAP_TOTAL_PROBLEMS} Problems
                    </span>
                  </div>

                  {/* Authentic Difficulty 1–5 Distribution */}
                  <div className="space-y-2.5">
                    <div className="flex items-center justify-between text-xs">
                      <span className="font-semibold">Difficulty Distribution (Levels 1–5)</span>
                      <span className="font-mono-code" style={{ color: 'var(--text-secondary)' }}>
                        Exact workbook scale
                      </span>
                    </div>
                    <div className="space-y-2">
                      {AUTHENTIC_DIFFICULTY_COUNTS.map((item) => {
                        const widthPct = Math.max(8, Math.round((item.count / maxDiffCount) * 100));
                        return (
                          <div key={item.level} className="flex items-center gap-3">
                            <div className="w-12 shrink-0">
                              <DifficultyBadge difficulty={item.level} compact />
                            </div>
                            <div
                              className="h-2.5 flex-1 overflow-hidden rounded-full"
                              style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
                            >
                              <div
                                className="h-full rounded-full transition-all duration-500"
                                style={{
                                  width: `${widthPct}%`,
                                  backgroundColor: `var(--diff-${item.level}-dot)`,
                                }}
                              />
                            </div>
                            <span
                              className="w-10 text-right font-mono-code text-xs font-semibold"
                              style={{ color: 'var(--text-secondary)' }}
                            >
                              {item.count}
                            </span>
                          </div>
                        );
                      })}
                    </div>
                  </div>

                  {/* Authentic Platforms */}
                  <div className="space-y-2 pt-1">
                    <p className="text-xs font-semibold">Included Coding Platforms</p>
                    <div className="flex flex-wrap items-center gap-2">
                      {AUTHENTIC_PLATFORM_COUNTS.map((item) => (
                        <div
                          key={item.platform}
                          className="inline-flex items-center gap-1.5 rounded-lg border px-2 py-1"
                          style={{
                            backgroundColor: 'var(--bg-surface-subtle)',
                            borderColor: 'var(--border-subtle)',
                          }}
                        >
                          <PlatformBadge platform={item.platform} />
                          <span
                            className="font-mono-code text-[11px] font-semibold pr-1"
                            style={{ color: 'var(--text-secondary)' }}
                          >
                            {item.count}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>

                  {/* 5-Stage Authentic Tracking Workflow */}
                  <div
                    className="rounded-2xl border p-3.5 space-y-2"
                    style={{
                      backgroundColor: 'var(--bg-surface-subtle)',
                      borderColor: 'var(--border-subtle)',
                    }}
                  >
                    <p
                      className="text-[11px] font-semibold uppercase tracking-wider"
                      style={{ color: 'var(--text-secondary)' }}
                    >
                      5-Stage Problem Workflow
                    </p>
                    <div className="flex flex-wrap items-center gap-1.5">
                      {TRACKING_STAGES.map((stage) => (
                        <span
                          key={stage.label}
                          className="rounded-md px-2 py-1 text-[11px] font-medium"
                          style={stagePillStyle(stage.tone)}
                        >
                          {stage.label}
                        </span>
                      ))}
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* Authentic Key Stats Band */}
        <section
          className="border-b"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="mx-auto grid max-w-6xl grid-cols-2 gap-6 px-4 py-8 sm:px-6 lg:grid-cols-4 lg:px-8">
            <StatHighlight
              value={String(AUTHENTIC_ROADMAP_TOTAL_PROBLEMS)}
              label="Curated Problems"
              sublabel="Ordered across the master sheet"
            />
            <StatHighlight
              value={String(AUTHENTIC_ROADMAP_TOTAL_PHASES)}
              label="Structured Phases"
              sublabel="Fundamentals through DP & Graphs"
            />
            <StatHighlight
              value={String(AUTHENTIC_ROADMAP_TOTAL_TOPICS)}
              label="Core DSA Topics"
              sublabel="Grouped with subtopics & links"
            />
            <StatHighlight
              value="Web + Android"
              label="Unified Experience"
              sublabel="Midnight Cobalt across devices"
            />
          </div>
        </section>

        {/* Bento Feature Grid */}
        <section id="features" className="mx-auto max-w-6xl px-4 py-16 sm:px-6 sm:py-20 lg:px-8">
          <div className="max-w-2xl space-y-2.5">
            <p
              className="text-xs font-bold uppercase tracking-widest"
              style={{ color: 'var(--accent-primary)' }}
            >
              Built for Real Preparation
            </p>
            <h2 className="text-2xl font-bold tracking-tight sm:text-3xl">
              Everything you need to stay consistent, nothing to distract you.
            </h2>
            <p className="text-sm leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
              Designed around how engineers actually practice DSA—fast keyboard search, granular
              solving statuses, spaced repetition, and your own notes synced everywhere.
            </p>
          </div>

          <div className="mt-10 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {FEATURES.map((feature) => {
              const Icon = feature.icon;
              return (
                <div
                  key={feature.title}
                  className="landing-card-hover rounded-2xl border p-6 space-y-3"
                  style={{
                    backgroundColor: 'var(--bg-surface)',
                    borderColor: 'var(--border-subtle)',
                  }}
                >
                  <div
                    className="inline-flex h-10 w-10 items-center justify-center rounded-xl"
                    style={{
                      backgroundColor: 'var(--accent-container)',
                      color: 'var(--accent-primary)',
                    }}
                  >
                    <Icon className="h-5 w-5" />
                  </div>
                  <h3 className="text-base font-semibold tracking-tight">{feature.title}</h3>
                  <p className="text-xs leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
                    {feature.description}
                  </p>
                </div>
              );
            })}
          </div>
        </section>

        {/* 9-Phase Authentic Curriculum Explorer */}
        <section
          id="curriculum"
          className="border-y"
          style={{
            backgroundColor: 'var(--bg-surface)',
            borderColor: 'var(--border-subtle)',
          }}
        >
          <div className="mx-auto max-w-6xl px-4 py-16 sm:px-6 sm:py-20 lg:px-8">
            <div className="flex flex-wrap items-end justify-between gap-4">
              <div className="max-w-2xl space-y-2">
                <p
                  className="text-xs font-bold uppercase tracking-widest"
                  style={{ color: 'var(--accent-primary)' }}
                >
                  The Authentic Roadmap
                </p>
                <h2 className="text-2xl font-bold tracking-tight sm:text-3xl">
                  {AUTHENTIC_ROADMAP_TOTAL_PHASES} Phases. {AUTHENTIC_ROADMAP_TOTAL_TOPICS} Topics.{' '}
                  {AUTHENTIC_ROADMAP_TOTAL_PROBLEMS} Problems.
                </h2>
                <p className="text-sm" style={{ color: 'var(--text-secondary)' }}>
                  Follow the exact progression from foundational data structures to exhaustive
                  search and dynamic programming.
                </p>
              </div>

              <Link
                to="/auth"
                className="inline-flex items-center gap-1.5 text-xs font-semibold hover:underline"
                style={{ color: 'var(--accent-primary)' }}
              >
                Open full roadmap after sign in
                <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            <div className="mt-8 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {AUTHENTIC_PHASES.map((phase) => {
                const sharePct = Math.max(
                  6,
                  Math.round((phase.problemCount / AUTHENTIC_ROADMAP_TOTAL_PROBLEMS) * 100),
                );
                return (
                  <div
                    key={phase.index}
                    className="landing-card-hover flex flex-col justify-between rounded-2xl border p-5 space-y-4"
                    style={{
                      backgroundColor: 'var(--bg-canvas)',
                      borderColor: 'var(--border-subtle)',
                    }}
                  >
                    <div className="space-y-2.5">
                      <div className="flex items-center justify-between gap-2">
                        <span
                          className="rounded-lg px-2.5 py-0.5 font-mono-code text-[11px] font-bold"
                          style={{
                            backgroundColor: 'var(--accent-container)',
                            color: 'var(--accent-on-container)',
                          }}
                        >
                          0{phase.index}
                        </span>
                        <span
                          className="font-mono-code text-xs font-semibold"
                          style={{ color: 'var(--text-secondary)' }}
                        >
                          {phase.problemCount} problems
                        </span>
                      </div>

                      <h3 className="text-xs font-bold leading-snug tracking-wide">
                        {phase.name}
                      </h3>
                    </div>

                    <div className="space-y-1.5">
                      <div
                        className="flex items-center justify-between text-[11px]"
                        style={{ color: 'var(--text-secondary)' }}
                      >
                        <span>
                          {phase.topicCount} {phase.topicCount === 1 ? 'topic' : 'topics'}
                        </span>
                        <span className="font-mono-code">{sharePct}% of roadmap</span>
                      </div>
                      <div
                        className="h-1.5 w-full overflow-hidden rounded-full"
                        style={{ backgroundColor: 'var(--bg-surface-subtle)' }}
                      >
                        <div
                          className="h-full rounded-full"
                          style={{
                            width: `${sharePct}%`,
                            background:
                              'linear-gradient(90deg, var(--accent-primary), var(--accent-secondary))',
                          }}
                        />
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </section>

        {/* Cross-Platform Android Companion Section */}
        <section id="mobile-app" className="mx-auto max-w-6xl px-4 py-16 sm:px-6 sm:py-20 lg:px-8">
          <div className="grid grid-cols-1 items-start gap-8 lg:grid-cols-12">
            <div className="lg:col-span-5 space-y-4">
              <div
                className="inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-semibold"
                style={{
                  backgroundColor: 'var(--accent-container)',
                  color: 'var(--accent-on-container)',
                }}
              >
                <Smartphone className="h-3.5 w-3.5" />
                Android Companion App
              </div>
              <h2 className="text-2xl font-bold tracking-tight sm:text-3xl">
                Review problems &amp; update notes on the go.
              </h2>
              <p className="text-sm leading-relaxed" style={{ color: 'var(--text-secondary)' }}>
                Use the Web workspace at your desk while coding and pick up right where you left
                off on your Android phone. Both platforms share the exact same Midnight Cobalt
                design, roadmap, and personal progress.
              </p>
              <ul className="space-y-2 pt-1 text-xs" style={{ color: 'var(--text-secondary)' }}>
                <li className="flex items-center gap-2">
                  <CheckCircle2 className="h-4 w-4 shrink-0" style={{ color: 'var(--status-done-fg)' }} />
                  <span>Works offline with automatic sync when back online</span>
                </li>
                <li className="flex items-center gap-2">
                  <CheckCircle2 className="h-4 w-4 shrink-0" style={{ color: 'var(--status-done-fg)' }} />
                  <span>Hero completion ring, Up Next focus card, and daily streak heatmap</span>
                </li>
                <li className="flex items-center gap-2">
                  <CheckCircle2 className="h-4 w-4 shrink-0" style={{ color: 'var(--status-done-fg)' }} />
                  <span>Built-in update checker directly from official releases</span>
                </li>
              </ul>
            </div>

            <div className="lg:col-span-7">
              <AndroidAppDownloadCard variant="full" />
            </div>
          </div>
        </section>

        {/* Closing CTA Section */}
        <section className="mx-auto max-w-6xl px-4 pb-16 sm:px-6 lg:px-8">
          <div
            className="relative overflow-hidden rounded-3xl border px-6 py-12 text-center sm:px-12"
            style={{
              backgroundColor: 'var(--bg-surface)',
              borderColor: 'var(--border-strong)',
              backgroundImage:
                'radial-gradient(ellipse at top center, var(--hero-glow) 0%, transparent 65%)',
            }}
          >
            <BrandLogo size="lg" className="mx-auto" />
            <h2 className="mt-4 text-2xl font-bold tracking-tight sm:text-3xl">
              Ready to organize your DSA prep?
            </h2>
            <p
              className="mx-auto mt-2 max-w-lg text-sm"
              style={{ color: 'var(--text-secondary)' }}
            >
              Sign in with your approved account to open your personal dashboard, track all{' '}
              {AUTHENTIC_ROADMAP_TOTAL_PROBLEMS} problems, and build daily solving momentum.
            </p>
            <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
              <Link
                to="/auth"
                className="inline-flex items-center gap-2 rounded-xl px-6 py-3 text-sm font-semibold text-white transition-opacity hover:opacity-95 shadow-md"
                style={{
                  background:
                    'linear-gradient(135deg, var(--accent-primary), var(--accent-secondary))',
                }}
              >
                Sign In
                <ArrowRight className="h-4 w-4" />
              </Link>
              <Link
                to="/auth?mode=signup"
                className="inline-flex items-center gap-2 rounded-xl border px-6 py-3 text-sm font-semibold transition-colors"
                style={{
                  backgroundColor: 'var(--bg-surface-subtle)',
                  borderColor: 'var(--border-strong)',
                  color: 'var(--text-primary)',
                }}
              >
                Create Account
              </Link>
            </div>
          </div>
        </section>
      </main>

      {/* Clean Footer */}
      <footer
        className="border-t"
        style={{
          backgroundColor: 'var(--bg-surface)',
          borderColor: 'var(--border-subtle)',
        }}
      >
        <div className="mx-auto flex max-w-6xl flex-col items-center justify-between gap-4 px-4 py-6 text-xs sm:flex-row sm:px-6 lg:px-8">
          <div className="flex items-center gap-2.5">
            <BrandLogo size="sm" />
            <span className="font-semibold">DSA Tracker</span>
            <span style={{ color: 'var(--text-secondary)' }}>&bull;</span>
            <span style={{ color: 'var(--text-secondary)' }}>Developed by Rahul Gupta</span>
          </div>

          <div
            className="flex flex-wrap items-center gap-4"
            style={{ color: 'var(--text-secondary)' }}
          >
            <a href="#features" className="hover:underline">
              Features
            </a>
            <a href="#curriculum" className="hover:underline">
              Curriculum
            </a>
            <a href="#mobile-app" className="hover:underline">
              Android App
            </a>
            <Link to="/auth" className="font-medium" style={{ color: 'var(--accent-primary)' }}>
              Sign In
            </Link>
          </div>
        </div>
      </footer>
    </div>
  );
}

function StatHighlight({
  value,
  label,
  sublabel,
}: {
  value: string;
  label: string;
  sublabel: string;
}) {
  return (
    <div className="space-y-1">
      <p className="text-2xl font-extrabold tracking-tight font-mono-code sm:text-3xl landing-gradient-text">
        {value}
      </p>
      <p className="text-sm font-semibold">{label}</p>
      <p className="text-xs" style={{ color: 'var(--text-secondary)' }}>
        {sublabel}
      </p>
    </div>
  );
}

function stagePillStyle(
  tone: (typeof TRACKING_STAGES)[number]['tone'],
): React.CSSProperties {
  switch (tone) {
    case 'done':
      return { backgroundColor: 'var(--status-done-bg)', color: 'var(--status-done-fg)' };
    case 'tried':
      return { backgroundColor: 'var(--status-tried-bg)', color: 'var(--status-tried-fg)' };
    case 'error':
      return { backgroundColor: 'var(--status-error-bg)', color: 'var(--status-error-fg)' };
    case 'accent':
      return { backgroundColor: 'var(--accent-container)', color: 'var(--accent-on-container)' };
    default:
      return { backgroundColor: 'var(--bg-surface)', color: 'var(--text-secondary)' };
  }
}
