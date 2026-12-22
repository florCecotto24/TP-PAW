import { lazy } from 'react';
import type { RouteObject } from 'react-router-dom';
import AdminLayout from './components/AdminLayout';

// The admin pages load on demand, since only an admin sees them. AdminLayout is not lazy: it holds the guard, the nav and
// the Suspense that covers them.
const AdminPanelPage = lazy(() => import('./pages/AdminPanelPage'));
const AdminUsersPage = lazy(() => import('./pages/AdminUsersPage'));
const AdminCreateUserPage = lazy(() => import('./pages/AdminCreateUserPage'));
const AdminCatalogPage = lazy(() => import('./pages/AdminCatalogPage'));
const AdminCarsPage = lazy(() => import('./pages/AdminCarsPage'));
const AdminReservationsPage = lazy(() => import('./pages/AdminReservationsPage'));
const AdminReservationChatPage = lazy(() => import('./pages/AdminReservationChatPage'));

// Both need an `element`: AppRouter wraps the element of each top-level route in the role check.
export const adminRoutes: RouteObject[] = [
  {
    // The panel's cards are its navigation: the section bar would repeat them.
    path: 'admin',
    element: <AdminLayout showNav={false} />,
    children: [
      { index: true, element: <AdminPanelPage /> },
      { path: 'panel', element: <AdminPanelPage /> },
    ],
  },
  {
    path: 'admin',
    element: <AdminLayout />,
    children: [
      { path: 'users', element: <AdminUsersPage /> },
      { path: 'users/create', element: <AdminCreateUserPage /> },
      { path: 'catalog', element: <AdminCatalogPage /> },
      { path: 'cars', element: <AdminCarsPage /> },
      { path: 'reservations', element: <AdminReservationsPage /> },
      { path: 'reservations/:id/chat', element: <AdminReservationChatPage /> },
    ],
  },
];
