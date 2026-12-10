import type { RealtimeChannel, SupabaseClient } from '@supabase/supabase-js';
import {
  formatReplaceVersion,
  normalizeProblemId,
  parseReplaceVersion,
  type ProblemId,
} from '../domain/bigintJson';
import {
  normalizeProblemStatus,
  normalizeRevisitStatus,
  type CloudProgressRecord,
  type MasterProblem,
  type ProblemStatus,
  type RealtimeConnectionState,
  type RevisitStatus,
  type UserProfile,
} from '../domain/models';
import { epochMsToUtcIso, parseIsoToEpochMs } from '../domain/validators';

export interface CloudProgressUploadItem {
  problemId: ProblemId;
  status: ProblemStatus;
  notes: string;
  revisit: RevisitStatus;
}

export type SignUpOutcome =
  | { kind: 'authenticated'; profile: UserProfile }
  | { kind: 'email_verification_required'; email: string; message: string };

export interface RealtimeSubscriptionHandlers {
  onProgressEvent: (record: CloudProgressRecord) => void;
  onProfileEvent: (profilePatch: {
    id: string;
    username: string;
    fullName: string;
    dateOfBirth: string;
    progressReplaceVersion: string;
    progressReplacedAtIso: string | null;
  }) => void;
  onConnectionStateChange: (state: RealtimeConnectionState) => void;
  onSubscribed?: () => void;
  onProfileDeleted?: () => void;
}

export interface RealtimeSubscriptionHandle {
  unsubscribe: () => Promise<void>;
}

export class CloudAuthExpiredError extends Error {
  constructor(message = 'Your cloud session expired. Please sign in again.') {
    super(message);
    this.name = 'CloudAuthExpiredError';
  }
}

export class CloudAccessRevokedError extends CloudAuthExpiredError {
  constructor(
    message = 'Your access has been revoked and your account data has been permanently removed by the administrator.',
  ) {
    super(message);
    this.name = 'CloudAccessRevokedError';
  }
}

export class EmailNotAuthorizedError extends Error {
  constructor(
    message = 'This email is not authorized to create an account. Contact the administrator for access.',
  ) {
    super(message);
    this.name = 'EmailNotAuthorizedError';
  }
}

export interface WebCloudGateway {
  signUp(params: {
    username: string;
    email: string;
    password: string;
    dateOfBirthIso: string;
  }): Promise<SignUpOutcome>;

  signIn(params: { email: string; password: string }): Promise<UserProfile>;
  signOut(): Promise<void>;
  getLiveSessionProfile(): Promise<UserProfile | null>;
  getActiveAuthUserId(): Promise<string | null>;

  updateProfileUsername(userId: string, username: string): Promise<void>;
  verifyDobAndChangePassword(confirmedDobIso: string, newPassword: string): Promise<void>;
  sendPasswordResetEmail?(email: string, redirectTo?: string): Promise<void>;
  completePasswordRecovery?(newPassword: string): Promise<void>;

  fetchAllMasterProblems(): Promise<MasterProblem[]>;
  fetchProgressForProblemIds(problemIds: readonly ProblemId[]): Promise<CloudProgressRecord[]>;
  upsertProgressBatch(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]>;
  replaceProgressFromBackup(items: readonly CloudProgressUploadItem[]): Promise<CloudProgressRecord[]>;
  fetchUserProgressPage(params: {
    updatedAfterIso: string | null;
    offset: number;
    limit: number;
  }): Promise<CloudProgressRecord[]>;
  fetchActiveCloudProblemIds(): Promise<Set<ProblemId>>;

  subscribeToUserChanges(
    expectedUserId: string,
    handlers: RealtimeSubscriptionHandlers,
  ): RealtimeSubscriptionHandle;
}

interface RawProfileRow {
  id: string;
  full_name?: string | null;
  username: string;
  date_of_birth: string;
  progress_replace_version?: string | number | null;
  progress_replaced_at?: string | null;
}

interface RawMasterProblemRow {
  problem_id: string | number;
  order_index: number;
  serial_no: number;
  sub_serial_no: string;
  phase: string;
  topic: string;
  subtopic: string;
  problem_name: string;
  problem_url: string | null;
  platform: string;
  difficulty: string;
}

interface RawUserProgressRow {
  id?: string;
  user_id: string;
  problem_id: string | number;
  status: string;
  notes?: string | null;
  revisit: string;
  created_at?: string | null;
  updated_at?: string | null;
}

const FETCH_CHUNK_SIZE = 100;
const UPSERT_CHUNK_SIZE = 50;
const PAGE_SIZE = 500;

export class SupabaseCloudGatewayImpl implements WebCloudGateway {
  private readonly client: SupabaseClient;
  private channelSeq = 0;

  constructor(client: SupabaseClient) {
    this.client = client;
  }

  async signUp(params: {
    username: string;
    email: string;
    password: string;
    dateOfBirthIso: string;
  }): Promise<SignUpOutcome> {
    // Pre-check server-side allowlist RPC so unauthorized emails receive a clear message.
    // The BEFORE INSERT trigger on auth.users enforces this unbypassably even for direct API calls.
    const emailAllowed = await this.client.rpc('check_registration_email_allowed', {
      candidate_email: params.email,
    });
    if (!emailAllowed.error && emailAllowed.data === false) {
      throw new EmailNotAuthorizedError();
    }
    if (emailAllowed.error && !isMissingRpcError(emailAllowed.error)) {
      throw new Error(mapSupabaseErrorMessage(emailAllowed.error));
    }

    // Check username availability first via existing safe RPC (002_rls_policies.sql).
    const availability = await this.client.rpc('is_username_available', {
      candidate_username: params.username,
    });
    if (!availability.error && availability.data === false) {
      throw new Error('This username is already taken. Please choose another username.');
    }

    // Populate full_name = username to maintain 100% compatibility with Android & public.profiles NOT NULL constraint.
    const { data, error } = await this.client.auth.signUp({
      email: params.email,
      password: params.password,
      options: {
        data: {
          full_name: params.username,
          username: params.username,
          date_of_birth: params.dateOfBirthIso,
        },
      },
    });

    if (error) {
      if (isEmailNotAuthorizedError(error)) {
        throw new EmailNotAuthorizedError();
      }
      throw new Error(mapSupabaseErrorMessage(error));
    }

    // Supabase returns empty identities when email confirmation is enabled and the email already exists.
    if (!data.session && data.user && Array.isArray(data.user.identities) && data.user.identities.length === 0) {
      throw new Error('An account with this email already exists. Please sign in instead.');
    }

    if (!data.session) {
      return {
        kind: 'email_verification_required',
        email: params.email,
        message: `Verification email sent to ${params.email}. Please confirm your email, then sign in.`,
      };
    }

    const userId = data.session.user.id;
    await this.upsertOwnProfile({
      id: userId,
      fullName: params.username,
      username: params.username,
      dateOfBirth: params.dateOfBirthIso,
    });

    const profile = await this.fetchOrCreateProfile(
      userId,
      data.session.user.email ?? params.email,
      data.session.user.user_metadata,
    );

    return { kind: 'authenticated', profile };
  }

  async signIn(params: { email: string; password: string }): Promise<UserProfile> {
    const { data, error } = await this.client.auth.signInWithPassword({
      email: params.email,
      password: params.password,
    });
    if (error) {
      throw new Error(mapSupabaseErrorMessage(error));
    }
    const user = data.session?.user ?? data.user;
    if (!user) {
      throw new CloudAuthExpiredError('Unable to establish an authenticated session.');
    }
    await this.verifyCurrentUserStillAllowed();
    return this.fetchOrCreateProfile(user.id, user.email ?? params.email, user.user_metadata);
  }

  async signOut(): Promise<void> {
    const { error } = await this.client.auth.signOut({ scope: 'local' });
    if (error) {
      throw new Error(mapSupabaseErrorMessage(error));
    }
  }

  async sendPasswordResetEmail(email: string, redirectTo?: string): Promise<void> {
    const normalized = email.trim().toLowerCase();
    const { error } = await this.client.auth.resetPasswordForEmail(
      normalized,
      redirectTo ? { redirectTo } : undefined,
    );
    if (error) {
      // Do not leak whether an email exists; only surface genuine rate-limit or network errors.
      const msg = (error.message ?? '').toLowerCase();
      if (msg.includes('rate limit') || msg.includes('too many') || msg.includes('failed to fetch') || msg.includes('network')) {
        throw new Error(mapSupabaseErrorMessage(error));
      }
    }
  }

  async completePasswordRecovery(newPassword: string): Promise<void> {
    const { data: userData, error: userErr } = await this.client.auth.getUser();
    if (userErr || !userData.user) {
      if (userErr && isAccessRevokedError(userErr)) {
        throw new CloudAccessRevokedError();
      }
      throw new CloudAuthExpiredError('Your password reset link has expired. Please request a new one.');
    }

    await this.verifyCurrentUserStillAllowed();

    const { error } = await this.client.auth.updateUser({
      password: newPassword,
    });
    if (error) {
      if (isAccessRevokedError(error)) {
        throw new CloudAccessRevokedError();
      }
      throw new Error(mapSupabaseErrorMessage(error));
    }

    // Touch updated_at so other logged-in devices re-verify their active session.
    try {
      const { data: ownProfile } = await this.client
        .from('profiles')
        .select('username')
        .eq('id', userData.user.id)
        .maybeSingle();
      if (ownProfile && typeof (ownProfile as { username?: unknown }).username === 'string') {
        await this.client
          .from('profiles')
          .update({ username: (ownProfile as { username: string }).username })
          .eq('id', userData.user.id);
      }
    } catch {
      // Best-effort cross-device notification; password update already succeeded.
    }
  }

  async getActiveAuthUserId(): Promise<string | null> {
    const { data, error } = await this.client.auth.getSession();
    if (error || !data.session?.user?.id) {
      return null;
    }
    return data.session.user.id;
  }

  async getLiveSessionProfile(): Promise<UserProfile | null> {
    const { data: sessionData } = await this.client.auth.getSession();
    if (!sessionData.session) return null;

    // Live verification against Supabase Auth so cross-device password revocations or admin removals are caught immediately.
    const { data: userData, error: userError } = await this.client.auth.getUser();
    if (userError || !userData.user) {
      if (userError && isAccessRevokedError(userError)) {
        throw new CloudAccessRevokedError();
      }
      if (userError && isAuthError(userError)) {
        throw new CloudAuthExpiredError();
      }
      throw new Error(mapSupabaseErrorMessage(userError ?? new Error('Unable to verify session')));
    }

    await this.verifyCurrentUserStillAllowed();

    return this.fetchOrCreateProfile(
      userData.user.id,
      userData.user.email ?? sessionData.session.user.email ?? '',
      userData.user.user_metadata,
    );
  }

  async updateProfileUsername(userId: string, username: string): Promise<void> {
    const authUid = await this.requireAuthUid();
    if (authUid !== userId) {
      throw new CloudAuthExpiredError('Active cloud session does not match this account.');
    }

    const { error } = await this.client
      .from('profiles')
      .update({ username })
      .eq('id', authUid);

    if (error) {
      if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
      if (isAuthError(error)) throw new CloudAuthExpiredError();
      throw new Error(mapSupabaseErrorMessage(error));
    }

    // Keep Supabase Auth metadata aligned with public.profiles across devices.
    await this.client.auth.updateUser({
      data: { username },
    }).catch(() => undefined);
  }

  async verifyDobAndChangePassword(confirmedDobIso: string, newPassword: string): Promise<void> {
    const authUid = await this.requireAuthUid();

    // Server-side DOB verification via existing SECURITY INVOKER RPC (002_rls_policies.sql).
    const rpcRes = await this.client.rpc('verify_current_user_dob', {
      input_dob: confirmedDobIso,
    });

    let dobMatches = false;
    if (!rpcRes.error && typeof rpcRes.data === 'boolean') {
      dobMatches = rpcRes.data;
    } else {
      const { data: profileRow, error: profileErr } = await this.client
        .from('profiles')
        .select('date_of_birth')
        .eq('id', authUid)
        .maybeSingle();
      if (profileErr) {
        if (isAuthError(profileErr)) throw new CloudAuthExpiredError();
        throw new Error(mapSupabaseErrorMessage(profileErr));
      }
      dobMatches = profileRow?.date_of_birth === confirmedDobIso;
    }

    if (!dobMatches) {
      throw new Error('The date of birth entered does not match your registered profile.');
    }

    const { error: updateErr } = await this.client.auth.updateUser({
      password: newPassword,
    });
    if (updateErr) {
      if (isAuthError(updateErr)) throw new CloudAuthExpiredError();
      throw new Error(mapSupabaseErrorMessage(updateErr));
    }

    // Touch own profile row (preserving values) so other connected devices receive a Realtime
    // notification to re-verify their live Auth session, matching Android SupabaseAuthGateway.
    const { data: ownRow } = await this.client
      .from('profiles')
      .select('full_name')
      .eq('id', authUid)
      .maybeSingle();
    if (ownRow) {
      await this.client
        .from('profiles')
        .update({ full_name: ownRow.full_name })
        .eq('id', authUid);
    }
  }

  async fetchAllMasterProblems(): Promise<MasterProblem[]> {
    const all: MasterProblem[] = [];
    let offset = 0;

    while (true) {
      const { data, error } = await this.client
        .from('master_problems')
        .select(
          'problem_id,order_index,serial_no,sub_serial_no,phase,topic,subtopic,problem_name,problem_url,platform,difficulty',
        )
        .order('order_index', { ascending: true })
        .range(offset, offset + PAGE_SIZE - 1);

      if (error) {
        throw new Error(mapSupabaseErrorMessage(error));
      }
      const rows = (data ?? []) as RawMasterProblemRow[];
      if (rows.length === 0) break;

      for (const row of rows) {
        all.push({
          problemId: normalizeProblemId(row.problem_id),
          orderIndex: row.order_index,
          serialNo: row.serial_no,
          subSerialNo: row.sub_serial_no ?? '',
          phase: row.phase,
          topic: row.topic,
          subtopic: row.subtopic ?? '',
          problemName: row.problem_name,
          problemUrl: row.problem_url ?? null,
          platform: row.platform,
          difficulty: row.difficulty,
        });
      }

      if (rows.length < PAGE_SIZE) break;
      offset += rows.length;
    }

    return all;
  }

  async fetchProgressForProblemIds(
    problemIds: readonly ProblemId[],
  ): Promise<CloudProgressRecord[]> {
    if (problemIds.length === 0) return [];
    const authUid = await this.requireAuthUid();
    const unique = Array.from(new Set(problemIds.map((id) => normalizeProblemId(id))));
    const results: CloudProgressRecord[] = [];

    for (let i = 0; i < unique.length; i += FETCH_CHUNK_SIZE) {
      const chunk = unique.slice(i, i + FETCH_CHUNK_SIZE);
      const { data, error } = await this.client
        .from('user_progress')
        .select('user_id,problem_id,status,notes,revisit,created_at,updated_at')
        .eq('user_id', authUid)
        .in('problem_id', chunk);

      if (error) {
        if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
        if (isAuthError(error)) throw new CloudAuthExpiredError();
        throw new Error(mapSupabaseErrorMessage(error));
      }

      for (const row of (data ?? []) as RawUserProgressRow[]) {
        results.push(mapRawProgressRow(row));
      }
    }

    return results;
  }

  async upsertProgressBatch(
    items: readonly CloudProgressUploadItem[],
  ): Promise<CloudProgressRecord[]> {
    if (items.length === 0) return [];
    const authUid = await this.requireAuthUid();
    const confirmed: CloudProgressRecord[] = [];

    for (let i = 0; i < items.length; i += UPSERT_CHUNK_SIZE) {
      const chunk = items.slice(i, i + UPSERT_CHUNK_SIZE);
      const payload = chunk.map((item) => ({
        user_id: authUid,
        problem_id: normalizeProblemId(item.problemId),
        status: item.status,
        notes: item.notes,
        revisit: item.revisit,
      }));

      const { data, error } = await this.client
        .from('user_progress')
        .upsert(payload, { onConflict: 'user_id,problem_id' })
        .select('user_id,problem_id,status,notes,revisit,created_at,updated_at');

      if (error) {
        if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
        if (isAuthError(error)) throw new CloudAuthExpiredError();
        throw new Error(mapSupabaseErrorMessage(error));
      }

      for (const row of (data ?? []) as RawUserProgressRow[]) {
        confirmed.push(mapRawProgressRow(row));
      }
    }

    return confirmed;
  }

  async replaceProgressFromBackup(
    items: readonly CloudProgressUploadItem[],
  ): Promise<CloudProgressRecord[]> {
    const authUid = await this.requireAuthUid();

    // BigIntSafeFetch automatically converts canonical 64-bit problem_id strings into exact
    // unquoted JSON integer literals in the RPC request body and preserves 64-bit IDs in the response.
    const rpcRecords = items.map((item) => ({
      problem_id: normalizeProblemId(item.problemId),
      status: item.status,
      notes: item.notes,
      revisit: item.revisit,
    }));

    const rpcAttempt = await this.client.rpc('replace_user_progress_from_backup', {
      records: rpcRecords,
    });

    if (!rpcAttempt.error) {
      const rows = (rpcAttempt.data ?? []) as RawUserProgressRow[];
      return rows
        .map(mapRawProgressRow)
        .filter((row) => row.supabaseUserId === authUid);
    }

    if (isAccessRevokedError(rpcAttempt.error)) {
      throw new CloudAccessRevokedError();
    }
    if (isAuthError(rpcAttempt.error)) {
      throw new CloudAuthExpiredError();
    }

    const rawMsg = `${rpcAttempt.error.code ?? ''} ${rpcAttempt.error.message ?? ''}`.toLowerCase();
    const isRpcMissing =
      rawMsg.includes('pgrst202') ||
      rawMsg.includes('42883') ||
      rawMsg.includes('could not find the function') ||
      rawMsg.includes('does not exist');

    if (!isRpcMissing) {
      throw new Error(mapSupabaseErrorMessage(rpcAttempt.error));
    }

    // Safe fallback only if 005/007 SQL RPC has not been executed yet: upsert FIRST, then prune obsolete rows.
    const confirmed = items.length > 0 ? await this.upsertProgressBatch(items) : [];
    const targetIds = new Set(items.map((item) => normalizeProblemId(item.problemId)));
    const allCloudIds = await this.fetchActiveCloudProblemIds();
    const obsolete = Array.from(allCloudIds).filter((id) => !targetIds.has(id));

    for (let i = 0; i < obsolete.length; i += FETCH_CHUNK_SIZE) {
      const chunk = obsolete.slice(i, i + FETCH_CHUNK_SIZE);
      const { error: delError } = await this.client
        .from('user_progress')
        .delete()
        .eq('user_id', authUid)
        .in('problem_id', chunk);
      if (delError) {
        if (isAccessRevokedError(delError)) throw new CloudAccessRevokedError();
        if (isAuthError(delError)) throw new CloudAuthExpiredError();
        throw new Error(mapSupabaseErrorMessage(delError));
      }
    }

    return confirmed;
  }

  async fetchUserProgressPage(params: {
    updatedAfterIso: string | null;
    offset: number;
    limit: number;
  }): Promise<CloudProgressRecord[]> {
    const authUid = await this.requireAuthUid();
    const safeLimit = Math.max(1, Math.min(PAGE_SIZE, params.limit));
    const safeOffset = Math.max(0, params.offset);

    let query = this.client
      .from('user_progress')
      .select('user_id,problem_id,status,notes,revisit,created_at,updated_at')
      .eq('user_id', authUid)
      .order('updated_at', { ascending: true })
      .order('problem_id', { ascending: true })
      .range(safeOffset, safeOffset + safeLimit - 1);

    if (params.updatedAfterIso && params.updatedAfterIso.trim().length > 0) {
      query = query.gte('updated_at', params.updatedAfterIso.trim());
    }

    const { data, error } = await query;
    if (error) {
      if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
      if (isAuthError(error)) throw new CloudAuthExpiredError();
      throw new Error(mapSupabaseErrorMessage(error));
    }

    return ((data ?? []) as RawUserProgressRow[]).map(mapRawProgressRow);
  }

  async fetchActiveCloudProblemIds(): Promise<Set<ProblemId>> {
    const authUid = await this.requireAuthUid();
    const ids = new Set<ProblemId>();
    let offset = 0;

    while (true) {
      const { data, error } = await this.client
        .from('user_progress')
        .select('problem_id')
        .eq('user_id', authUid)
        .order('problem_id', { ascending: true })
        .range(offset, offset + PAGE_SIZE - 1);

      if (error) {
        if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
        if (isAuthError(error)) throw new CloudAuthExpiredError();
        throw new Error(mapSupabaseErrorMessage(error));
      }

      const rows = (data ?? []) as Array<{ problem_id: string | number }>;
      if (rows.length === 0) break;
      for (const row of rows) {
        ids.add(normalizeProblemId(row.problem_id));
      }
      if (rows.length < PAGE_SIZE) break;
      offset += rows.length;
    }

    return ids;
  }

  subscribeToUserChanges(
    expectedUserId: string,
    handlers: RealtimeSubscriptionHandlers,
  ): RealtimeSubscriptionHandle {
    this.channelSeq += 1;
    const channelName = `dsa-web-sync-${expectedUserId}-${this.channelSeq}-${Date.now()}`;
    handlers.onConnectionStateChange('CONNECTING');

    const channel: RealtimeChannel = this.client
      .channel(channelName)
      .on(
        'postgres_changes',
        {
          event: 'INSERT',
          schema: 'public',
          table: 'user_progress',
          filter: `user_id=eq.${expectedUserId}`,
        },
        (payload) => {
          const row = payload.new as RawUserProgressRow | undefined;
          if (!row || row.user_id !== expectedUserId) return;
          try {
            handlers.onProgressEvent(mapRawProgressRow(row));
          } catch {
            // Defensive guard against malformed payload; reconciliation catches up on next pull.
          }
        },
      )
      .on(
        'postgres_changes',
        {
          event: 'UPDATE',
          schema: 'public',
          table: 'user_progress',
          filter: `user_id=eq.${expectedUserId}`,
        },
        (payload) => {
          const row = payload.new as RawUserProgressRow | undefined;
          if (!row || row.user_id !== expectedUserId) return;
          try {
            handlers.onProgressEvent(mapRawProgressRow(row));
          } catch {
            // Defensive guard against malformed payload.
          }
        },
      )
      .on(
        'postgres_changes',
        {
          event: 'UPDATE',
          schema: 'public',
          table: 'profiles',
          filter: `id=eq.${expectedUserId}`,
        },
        (payload) => {
          const row = payload.new as RawProfileRow | undefined;
          if (!row || row.id !== expectedUserId) return;
          handlers.onProfileEvent({
            id: row.id,
            username: row.username,
            fullName: (row.full_name ?? '').trim() || row.username,
            dateOfBirth: row.date_of_birth,
            progressReplaceVersion: formatReplaceVersion(
              parseReplaceVersion(row.progress_replace_version),
            ),
            progressReplacedAtIso: row.progress_replaced_at ?? null,
          });
        },
      )
      .on(
        'postgres_changes',
        {
          event: 'DELETE',
          schema: 'public',
          table: 'profiles',
          filter: `id=eq.${expectedUserId}`,
        },
        () => {
          handlers.onProfileDeleted?.();
        },
      );

    channel.subscribe((status) => {
      if (status === 'SUBSCRIBED') {
        handlers.onConnectionStateChange('CONNECTED');
        handlers.onSubscribed?.();
      } else if (status === 'CHANNEL_ERROR' || status === 'TIMED_OUT') {
        handlers.onConnectionStateChange('RECONNECTING');
      } else if (status === 'CLOSED') {
        handlers.onConnectionStateChange('DISCONNECTED');
      }
    });

    let tornDown = false;
    return {
      unsubscribe: async () => {
        if (tornDown) return;
        tornDown = true;
        try {
          await this.client.removeChannel(channel);
        } catch {
          // Best-effort teardown on logout/unmount.
        }
      },
    };
  }

  private async requireAuthUid(): Promise<string> {
    const uid = await this.getActiveAuthUserId();
    if (!uid) {
      throw new CloudAuthExpiredError();
    }
    return uid;
  }

  private async fetchOrCreateProfile(
    userId: string,
    email: string,
    metadata?: Record<string, unknown>,
  ): Promise<UserProfile> {
    const { data, error } = await this.client
      .from('profiles')
      .select('id,full_name,username,date_of_birth,progress_replace_version,progress_replaced_at')
      .eq('id', userId)
      .maybeSingle();

    if (error) {
      if (isAccessRevokedError(error)) throw new CloudAccessRevokedError();
      if (isAuthError(error)) throw new CloudAuthExpiredError();
      // Graceful fallback if 007_replacement_generation.sql has not been applied on remote DB yet.
      if (isMissingColumnError(error)) {
        const legacy = await this.client
          .from('profiles')
          .select('id,full_name,username,date_of_birth')
          .eq('id', userId)
          .maybeSingle();
        if (legacy.error) {
          throw new Error(mapSupabaseErrorMessage(legacy.error));
        }
        if (legacy.data) {
          const row = legacy.data as RawProfileRow;
          return {
            id: row.id,
            email,
            username: row.username,
            fullName: (row.full_name ?? '').trim() || row.username,
            dateOfBirth: row.date_of_birth,
            progressReplaceVersion: '0',
            progressReplacedAtIso: null,
          };
        }
      } else {
        throw new Error(mapSupabaseErrorMessage(error));
      }
    }

    if (data) {
      const row = data as RawProfileRow;
      return {
        id: row.id,
        email,
        username: row.username,
        fullName: (row.full_name ?? '').trim() || row.username,
        dateOfBirth: row.date_of_birth,
        progressReplaceVersion: formatReplaceVersion(
          parseReplaceVersion(row.progress_replace_version),
        ),
        progressReplacedAtIso: row.progress_replaced_at ?? null,
      };
    }

    // Complete profile creation on first verified login using registration metadata.
    const metaUsername = typeof metadata?.username === 'string' ? metadata.username.trim() : '';
    const metaFullName =
      typeof metadata?.full_name === 'string' && metadata.full_name.trim().length > 0
        ? metadata.full_name.trim()
        : metaUsername;
    const metaDob = typeof metadata?.date_of_birth === 'string' ? metadata.date_of_birth.trim() : '';

    if (!metaUsername || !metaDob) {
      throw new Error('Cloud profile record is missing. Please register again or contact support.');
    }

    await this.upsertOwnProfile({
      id: userId,
      fullName: metaFullName,
      username: metaUsername,
      dateOfBirth: metaDob,
    });

    return {
      id: userId,
      email,
      username: metaUsername,
      fullName: metaFullName,
      dateOfBirth: metaDob,
      progressReplaceVersion: '0',
      progressReplacedAtIso: null,
    };
  }

  private async upsertOwnProfile(profile: {
    id: string;
    fullName: string;
    username: string;
    dateOfBirth: string;
  }): Promise<void> {
    const insertRes = await this.client.from('profiles').insert({
      id: profile.id,
      full_name: profile.fullName,
      username: profile.username,
      date_of_birth: profile.dateOfBirth,
    });

    if (!insertRes.error) return;

    const raw = `${insertRes.error.code ?? ''} ${insertRes.error.message ?? ''}`.toLowerCase();
    if (isAccessRevokedError(insertRes.error)) {
      throw new CloudAccessRevokedError();
    }
    const isPkConflict =
      (raw.includes('profiles_pkey') || raw.includes('23505') || raw.includes('duplicate key')) &&
      !raw.includes('username');

    if (isPkConflict) {
      const updateRes = await this.client
        .from('profiles')
        .update({
          full_name: profile.fullName,
          username: profile.username,
          date_of_birth: profile.dateOfBirth,
        })
        .eq('id', profile.id);
      if (updateRes.error) {
        if (isAccessRevokedError(updateRes.error)) {
          throw new CloudAccessRevokedError();
        }
        throw new Error(mapSupabaseErrorMessage(updateRes.error));
      }
      return;
    }

    throw new Error(mapSupabaseErrorMessage(insertRes.error));
  }

  private async verifyCurrentUserStillAllowed(): Promise<void> {
    const res = await this.client.rpc('is_current_user_allowed');
    if (res.error) {
      if (isMissingRpcError(res.error)) return;
      if (isAccessRevokedError(res.error)) {
        throw new CloudAccessRevokedError();
      }
      if (isAuthError(res.error)) {
        throw new CloudAuthExpiredError();
      }
      return;
    }
    if (res.data === false) {
      throw new CloudAccessRevokedError();
    }
  }
}

function mapRawProgressRow(row: RawUserProgressRow): CloudProgressRecord {
  const now = Date.now();
  const updatedAtIso = row.updated_at?.trim() || epochMsToUtcIso(now);
  const updatedAtMs = parseIsoToEpochMs(updatedAtIso) ?? now;
  return {
    supabaseUserId: row.user_id,
    problemId: normalizeProblemId(row.problem_id),
    status: normalizeProblemStatus(row.status),
    notes: row.notes ?? '',
    revisit: normalizeRevisitStatus(row.revisit),
    createdAtIso: row.created_at?.trim() || null,
    updatedAtIso,
    updatedAtMs,
  };
}

function isMissingColumnError(error: { code?: string; message?: string }): boolean {
  const raw = `${error.code ?? ''} ${error.message ?? ''}`.toLowerCase();
  return (
    raw.includes('42703') ||
    raw.includes('pgrst204') ||
    raw.includes('progress_replace_version')
  );
}

function isMissingRpcError(error: { code?: string; message?: string }): boolean {
  const raw = `${error.code ?? ''} ${error.message ?? ''}`.toLowerCase();
  return (
    raw.includes('pgrst202') ||
    raw.includes('42883') ||
    raw.includes('could not find the function') ||
    raw.includes('does not exist')
  );
}

function isEmailNotAuthorizedError(error: { code?: string; message?: string; details?: string }): boolean {
  const raw = `${error.code ?? ''} ${error.message ?? ''} ${error.details ?? ''}`.toLowerCase();
  return (
    raw.includes('email_not_authorized') ||
    raw.includes('not authorized to create an account') ||
    raw.includes('database error saving new user')
  );
}

export function isAccessRevokedError(error: { status?: number; code?: string; message?: string }): boolean {
  const raw = `${error.code ?? ''} ${error.message ?? ''}`.toLowerCase();
  return (
    raw.includes('user from sub claim in jwt does not exist') ||
    raw.includes('user_not_found') ||
    raw.includes('user_banned') ||
    raw.includes('42501') ||
    raw.includes('row-level security')
  );
}

function isAuthError(error: { status?: number; code?: string; message?: string }): boolean {
  if (error.status === 401 || error.status === 403) return true;
  const raw = `${error.code ?? ''} ${error.message ?? ''}`.toLowerCase();
  return (
    raw.includes('jwt') ||
    raw.includes('session_not_found') ||
    raw.includes('user from sub claim') ||
    raw.includes('user_not_found') ||
    raw.includes('not authenticated') ||
    raw.includes('invalid refresh token') ||
    raw.includes('28000')
  );
}

export function mapSupabaseErrorMessage(error: unknown): string {
  if (error instanceof CloudAuthExpiredError) return error.message;
  if (error instanceof EmailNotAuthorizedError) return error.message;
  const errObj = error as { code?: string; message?: string; details?: string } | null;
  const raw = `${errObj?.code ?? ''} ${errObj?.message ?? ''} ${errObj?.details ?? ''}`.toLowerCase();

  if (raw.includes('failed to fetch') || raw.includes('networkerror') || raw.includes('network request failed')) {
    return 'Network unavailable. Changes are saved locally and will sync automatically when online.';
  }
  if (
    raw.includes('email_not_authorized') ||
    raw.includes('not authorized to create an account') ||
    raw.includes('database error saving new user')
  ) {
    return 'This email is not authorized to create an account. Contact the administrator for access.';
  }
  if (raw.includes('user from sub claim in jwt does not exist') || raw.includes('user_not_found')) {
    return 'Your access has been revoked and your account data has been permanently removed by the administrator.';
  }
  if (raw.includes('user_already_exists') || raw.includes('already registered')) {
    return 'An account with this email already exists. Please sign in instead.';
  }
  if (raw.includes('idx_profiles_username_lower') || (raw.includes('duplicate key') && raw.includes('username'))) {
    return 'This username is already taken. Please choose another username.';
  }
  if (raw.includes('email_not_confirmed') || raw.includes('email not confirmed')) {
    return 'Please confirm your email address before signing in.';
  }
  if (raw.includes('invalid_credentials') || raw.includes('invalid login credentials')) {
    return 'Invalid email or password.';
  }
  if (raw.includes('same_password') || raw.includes('different from the old password')) {
    return 'New password must be different from your previous password.';
  }
  if (raw.includes('weak_password') || raw.includes('password should be at least')) {
    return 'Password must be at least 8 characters long.';
  }
  if (raw.includes('42501') || raw.includes('row-level security')) {
    return 'Your access has been revoked or database permissions were denied. Contact the administrator.';
  }
  return errObj?.message || 'Unable to complete the cloud request right now.';
}
