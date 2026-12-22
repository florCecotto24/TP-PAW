// The signed-in user, read from the session store. The API exposes no id of its own: it comes from the URN
// `currentUserUri` (the `Link` rel="authenticated-user", e.g. /users/42).
import { useSessionStore } from '../../session/sessionStore';
import { idFromUri } from './api';

export interface CurrentUser {
  /** Only for SPA routes; identity checks compare `uri` with `sameResource`. */
  id: string | null;
  uri: string | null;
  role: 'user' | 'admin' | null;
  isAuthenticated: boolean;
}

export function useCurrentUser(): CurrentUser {
  const userUri = useSessionStore((s) => s.currentUserUri);
  const user = useSessionStore((s) => s.currentUser);
  return {
    id: idFromUri(userUri),
    uri: userUri ?? null,
    role: user?.role ?? null,
    isAuthenticated: Boolean(userUri),
  };
}
