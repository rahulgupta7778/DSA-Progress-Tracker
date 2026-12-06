-- Phase 10: Atomic, RLS-enforced server-side Replace Restore RPC for DSA Tracker
-- Run in Supabase SQL Editor or via Supabase CLI migrations.
--
-- Security & consistency guarantees:
-- - SECURITY INVOKER ensures PostgreSQL Row Level Security (auth.uid() = user_id) is strictly enforced.
-- - Never trusts a client-supplied user_id; always derives user_id from auth.uid().
-- - Executes DELETE + INSERT inside a single PostgreSQL ACID transaction: if any record violates
--   CHECK constraints (exact 5 statuses / 4 revisits), UNIQUE(user_id, problem_id), or FK(master_problems),
--   the entire replacement rolls back cleanly without deleting existing user progress.
-- - Never touches public.profiles, auth.users, public.master_problems, or any other user's rows.

CREATE OR REPLACE FUNCTION public.replace_user_progress_from_backup(records JSONB)
RETURNS SETOF public.user_progress
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = public
AS $$
DECLARE
    v_uid UUID;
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

    -- Delete ONLY the currently authenticated user's progress rows.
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

    RETURN QUERY
    SELECT *
    FROM public.user_progress
    WHERE user_id = v_uid
    ORDER BY problem_id ASC;
END;
$$;

REVOKE ALL ON FUNCTION public.replace_user_progress_from_backup(JSONB) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.replace_user_progress_from_backup(JSONB) TO authenticated;
