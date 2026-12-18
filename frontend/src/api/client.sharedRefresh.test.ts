import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { HypermediaClient } from './client';

type Reply = { status: number; headers?: Record<string, string> };

/** What each request carried, in the order the fake server received them. */
interface Sent {
  path: string;
  authorization: string | null;
}

describe('HypermediaClient shared refresh on concurrent 401s', () => {
  const session = { access: 'expired-access' as string | null, refresh: 'refresh-1' as string | null };
  const expired: string[] = [];
  let sent: Sent[];
  let client: HypermediaClient;

  /** Installs a fake server: `answer` decides each reply; every reply is delivered on a later tick. */
  function serve(answer: (request: Sent) => Reply): void {
    vi.stubGlobal('fetch', async (url: string, init: RequestInit) => {
      const request = {
        path: new URL(url, 'http://localhost').pathname.replace(/^.*\/api/, ''),
        authorization: (init.headers as Headers).get('Authorization'),
      };
      sent.push(request);
      const reply = answer(request);
      await new Promise((resolve) => setTimeout(resolve, 0));
      return new Response('{}', { status: reply.status, headers: reply.headers });
    });
  }

  beforeEach(() => {
    session.access = 'expired-access';
    session.refresh = 'refresh-1';
    expired.length = 0;
    sent = [];
    client = new HypermediaClient({
      getAccessToken: () => session.access,
      getRefreshToken: () => session.refresh,
      onTokens: (access, refresh) => {
        session.access = access;
        session.refresh = refresh;
      },
      onSessionExpired: (rejected) => {
        expired.push(rejected);
        session.access = null;
        session.refresh = null;
      },
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('testConcurrent401sSendTheRefreshTokenOnlyOnce', async () => {
    // 1.Arrange — the access expired; a refresh is accepted once and rotates the pair
    const rotated = { 'X-Access-Token': 'access-2', 'X-Refresh-Token': 'refresh-2' };
    serve(({ authorization }) => {
      if (authorization === 'Bearer access-2') return { status: 200 };
      if (authorization === 'Bearer refresh-1') return { status: 200, headers: rotated };
      return { status: 401 };
    });

    // 2.Act
    const responses = await Promise.all(['/cars', '/reservations', '/users/42'].map((p) => client.get(p)));

    // 3.Assert
    expect(responses.map((r) => r.status)).toEqual([200, 200, 200]);
    expect(sent.filter((r) => r.authorization === 'Bearer refresh-1')).toHaveLength(1);
    expect(session).toEqual({ access: 'access-2', refresh: 'refresh-2' });
  });

  it('testConcurrent401sWithARejectedRefreshExpireTheSessionOnceAndGoOnAsVisitors', async () => {
    // 1.Arrange — public listings; the stored session is dead
    serve(({ authorization }) => (authorization ? { status: 401 } : { status: 200 }));

    // 2.Act
    const responses = await Promise.all(['/cars', '/cars/1', '/cars/2'].map((p) => client.get(p)));

    // 3.Assert
    expect(responses.map((r) => r.status)).toEqual([200, 200, 200]);
    expect(sent.filter((r) => r.authorization === 'Bearer refresh-1')).toHaveLength(1);
    expect(expired).toEqual(['refresh-1']);
  });

  it('testARequestStartedDuringARefreshWaitsAndSendsTheNewAccess', async () => {
    // 1.Arrange
    const rotated = { 'X-Access-Token': 'access-2', 'X-Refresh-Token': 'refresh-2' };
    serve(({ authorization }) => {
      if (authorization === 'Bearer access-2') return { status: 200 };
      if (authorization === 'Bearer refresh-1') return { status: 200, headers: rotated };
      return { status: 401 };
    });
    const first = client.get('/cars');
    await vi.waitFor(() => expect(sent.some((r) => r.authorization === 'Bearer refresh-1')).toBe(true));

    // 2.Act
    await Promise.all([first, client.get('/reservations')]);

    // 3.Assert — the late request never carried the expired access
    expect(sent.filter((r) => r.path === '/reservations').map((r) => r.authorization)).toEqual([
      'Bearer access-2',
    ]);
  });
});
