import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import {
  requestPasswordResetCode,
  requestVerificationCode,
  resetPasswordAndSignIn,
} from './accountCodes';

type Call = { path: string; body?: unknown; opts: Record<string, unknown> };

const NEW_PASSWORD_PATCH = { password: 'newPass34', passwordConfirm: 'newPass34' };

const postCalls: Call[] = [];
const patchCalls: Call[] = [];
const probes: string[] = [];

// State-based stand-in for the session store: login and logout change what a screen would read.
const session = vi.hoisted(() => {
  const state = {
    currentUserUri: null as string | null,
    signedInWith: null as string | null,
  };
  return {
    state,
    store: {
      get currentUserUri() {
        return state.currentUserUri;
      },
      login: async (email: string, password: string) => {
        state.currentUserUri = '/users/21';
        state.signedInWith = `${email}:${password}`;
      },
      logout: () => {
        state.currentUserUri = null;
        state.signedInWith = null;
      },
    },
  };
});

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    post: vi.fn(),
    patch: vi.fn(),
    loginBasic: vi.fn(),
  },
  useSessionStore: { getState: () => session.store },
}));

vi.mock('../../api/apiDiscovery', () => ({
  getCollectionPath: vi.fn((name: string) => `/${name}`),
}));

function response(data: unknown, status: number) {
  return { data, status, page: {}, location: null, headers: new Headers() };
}

describe('account code requests', () => {
  beforeEach(() => {
    postCalls.length = 0;
    patchCalls.length = 0;
    probes.length = 0;
    session.state.currentUserUri = null;
    session.state.signedInWith = null;
    vi.mocked(sessionClient.post).mockReset();
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.loginBasic).mockReset();
    vi.mocked(sessionClient.post).mockImplementation(async (path, body, opts) => {
      postCalls.push({ path: String(path), body, opts: (opts ?? {}) as Record<string, unknown> });
      return response(undefined, 204);
    });
    vi.mocked(sessionClient.patch).mockImplementation(async (path, body, opts) => {
      patchCalls.push({ path: String(path), body, opts: (opts ?? {}) as Record<string, unknown> });
      return response(undefined, 200);
    });
    // The Basic email:code probe answers the account's URN in Link rel="authenticated-user".
    vi.mocked(sessionClient.loginBasic).mockImplementation(async (email, secret) => {
      probes.push(`${email}:${secret}`);
      session.state.currentUserUri = '/users/21';
    });
  });

  it('testRequestPasswordResetCodePostsTheEmailWithThePasswordResetType', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await requestPasswordResetCode('ada@example.com');

    // 3.Assert
    expect(postCalls).toEqual([
      {
        path: '/users',
        body: { email: 'ada@example.com' },
        opts: { contentType: MediaTypes.userPasswordReset, anonymous: true },
      },
    ]);
  });

  it('testRequestVerificationCodePostsTheEmailWithTheVerificationCodeType', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await requestVerificationCode('ada@example.com');

    // 3.Assert
    expect(postCalls).toEqual([
      {
        path: '/users',
        body: { email: 'ada@example.com' },
        opts: { contentType: MediaTypes.userVerificationCode, anonymous: true },
      },
    ]);
  });

  it('testResetPasswordAndSignInFindsTheAccountWithTheCode', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('ada@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(probes).toEqual(['ada@example.com:482913']);
  });

  it('testResetPasswordAndSignInSendsTheCodeAsBasicCredentials', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('ada@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(patchCalls).toEqual([
      {
        path: '/users/21',
        body: NEW_PASSWORD_PATCH,
        opts: {
          accept: MediaTypes.user,
          contentType: MediaTypes.user,
          anonymous: true,
          authorization: `Basic ${btoa('ada@example.com:482913')}`,
        },
      },
    ]);
  });

  it('testResetPasswordAndSignInEncodesTheCredentialsAsUtf8', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('ñandú@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(patchCalls[0].opts.authorization).toBe(
      `Basic ${Buffer.from('ñandú@example.com:482913', 'utf8').toString('base64')}`,
    );
  });

  it('testResetPasswordAndSignInSignsInWithTheNewPassword', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('ada@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(session.state.signedInWith).toBe('ada@example.com:newPass34');
  });

  it('testResetPasswordAndSignInLeavesNoSessionWhenTheCodeIsRejected', async () => {
    // 1.Arrange — the probe already left the URN in the store before the PATCH failed.
    vi.mocked(sessionClient.patch).mockImplementation(async () => {
      throw new Error('user.passwordReset.codeInvalid');
    });

    // 2.Act
    await resetPasswordAndSignIn('ada@example.com', '000000', NEW_PASSWORD_PATCH).catch(() => {});

    // 3.Assert
    expect(session.state.currentUserUri).toBeNull();
  });
});
