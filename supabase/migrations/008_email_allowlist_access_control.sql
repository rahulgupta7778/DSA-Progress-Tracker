-- =============================================================================
-- DSA Tracker — Invite-Only Email Allowlist & Cascade Revocation
-- File: supabase/migrations/008_email_allowlist_access_control.sql
--
-- Security guarantees enforced strictly on the Supabase PostgreSQL server:
-- 1. Only emails present in public.allowed_emails may register new accounts.
--    Enforced unbypassably by a BEFORE INSERT/UPDATE trigger on auth.users.
-- 2. public.allowed_emails is locked down with RLS + REVOKE ALL so clients
--    cannot read, list, insert, update, or delete allowlist entries. Only the
--    admin (Supabase Dashboard / service_role / postgres) manages it.
-- 3. Existing registered users in auth.users are automatically preserved in
--    public.allowed_emails during migration so the admin is never locked out.
-- 4. Deleting an email from public.allowed_emails (or changing it away)
--    automatically deletes the matching auth.users row, which cascades to
--    permanently delete active auth sessions, refresh tokens, public.profiles,
--    and public.user_progress.
-- 5. All RLS policies on public.profiles, public.user_progress, and
--    public.master_problems require public.is_current_user_allowed() so
--    revoked users are blocked immediately even before JWT expiry.
-- =============================================================================

-- 1. Create the admin-managed email allowlist table
CREATE TABLE IF NOT EXISTS public.allowed_emails (
    email      TEXT        PRIMARY KEY,
    note       TEXT        NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_allowed_emails_normalized
        CHECK (email = LOWER(BTRIM(email)) AND email <> '' AND POSITION('@' IN email) > 1)
);

-- Auto-normalize emails on insert/update so admin entries in Supabase Table Editor
-- with uppercase letters or accidental surrounding spaces work cleanly.
CREATE OR REPLACE FUNCTION public.normalize_allowed_email()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    NEW.email := LOWER(BTRIM(COALESCE(NEW.email, '')));
    NEW.note := BTRIM(COALESCE(NEW.note, ''));
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.normalize_allowed_email() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_allowed_emails_normalize ON public.allowed_emails;
CREATE TRIGGER trg_allowed_emails_normalize
    BEFORE INSERT OR UPDATE ON public.allowed_emails
    FOR EACH ROW
    EXECUTE FUNCTION public.normalize_allowed_email();

-- 2. Auto-preserve all existing registered users so the admin and active users
--    are not locked out when this migration is applied.
INSERT INTO public.allowed_emails (email, note)
SELECT DISTINCT
    LOWER(BTRIM(u.email)),
    'Existing registered user'
FROM auth.users u
WHERE u.email IS NOT NULL
  AND BTRIM(u.email) <> ''
ON CONFLICT (email) DO NOTHING;

-- 3. Lock down public.allowed_emails completely from client roles (anon, authenticated)
ALTER TABLE public.allowed_emails ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.allowed_emails FORCE ROW LEVEL SECURITY;

REVOKE ALL ON TABLE public.allowed_emails FROM PUBLIC, anon, authenticated;

-- 4. Server-side helper: verifies the authenticated JWT belongs to an existing,
--    currently approved user in public.allowed_emails.
CREATE OR REPLACE FUNCTION public.is_current_user_allowed()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, auth
AS $$
    SELECT auth.uid() IS NOT NULL AND EXISTS (
        SELECT 1
        FROM auth.users u
        INNER JOIN public.allowed_emails a
            ON a.email = LOWER(BTRIM(COALESCE(u.email, '')))
        WHERE u.id = auth.uid()
    );
$$;

REVOKE ALL ON FUNCTION public.is_current_user_allowed() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.is_current_user_allowed() TO authenticated;

-- 5. Safe boolean pre-check RPC used by Web and Android signup forms so unauthorized
--    users see a clear access message instead of a generic GoTrue 500 error.
--    The trigger below remains the authoritative, unbypassable security gate.
CREATE OR REPLACE FUNCTION public.check_registration_email_allowed(candidate_email TEXT)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.allowed_emails a
        WHERE a.email = LOWER(BTRIM(COALESCE(candidate_email, '')))
    );
$$;

REVOKE ALL ON FUNCTION public.check_registration_email_allowed(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.check_registration_email_allowed(TEXT) TO anon, authenticated;

-- 6. Hard unbypassable signup gate on auth.users
CREATE OR REPLACE FUNCTION public.enforce_allowed_email_on_signup()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    normalized_email TEXT;
BEGIN
    IF TG_OP = 'UPDATE' AND LOWER(BTRIM(COALESCE(OLD.email, ''))) = LOWER(BTRIM(COALESCE(NEW.email, ''))) THEN
        RETURN NEW;
    END IF;

    normalized_email := LOWER(BTRIM(COALESCE(NEW.email, '')));
    IF normalized_email = '' OR NOT EXISTS (
        SELECT 1
        FROM public.allowed_emails a
        WHERE a.email = normalized_email
    ) THEN
        RAISE EXCEPTION 'EMAIL_NOT_AUTHORIZED: This email is not authorized to create an account. Contact the administrator for access.'
            USING ERRCODE = '42501';
    END IF;

    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.enforce_allowed_email_on_signup() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_enforce_allowed_email_on_signup ON auth.users;
CREATE TRIGGER trg_enforce_allowed_email_on_signup
    BEFORE INSERT OR UPDATE OF email ON auth.users
    FOR EACH ROW
    EXECUTE FUNCTION public.enforce_allowed_email_on_signup();

-- 7. Automatic permanent deletion when an email is removed (or changed away)
--    from public.allowed_emails. Deleting from auth.users cascades automatically
--    to auth.sessions, auth.refresh_tokens, auth.identities, public.profiles,
--    and public.user_progress.
CREATE OR REPLACE FUNCTION public.cascade_delete_removed_allowed_user()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, auth
AS $$
DECLARE
    revoked_email TEXT;
BEGIN
    revoked_email := LOWER(BTRIM(COALESCE(OLD.email, '')));
    IF revoked_email = '' THEN
        RETURN OLD;
    END IF;

    IF TG_OP = 'UPDATE' AND LOWER(BTRIM(COALESCE(NEW.email, ''))) = revoked_email THEN
        RETURN NEW;
    END IF;

    -- Safety check: only delete if the old email is no longer present in allowed_emails.
    IF NOT EXISTS (
        SELECT 1
        FROM public.allowed_emails a
        WHERE a.email = revoked_email
    ) THEN
        DELETE FROM auth.users u
        WHERE LOWER(BTRIM(COALESCE(u.email, ''))) = revoked_email;
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.cascade_delete_removed_allowed_user() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS trg_cascade_delete_removed_allowed_user ON public.allowed_emails;
CREATE TRIGGER trg_cascade_delete_removed_allowed_user
    AFTER DELETE OR UPDATE OF email ON public.allowed_emails
    FOR EACH ROW
    EXECUTE FUNCTION public.cascade_delete_removed_allowed_user();

-- 8. Tighten RLS policies on profiles, user_progress, and master_problems
--    so revoked users are blocked immediately on every read, write, and RPC.

-- public.profiles
DROP POLICY IF EXISTS profiles_select_own ON public.profiles;
CREATE POLICY profiles_select_own
    ON public.profiles
    FOR SELECT
    TO authenticated
    USING (auth.uid() = id AND public.is_current_user_allowed());

DROP POLICY IF EXISTS profiles_insert_own ON public.profiles;
CREATE POLICY profiles_insert_own
    ON public.profiles
    FOR INSERT
    TO authenticated
    WITH CHECK (auth.uid() = id AND public.is_current_user_allowed());

DROP POLICY IF EXISTS profiles_update_own ON public.profiles;
CREATE POLICY profiles_update_own
    ON public.profiles
    FOR UPDATE
    TO authenticated
    USING (auth.uid() = id AND public.is_current_user_allowed())
    WITH CHECK (auth.uid() = id AND public.is_current_user_allowed());

-- public.user_progress
DROP POLICY IF EXISTS user_progress_select_own ON public.user_progress;
CREATE POLICY user_progress_select_own
    ON public.user_progress
    FOR SELECT
    TO authenticated
    USING (auth.uid() = user_id AND public.is_current_user_allowed());

DROP POLICY IF EXISTS user_progress_insert_own ON public.user_progress;
CREATE POLICY user_progress_insert_own
    ON public.user_progress
    FOR INSERT
    TO authenticated
    WITH CHECK (auth.uid() = user_id AND public.is_current_user_allowed());

DROP POLICY IF EXISTS user_progress_update_own ON public.user_progress;
CREATE POLICY user_progress_update_own
    ON public.user_progress
    FOR UPDATE
    TO authenticated
    USING (auth.uid() = user_id AND public.is_current_user_allowed())
    WITH CHECK (auth.uid() = user_id AND public.is_current_user_allowed());

DROP POLICY IF EXISTS user_progress_delete_own ON public.user_progress;
CREATE POLICY user_progress_delete_own
    ON public.user_progress
    FOR DELETE
    TO authenticated
    USING (auth.uid() = user_id AND public.is_current_user_allowed());

-- public.master_problems (authenticated, allowlisted users only)
DROP POLICY IF EXISTS master_problems_select_read_only ON public.master_problems;
CREATE POLICY master_problems_select_read_only
    ON public.master_problems
    FOR SELECT
    TO authenticated
    USING (public.is_current_user_allowed());

REVOKE SELECT ON TABLE public.master_problems FROM anon;
GRANT SELECT ON TABLE public.master_problems TO authenticated;
