-- Phase 11: Monotonically Increasing Replacement-Generation Support for Cross-Device Sync
-- Safe and idempotent to run in Supabase SQL Editor after 001–006.
--
-- Security & compatibility guarantees:
-- 1. Preserves ALL existing RLS policies on public.profiles, public.master_problems, and public.user_progress.
-- 2. Preserves SECURITY INVOKER on public.replace_user_progress_from_backup(JSONB) — zero RLS bypasses.
-- 3. Atomically increments public.profiles.progress_replace_version inside the SAME ACID transaction as
--    DELETE + INSERT during Replace Restore; rolled-back or failed replacements NEVER advance the version.
-- 4. Emits an RLS-authorized public.profiles UPDATE event (auth.uid() = id) via supabase_realtime so
--    connected Android and Web devices reconcile deletions safely without relying on Realtime DELETE events.
-- 5. 100% backward-compatible with existing Android builds (additive columns with safe defaults, unchanged
--    RPC signature and return type).

-- 1. Add monotonically increasing replacement-generation counter (authoritative)
--    and audit timestamp (informational only) to public.profiles.
ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS progress_replace_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS progress_replaced_at TIMESTAMPTZ NULL;

-- Ensure any pre-existing rows are initialized safely to 0.
UPDATE public.profiles
SET progress_replace_version = 0
WHERE progress_replace_version IS NULL;

-- Guard against negative generation values.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'chk_profiles_progress_replace_version_non_negative'
          AND conrelid = 'public.profiles'::regclass
    ) THEN
        ALTER TABLE public.profiles
            ADD CONSTRAINT chk_profiles_progress_replace_version_non_negative
            CHECK (progress_replace_version >= 0);
    END IF;
END
$$;

-- 2. Update atomic Replace Restore RPC (still SECURITY INVOKER, exact same signature & return type).
CREATE OR REPLACE FUNCTION public.replace_user_progress_from_backup(records JSONB)
RETURNS SETOF public.user_progress
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
    v_uid UUID;
    v_updated_profile_count INTEGER;
BEGIN
    v_uid := auth.uid();
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required to restore progress'
            USING ERRCODE = '28000';
    END IF;

    IF records IS NULL OR jsonb_typeof(records) <> 'array' THEN
        RAISE EXCEPTION 'Backup records payload must be a JSON array'
            USING ERRCODE = '22023';
    END IF;

    -- Delete ONLY the currently authenticated user's progress rows (RLS strictly enforced).
    DELETE FROM public.user_progress
    WHERE user_id = v_uid;

    -- Re-insert all validated backup records under v_uid with server-authoritative timestamps.
    IF jsonb_array_length(records) > 0 THEN
        INSERT INTO public.user_progress (user_id, problem_id, status, notes, revisit)
        SELECT
            v_uid,
            r.problem_id,
            r.status,
            COALESCE(r.notes, ''),
            r.revisit
        FROM jsonb_to_recordset(records) AS r(
            problem_id BIGINT,
            status TEXT,
            notes TEXT,
            revisit TEXT
        );
    END IF;

    -- Atomically advance the authoritative replacement-generation counter in the SAME transaction.
    -- Emits an RLS-authorized UPDATE event on public.profiles (auth.uid() = id) via supabase_realtime.
    UPDATE public.profiles
    SET progress_replace_version = progress_replace_version + 1,
        progress_replaced_at = now()
    WHERE id = v_uid;

    GET DIAGNOSTICS v_updated_profile_count = ROW_COUNT;
    IF v_updated_profile_count <> 1 THEN
        RAISE EXCEPTION 'Authenticated user profile not found for replacement version update'
            USING ERRCODE = 'P0002';
    END IF;

    RETURN QUERY
    SELECT *
    FROM public.user_progress
    WHERE user_id = v_uid
    ORDER BY problem_id ASC;
END;
$$;

REVOKE ALL ON FUNCTION public.replace_user_progress_from_backup(JSONB) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.replace_user_progress_from_backup(JSONB) TO authenticated;

-- 3. Idempotent Realtime publication & replica identity verification for public.profiles & public.user_progress.
ALTER TABLE public.profiles REPLICA IDENTITY FULL;
ALTER TABLE public.user_progress REPLICA IDENTITY FULL;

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
