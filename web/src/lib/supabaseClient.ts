import {
  createClient,
  type RealtimeClientOptions,
  type SupabaseClient,
} from '@supabase/supabase-js';
import {
  OUTGOING_BIGINT_FIELDS,
  SUPABASE_BIGINT_FIELDS,
  quoteBigIntFieldsInJson,
  unquoteBigIntFieldsInJson,
} from '../domain/bigintJson';

export interface SupabaseEnvConfig {
  url: string;
  anonKey: string;
}

export function readSupabaseEnvConfig(): SupabaseEnvConfig {
  const rawUrl = stripSurroundingQuotes(import.meta.env.VITE_SUPABASE_URL ?? '');
  const url = rawUrl.replace(/\/rest\/v1\/?$/i, '').replace(/\/+$/, '');
  const anonKey = stripSurroundingQuotes(import.meta.env.VITE_SUPABASE_ANON_KEY ?? '');
  return { url, anonKey };
}

function stripSurroundingQuotes(value: string): string {
  const trimmed = value.trim();
  if (
    (trimmed.startsWith('"') && trimmed.endsWith('"')) ||
    (trimmed.startsWith("'") && trimmed.endsWith("'"))
  ) {
    return trimmed.slice(1, -1).trim();
  }
  return trimmed;
}

/**
 * Rejects privileged Supabase backend keys (`service_role` JWTs or `sb_secret_*` keys)
 * so they can never be accepted by the browser client.
 */
export function isPrivilegedSupabaseKey(key: string): boolean {
  const normalized = key.trim();
  const lower = normalized.toLowerCase();
  if (lower.includes('service_role') || lower.startsWith('sb_secret_')) {
    return true;
  }
  const parts = normalized.split('.');
  const payloadSegment = parts[1];
  if (parts.length === 3 && payloadSegment) {
    try {
      const base64 = payloadSegment.replace(/-/g, '+').replace(/_/g, '/');
      const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), '=');
      const decoded = globalThis.atob(padded);
      const payload = JSON.parse(decoded) as Record<string, unknown>;
      if (typeof payload.role === 'string' && payload.role.toLowerCase() === 'service_role') {
        return true;
      }
    } catch {
      // Non-JWT publishable keys (e.g. sb_publishable_...) are allowed.
    }
  }
  return false;
}

export function isSupabaseConfigured(config: SupabaseEnvConfig = readSupabaseEnvConfig()): boolean {
  if (!config.url || !config.anonKey || config.anonKey.length <= 20) return false;
  if (config.url.includes('<') || config.url.includes('your-project-id')) return false;
  if (isPrivilegedSupabaseKey(config.anonKey)) return false;
  try {
    const parsed = new URL(config.url);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

/**
 * Custom fetch wrapper passed to Supabase JS SDK (`global.fetch`) verified against
 * `@supabase/postgrest-js` (`res.text()` -> `JSON.parse(body)`):
 *
 * 1. Outgoing JSON request bodies: converts canonical 64-bit integer strings for `problem_id`
 *    into exact unquoted JSON integer literals so PostgreSQL `BIGINT` columns and
 *    `replace_user_progress_from_backup(JSONB)` receive exact 64-bit integers.
 * 2. Incoming JSON responses: transforms bare 64-bit integer literals for `problem_id` and
 *    `progress_replace_version` into canonical decimal strings BEFORE `postgrest-js` runs
 *    `JSON.parse`, eliminating IEEE-754 double rounding completely.
 */
export function createBigIntSafeFetch(baseFetch: typeof fetch = globalThis.fetch.bind(globalThis)): typeof fetch {
  return async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
    let nextInit = init;

    if (init && typeof init.body === 'string' && init.body.length > 0) {
      const contentType = getHeaderCaseInsensitive(init.headers, 'content-type') ?? '';
      if (contentType.includes('application/json') || looksLikeJsonPayload(init.body)) {
        const safeBody = unquoteBigIntFieldsInJson(init.body, OUTGOING_BIGINT_FIELDS);
        if (safeBody !== init.body) {
          nextInit = { ...init, body: safeBody };
        }
      }
    }

    const response = await baseFetch(input, nextInit);
    const respContentType = response.headers.get('content-type') ?? '';
    if (!respContentType.includes('application/json') && !respContentType.includes('+json')) {
      return response;
    }

    // Intercept raw response text before postgrest-js parses it with JSON.parse.
    const rawText = await response.text();
    const safeText = quoteBigIntFieldsInJson(rawText, SUPABASE_BIGINT_FIELDS);
    return new Response(safeText, {
      status: response.status,
      statusText: response.statusText,
      headers: response.headers,
    });
  };
}

/**
 * Custom Realtime frame decoder passed to Supabase JS SDK (`realtime.decode`), verified
 * directly against `@supabase/realtime-js` `RealtimeClient.js` (VSN 1.0.0 & VSN 2.0.0)
 * and `lib/serializer.js`.
 *
 * Quotes 64-bit BIGINT integer literals (`problem_id`, `progress_replace_version`) in
 * incoming WebSocket JSON frames BEFORE `JSON.parse` executes so Realtime payloads carry
 * bit-for-bit exact 19-digit problem IDs without ever touching JS `Number`.
 */
export function createBigIntSafeRealtimeDecode(): NonNullable<RealtimeClientOptions['decode']> {
  return (rawPayload, callback) => {
    if (typeof rawPayload === 'string') {
      const safeJson = quoteBigIntFieldsInJson(rawPayload, SUPABASE_BIGINT_FIELDS);
      const parsed: unknown = JSON.parse(safeJson);
      // Phoenix Realtime VSN 2.0.0 frame format: [join_ref, ref, topic, event, payload]
      if (Array.isArray(parsed) && parsed.length === 5) {
        const [join_ref, ref, topic, event, payload] = parsed as [
          string | null,
          string | null,
          string,
          string,
          unknown,
        ];
        callback({ join_ref, ref, topic, event, payload });
        return;
      }
      // VSN 1.0.0 object frame format
      callback(parsed as Parameters<typeof callback>[0]);
      return;
    }

    if (rawPayload instanceof ArrayBuffer) {
      callback(decodeBinaryRealtimeFrame(rawPayload) as Parameters<typeof callback>[0]);
      return;
    }

    callback({} as Parameters<typeof callback>[0]);
  };
}

function decodeBinaryRealtimeFrame(buffer: ArrayBuffer): unknown {
  const view = new DataView(buffer);
  if (buffer.byteLength < 6 || view.getUint8(0) !== 4 /* userBroadcast */) {
    return {};
  }
  const decoder = new TextDecoder();
  const topicSize = view.getUint8(1);
  const userEventSize = view.getUint8(2);
  const metadataSize = view.getUint8(3);
  const payloadEncoding = view.getUint8(4);

  let offset = 5;
  const topic = decoder.decode(buffer.slice(offset, offset + topicSize));
  offset += topicSize;
  const userEvent = decoder.decode(buffer.slice(offset, offset + userEventSize));
  offset += userEventSize;
  const metadataText = decoder.decode(buffer.slice(offset, offset + metadataSize));
  offset += metadataSize;
  const payloadSlice = buffer.slice(offset, buffer.byteLength);

  const parsedPayload =
    payloadEncoding === 1
      ? JSON.parse(quoteBigIntFieldsInJson(decoder.decode(payloadSlice), SUPABASE_BIGINT_FIELDS))
      : payloadSlice;

  const data: Record<string, unknown> = {
    type: 'broadcast',
    event: userEvent,
    payload: parsedPayload,
  };
  if (metadataSize > 0) {
    data.meta = JSON.parse(metadataText);
  }
  return { join_ref: null, ref: null, topic, event: 'broadcast', payload: data };
}

function getHeaderCaseInsensitive(headers: HeadersInit | undefined, target: string): string | null {
  if (!headers) return null;
  const lower = target.toLowerCase();
  if (headers instanceof Headers) {
    return headers.get(lower);
  }
  if (Array.isArray(headers)) {
    for (const [k, v] of headers) {
      if (k.toLowerCase() === lower) return v;
    }
    return null;
  }
  for (const [k, v] of Object.entries(headers)) {
    if (k.toLowerCase() === lower) return v;
  }
  return null;
}

function looksLikeJsonPayload(body: string): boolean {
  const first = body.trimStart()[0];
  return first === '{' || first === '[';
}

let cachedClient: SupabaseClient | null = null;

export function getSupabaseClient(): SupabaseClient {
  if (cachedClient) return cachedClient;
  const { url, anonKey } = readSupabaseEnvConfig();
  if (!isSupabaseConfigured({ url, anonKey })) {
    throw new Error(
      'Supabase is not configured. Create web/.env from web/.env.example with VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY.',
    );
  }

  cachedClient = createClient(url, anonKey, {
    auth: {
      persistSession: true,
      autoRefreshToken: true,
      detectSessionInUrl: true,
    },
    global: {
      fetch: createBigIntSafeFetch(),
    },
    realtime: {
      decode: createBigIntSafeRealtimeDecode(),
      params: {
        eventsPerSecond: 10,
      },
    },
  });
  return cachedClient;
}
