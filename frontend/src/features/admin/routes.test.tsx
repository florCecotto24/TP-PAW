import { cleanup, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { adminRoutes } from './routes';

vi.mock('./pages/AdminUsersPage', () => ({ default: () => <h1>Usuarios</h1> }));

function renderAt(entry: string) {
  render(<RouterProvider router={createMemoryRouter(adminRoutes, { initialEntries: [entry] })} />);
}

describe('adminRoutes', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(cleanup);

  it.each(['/admin', '/admin/panel'])('testPanelLinksToEachSectionOnce %s', async (entry) => {
    // 1.Arrange

    // 2.Act
    renderAt(entry);

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Administración' })).toBeInTheDocument();
    expect(screen.getAllByRole('link').map((link) => link.getAttribute('href'))).toEqual([
      '/admin/users/create',
      '/admin/users',
      '/admin/catalog',
      '/admin/cars',
      '/admin/reservations',
    ]);
  });

  it('testSectionShowsTheBarWithItselfAsCurrent', async () => {
    // 1.Arrange

    // 2.Act
    renderAt('/admin/users');

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Usuarios' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Usuarios' })).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('link', { name: 'Reservas' })).toBeInTheDocument();
  });

  it('testEveryTopLevelRouteHasAnElementForTheRoleCheck', () => {
    // 1.Arrange

    // 2.Act
    const withoutElement = adminRoutes.filter((route) => route.element == null);

    // 3.Assert
    expect(withoutElement).toEqual([]);
  });
});
