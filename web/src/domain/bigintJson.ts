/**
 * Lossless 64-bit signed integer (PostgreSQL BIGINT / Kotlin Long) utilities and
 * stateful structural JSON lexer for JavaScript/TypeScript boundaries.
 *
 * JavaScript Number (IEEE-754 double) silently corrupts integers > 9007199254740991
 * (Number.MAX_SAFE_INTEGER). All 502 DSA Tracker master_problems.problem_id values are
 * 19-digit signed 64-bit integers (e.g., 3317081461442990279).
 *
 * This module guarantees zero precision loss across:
 *   PostgreSQL BIGINT -> PostgREST REST -> Supabase Realtime -> TypeScript -> IndexedDB
 *   -> Phase 10 JSON Backup Export/Import -> Android Kotlin Long.
 */

export type ProblemId = string;

const INT64_MIN = -9223372036854775808n;
const INT64_MAX = 9223372036854775807n;
const CANONICAL_INT_REGEX = /^-?(?:0|[1-9][0-9]*)$/;

export const SUPABASE_BIGINT_FIELDS: ReadonlySet<string> = new Set([
  'problem_id',
  'progress_replace_version',
]);

export const OUTGOING_BIGINT_FIELDS: ReadonlySet<string> = new Set([
  'problem_id',
]);

export function isValidInt64String(value: string): boolean {
  if (!CANONICAL_INT_REGEX.test(value)) return false;
  try {
    const parsed = BigInt(value);
    return parsed >= INT64_MIN && parsed <= INT64_MAX;
  } catch {
    return false;
  }
}

export function isValidPositiveInt64String(value: string): boolean {
  if (!isValidInt64String(value)) return false;
  return BigInt(value) > 0n;
}

export function normalizeProblemId(raw: unknown): ProblemId {
  if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (!isValidPositiveInt64String(trimmed)) {
      throw new Error(`Invalid 64-bit problem_id string: "${trimmed}"`);
    }
    return BigInt(trimmed).toString(10);
  }
  if (typeof raw === 'bigint') {
    if (raw <= 0n || raw > INT64_MAX) {
      throw new Error(`Out-of-range 64-bit problem_id bigint: ${raw.toString()}`);
    }
    return raw.toString(10);
  }
  if (typeof raw === 'number') {
    if (!Number.isSafeInteger(raw) || raw <= 0) {
      throw new Error(
        `Unsafe numeric problem_id (${String(raw)}): 64-bit BIGINT IDs must never pass through JS Number`,
      );
    }
    return String(raw);
  }
  throw new Error(`Unsupported problem_id type: ${typeof raw}`);
}

export function compareProblemIds(a: ProblemId, b: ProblemId): number {
  const ba = BigInt(a);
  const bb = BigInt(b);
  if (ba < bb) return -1;
  if (ba > bb) return 1;
  return 0;
}

export function parseReplaceVersion(raw: unknown): bigint {
  if (typeof raw === 'bigint') {
    return raw >= 0n ? raw : 0n;
  }
  if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (CANONICAL_INT_REGEX.test(trimmed)) {
      const val = BigInt(trimmed);
      return val >= 0n ? val : 0n;
    }
    return 0n;
  }
  if (typeof raw === 'number' && Number.isSafeInteger(raw) && raw >= 0) {
    return BigInt(raw);
  }
  return 0n;
}

export function formatReplaceVersion(version: bigint): string {
  return (version < 0n ? 0n : version).toString(10);
}

/**
 * Stateful JSON scanner that skips over string literals and escape sequences verbatim,
 * converting bare JSON integer literals for specified object property keys into quoted
 * decimal strings BEFORE JSON.parse() can ever round them to IEEE-754 double.
 *
 * Guarantees that string values (such as personal user notes containing `"problem_id": 123`)
 * are NEVER altered.
 */
export function quoteBigIntFieldsInJson(
  rawJson: string,
  fieldNames: ReadonlySet<string> = SUPABASE_BIGINT_FIELDS,
): string {
  if (!rawJson || fieldNames.size === 0) return rawJson;

  const out: string[] = [];
  const len = rawJson.length;
  let i = 0;

  while (i < len) {
    const ch = rawJson.charCodeAt(i);

    // String literal (either an object key or a string value)
    if (ch === 34 /* " */) {
      const start = i;
      i++;
      while (i < len) {
        const c = rawJson.charCodeAt(i);
        if (c === 92 /* \ */) {
          i += 2;
          continue;
        }
        if (c === 34 /* " */) {
          i++;
          break;
        }
        i++;
      }
      const token = rawJson.slice(start, i);
      out.push(token);

      // Look ahead past whitespace to see if this string is an object property key followed by ':'
      let ws = i;
      while (ws < len && isJsonWhitespace(rawJson.charCodeAt(ws))) {
        ws++;
      }

      if (ws < len && rawJson.charCodeAt(ws) === 58 /* : */) {
        let keyName: string | null = null;
        try {
          keyName = JSON.parse(token) as string;
        } catch {
          keyName = null;
        }

        if (keyName !== null && fieldNames.has(keyName)) {
          // Copy whitespace + ':' + whitespace after ':'
          let valStart = ws + 1;
          while (valStart < len && isJsonWhitespace(rawJson.charCodeAt(valStart))) {
            valStart++;
          }

          if (valStart < len) {
            const firstValChar = rawJson.charCodeAt(valStart);
            if (firstValChar === 45 /* - */ || (firstValChar >= 48 && firstValChar <= 57)) {
              let numEnd = valStart;
              if (rawJson.charCodeAt(numEnd) === 45) numEnd++;
              while (numEnd < len && isDigit(rawJson.charCodeAt(numEnd))) {
                numEnd++;
              }
              // Only quote pure integers (not floats with '.' or exponents 'e'/'E')
              const nextChar = numEnd < len ? rawJson.charCodeAt(numEnd) : -1;
              const isPureInteger =
                nextChar !== 46 /* . */ && nextChar !== 101 /* e */ && nextChar !== 69 /* E */;

              const numericLiteral = rawJson.slice(valStart, numEnd);
              if (isPureInteger && CANONICAL_INT_REGEX.test(numericLiteral)) {
                out.push(rawJson.slice(i, valStart));
                out.push(`"${numericLiteral}"`);
                i = numEnd;
                continue;
              }
            }
          }
        }
      }
      continue;
    }

    // Fast copy of non-string chunk until next '"'
    const chunkStart = i;
    i++;
    while (i < len && rawJson.charCodeAt(i) !== 34) {
      i++;
    }
    out.push(rawJson.slice(chunkStart, i));
  }

  return out.join('');
}

/**
 * Inverse structural JSON scanner: converts quoted canonical 64-bit integer string values
 * for specified keys (e.g., `"problem_id": "3317081461442990279"`) into exact unquoted JSON
 * integer tokens (`"problem_id": 3317081461442990279`) so PostgreSQL RPCs and Android's
 * kotlinx.serialization `Long` decoder receive native 64-bit JSON integers with zero loss.
 */
export function unquoteBigIntFieldsInJson(
  rawJson: string,
  fieldNames: ReadonlySet<string> = OUTGOING_BIGINT_FIELDS,
): string {
  if (!rawJson || fieldNames.size === 0) return rawJson;

  const out: string[] = [];
  const len = rawJson.length;
  let i = 0;

  while (i < len) {
    const ch = rawJson.charCodeAt(i);

    if (ch === 34 /* " */) {
      const start = i;
      i++;
      while (i < len) {
        const c = rawJson.charCodeAt(i);
        if (c === 92 /* \ */) {
          i += 2;
          continue;
        }
        if (c === 34 /* " */) {
          i++;
          break;
        }
        i++;
      }
      const token = rawJson.slice(start, i);
      out.push(token);

      let ws = i;
      while (ws < len && isJsonWhitespace(rawJson.charCodeAt(ws))) {
        ws++;
      }

      if (ws < len && rawJson.charCodeAt(ws) === 58 /* : */) {
        let keyName: string | null = null;
        try {
          keyName = JSON.parse(token) as string;
        } catch {
          keyName = null;
        }

        if (keyName !== null && fieldNames.has(keyName)) {
          let valStart = ws + 1;
          while (valStart < len && isJsonWhitespace(rawJson.charCodeAt(valStart))) {
            valStart++;
          }
          if (valStart < len && rawJson.charCodeAt(valStart) === 34 /* " */) {
            let valEnd = valStart + 1;
            while (valEnd < len) {
              const vc = rawJson.charCodeAt(valEnd);
              if (vc === 92) {
                valEnd += 2;
                continue;
              }
              if (vc === 34) {
                valEnd++;
                break;
              }
              valEnd++;
            }
            const inner = rawJson.slice(valStart + 1, valEnd - 1);
            if (isValidInt64String(inner)) {
              out.push(rawJson.slice(i, valStart));
              out.push(inner);
              i = valEnd;
              continue;
            }
          }
        }
      }
      continue;
    }

    const chunkStart = i;
    i++;
    while (i < len && rawJson.charCodeAt(i) !== 34) {
      i++;
    }
    out.push(rawJson.slice(chunkStart, i));
  }

  return out.join('');
}

/**
 * Sentinel wrapper prefix used exclusively during strict Phase 10 backup JSON validation so
 * the validator can distinguish a true JSON integer `"problem_id": 3317081461442990279`
 * (VALID) from a mistyped JSON string `"problem_id": "3317081461442990279"` (INVALID,
 * matching Android BackupJsonCodecAndValidator.strictLong).
 */
export const STRICT_INT64_SENTINEL = '__DSA_INT64__:';

export function parseBackupJsonStrict(rawJson: string): unknown {
  const transformed = tagStrictInt64FieldsInJson(rawJson, OUTGOING_BIGINT_FIELDS);
  return JSON.parse(transformed);
}

function tagStrictInt64FieldsInJson(
  rawJson: string,
  fieldNames: ReadonlySet<string>,
): string {
  const out: string[] = [];
  const len = rawJson.length;
  let i = 0;

  while (i < len) {
    const ch = rawJson.charCodeAt(i);
    if (ch === 34 /* " */) {
      const start = i;
      i++;
      while (i < len) {
        const c = rawJson.charCodeAt(i);
        if (c === 92) {
          i += 2;
          continue;
        }
        if (c === 34) {
          i++;
          break;
        }
        i++;
      }
      const token = rawJson.slice(start, i);
      out.push(token);

      let ws = i;
      while (ws < len && isJsonWhitespace(rawJson.charCodeAt(ws))) ws++;

      if (ws < len && rawJson.charCodeAt(ws) === 58 /* : */) {
        let keyName: string | null = null;
        try {
          keyName = JSON.parse(token) as string;
        } catch {
          keyName = null;
        }

        if (keyName !== null && fieldNames.has(keyName)) {
          let valStart = ws + 1;
          while (valStart < len && isJsonWhitespace(rawJson.charCodeAt(valStart))) valStart++;

          if (valStart < len) {
            const firstValChar = rawJson.charCodeAt(valStart);
            if (firstValChar === 45 || (firstValChar >= 48 && firstValChar <= 57)) {
              let numEnd = valStart;
              if (rawJson.charCodeAt(numEnd) === 45) numEnd++;
              while (numEnd < len && isDigit(rawJson.charCodeAt(numEnd))) numEnd++;
              const nextChar = numEnd < len ? rawJson.charCodeAt(numEnd) : -1;
              const isPureInteger =
                nextChar !== 46 && nextChar !== 101 && nextChar !== 69;
              const numericLiteral = rawJson.slice(valStart, numEnd);
              if (isPureInteger && CANONICAL_INT_REGEX.test(numericLiteral)) {
                out.push(rawJson.slice(i, valStart));
                out.push(`"${STRICT_INT64_SENTINEL}${numericLiteral}"`);
                i = numEnd;
                continue;
              }
            }
          }
        }
      }
      continue;
    }

    const chunkStart = i;
    i++;
    while (i < len && rawJson.charCodeAt(i) !== 34) i++;
    out.push(rawJson.slice(chunkStart, i));
  }

  return out.join('');
}

function isJsonWhitespace(code: number): boolean {
  return code === 32 || code === 9 || code === 10 || code === 13;
}

function isDigit(code: number): boolean {
  return code >= 48 && code <= 57;
}
