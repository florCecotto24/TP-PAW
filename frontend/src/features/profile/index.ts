import { createElement, lazy } from 'react';
import type { RouteObject } from 'react-router-dom';
import { profileI18n } from './i18n';

// None of these is the index route, so all of them are lazy. The pages are not exported here: a static export would put them
// in the main bundle.
const MyProfilePage = lazy(() => import('./MyProfilePage'));
const PublicProfilePage = lazy(() => import('./PublicProfilePage'));
const FavoritesPage = lazy(() => import('./FavoritesPage'));

export const profileRoutes: RouteObject[] = [
  { path: 'profile', element: createElement(MyProfilePage) },
  { path: 'users/:id/profile', element: createElement(PublicProfilePage) },
  { path: 'my-favorites', element: createElement(FavoritesPage) },
];

export { profileI18n };
export * from './types';
