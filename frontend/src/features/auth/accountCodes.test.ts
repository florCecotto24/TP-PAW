import { isDeepStrictEqual } from 'node:util';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import {
  requestPasswordResetCode,
  requestVerificationCode,
  resetPasswordAndSignIn,
} from './accountCodes';

const NEW_PASSWORD_PATCH = { password: 'newPass34', passwordConfirm: 'newPass34' };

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

type Expected = { path: string; body: unknown; opts: unknown };

function serverAnswering(expected: Expected, status: number) {
  return async (path: unknown, body: unknown, opts: unknown) => {
    if (path === expected.path && isDeepStrictEqual({ body, opts }, { body: expected.body, opts: expected.opts })) {
      return response(undefined, status);
    }
    throw new Error(`unexpected request to ${String(path)}`);
  };
}

const LITERAL_RESET_PATCH: Expected = {
  path: '/users/21',
  body: NEW_PASSWORD_PATCH,
  opts: {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.userPrivate,
    anonymous: true,
    authorization: `Basic ${btoa('ada@example.com:482913')}`,
  },
};

describe('account code requests', () => {
  beforeEach(() => {
    session.state.currentUserUri = null;
    session.state.signedInWith = null;
    vi.mocked(sessionClient.post).mockReset();
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.loginBasic).mockReset();
    vi.mocked(sessionClient.post).mockRejectedValue(new Error('unexpected POST'));
    vi.mocked(sessionClient.patch).mockImplementation(async () => response(undefined, 200));
    // The Basic email:code probe answers the account's URN in Link rel="authenticated-user".
    vi.mocked(sessionClient.loginBasic).mockImplementation(async () => {
      session.state.currentUserUri = '/users/21';
    });
  });

  it('testRequestPasswordResetCodePostsTheEmailWithThePasswordResetType', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.post).mockImplementation(serverAnswering({
      path: '/users',
      body: { email: 'ada@example.com' },
      opts: { contentType: MediaTypes.userPasswordReset, anonymous: true },
    }, 204));

    // 2.Act / 3.Assert
    await expect(requestPasswordResetCode('ada@example.com')).resolves.toBeUndefined();
  });

  it('testRequestVerificationCodePostsTheEmailWithTheVerificationCodeType', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.post).mockImplementation(serverAnswering({
      path: '/users',
      body: { email: 'ada@example.com' },
      opts: { contentType: MediaTypes.userVerificationCode, anonymous: true },
    }, 204));

    // 2.Act / 3.Assert
    await expect(requestVerificationCode('ada@example.com')).resolves.toBeUndefined();
  });

  it('testResetPasswordAndSignInFindsTheAccountWithTheCode', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.loginBasic).mockImplementation(async (email, secret) => {
      if (email !== 'ada@example.com' || secret !== '482913') throw new Error('unexpected probe');
      session.state.currentUserUri = '/users/21';
    });

    // 2.Act / 3.Assert
    await expect(
      resetPasswordAndSignIn('ada@example.com', '482913', NEW_PASSWORD_PATCH),
    ).resolves.toBeUndefined();
  });

  it('testResetPasswordAndSignInSendsTheCodeAsBasicCredentials', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.patch).mockImplementation(serverAnswering(LITERAL_RESET_PATCH, 200));

    // 2.Act / 3.Assert
    await expect(
      resetPasswordAndSignIn('ada@example.com', '482913', NEW_PASSWORD_PATCH),
    ).resolves.toBeUndefined();
  });

  it('testResetPasswordAndSignInEncodesTheCredentialsAsUtf8', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.patch).mockImplementation(serverAnswering({
      ...LITERAL_RESET_PATCH,
      opts: {
        ...(LITERAL_RESET_PATCH.opts as object),
        authorization: `Basic ${Buffer.from('ñandú@example.com:482913', 'utf8').toString('base64')}`,
      },
    }, 200));

    // 2.Act / 3.Assert
    await expect(
      resetPasswordAndSignIn('ñandú@example.com', '482913', NEW_PASSWORD_PATCH),
    ).resolves.toBeUndefined();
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
