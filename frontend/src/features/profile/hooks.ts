import { useSessionStore } from '../../session/sessionStore';

/** URN of the signed-in user, from the `authenticated-user` link of the login. `null` without a session. */
export function useMyUserUri(): string | null {
  const userUri = useSessionStore((s) => s.currentUserUri);
  const self = useSessionStore((s) => s.currentUser?.links?.self);
  return userUri ?? self ?? null;
}
