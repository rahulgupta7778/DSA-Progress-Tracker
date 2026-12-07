import { describe, expect, it, vi } from 'vitest';
import type { SupabaseClient } from '@supabase/supabase-js';
import {
  CloudAccessRevokedError,
  EmailNotAuthorizedError,
  SupabaseCloudGatewayImpl,
  isAccessRevokedError,
  mapSupabaseErrorMessage,
} from '../data/supabaseGateway';
import { OfflineStorage } from '../data/offlineDb';
import { WebSyncEngine } from '../data/webSyncEngine';
import type { RealtimeSubscriptionHandlers, WebCloudGateway } from '../data/supabaseGateway';

describe('Invite-only email allowlist & revocation access control (Web)', () => {
  it('blocks signUp before calling auth.signUp when email is not on the allowlist', async () => {
    const signUpSpy = vi.fn();
    const rpcSpy = vi.fn().mockImplementation((fn: string) => {
      if (fn === 'check_registration_email_allowed') {
        return Promise.resolve({ data: false, error: null });
      }
      return Promise.resolve({ data: true, error: null });
    });

    const fakeClient = {
      rpc: rpcSpy,
      auth: { signUp: signUpSpy },
    } as unknown as SupabaseClient;

    const gateway = new SupabaseCloudGatewayImpl(fakeClient);

    await expect(
      gateway.signUp({
        username: 'outsider_dev',
        email: 'outsider@example.com',
        password: 'Password123!',
        dateOfBirthIso: '2000-01-15',
      }),
    ).rejects.toBeInstanceOf(EmailNotAuthorizedError);

    expect(signUpSpy).not.toHaveBeenCalled();
  });

  it('maps database trigger rejection to EmailNotAuthorizedError if RPC is bypassed', async () => {
    const rpcSpy = vi.fn().mockImplementation((fn: string) => {
      if (fn === 'check_registration_email_allowed') {
        return Promise.resolve({ data: true, error: null });
      }
      return Promise.resolve({ data: true, error: null });
    });
    const signUpSpy = vi.fn().mockResolvedValue({
      data: { user: null, session: null },
      error: { message: 'Database error saving new user' },
    });

    const fakeClient = {
      rpc: rpcSpy,
      auth: { signUp: signUpSpy },
    } as unknown as SupabaseClient;

    const gateway = new SupabaseCloudGatewayImpl(fakeClient);

    await expect(
      gateway.signUp({
        username: 'outsider_dev',
        email: 'outsider@example.com',
        password: 'Password123!',
        dateOfBirthIso: '2000-01-15',
      }),
    ).rejects.toBeInstanceOf(EmailNotAuthorizedError);
  });

  it('throws CloudAccessRevokedError when admin removes an active user from allowed_emails', async () => {
    const fakeClient = {
      auth: {
        getSession: vi.fn().mockResolvedValue({
          data: { session: { user: { id: 'uid-revoked', email: 'removed@example.com' } } },
          error: null,
        }),
        getUser: vi.fn().mockResolvedValue({
          data: { user: null },
          error: { status: 403, message: 'User from sub claim in JWT does not exist' },
        }),
      },
      rpc: vi.fn(),
    } as unknown as SupabaseClient;

    const gateway = new SupabaseCloudGatewayImpl(fakeClient);

    await expect(gateway.getLiveSessionProfile()).rejects.toBeInstanceOf(CloudAccessRevokedError);
    expect(
      isAccessRevokedError({ message: 'User from sub claim in JWT does not exist' }),
    ).toBe(true);
    expect(mapSupabaseErrorMessage({ code: '42501', message: 'new row violates row-level security' })).toContain(
      'revoked',
    );
  });

  it('signals immediate revocation to WebSyncEngine listeners on CloudAccessRevokedError and profile DELETE', async () => {
    const storage = new OfflineStorage(`allowlist_revoke_${Date.now()}_${Math.random()}`);
    let capturedHandlers: RealtimeSubscriptionHandlers | undefined;

    const fakeGateway: WebCloudGateway = {
      signUp: vi.fn(),
      signIn: vi.fn(),
      signOut: vi.fn().mockResolvedValue(undefined),
      getActiveAuthUserId: vi.fn().mockResolvedValue('uid-revoked'),
      getLiveSessionProfile: vi.fn().mockRejectedValue(new CloudAccessRevokedError()),
      updateProfileUsername: vi.fn(),
      verifyDobAndChangePassword: vi.fn(),
      fetchAllMasterProblems: vi.fn().mockResolvedValue([]),
      fetchProgressForProblemIds: vi.fn().mockResolvedValue([]),
      upsertProgressBatch: vi.fn().mockResolvedValue([]),
      replaceProgressFromBackup: vi.fn().mockResolvedValue([]),
      fetchUserProgressPage: vi.fn().mockResolvedValue([]),
      fetchActiveCloudProblemIds: vi.fn().mockResolvedValue(new Set()),
      subscribeToUserChanges: (_uid, handlers) => {
        capturedHandlers = handlers;
        return { unsubscribe: vi.fn().mockResolvedValue(undefined) };
      },
    };

    const onAuthExpired = vi.fn();
    const engine = new WebSyncEngine({
      storage,
      gateway: fakeGateway,
      isOnlineProvider: () => true,
    });
    engine.setListeners({
      onDataChanged: vi.fn(),
      onProfileChanged: vi.fn(),
      onSyncStatusChanged: vi.fn(),
      onAuthExpired,
    });

    await engine.startForUser({
      id: 'uid-revoked',
      email: 'removed@example.com',
      username: 'removed_user',
      fullName: 'removed_user',
      dateOfBirth: '2000-01-15',
      progressReplaceVersion: '0',
      progressReplacedAtIso: null,
    });

    // 1. Sync pass detects CloudAccessRevokedError -> notifies listener with revoked = true
    const outcome = await engine.synchronizeUser('uid-revoked');
    expect(outcome.kind).toBe('auth_expired');
    if (outcome.kind === 'auth_expired') {
      expect(outcome.revoked).toBe(true);
    }
    expect(onAuthExpired).toHaveBeenCalledWith(expect.stringContaining('revoked'), { revoked: true });

    // 2. Realtime profile DELETE event immediately notifies listener with revoked = true
    onAuthExpired.mockClear();
    const handlers = capturedHandlers as RealtimeSubscriptionHandlers | undefined;
    handlers?.onProfileDeleted?.();
    await new Promise((resolve) => setTimeout(resolve, 10));
    expect(onAuthExpired).toHaveBeenCalledWith(expect.stringContaining('revoked'), { revoked: true });

    await engine.stop();
  });
});
