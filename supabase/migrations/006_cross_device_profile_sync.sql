-- Cross-Device Instant Sync Support: Realtime Publication & Replica Identity
-- Safe and idempotent to run in Supabase SQL Editor after 001_initial_schema.sql and 002_rls_policies.sql.
-- Enables instant live push updates across multiple devices logged into the same account for BOTH
-- public.profiles (name, username, DOB) and public.user_progress (status, notes, revisit, replace deletes),
-- while keeping Row Level Security (RLS) strictly enforced.

-- Ensure filtered Realtime events (including UPDATE and DELETE) include full row context for RLS evaluation.
ALTER TABLE public.profiles REPLICA IDENTITY FULL;
ALTER TABLE public.user_progress REPLICA IDENTITY FULL;

-- Register public.profiles and public.user_progress in supabase_realtime if not already added.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_publication
        WHERE pubname = 'supabase_realtime'
    ) THEN
        IF NOT EXISTS (
            SELECT 1
            FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime'
              AND schemaname = 'public'
              AND tablename = 'profiles'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.profiles;
        END IF;

        IF NOT EXISTS (
            SELECT 1
            FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime'
              AND schemaname = 'public'
              AND tablename = 'user_progress'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.user_progress;
        END IF;
    END IF;
END
$$;
