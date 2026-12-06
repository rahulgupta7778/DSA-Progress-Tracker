-- Phase 9: Optional Realtime & Paginated Delta-Sync Index Support for public.user_progress
-- Safe and idempotent to run in Supabase SQL Editor after 001_initial_schema.sql and 002_rls_policies.sql.
-- Existing Phase 8 tables and RLS policies remain strictly intact.

-- Composite index supporting deterministic ascending paginated delta pulls per authenticated user.
CREATE INDEX IF NOT EXISTS idx_user_progress_user_updated_problem_asc
    ON public.user_progress (user_id, updated_at ASC, problem_id ASC);

-- Add public.user_progress to supabase_realtime publication if not already registered,
-- enabling live push notifications across Android and the future web client (RLS enforced).
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_publication
        WHERE pubname = 'supabase_realtime'
    ) AND NOT EXISTS (
        SELECT 1
        FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime'
          AND schemaname = 'public'
          AND tablename = 'user_progress'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.user_progress;
    END IF;
END
$$;
