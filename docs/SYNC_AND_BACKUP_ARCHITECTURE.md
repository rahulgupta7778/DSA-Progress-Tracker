# Synchronization & Backup Architecture

This document describes the exact synchronization, conflict-resolution, replacement-generation, and manual backup/restore mechanisms implemented across Android and Web.

---

## 1. Offline-First Local Storage

| Platform | Storage Engine | Local Tables / Stores | Isolation on Logout |
| :--- | :--- | :--- | :--- |
| **Android** | Room SQLite (v7) + DataStore | `users`, `master_problems`, `user_problem_progress`, `pending_sync_mutations`, `quarantined_offline_edits`, `sync_metadata` | Active session cleared; cloud progress queries strictly scoped by `user_id` |
| **Web** | IndexedDB (`dsa_tracker_web_v1`) | `master_problems`, `user_progress`, `pending_mutations`, `quarantined_edits`, `user_sync_meta` | Confirmed logout purges the signed-out user's IndexedDB progress, pending queue, quarantined edits, and sync metadata |

---

## 2. Two-Way Real-Time Synchronization

### Write Path (Optimistic Local-First)
1. User edits status, revisit flag, or notes.
2. Change is saved immediately to Room (Android) or IndexedDB (Web) and recorded in the pending mutation queue along with:
   - `dirtyFields` bitmask/tokens (`STATUS`, `REVISIT`, `NOTES`, `ALL`)
   - `localUpdatedAtMs` timestamp
   - `baseReplaceVersion` (the user's last reconciled `profiles.progress_replace_version`)
3. If online, the sync engine immediately triggers an upload batch; if offline, the mutation remains safely queued across app/browser restarts until connectivity returns.

### Real-Time Push & Reconnection Recovery
- Both Android and Web subscribe to Supabase Realtime `postgres_changes` filtered to the authenticated user on:
  - `public.user_progress` (`INSERT`, `UPDATE`, `DELETE`)
  - `public.profiles` (`UPDATE`, for username changes and `progress_replace_version` bumps)
- Whenever a client reconnects (network restored, tab regains visibility, Realtime reconnects, or manual **Sync Now**), the sync engine performs an incremental/full reconciliation pull so any events missed while disconnected are recovered automatically.

### Deterministic Conflict Resolution
Both Android (`ProgressConflictResolver.kt`) and Web (`conflictResolver.ts`) implement identical conflict rules:
- **Status & Revisit**: Last-Write-Wins (LWW) using timestamps (`localUpdatedAtMs` vs `remote.updatedAtMs`).
- **Notes**:
  - If only one side modified notes (tracked via `dirtyFields`), that side's notes win without accidental clearing.
  - If both sides independently modified notes to different non-empty content, notes are **merged losslessly** with a clear separator so neither device's notes are silently overwritten.
  - Explicit note clearing (`""`) when the local edit is newer and marks `NOTES` dirty is respected cleanly.

---

## 3. Replacement-Generation Protection (`007_replacement_generation.sql`)

To prevent stale offline mutations from resurrecting records wiped by a **Replace Restore** on another device:

1. `public.profiles` maintains `progress_replace_version BIGINT NOT NULL DEFAULT 0` and `progress_replaced_at TIMESTAMPTZ`.
2. Calling `replace_user_progress_from_backup(JSONB)` atomically:
   - Deletes all prior `user_progress` rows for `auth.uid()`
   - Inserts the restored progress rows
   - Increments `profiles.progress_replace_version = progress_replace_version + 1`
3. Before uploading pending mutations, every client compares each queued mutation's `baseReplaceVersion` against the cloud `progress_replace_version`:
   - If `baseReplaceVersion < cloudReplaceVersion`, the engine **does not auto-upload** the stale mutation.
   - Instead, it pulls the authoritative post-replace cloud state, clears wiped rows locally, and moves the stale offline mutations into `quarantined_offline_edits`.
   - Both Android and Web display a recovery banner allowing the user to explicitly **Re-apply & Sync** (which merges notes losslessly under the new generation) or **Discard**.

---

## 4. 64-Bit Problem ID Integrity on Web

The 502 roadmap problem IDs are signed 64-bit integers (`BIGINT` in PostgreSQL, `Long` in Kotlin) that exceed JavaScript's `Number.MAX_SAFE_INTEGER` (`9007199254740991`).

To prevent IEEE-754 precision loss:
- `web/src/domain/bigintJson.ts` parses and serializes `problem_id` and `progress_replace_version` as canonical decimal strings (`ProblemId`) without ever passing them through JS `Number`.
- `createBigIntSafeFetch()` intercepts Supabase PostgREST request/response bodies before `JSON.parse`.
- `createBigIntSafeRealtimeDecode()` intercepts raw Supabase Realtime WebSocket frames before `JSON.parse`.
- `backupCodec.ts` writes `problem_id` as exact unquoted JSON integer literals on export and quotes them safely before parsing on import, maintaining 100% bit-for-bit compatibility with Android's `BackupJsonCodec.kt`.

---

## 5. Manual JSON Backup & Restore (Format Version 1)

### Included Data
- Backup metadata: `backup_format_version` (`1`), `database_schema_version`, `created_at`, `sync_snapshot_state`.
- Account metadata: `username`, `supabase_user_id` (when cloud-linked), optional `date_of_birth` (opt-in checkbox, unchecked by default).
- User progress records: `problem_id`, `status`, `revisit`, `notes`, `updated_at`.

### Explicitly Excluded Data
- Passwords or password hashes
- Supabase access tokens or refresh tokens
- API keys or service-role credentials
- The 502-problem master roadmap catalog

### Security & Encryption Disclosure
- Exported JSON backup files are **NOT encrypted**. They are plain-text JSON files readable by anyone who obtains the file. Both Android and Web display this warning prior to export.

### Validation & Restore Modes
Before restoring, both Android and Web run full structural and semantic validation:
- Valid JSON, supported `backup_format_version` (`1`), required fields, valid status & revisit enum values, valid 64-bit `problem_id` matching the 502-problem roadmap, deduplication, and strict account-identity matching (blocks restoring another user's backup).
- **Merge Restore**: Merges validated records using conflict resolution (preserving newer updates and merging differing notes losslessly).
- **Replace Restore**: Requires explicit confirmation, replaces all cloud and local progress atomically via `replace_user_progress_from_backup`, increments `progress_replace_version`, and synchronizes all other devices.
