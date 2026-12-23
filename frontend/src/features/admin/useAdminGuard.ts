import { useSessionStore } from '../../session/sessionStore';

/**
 * Whether the user may see the admin area. `loading` while the user of the stored tokens has not arrived, so the page does
 * not say "not authorized" too soon.
 */
export interface AdminGuard {
  isAdmin: boolean;
  loading: boolean;
}

export function useAdminGuard(): AdminGuard {
  const currentUser = useSessionStore((s) => s.currentUser);
  const status = useSessionStore((s) => s.status);

  // There are tokens but the user has not arrived.
  const loading = status === 'authenticating' || (status === 'authenticated' && currentUser == null);

  return {
    isAdmin: currentUser?.role === 'admin',
    loading,
  };
}
