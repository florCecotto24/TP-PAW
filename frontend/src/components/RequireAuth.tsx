import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { LoadingBlock } from './ryden';
import ForbiddenPage from '../pages/ForbiddenPage';
import { useSessionStore } from '../session/sessionStore';
import { paths } from '../routes/paths';

/**
 * Route guard: redirects anonymous users to login while preserving the requested URL,
 * and shows the 403 page when a signed-in non-admin visits an admin route.
 */
export default function RequireAuth({ children, admin = false }: { children: ReactNode; admin?: boolean }) {
  const status = useSessionStore((s) => s.status);
  const currentUser = useSessionStore((s) => s.currentUser);
  const location = useLocation();

  if (status !== 'authenticated') {
    return <Navigate to={paths.login} state={{ from: location.pathname + location.search }} replace />;
  }

  if (admin) {
    // Wait for the user representation to rehydrate after a reload before denying access.
    if (!currentUser) {
      return <LoadingBlock variant="page" className="container py-5" />;
    }
    if (currentUser.role !== 'admin') {
      return <ForbiddenPage />;
    }
  }

  return <>{children}</>;
}
