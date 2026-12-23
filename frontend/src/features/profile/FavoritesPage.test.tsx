import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import FavoritesPage from './FavoritesPage';
import { fetchFavoritesPage, fetchUser } from './api';
import type { UserDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  fetchUser: vi.fn(),
  fetchFavoritesPage: vi.fn(),
}));

function Harness() {
  return (
    <>
      <output aria-label="url">{useLocation().search}</output>
      <FavoritesPage />
    </>
  );
}

function renderAt(entry: string) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/my-favorites" element={<Harness />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('FavoritesPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({ currentUserUri: '/users/5' });
    vi.mocked(fetchUser).mockResolvedValue({ links: { self: '/users/5' } } as UserDto);
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testAPagePastTheEndGoesToTheLastOne', async () => {
    // 1.Arrange — past the end the API answers 204, without a total
    vi.mocked(fetchFavoritesPage).mockResolvedValue({ data: [], page: { last: '/cars?page=2&pageSize=8' }, status: 204 });

    // 2.Act
    renderAt('/my-favorites?page=9');

    // 3.Assert
    await waitFor(() => expect(screen.getByLabelText('url')).toHaveTextContent('?page=1'), { timeout: 3000 });
  });

  it('testAPagePastTheEndWithoutFavoritesSaysThereAreNone', async () => {
    // 1.Arrange
    vi.mocked(fetchFavoritesPage).mockResolvedValue({ data: [], page: {}, status: 204 });

    // 2.Act
    renderAt('/my-favorites?page=9');

    // 3.Assert
    expect(await screen.findByText(i18n.t('profile.favorites.emptyTitle'))).toBeInTheDocument();
    expect(screen.getByLabelText('url')).toBeEmptyDOMElement();
  });
});
