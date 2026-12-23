import { create } from 'zustand';
import { ApiError, encodeBase64, HypermediaClient, type TokenAccessors } from '../api/client';
import { canonicalApiUserPath } from '../api/uri';
import { MediaTypes } from '../api/mediaTypes';
import { clearPageLinksCache } from '../api/pageLinksCache';
import type { UserDto } from '../api/types';
import i18n, { isSupported, type Locale } from '../i18n';
import { queryClient } from '../queryClient';

// =============================================================================
// Session store (Zustand) — source of truth for auth
// -----------------------------------------------------------------------------
// Holds the access/refresh pair, the signed-in user's URN (discovered through
// Link rel="authenticated-user", NOT through /me) and the UserDto.
//
// PERSISTENCE: tokens + URN in localStorage so they survive a page reload.
//   Authentication is stateless via the Authorization header (no session
//   cookies), relying on CSP and output escaping for XSS mitigation.
// =============================================================================

const STORAGE_KEY = 'ryden.session';
const SESSION_SCHEMA_VERSION = 1;

export type SessionStatus = 'anonymous' | 'authenticating' | 'authenticated';

interface PersistedSession {
  schemaVersion?: number;
  accessToken: string | null;
  refreshToken: string | null;
  currentUserUri: string | null;
}

export interface SessionState extends PersistedSession {
  currentUser: UserDto | null;
  status: SessionStatus;

  login: (email: string, password: string) => Promise<void>;
  /**
   * Signs in again with the password the signed-in user has just set. The session stays 'authenticated'
   * meanwhile, so the guarded screen is not left; if it cannot be renewed, it ends.
   */
  renewSession: (email: string, newPassword: string) => Promise<void>;
  /** Verifies a pending account with its mailed code and signs in: the code, used once, gives the session. */
  verifyEmailAndSignIn: (email: string, code: string) => Promise<void>;
  logout: () => void;
  /** Persists a freshly issued token pair (from Basic or refresh). */
  applyTokens: (access: string, refresh: string) => void;
  /** Rehydrates tokens/URN from localStorage when the app boots. */
  loadFromStorage: () => void;
}

function writeStorage(s: PersistedSession): void {
  try {
    if (s.accessToken && s.refreshToken && s.currentUserUri) {
      localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ ...s, schemaVersion: SESSION_SCHEMA_VERSION }),
      );
    } else {
      localStorage.removeItem(STORAGE_KEY);
    }
  } catch {
    /* localStorage unavailable (SSR/tests without jsdom): no-op */
  }
}

function readStorage(): PersistedSession | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as PersistedSession;
    if (parsed.schemaVersion !== SESSION_SCHEMA_VERSION) {
      localStorage.removeItem(STORAGE_KEY);
      return null;
    }
    if (!parsed.accessToken || !parsed.refreshToken || !parsed.currentUserUri) {
      localStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

/**
 * Applies the signed-in user's language preference (`latestLocale`, stored server-side) to the SPA,
 * so it follows the user across devices. No-op when it is null/absent, unsupported, or already the
 * current language (avoids a redundant changeLanguage).
 *
 * Called ONLY on an explicit login (not on boot rehydration): a page reload then neither flickers
 * nor overrides the local choice stored in localStorage; the server wins at sign-in.
 */
function hydrateLocaleFromUser(user: UserDto | null): void {
  const locale = user?.latestLocale;
  if (locale && isSupported(locale) && i18n.language !== locale) {
    void i18n.changeLanguage(locale);
  }
}

/** Drops what the previous session read: the query results and the page links of its lists. */
function clearCachedData(): void {
  queryClient.clear();
  clearPageLinksCache();
}

/** Invalidates in-flight {@link fetchCurrentUser} calls (login/logout must win over boot rehydration). */
let userFetchSeq = 0;

const SIGNED_OUT = {
  accessToken: null,
  refreshToken: null,
  currentUserUri: null,
  currentUser: null,
  status: 'anonymous',
  error: null,
} as const;

/**
 * The server rejected the refresh token: drop the credentials and go on as a visitor. Unlike
 * {@link SessionState.logout} it only removes the queries no screen is showing: clearing the mounted
 * ones would cancel the requests being repeated without the token right now. {@link SessionState.login}
 * clears the rest before the next session starts.
 */
function expireSession(rejectedRefresh: string): void {
  userFetchSeq++;
  queryClient.removeQueries({ type: 'inactive' });
  useSessionStore.setState(SIGNED_OUT);
  // Another tab may already have stored a newer session (e.g. after a password change there).
  if (readStorage()?.refreshToken === rejectedRefresh) {
    writeStorage({ accessToken: null, refreshToken: null, currentUserUri: null });
  }
}

/**
 * Another tab signed out, or signed in with another account: this one drops the pair it holds in memory,
 * or it would go on acting as whoever left. The storage stays as that tab wrote it.
 */
function dropSessionEndedInAnotherTab(event: StorageEvent): void {
  if (event.key !== STORAGE_KEY && event.key !== null) return;
  const { accessToken, currentUserUri, status } = useSessionStore.getState();
  if (!accessToken || status === 'authenticating') return;
  const storedUri = readStorage()?.currentUserUri;
  if (storedUri && canonicalApiUserPath(storedUri) === currentUserUri) return;
  userFetchSeq++;
  clearCachedData();
  useSessionStore.setState(SIGNED_OUT);
}

function fetchCurrentUser(
  uri: string,
  get: () => SessionState,
  set: (partial: Partial<SessionState>) => void,
): void {
  const seq = ++userFetchSeq;
  const loadUser = (attempt: number): void => {
    if (seq !== userFetchSeq) return;
    sessionClient
      .follow<UserDto>(uri, { accept: MediaTypes.userPrivate })
      .then((res) => {
        if (seq !== userFetchSeq) return;
        set({ currentUser: res.data });
      })
      .catch((err) => {
        if (seq !== userFetchSeq) return;
        if (err instanceof ApiError && (err.status === 401 || err.status === 403)) {
          get().logout();
        } else if (attempt < 3) {
          setTimeout(() => loadUser(attempt + 1), 250 * (attempt + 1));
        }
      });
  };
  loadUser(0);
}

/** Reads the signed-in user again, in the background: on boot, and after an action that changes their account. */
export function refreshCurrentUser(): void {
  const state = useSessionStore.getState();
  if (state.accessToken && state.refreshToken && state.currentUserUri) {
    fetchCurrentUser(state.currentUserUri, useSessionStore.getState, useSessionStore.setState);
  }
}

export const useSessionStore = create<SessionState>((set, get) => {
  // SYNCHRONOUS hydration when the store is created: with persisted tokens we start
  // as 'authenticated' right away, so RequireAuth does not bounce a protected deep link
  // to /login before loadFromStorage (which rehydrates the UserDto) runs in
  // App's useEffect (hydration race).
  const persisted = readStorage();
  const hasSession = !!persisted?.accessToken && !!persisted?.refreshToken && !!persisted?.currentUserUri;
  const persistedUserUri = hasSession
    ? canonicalApiUserPath(persisted!.currentUserUri!)
    : null;

  async function signIn(email: string, password: string): Promise<UserDto> {
    // 1) Basic -> tokens in headers + Link rel="authenticated-user".
    //    The callbacks (onTokens/onAuthenticatedUser) update the store.
    await sessionClient.loginBasic(email, password);

    const userUri = get().currentUserUri;
    if (!get().accessToken || !userUri) {
      throw new Error('login.missingCredentials');
    }

    // 2) Follow the user's URN to fetch their PRIVATE UserDto (it is the user's own account: it needs
    //    email/cbu/role; the navbar and guards read currentUser.role). The server allows it as self.
    const res = await sessionClient.follow<UserDto>(userUri, {
      accept: MediaTypes.userPrivate,
    });
    set({ currentUser: res.data, status: 'authenticated' });
    return res.data;
  }

  return {
  accessToken: hasSession ? persisted!.accessToken : null,
  refreshToken: hasSession ? persisted!.refreshToken : null,
  currentUserUri: persistedUserUri,
  currentUser: null,
  status: hasSession ? 'authenticated' : 'anonymous',

  applyTokens: (access, refresh) => {
    set({ accessToken: access, refreshToken: refresh });
    // A sign-in learns its user right after: until then the storage keeps what another tab stored.
    const userUri = get().currentUserUri;
    if (userUri) {
      writeStorage({ accessToken: access, refreshToken: refresh, currentUserUri: userUri });
    }
  },

  login: async (email, password) => {
    userFetchSeq++;
    if (!get().currentUserUri) {
      // No live session to re-authenticate: drop what a previous (expired) session left cached.
      clearCachedData();
    }
    set({ status: 'authenticating' });
    try {
      hydrateLocaleFromUser(await signIn(email, password));
    } catch (err) {
      get().logout();
      throw err;
    }
  },

  renewSession: async (email, newPassword) => {
    userFetchSeq++;
    try {
      await signIn(email, newPassword);
    } catch {
      get().logout();
    }
  },

  verifyEmailAndSignIn: async (email, code) => {
    userFetchSeq++;
    if (!get().currentUserUri) {
      clearCachedData();
    }
    set({ status: 'authenticating' });
    try {
      // 1) Basic email:code only names the account (Link rel="authenticated-user"): no tokens, nothing changes.
      await sessionClient.loginBasic(email, code);
      const userUri = get().currentUserUri;
      if (!userUri) {
        throw new Error('login.missingCredentials');
      }

      // 2) The same Basic on PATCH {"emailVerified": true} uses the code up, verifies the account and
      //    answers the token pair (absorbed by onTokens) with the user's PRIVATE representation.
      const res = await sessionClient.patch<UserDto>(userUri, { emailVerified: true }, {
        accept: MediaTypes.userPrivate,
        contentType: MediaTypes.userPrivate,
        anonymous: true,
        authorization: `Basic ${encodeBase64(`${email}:${code}`)}`,
      });
      if (!get().accessToken) {
        throw new Error('login.missingCredentials');
      }
      set({ currentUser: res.data, status: 'authenticated' });
      hydrateLocaleFromUser(res.data);
    } catch (err) {
      get().logout();
      throw err;
    }
  },

  logout: () => {
    userFetchSeq++;
    clearCachedData();
    set(SIGNED_OUT);
    writeStorage({ accessToken: null, refreshToken: null, currentUserUri: null });
  },

  loadFromStorage: () => {
    const persisted = readStorage();
    if (!persisted?.accessToken || !persisted.refreshToken || !persisted.currentUserUri) {
      return;
    }
    const persistedUserUri = canonicalApiUserPath(persisted.currentUserUri);
    set({
      accessToken: persisted.accessToken,
      refreshToken: persisted.refreshToken,
      currentUserUri: persistedUserUri,
      status: 'authenticated',
    });
    // User DTO rehydration runs once from {@link refreshCurrentUser} after
    // {@link sessionClient} exists; avoid a second parallel fetch here (it could race login).
  },
  };
});

// The client reads and writes tokens through the store. It is the only instance
// the rest of the app uses to talk to the API.
const tokenAccessors: TokenAccessors = {
  getAccessToken: () => useSessionStore.getState().accessToken,
  getRefreshToken: () => useSessionStore.getState().refreshToken,
  onTokens: (access, refresh) => useSessionStore.getState().applyTokens(access, refresh),
  onSessionExpired: expireSession,
  onAuthenticatedUser: (userUri) => {
    const canonicalUserUri = canonicalApiUserPath(userUri);
    useSessionStore.setState({ currentUserUri: canonicalUserUri });
    const s = useSessionStore.getState();
    writeStorage({
      accessToken: s.accessToken,
      refreshToken: s.refreshToken,
      currentUserUri: canonicalUserUri,
    });
  },
};

export const sessionClient = new HypermediaClient(tokenAccessors);

/**
 * Stores the chosen language on the server (`latestLocale` attribute) when there is a session, so the
 * preference follows the user across devices and `hydrateLocaleFromUser` does not override it with a
 * stale value on the next login. Best-effort: the language is already in localStorage (through the
 * i18n listener), so a failed PATCH must NOT break the language change. No-op when anonymous.
 */
export async function persistLocaleToServer(locale: Locale): Promise<void> {
  const { currentUserUri, accessToken, refreshToken } = useSessionStore.getState();
  if (!currentUserUri || (!accessToken && !refreshToken)) {
    return;
  }
  try {
    const res = await sessionClient.patch<UserDto>(
      currentUserUri,
      { latestLocale: locale },
      { accept: MediaTypes.userPrivate, contentType: MediaTypes.userPrivate },
    );
    if (res.data && i18n.language === locale) {
      useSessionStore.setState({ currentUser: res.data });
    }
  } catch {
    /* best-effort: the choice is already in localStorage; do not break the UI. */
  }
}

if (typeof window !== 'undefined') {
  queueMicrotask(refreshCurrentUser);
  window.addEventListener('storage', dropSessionEndedInAnotherTab);
}
