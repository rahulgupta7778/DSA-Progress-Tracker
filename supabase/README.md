# DSA Tracker — Supabase PostgreSQL Migrations & Seeding (Phase 8)

Run these SQL migrations in order in your Supabase project (**SQL Editor** or via the **Supabase CLI**):

1. `supabase/migrations/001_initial_schema.sql` — creates `public.profiles`, `public.master_problems`, and `public.user_progress` with constraints, foreign keys, indexes, and `updated_at` triggers.
2. `supabase/migrations/002_rls_policies.sql` — enables and forces Row Level Security (RLS) on all three tables, restricts `profiles` and `user_progress` strictly to `auth.uid()`, keeps `master_problems` read-only for clients, and installs `verify_current_user_dob` and `is_username_available` RPC helpers.
3. `supabase/migrations/003_seed_master_problems.sql` — idempotently upserts all **502 authentic DSA problems** generated directly from `app/src/main/assets/dsa_roadmap.json` without touching `public.user_progress`.

## Regenerating the Seed SQL (if the authentic roadmap asset ever updates)

```bash
python3 supabase/scripts/generate_roadmap_seed_sql.py
```

## Android Client Configuration

Configure these two public client values in the **Secrets panel in AI Studio** (do not use `local.properties` and never ship a `service_role` key):

- `SUPABASE_URL` — your Supabase project URL (`https://<project-ref>.supabase.co`)
- `SUPABASE_PUBLISHABLE_KEY` — your Supabase publishable/anon key

## Supabase Email Verification Redirect URL (Required for Mobile)

In your Supabase Dashboard under **Authentication → URL Configuration**:

- Add `dsatracker://auth-callback` to **Redirect URLs** (and optionally set it as your **Site URL** until your web app is deployed).
- Without this allowlist entry, Supabase falls back to `http://localhost:3000` in verification emails.

## Invite-Only Access Control (`008_email_allowlist_access_control.sql`)

Run `supabase/migrations/008_email_allowlist_access_control.sql` in **Supabase SQL Editor** to enable invite-only accounts:

- **Approve a user:** Open **Table Editor → `allowed_emails`**, click **Insert row**, and enter the user's email address (case-insensitive; automatically lowercased and trimmed).
- **Revoke & permanently delete a user:** Delete their row from **Table Editor → `allowed_emails`**. PostgreSQL automatically deletes their `auth.users` account, active sessions, `profiles` row, and all `user_progress` records, and active Web/Android sessions are immediately blocked and cleared.
- Existing accounts already in `auth.users` are automatically added to `allowed_emails` when the migration runs so your admin account is preserved.


