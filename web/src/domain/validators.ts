/**
 * Validation utilities matching Android AccountValidator.kt and PostgreSQL CHECK constraints
 * in supabase/migrations/001_initial_schema.sql.
 */

const USERNAME_REGEX = /^[A-Za-z0-9._-]+$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const ISO_DATE_REGEX = /^\d{4}-\d{2}-\d{2}$/;

export function normalizeUsername(raw: string): string {
  return raw.trim();
}

export function normalizeEmail(raw: string): string {
  return raw.trim().toLowerCase();
}

export function validateUsername(username: string): string | null {
  const normalized = normalizeUsername(username);
  if (!normalized) return 'Username is required.';
  if (normalized.length < 3 || normalized.length > 30) {
    return 'Username must be between 3 and 30 characters.';
  }
  if (!USERNAME_REGEX.test(normalized)) {
    return 'Username can contain only letters, numbers, dots, underscores, and hyphens.';
  }
  return null;
}

export function validateEmail(email: string): string | null {
  const normalized = normalizeEmail(email);
  if (!normalized) return 'Email is required.';
  if (!EMAIL_REGEX.test(normalized)) {
    return 'Please enter a valid email address.';
  }
  return null;
}

export function validateCloudPassword(password: string): string | null {
  if (!password) return 'Password is required.';
  if (password.length < 6) {
    return 'Password must be at least 6 characters long.';
  }
  if (password.length > 64) {
    return 'Password must be 64 characters or fewer.';
  }
  if (password !== password.trim()) {
    return 'Password cannot start or end with spaces.';
  }
  return null;
}

export function validateDateOfBirthIso(
  dobIso: string,
  nowMs: number = Date.now(),
): string | null {
  const trimmed = dobIso.trim();
  if (!trimmed) return 'Date of birth is required.';
  if (!ISO_DATE_REGEX.test(trimmed)) {
    return 'Date of birth must be in YYYY-MM-DD format.';
  }
  const parts = trimmed.split('-');
  const year = Number(parts[0]);
  const month = Number(parts[1]);
  const day = Number(parts[2]);

  if (year < 1900) {
    return 'Date of birth cannot be earlier than 1900-01-01.';
  }
  const candidate = new Date(Date.UTC(year, month - 1, day));
  if (
    Number.isNaN(candidate.getTime()) ||
    candidate.getUTCFullYear() !== year ||
    candidate.getUTCMonth() !== month - 1 ||
    candidate.getUTCDate() !== day
  ) {
    return 'Please enter a valid calendar date.';
  }

  const todayUtc = new Date(nowMs);
  const todayBoundary = Date.UTC(
    todayUtc.getUTCFullYear(),
    todayUtc.getUTCMonth(),
    todayUtc.getUTCDate(),
    23,
    59,
    59,
    999,
  );
  if (candidate.getTime() > todayBoundary) {
    return 'Date of birth cannot be in the future.';
  }
  return null;
}

/**
 * Prevents javascript:, data:, or file: URL injection when opening problem links.
 */
export function sanitizeExternalUrl(url: string | null | undefined): string | null {
  if (!url) return null;
  const trimmed = url.trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
      return parsed.toString();
    }
    return null;
  } catch {
    return null;
  }
}

export function parseIsoToEpochMs(iso: string | null | undefined): number | null {
  if (!iso || !iso.trim()) return null;
  const parsed = Date.parse(iso.trim());
  return Number.isFinite(parsed) ? parsed : null;
}

export function epochMsToUtcIso(epochMs: number): string {
  return new Date(epochMs).toISOString();
}
