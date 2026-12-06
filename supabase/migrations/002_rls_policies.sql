-- Phase 8: DSA Tracker Row Level Security (RLS) Policies & Safe RPC Helpers
-- Enforces strict least-privilege isolation across profiles, master_problems, and user_progress.

-- Enable and force RLS on all application tables.
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles FORCE ROW LEVEL SECURITY;

ALTER TABLE public.master_problems ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.master_problems FORCE ROW LEVEL SECURITY;

ALTER TABLE public.user_progress ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_progress FORCE ROW LEVEL SECURITY;

-- Least-privilege table grants.
REVOKE ALL ON public.profiles FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE ON public.profiles TO authenticated;

REVOKE ALL ON public.master_problems FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.master_problems TO anon, authenticated;

REVOKE ALL ON public.user_progress FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_progress TO authenticated;

-- ---------------------------------------------------------------------------
-- Policies for public.profiles
-- Users can read, insert, and update ONLY their own profile row.
-- Other users' profiles and date_of_birth values are never readable.
-- ---------------------------------------------------------------------------
DROP POLICY IF EXISTS profiles_select_own ON public.profiles;
CREATE POLICY profiles_select_own
    ON public.profiles
    FOR SELECT
    TO authenticated
    USING (auth.uid() = id);

DROP POLICY IF EXISTS profiles_insert_own ON public.profiles;
CREATE POLICY profiles_insert_own
    ON public.profiles
    FOR INSERT
    TO authenticated
    WITH CHECK (auth.uid() = id);

DROP POLICY IF EXISTS profiles_update_own ON public.profiles;
CREATE POLICY profiles_update_own
    ON public.profiles
    FOR UPDATE
    TO authenticated
    USING (auth.uid() = id)
    WITH CHECK (auth.uid() = id);

-- ---------------------------------------------------------------------------
-- Policies for public.master_problems
-- Read-only for clients. Ordinary users cannot INSERT, UPDATE, or DELETE.
-- Seeding/updates happen exclusively via privileged SQL migrations / service role.
-- ---------------------------------------------------------------------------
DROP POLICY IF EXISTS master_problems_select_read_only ON public.master_problems;
CREATE POLICY master_problems_select_read_only
    ON public.master_problems
    FOR SELECT
    TO anon, authenticated
    USING (true);

-- ---------------------------------------------------------------------------
-- Policies for public.user_progress
-- Users can SELECT, INSERT, UPDATE, and DELETE ONLY their own progress rows.
-- ---------------------------------------------------------------------------
DROP POLICY IF EXISTS user_progress_select_own ON public.user_progress;
CREATE POLICY user_progress_select_own
    ON public.user_progress
    FOR SELECT
    TO authenticated
    USING (auth.uid() = user_id);

DROP POLICY IF EXISTS user_progress_insert_own ON public.user_progress;
CREATE POLICY user_progress_insert_own
    ON public.user_progress
    FOR INSERT
    TO authenticated
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS user_progress_update_own ON public.user_progress;
CREATE POLICY user_progress_update_own
    ON public.user_progress
    FOR UPDATE
    TO authenticated
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS user_progress_delete_own ON public.user_progress;
CREATE POLICY user_progress_delete_own
    ON public.user_progress
    FOR DELETE
    TO authenticated
    USING (auth.uid() = user_id);

-- ---------------------------------------------------------------------------
-- Safe Server-Side Helper RPCs
-- ---------------------------------------------------------------------------

-- Verifies whether the provided date_of_birth matches the currently authenticated user's profile.
-- SECURITY INVOKER ensures RLS on public.profiles is strictly enforced (auth.uid() = id).
-- DOB alone NEVER grants authentication; caller must already hold a valid Supabase Auth session.
CREATE OR REPLACE FUNCTION public.verify_current_user_dob(input_dob DATE)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
    matched BOOLEAN;
BEGIN
    IF auth.uid() IS NULL OR input_dob IS NULL THEN
        RETURN FALSE;
    END IF;

    SELECT EXISTS (
        SELECT 1
        FROM public.profiles
        WHERE id = auth.uid()
          AND date_of_birth = input_dob
    ) INTO matched;

    RETURN COALESCE(matched, FALSE);
END;
$$;

REVOKE ALL ON FUNCTION public.verify_current_user_dob(DATE) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.verify_current_user_dob(DATE) TO authenticated;

-- Checks whether a candidate username is available without exposing any profile rows or DOB values.
CREATE OR REPLACE FUNCTION public.is_username_available(candidate_username TEXT)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    normalized TEXT;
BEGIN
    normalized := LOWER(BTRIM(COALESCE(candidate_username, '')));
    IF char_length(normalized) < 3 OR char_length(normalized) > 30 THEN
        RETURN FALSE;
    END IF;

    RETURN NOT EXISTS (
        SELECT 1
        FROM public.profiles
        WHERE LOWER(username) = normalized
    );
END;
$$;

REVOKE ALL ON FUNCTION public.is_username_available(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.is_username_available(TEXT) TO anon, authenticated;
