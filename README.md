# DSA Tracker

DSA Tracker is a multi-platform Data Structures and Algorithms preparation tracker consisting of:

1. **Native Android Application** (`/app`) — Kotlin, Jetpack Compose, Material Design 3, MVVM, Room local database (v7), DataStore, WorkManager, and Supabase Kotlin SDK.
2. **Companion Web Application** (`/web`) — React 19, TypeScript, Vite 6, Tailwind CSS 4, IndexedDB offline storage, and Supabase JS SDK.
3. **Shared Supabase Backend** (`/supabase/migrations`) — PostgreSQL schema, Supabase Auth, strict Row Level Security (RLS), Supabase Realtime, and atomic RPCs.

All clients share the exact **502-problem, 9-phase, 23-topic** DSA roadmap dataset and synchronize account progress, revisit flags, personal notes, and profile username changes in real time.

---

## Core Capabilities

- **Shared Authentication**: Email + Password login, account registration (Username, Email, Password, Date of Birth), DOB-verified password changes via Supabase RPC (`verify_current_user_dob`), session persistence, and explicit session-expiration banners.
- **502-Problem Roadmap**: Exact 9 phases, 23 topics, subtopics, original order, difficulty levels (1–5), platform tags, and original problem URLs (gracefully handling the 11 roadmap entries without URLs).
- **Problem Tracking**:
  - 5 statuses: `Not Attempted`, `Tried (couldn't think of logic)`, `Logic Done (couldn't code)`, `Code Done (but has error)`, `Done`.
  - 4 revisit values: `Not Attempted`, `Revisit`, `Can Revisit`, `No Revisit Required`.
  - Multiline Unicode personal notes saved locally first and synchronized automatically.
- **Real-Time Analytics Dashboard**: Live totals, completion percentage, status breakdown, phase-wise progress, topic-wise progress, and revisit overview computed strictly from authenticated user data.
- **Search, Filtering & Sorting**: Search by problem name, serial number, topic, subtopic, phase, or personal notes; combine phase, topic, subtopic, difficulty, platform, status, revisit, and notes filters; sort by Original Order, Name (A–Z), Difficulty (1→5), or Difficulty (5→1); clear individual filters or all filters.
- **Offline-First Two-Way Sync & Replacement Generation**: Local edits persist immediately (Room on Android, IndexedDB on Web), sync automatically over Supabase Realtime + reconciliation pulls, merge conflicting notes losslessly, and use `profiles.progress_replace_version` to prevent stale offline edits from resurrecting records wiped by a cross-device Replace Restore.
- **Cross-Platform Manual JSON Backup & Restore**: Format Version 1 JSON backups are 100% interchangeable between Android and Web (preserving exact 64-bit problem IDs), validate account identity and schema before restore, support **Merge Restore** and **Replace Restore**, never include secrets or tokens, and clearly disclose that exported JSON files are **unencrypted**.

---

## Project Structure

```text
.
├── app/                         # Native Android app (Kotlin + Jetpack Compose + Room)
│   ├── src/main/assets/         # Bundled 502-problem dsa_roadmap.json asset
│   ├── src/main/java/...        # MVVM UI, domain, Room DB, Sync engine, Backup engine
│   └── src/test/java/...        # JVM unit tests
├── supabase/
│   └── migrations/              # Ordered SQL migrations (001 through 007)
├── web/                         # Standalone React + TypeScript + Vite web companion
│   ├── src/domain/              # Models, 64-bit BIGINT JSON codec, conflict resolver, analytics, backup codec
│   ├── src/data/                # IndexedDB storage, Supabase gateway, WebSyncEngine, WebBackupEngine
│   ├── src/pages/               # Auth, Dashboard, Problems, Revisit, Backup, Profile
│   └── src/test/                # Vitest automated test suites
├── docs/
│   ├── SYNC_AND_BACKUP_ARCHITECTURE.md
│   └── RELEASE_AND_TESTING_CHECKLIST.md
└── vercel.json                  # Vercel deployment routing & security headers for /web
```

---

## 1. Supabase Backend Setup & Migrations

Run the SQL migrations in `/supabase/migrations/` in exact numeric order inside your Supabase SQL Editor:

1. `001_initial_schema.sql` — Tables (`profiles`, `master_problems`, `user_progress`), CHECK constraints, indexes, and signup profile trigger.
2. `002_rls_policies.sql` — Enables and forces Row Level Security on all tables with least-privilege grants and `verify_current_user_dob` / `is_username_available` RPCs.
3. `003_seed_master_problems.sql` — Seeds all 502 master roadmap problems with exact 64-bit `BIGINT` IDs.
4. `004_sync_realtime_support.sql` — Adds `updated_at` sync indexes, `REPLICA IDENTITY FULL`, and `supabase_realtime` publication membership for `user_progress`.
5. `005_backup_restore_rpc.sql` — Adds transactional `replace_user_progress_from_backup(JSONB)` RPC.
6. `006_cross_device_profile_sync.sql` — Adds `profiles` to `supabase_realtime` publication for live cross-device username sync.
7. `007_replacement_generation.sql` — Adds `profiles.progress_replace_version` & `progress_replaced_at` and upgrades `replace_user_progress_from_backup` to increment the generation atomically.

Configure Supabase Authentication:
- Enable **Email** provider in **Authentication → Providers**.
- Under **Authentication → URL Configuration**, add:
  - Android deep link: `dsatracker://auth-callback`
  - Web URLs: `http://localhost:5173/**` and your deployed HTTPS domain (e.g. `https://<your-app>.vercel.app/**`).

---

## 2. Android Application Setup

### Environment Variables
Provide your Supabase project URL and publishable/anon key (never `service_role`):
- In AI Studio: set `SUPABASE_URL` and `SUPABASE_ANON_KEY` in the **Secrets** panel.
- Locally: copy `.env.example` to `.env` (gitignored) and set `SUPABASE_URL` and `SUPABASE_ANON_KEY`.

### Build & Test Commands
```bash
# Debug APK compilation
gradle :app:assembleDebug

# Release Kotlin compilation check
gradle :app:compileReleaseKotlin

# JVM unit tests
gradle :app:testDebugUnitTest
```

> **Note on Android AutoBackup**: `android:allowBackup="false"` is configured alongside strict exclusion rules in `backup_rules.xml` and `data_extraction_rules.xml` so local SQLite databases, DataStore preferences, and authentication tokens are never automatically uploaded to device cloud backups.

---

## 3. Web Application Setup

### Local Development
```bash
cp web/.env.example web/.env
# Edit web/.env with VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY (publishable/anon key only)

npm --prefix web install
npm --prefix web run dev
```

### Typecheck, Tests & Production Build
```bash
npm --prefix web run typecheck
npm --prefix web run test
npm --prefix web run build
```

### Vercel Deployment
The root `vercel.json` and `web/vercel.json` configure:
- SPA client-side route rewrites (`/(.*) -> /index.html`).
- Security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, `Strict-Transport-Security`).
- Required Vercel Project Environment Variables:
  - `VITE_SUPABASE_URL` — Your Supabase project URL (`https://<project-ref>.supabase.co`)
  - `VITE_SUPABASE_ANON_KEY` — Your Supabase **anon / publishable** key (never `service_role` or `sb_secret_*`).

---

## Additional Documentation

- [Sync & Backup Architecture](docs/SYNC_AND_BACKUP_ARCHITECTURE.md)
- [Release & Testing Checklist](docs/RELEASE_AND_TESTING_CHECKLIST.md)
