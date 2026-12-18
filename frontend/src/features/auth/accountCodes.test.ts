import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { findUserUriByEmail, requestPasswordResetCode, requestVerificationCode } from './accountCodes';

type Call = { path: string; body?: unknown; opts: Record<string, unknown> };

const getCalls: Call[] = [];
const patchCalls: Call[] = [];

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    get: vi.fn(),
    patch: vi.fn(),
  },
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
});
