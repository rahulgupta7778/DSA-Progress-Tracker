-- Phase 8: DSA Tracker Initial PostgreSQL Schema for Supabase
-- Run in Supabase SQL Editor or via Supabase CLI migrations.
-- Preserves exact compatibility with the Android Room database and 502 authentic master roadmap problems.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Shared trigger function to maintain updated_at timestamps automatically.
CREATE OR REPLACE FUNCTION public.handle_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;

-- 1. User Profiles (1:1 with auth.users)
-- Passwords are NEVER stored here; Supabase Auth manages credentials exclusively in auth.users.
CREATE TABLE IF NOT EXISTS public.profiles (
    id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    full_name TEXT NOT NULL DEFAULT '',
    username TEXT NOT NULL,
    date_of_birth DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_profiles_username_length CHECK (char_length(username) BETWEEN 3 AND 30),
    CONSTRAINT chk_profiles_username_format CHECK (username ~ '^[A-Za-z0-9._-]+$'),
    CONSTRAINT chk_profiles_dob_bounds CHECK (
        date_of_birth >= DATE '1900-01-01'
        AND date_of_birth <= CURRENT_DATE
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_profiles_username_lower
    ON public.profiles (LOWER(username));

DROP TRIGGER IF EXISTS trg_profiles_updated_at ON public.profiles;
CREATE TRIGGER trg_profiles_updated_at
    BEFORE UPDATE ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_updated_at();

-- 2. Master Roadmap Problems (Read-only shared table for the 502 authentic DSA problems)
CREATE TABLE IF NOT EXISTS public.master_problems (
    problem_id BIGINT PRIMARY KEY,
    order_index INTEGER NOT NULL,
    serial_no INTEGER NOT NULL,
    sub_serial_no TEXT NOT NULL DEFAULT '',
    phase TEXT NOT NULL,
    topic TEXT NOT NULL,
    subtopic TEXT NOT NULL DEFAULT '',
    problem_name TEXT NOT NULL,
    problem_url TEXT NULL,
    platform TEXT NOT NULL,
    difficulty TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_master_problems_serial UNIQUE (serial_no, sub_serial_no)
);

CREATE INDEX IF NOT EXISTS idx_master_problems_order_index
    ON public.master_problems (order_index);
CREATE INDEX IF NOT EXISTS idx_master_problems_phase
    ON public.master_problems (phase);
CREATE INDEX IF NOT EXISTS idx_master_problems_topic
    ON public.master_problems (topic);
CREATE INDEX IF NOT EXISTS idx_master_problems_platform
    ON public.master_problems (platform);
CREATE INDEX IF NOT EXISTS idx_master_problems_difficulty
    ON public.master_problems (difficulty);

DROP TRIGGER IF EXISTS trg_master_problems_updated_at ON public.master_problems;
CREATE TRIGGER trg_master_problems_updated_at
    BEFORE UPDATE ON public.master_problems
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_updated_at();

-- 3. Per-User Problem Progress (Strictly isolated per user_id, exact workbook statuses & revisit states)
CREATE TABLE IF NOT EXISTS public.user_progress (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    problem_id BIGINT NOT NULL REFERENCES public.master_problems(problem_id) ON DELETE CASCADE,
    status TEXT NOT NULL DEFAULT 'Not Attempted',
    notes TEXT NOT NULL DEFAULT '',
    revisit TEXT NOT NULL DEFAULT 'Not Attempted',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_progress_user_problem UNIQUE (user_id, problem_id),
    CONSTRAINT chk_user_progress_status CHECK (
        status IN (
            'Not Attempted',
            'Tried (couldn''t think of logic)',
            'Logic Done (couldn''t code)',
            'Code Done (but has error)',
            'Done'
        )
    ),
    CONSTRAINT chk_user_progress_revisit CHECK (
        revisit IN (
            'Not Attempted',
            'Revisit',
            'Can Revisit',
            'No Revisit Required'
        )
    )
);

CREATE INDEX IF NOT EXISTS idx_user_progress_user_id
    ON public.user_progress (user_id);
CREATE INDEX IF NOT EXISTS idx_user_progress_problem_id
    ON public.user_progress (problem_id);
CREATE INDEX IF NOT EXISTS idx_user_progress_user_status
    ON public.user_progress (user_id, status);
CREATE INDEX IF NOT EXISTS idx_user_progress_user_revisit
    ON public.user_progress (user_id, revisit);
CREATE INDEX IF NOT EXISTS idx_user_progress_user_updated_at
    ON public.user_progress (user_id, updated_at DESC);

DROP TRIGGER IF EXISTS trg_user_progress_updated_at ON public.user_progress;
CREATE TRIGGER trg_user_progress_updated_at
    BEFORE UPDATE ON public.user_progress
    FOR EACH ROW
    EXECUTE FUNCTION public.handle_updated_at();
