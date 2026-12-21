import { cleanup, render, screen } from '@testing-library/react';
import { Outlet, RouterProvider, createMemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../i18n';
import { useDocumentTitle } from '../i18n/useDocumentTitle';
import RouteErrorPage from './RouteErrorPage';

function Shell() {
  useDocumentTitle();
  return (
    <>
      <nav>navbar</nav>
      <Outlet />
    </>
  );
}

function Broken(): JSX.Element {
  throw new Error('boom');
}

function renderBrokenRoute() {
  const router = createMemoryRouter(
    [{ path: '/', element: <Shell />, children: [{ errorElement: <RouteErrorPage />, children: [{ path: 'search', element: <Broken /> }] }] }],
    { initialEntries: ['/search'] },
  );
  render(<RouterProvider router={router} />);
}

describe('RouteErrorPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it('testShowsTranslatedErrorWithHomeLink', () => {
    // 1.Arrange
    vi.spyOn(console, 'error').mockImplementation(() => undefined);

    // 2.Act
    renderBrokenRoute();

    // 3.Assert — inside the layout, translated, with a way home and no stack trace
    expect(screen.getByText('navbar')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Algo salió mal' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/');
    expect(screen.queryByText(/boom/)).not.toBeInTheDocument();
  });

  it('testSetsTheErrorTitle', () => {
    // 1.Arrange
    vi.spyOn(console, 'error').mockImplementation(() => undefined);

    // 2.Act
    renderBrokenRoute();

    // 3.Assert — the page's title wins over the route's
    expect(document.title).toBe('Algo salió mal · Ryden');
  });
});
