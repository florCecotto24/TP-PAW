import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../../api/types';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import type { CarSummaryDto } from '../types';
import BrowseCarCard from './BrowseCarCard';

vi.mock('../favoritesApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../favoritesApi')>()),
  listAllFavorites: async () => [],
  addFavorite: async () => {
    throw new Error('network down');
  },
}));

const CAR = {
  brandName: 'Fiat',
  modelName: 'Cronos',
  dayPrice: 50000,
  links: { self: '/cars/3', owner: '/users/99' },
} as unknown as CarSummaryDto;

describe('BrowseCarCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({
      status: 'authenticated',
      currentUserUri: '/users/20',
      currentUser: { role: 'user', links: { self: '/users/20', favorites: '/users/20/favorites' } } as unknown as UserDto,
    });
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ status: 'anonymous', currentUserUri: null, currentUser: null });
  });

  it('testFavoriteErrorIsShown', async () => {
    // 1.Arrange
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
          <BrowseCarCard car={CAR} />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    const heart = screen.getByRole('button', { name: 'Agregar a favoritos' });
    await vi.waitFor(() => expect(heart).toBeEnabled());

    // 2.Act
    fireEvent.click(heart);

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent('No pudimos actualizar tus favoritos.');
  });
});
