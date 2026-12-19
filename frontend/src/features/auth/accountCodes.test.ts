import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import {
  findUserUriByEmail,
  requestPasswordResetCode,
  requestVerificationCode,
  resetPasswordAndSignIn,
} from './accountCodes';

type Call = { path: string; body?: unknown; opts: Record<string, unknown> };

const NEW_PASSWORD_PATCH = { password: 'newPass34', passwordConfirm: 'newPass34' };

const getCalls: Call[] = [];
const patchCalls: Call[] = [];

// State-based stand-in for the session store: login and logout change what a screen would read.
const session = vi.hoisted(() => {
  const state = {
    currentUserUri: null as string | null,
    signedInWith: null as string | null,
  };
  return {
    state,
    store: {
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
    get: vi.fn(),
    patch: vi.fn(),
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
    getCalls.length = 0;
    patchCalls.length = 0;
    session.state.currentUserUri = null;
    session.state.signedInWith = null;
    vi.mocked(sessionClient.get).mockReset();
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.patch).mockImplementation(async (path, body, opts) => {
      patchCalls.push({ path: String(path), body, opts: (opts ?? {}) as Record<string, unknown> });
      return response(undefined, 204);
    });
  });

  function stubLookup(data: unknown, status: number) {
    vi.mocked(sessionClient.get).mockImplementation(async (path, opts) => {
      getCalls.push({ path: String(path), opts: (opts ?? {}) as Record<string, unknown> });
      return response(data, status);
    });
  }

  it('testFindUserUriByEmailReturnsTheSelfLinkOfTheMatch', async () => {
    // 1.Arrange
    stubLookup([{ forename: 'Ada', links: { self: '/users/21' } }], 200);

    // 2.Act
    const uri = await findUserUriByEmail('ada@example.com');

    // 3.Assert
    expect(uri).toBe('/users/21');
  });

  it('testFindUserUriByEmailReturnsNullOnNoContent', async () => {
    // 1.Arrange
    stubLookup(undefined, 204);

    // 2.Act
    const uri = await findUserUriByEmail('nobody@example.com');

    // 3.Assert
    expect(uri).toBeNull();
  });

  it('testFindUserUriByEmailQueriesThePublicCollectionAnonymously', async () => {
    // 1.Arrange
    stubLookup(undefined, 204);

    // 2.Act
    await findUserUriByEmail('ada@example.com');

    // 3.Assert
    expect(getCalls).toEqual([
      {
        path: '/users',
        opts: expect.objectContaining({
          accept: MediaTypes.user,
          query: { email: 'ada@example.com' },
          anonymous: true,
        }),
      },
    ]);
  });

  it('testRequestPasswordResetCodePatchesANullPassword', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await requestPasswordResetCode('/users/21');

    // 3.Assert
    expect(patchCalls).toEqual([
      {
        path: '/users/21',
        body: { password: null },
        opts: { contentType: MediaTypes.user, anonymous: true },
      },
    ]);
  });

  it('testRequestVerificationCodePatchesEmailVerifiedFalse', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await requestVerificationCode('/users/21');

    // 3.Assert
    expect(patchCalls).toEqual([
      {
        path: '/users/21',
        body: { emailVerified: false },
        opts: { contentType: MediaTypes.user, anonymous: true },
      },
    ]);
  });

  it('testResetPasswordAndSignInSendsTheCodeAsBasicCredentials', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('/users/21', 'ada@example.com', '482913', NEW_PASSWORD_PATCH);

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
    await resetPasswordAndSignIn('/users/21', 'ñandú@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(patchCalls[0].opts.authorization).toBe(
      `Basic ${Buffer.from('ñandú@example.com:482913', 'utf8').toString('base64')}`,
    );
  });

  it('testResetPasswordAndSignInSignsInWithTheNewPassword', async () => {
    // 1.Arrange — handled in beforeEach

    // 2.Act
    await resetPasswordAndSignIn('/users/21', 'ada@example.com', '482913', NEW_PASSWORD_PATCH);

    // 3.Assert
    expect(session.state.signedInWith).toBe('ada@example.com:newPass34');
  });

  it('testResetPasswordAndSignInLeavesNoSessionWhenTheCodeIsRejected', async () => {
    // 1.Arrange — the answer's Link already reached the store before the error.
    vi.mocked(sessionClient.patch).mockImplementation(async () => {
      session.state.currentUserUri = '/users/21';
      throw new Error('user.passwordReset.codeInvalid');
    });

    // 2.Act
    await resetPasswordAndSignIn('/users/21', 'ada@example.com', '000000', NEW_PASSWORD_PATCH).catch(() => {});

    // 3.Assert
    expect(session.state.currentUserUri).toBeNull();
  });
});
