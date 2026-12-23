import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { persistLocaleToServer, useSessionStore, sessionClient } from './sessionStore';
import { parseLinkHeader } from '../api/client';
import { rememberPageLinks, resolvePageLink } from '../api/pageLinksCache';
import i18n from '../i18n';
import { queryClient } from '../queryClient';

function makeResponse(
  status: number,
  body: unknown,
  headers: Record<string, string> = {},
): Response {
  const text = body === undefined ? '' : typeof body === 'string' ? body : JSON.stringify(body);
  return new Response(status === 204 ? null : text, { status, headers: new Headers(headers) });
}

const USER_DTO = {
  forename: 'Ana',
  surname: 'B',
  email: 'a@b.com',
  emailVerified: true,
  licenseValidated: false,
  identityValidated: false,
  blocked: false,
  role: 'user',
  links: { self: '/users/42' },
};

const fetchMock = vi.fn();
const memoryStorage = new Map<string, string>();

function installMemoryLocalStorage(): void {
  memoryStorage.clear();
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => memoryStorage.get(key) ?? null,
    setItem: (key: string, value: string) => {
      memoryStorage.set(key, String(value));
    },
    removeItem: (key: string) => {
      memoryStorage.delete(key);
    },
    clear: () => {
      memoryStorage.clear();
    },
    get length() {
      return memoryStorage.size;
    },
    key: (index: number) => [...memoryStorage.keys()][index] ?? null,
  });
}

interface ServedRequest {
  path: string;
  method: string;
  authorization: string | null;
  body: unknown;
}

/** Installs a fake server: `answer` decides each reply from the request, as the API does. */
function serve(answer: (request: ServedRequest) => Response): void {
  vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) =>
    answer({
      path: new URL(url, 'http://localhost').pathname.replace(/^.*\/api/, ''),
      method: init.method ?? 'GET',
      authorization: new Headers(init.headers).get('Authorization'),
      body: init.body ? JSON.parse(String(init.body)) : undefined,
    }));
}

function resetStore() {
  useSessionStore.setState({
    accessToken: null,
    refreshToken: null,
    currentUserUri: null,
    currentUser: null,
    status: 'anonymous',
  });
  memoryStorage.clear();
}

describe('sessionStore', () => {
  beforeEach(() => {
    installMemoryLocalStorage();
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockReset();
    resetStore();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('testLogoutForgetsThePageLinksOfTheSession', () => {
    // 1.Arrange
    rememberPageLinks('admin:list', 1, { next: '/users?page=2' });

    // 2.Act
    useSessionStore.getState().logout();

    // 3.Assert
    expect(resolvePageLink('admin:list', 2)).toBeNull();
  });

  it('testLoginSendsBasicAndStoresTokensThenLoadsUser', async () => {
    // 1.Arrange — tokens only for the right credentials, the user only for the new access token
    serve(({ path, authorization }) => {
      if (authorization === `Basic ${btoa('a@b.com:secret')}`) {
        return makeResponse(200, { resources: {} }, {
          'X-Access-Token': 'access-1',
          'X-Refresh-Token': 'refresh-1',
          Link: '<http://localhost:8080/webapp/api/users/42>; rel="authenticated-user"',
        });
      }
      return path === '/users/42' && authorization === 'Bearer access-1'
        ? makeResponse(200, USER_DTO)
        : makeResponse(401, { status: 401, code: 'unauthorized' });
    });

    // 2.Act
    await useSessionStore.getState().login('a@b.com', 'secret');

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.accessToken).toBe('access-1');
    expect(state.refreshToken).toBe('refresh-1');
    expect(state.currentUserUri).toContain('/users/42');
    expect(state.currentUser?.forename).toBe('Ana');
    expect(state.status).toBe('authenticated');

    const persisted = JSON.parse(localStorage.getItem('ryden.session') ?? '{}');
    expect(persisted.schemaVersion).toBe(1);
    expect(persisted.accessToken).toBe('access-1');
    expect(String(persisted.currentUserUri)).toContain('/users/42');
  });

  it('testAFailedLoginLeavesNoSession', async () => {
    // 1.Arrange
    fetchMock.mockResolvedValueOnce(makeResponse(401, { status: 401, code: 'login.badCredentials' }));

    // 2.Act
    const login = useSessionStore.getState().login('a@b.com', 'wrong');

    // 3.Assert
    await expect(login).rejects.toMatchObject({ status: 401 });
    expect(useSessionStore.getState()).toMatchObject({
      status: 'anonymous', accessToken: null, refreshToken: null, currentUserUri: null, currentUser: null,
    });
  });

  it('testALoginWhoseUserCannotBeReadLeavesNoSession', async () => {
    // 1.Arrange — the password is right, but the account was blocked from its own profile meanwhile
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(200, { resources: {} }, {
          'X-Access-Token': 'access-1',
          'X-Refresh-Token': 'refresh-1',
          Link: '<http://localhost:8080/webapp/api/users/42>; rel="authenticated-user"',
        }),
      )
      .mockResolvedValueOnce(makeResponse(403, { status: 403, code: 'error.forbidden' }));

    // 2.Act
    const login = useSessionStore.getState().login('a@b.com', 'secret');

    // 3.Assert
    await expect(login).rejects.toMatchObject({ status: 403 });
    expect(useSessionStore.getState().accessToken).toBeNull();
    expect(localStorage.getItem('ryden.session')).toBeNull();
  });

  it('testRenewingTheSessionNeverLeavesTheAuthenticatedStatus', async () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'access-1', refreshToken: 'refresh-1', currentUserUri: '/users/42', status: 'authenticated',
    });
    const statuses = new Set<string>();
    const unsubscribe = useSessionStore.subscribe((state) => statuses.add(state.status));
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(200, { resources: {} }, {
          'X-Access-Token': 'access-2',
          'X-Refresh-Token': 'refresh-2',
          Link: '<http://localhost:8080/webapp/api/users/42>; rel="authenticated-user"',
        }),
      )
      .mockResolvedValueOnce(makeResponse(200, USER_DTO));

    // 2.Act
    await useSessionStore.getState().renewSession('a@b.com', 'new-secret');
    unsubscribe();

    // 3.Assert
    expect([...statuses]).toEqual(['authenticated']);
    expect(useSessionStore.getState()).toMatchObject({ accessToken: 'access-2', refreshToken: 'refresh-2' });
  });

  it('testARejectedRenewalLeavesNoSession', async () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'access-1', refreshToken: 'refresh-1', currentUserUri: '/users/42', status: 'authenticated',
    });
    fetchMock.mockResolvedValueOnce(makeResponse(429, { status: 429, code: 'login_rate_limited' }));

    // 2.Act
    await useSessionStore.getState().renewSession('a@b.com', 'new-secret');

    // 3.Assert
    expect(useSessionStore.getState()).toMatchObject({
      status: 'anonymous', accessToken: null, refreshToken: null, currentUserUri: null, currentUser: null,
    });
  });

  function stubVerification(): void {
    const authUserUrl = 'http://localhost:8080/webapp/api/users/42';
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(200, { resources: {} }, { Link: `<${authUserUrl}>; rel="authenticated-user"` }),
      )
      .mockResolvedValueOnce(
        makeResponse(200, USER_DTO, { 'X-Access-Token': 'access-1', 'X-Refresh-Token': 'refresh-1' }),
      );
  }

  it('testVerifyingTheEmailPatchesTheAccountWithTheCode', async () => {
    // 1.Arrange — the account is verified only by its PATCH, sent with the code
    let emailVerified = false;
    serve(({ path, method, authorization, body }) => {
      if (authorization !== `Basic ${btoa('a@b.com:123456')}`) return makeResponse(401, { status: 401 });
      if (method === 'PATCH' && path === '/users/42') {
        ({ emailVerified } = body as { emailVerified: boolean });
        return makeResponse(200, USER_DTO, { 'X-Access-Token': 'access-1', 'X-Refresh-Token': 'refresh-1' });
      }
      return makeResponse(200, { resources: {} }, {
        Link: '<http://localhost:8080/webapp/api/users/42>; rel="authenticated-user"',
      });
    });

    // 2.Act
    await useSessionStore.getState().verifyEmailAndSignIn('a@b.com', '123456');

    // 3.Assert
    expect(emailVerified).toBe(true);
  });

  it('testVerifyingTheEmailKeepsTheSessionThePatchAnswers', async () => {
    // 1.Arrange
    stubVerification();

    // 2.Act
    await useSessionStore.getState().verifyEmailAndSignIn('a@b.com', '123456');

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.accessToken).toBe('access-1');
    expect(state.currentUser?.forename).toBe('Ana');
    expect(state.status).toBe('authenticated');
  });

  it('testAVerificationPatchWithoutTokensLeavesNoSession', async () => {
    // 1.Arrange
    const authUserUrl = 'http://localhost:8080/webapp/api/users/42';
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(200, { resources: {} }, { Link: `<${authUserUrl}>; rel="authenticated-user"` }),
      )
      .mockResolvedValueOnce(makeResponse(200, USER_DTO));

    // 2.Act
    await expect(useSessionStore.getState().verifyEmailAndSignIn('a@b.com', '123456')).rejects.toThrow();

    // 3.Assert
    expect(useSessionStore.getState().currentUserUri).toBeNull();
  });

  it('testRequestWithExpiredAccessRetriesWithRefreshAndPersistsNewPair', async () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'expired',
      refreshToken: 'refresh-old',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });

    const rotated = { 'X-Access-Token': 'access-2', 'X-Refresh-Token': 'refresh-2' };
    serve(({ authorization }) => {
      if (authorization === 'Bearer refresh-old') return makeResponse(200, USER_DTO, rotated);
      return authorization === 'Bearer access-2'
        ? makeResponse(200, USER_DTO)
        : makeResponse(401, { status: 401, code: 'unauthorized' });
    });

    // 2.Act
    const res = await sessionClient.get('/users/42');

    // 3.Assert
    expect(res.status).toBe(200);
    const state = useSessionStore.getState();
    expect(state.accessToken).toBe('access-2');
    expect(state.refreshToken).toBe('refresh-2');
  });

  it('testRejectedRefreshDropsTheSessionAndRepeatsTheRequestAnonymously', async () => {
    // 1.Arrange — a stored session whose tokens the server no longer accepts
    useSessionStore.setState({
      accessToken: 'dead-access',
      refreshToken: 'dead-refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    serve(({ authorization }) => (authorization === null
      ? makeResponse(200, { items: [] })
      : makeResponse(401, { status: 401, code: 'invalid_token' })));

    // 2.Act
    const res = await sessionClient.get('/cars');

    // 3.Assert — the public listing still loads, as a visitor
    expect(res.status).toBe(200);
    expect(res.data).toEqual({ items: [] });
    const state = useSessionStore.getState();
    expect(state.accessToken).toBeNull();
    expect(state.refreshToken).toBeNull();
    expect(state.status).toBe('anonymous');
    expect(localStorage.getItem('ryden.session')).toBeNull();
  });

  it('testExpiredAccessWithRejectedRefreshSkipsTheTokenOnTheRequest', async () => {
    // 1.Arrange — the access is past its exp and the refresh is no longer accepted
    useSessionStore.setState({
      accessToken: 'expired-access',
      refreshToken: 'dead-refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    serve(({ authorization }) => (authorization === null
      ? makeResponse(200, { items: [] })
      : makeResponse(401, { status: 401, code: authorization === 'Bearer dead-refresh' ? 'invalid_token' : 'token_expired' })));

    // 2.Act
    const res = await sessionClient.get('/cars');

    // 3.Assert
    expect(res.status).toBe(200);
    expect(res.data).toEqual({ items: [] });
    expect(useSessionStore.getState().status).toBe('anonymous');
  });

  it('testA401AfterAnAcceptedRefreshKeepsTheSession', async () => {
    // 1.Arrange — e.g. a wrong code: the refresh is accepted (a pair comes back) but the 401 stays
    useSessionStore.setState({
      accessToken: 'access-1',
      refreshToken: 'refresh-1',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    const wrongCode = { status: 401, code: 'invalid_credentials' };
    fetchMock
      .mockResolvedValueOnce(makeResponse(401, wrongCode))
      // Issued within the same second, the rotated pair is identical to the stored one.
      .mockResolvedValueOnce(
        makeResponse(401, wrongCode, { 'X-Access-Token': 'access-1', 'X-Refresh-Token': 'refresh-1' }),
      );

    // 2.Act
    const request = sessionClient.get('/users/42');

    // 3.Assert
    await expect(request).rejects.toMatchObject({ status: 401 });
    expect(useSessionStore.getState().status).toBe('authenticated');
    expect(useSessionStore.getState().refreshToken).toBe('refresh-1');
  });

  it('testExpiredSessionKeepsTheNewerSessionAnotherTabStored', async () => {
    // 1.Arrange — this tab holds the dead pair; another tab already stored a new one
    useSessionStore.setState({
      accessToken: 'dead-access',
      refreshToken: 'dead-refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    const otherTab = { schemaVersion: 1, accessToken: 'new-access', refreshToken: 'new-refresh', currentUserUri: '/users/42' };
    localStorage.setItem('ryden.session', JSON.stringify(otherTab));
    const invalidToken = { status: 401, code: 'invalid_token' };
    fetchMock
      .mockResolvedValueOnce(makeResponse(401, invalidToken))
      .mockResolvedValueOnce(makeResponse(401, invalidToken))
      .mockResolvedValueOnce(makeResponse(200, { items: [] }));

    // 2.Act
    await sessionClient.get('/cars');

    // 3.Assert
    expect(useSessionStore.getState().status).toBe('anonymous');
    expect(JSON.parse(localStorage.getItem('ryden.session') ?? '{}').refreshToken).toBe('new-refresh');
  });

  it.each([
    ['signs out', null],
    ['signs in with another account', '/users/7'],
  ])('testThisTabLosesItsSessionWhenAnotherOne_%s', (_case, otherUserUri) => {
    // 1.Arrange — what the other tab left stored
    useSessionStore.setState({
      accessToken: 'access',
      refreshToken: 'refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    const stored = otherUserUri
      && JSON.stringify({ schemaVersion: 1, accessToken: 'a', refreshToken: 'r', currentUserUri: otherUserUri });
    if (stored) localStorage.setItem('ryden.session', stored);

    // 2.Act
    window.dispatchEvent(new StorageEvent('storage', { key: 'ryden.session' }));

    // 3.Assert — and what that tab stored stays
    expect(useSessionStore.getState().status).toBe('anonymous');
    expect(useSessionStore.getState().accessToken).toBeNull();
    expect(localStorage.getItem('ryden.session')).toBe(stored);
  });

  it('testARenewedPairOfTheSameAccountInAnotherTabKeepsTheSession', () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'access',
      refreshToken: 'refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    const renewed = { schemaVersion: 1, accessToken: 'a', refreshToken: 'r', currentUserUri: '/users/42' };
    localStorage.setItem('ryden.session', JSON.stringify(renewed));

    // 2.Act
    window.dispatchEvent(new StorageEvent('storage', { key: 'ryden.session' }));

    // 3.Assert
    expect(useSessionStore.getState().status).toBe('authenticated');
  });

  it('testTokensWhoseUserIsNotKnownYetLeaveTheStoredSession', () => {
    // 1.Arrange — another tab is signed in; this one is signing in and has no user URN yet
    localStorage.setItem('ryden.session', 'the other tab');

    // 2.Act
    useSessionStore.getState().applyTokens('access', 'refresh');

    // 3.Assert
    expect(localStorage.getItem('ryden.session')).toBe('the other tab');
  });

  it('testExpiredSessionDropsTheQueriesNoScreenShows', async () => {
    // 1.Arrange — data cached for the session that is about to die, with no observer
    queryClient.setQueryData(['reservations', 'mine'], ['cached-for-the-old-user']);
    useSessionStore.setState({
      accessToken: 'dead-access',
      refreshToken: 'dead-refresh',
      currentUserUri: '/users/42',
      status: 'authenticated',
    });
    const invalidToken = { status: 401, code: 'invalid_token' };
    fetchMock
      .mockResolvedValueOnce(makeResponse(401, invalidToken))
      .mockResolvedValueOnce(makeResponse(401, invalidToken))
      .mockResolvedValueOnce(makeResponse(200, { items: [] }));

    // 2.Act
    await sessionClient.get('/cars');

    // 3.Assert
    expect(queryClient.getQueryData(['reservations', 'mine'])).toBeUndefined();
  });

  it('testLoginAfterAnExpiredSessionRestoresTheWholeSession', async () => {
    // 1.Arrange — the session expired (e.g. during a password change) and a login follows
    const authUserUrl = 'http://localhost:8080/webapp/api/users/42';
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(200, { resources: {} }, {
          'X-Access-Token': 'access-new',
          'X-Refresh-Token': 'refresh-new',
          Link: `<${authUserUrl}>; rel="authenticated-user"`,
        }),
      )
      .mockResolvedValueOnce(makeResponse(200, USER_DTO));

    // 2.Act
    await useSessionStore.getState().login('a@b.com', 'new-secret');

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.status).toBe('authenticated');
    expect(state.currentUser?.forename).toBe('Ana');
    expect(JSON.parse(localStorage.getItem('ryden.session') ?? '{}').refreshToken).toBe('refresh-new');
  });

  it('testLogoutClearsTokensUserAndLocalStorage', () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'a',
      refreshToken: 'r',
      currentUserUri: '/users/42',
      currentUser: USER_DTO as never,
      status: 'authenticated',
    });
    localStorage.setItem('ryden.session', JSON.stringify({ accessToken: 'a' }));

    // 2.Act
    useSessionStore.getState().logout();

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.accessToken).toBeNull();
    expect(state.refreshToken).toBeNull();
    expect(state.currentUserUri).toBeNull();
    expect(state.currentUser).toBeNull();
    expect(state.status).toBe('anonymous');
    expect(localStorage.getItem('ryden.session')).toBeNull();
  });

  it('testLoadFromStorageRehydratesTokensAndUrn', () => {
    // 1.Arrange
    localStorage.setItem(
      'ryden.session',
      JSON.stringify({ schemaVersion: 1, accessToken: 'a', refreshToken: 'r', currentUserUri: '/users/7' }),
    );

    // 2.Act
    useSessionStore.getState().loadFromStorage();

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.accessToken).toBe('a');
    expect(state.refreshToken).toBe('r');
    expect(state.currentUserUri).toContain('/users/7');
    expect(state.status).toBe('authenticated');
  });

  function storeSession(): void {
    localStorage.setItem('ryden.session', JSON.stringify({
      schemaVersion: 1,
      accessToken: 'stored-access',
      refreshToken: 'stored-refresh',
      currentUserUri: 'http://localhost:8080/webapp/api/users/42',
    }));
  }

  /** The stored user is read once, when the module loads: a fresh copy stands for a page load. */
  async function openThePage() {
    vi.resetModules();
    return (await import('./sessionStore')).useSessionStore;
  }

  it('testAStoredSessionOfAForbiddenUserIsDropped', async () => {
    // 1.Arrange
    storeSession();
    fetchMock.mockResolvedValue(makeResponse(403, { status: 403, code: 'error.forbidden' }));

    // 2.Act
    const store = await openThePage();

    // 3.Assert
    await vi.waitFor(() => expect(store.getState().accessToken).toBeNull());
    expect(localStorage.getItem('ryden.session')).toBeNull();
  });

  it('testAStoredSessionSurvivesAServerErrorAndLoadsTheUserLater', async () => {
    // 1.Arrange
    storeSession();
    fetchMock
      .mockResolvedValueOnce(makeResponse(503, { status: 503 }))
      .mockResolvedValue(makeResponse(200, USER_DTO));

    // 2.Act
    const store = await openThePage();

    // 3.Assert
    await vi.waitFor(() => expect(store.getState().currentUser?.forename).toBe('Ana'));
    expect(store.getState().accessToken).toBe('stored-access');
  });

  it('testParseLinkHeaderReadsNextAndLastRels', () => {
    // 1.Arrange / 2.Act
    const rels = parseLinkHeader('</cars?page=2>; rel="next", </cars?page=8>; rel="last"');
    // 3.Assert
    expect(rels.next).toBe('/cars?page=2');
    expect(rels.last).toBe('/cars?page=8');
  });

  it('testLoginHydratesLocaleFromUserLatestLocale', async () => {
    // 1.Arrange
    const authUserUrl = 'http://localhost:8080/webapp/api/users/42';
    await i18n.changeLanguage('es');
    fetchMock
      .mockResolvedValueOnce(
        makeResponse(
          200,
          { resources: {} },
          {
            'X-Access-Token': 'access-1',
            'X-Refresh-Token': 'refresh-1',
            Link: `<${authUserUrl}>; rel="authenticated-user"`,
          },
        ),
      )
      .mockResolvedValueOnce(makeResponse(200, { ...USER_DTO, latestLocale: 'en' }));

    // 2.Act
    await useSessionStore.getState().login('a@b.com', 'secret');

    // 3.Assert
    expect(i18n.language).toMatch(/^en/);
  });

  it('testPersistLocaleToServerIsNoOpWhenAnonymous', async () => {
    // 1.Arrange — anonymous store; a server that would keep whatever locale it is sent
    let storedLocale = 'es';
    serve(({ body }) => {
      storedLocale = (body as { latestLocale: string }).latestLocale;
      return makeResponse(200, USER_DTO);
    });

    // 2.Act
    await persistLocaleToServer('en');

    // 3.Assert
    expect(storedLocale).toBe('es');
    expect(useSessionStore.getState().status).toBe('anonymous');
    expect(useSessionStore.getState().accessToken).toBeNull();
  });

  it('testPersistLocaleToServerPatchesLatestLocaleWhenAuthenticated', async () => {
    // 1.Arrange
    useSessionStore.setState({
      accessToken: 'a',
      refreshToken: 'r',
      currentUserUri: '/webapp/api/users/42',
      currentUser: USER_DTO as never,
      status: 'authenticated',
    });
    await i18n.changeLanguage('en');
    serve(({ path, method, body }) => (path === '/users/42' && method === 'PATCH'
      ? makeResponse(200, { ...USER_DTO, ...(body as object) })
      : makeResponse(404, { status: 404 })));

    // 2.Act
    await persistLocaleToServer('en');

    // 3.Assert — the user the server answered, with the locale it was sent
    expect(useSessionStore.getState().currentUser?.latestLocale).toBe('en');
  });
  it('testLoadFromStorageRejectsTokensWithoutUserUri', () => {
    // 1.Arrange
    localStorage.setItem(
      'ryden.session',
      JSON.stringify({ schemaVersion: 1, accessToken: 'a', refreshToken: 'r', currentUserUri: null }),
    );

    // 2.Act
    useSessionStore.getState().loadFromStorage();

    // 3.Assert
    const state = useSessionStore.getState();
    expect(state.accessToken).toBeNull();
    expect(state.status).toBe('anonymous');
    expect(localStorage.getItem('ryden.session')).toBeNull();
  });

});
