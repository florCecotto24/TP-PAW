import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import MyReservationsPage from './MyReservationsPage';

vi.mock('../hooks/useOwnerReservationsPage', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../hooks/useOwnerReservationsPage')>()),
  useOwnerReservationsPage: () => ({
    isLoading: false,
    isFetching: false,
    isError: false,
    data: { items: [], total: 0 },
  }),
}));

vi.mock('../../browse/hooks', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../browse/hooks')>()),
  useCar: () => ({
    data: { brandName: 'Fiat', modelName: 'Cronos', links: { self: '/cars/9' } },
  }),
}));

function renderCarReservations() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter
        initialEntries={['/my-cars/reservations/9']}
        future={{ v7_startTransition: true, v7_relativeSplatPath: true }}
      >
        <Routes>
          <Route path="/my-cars/reservations/:carId" element={<MyReservationsPage scope="owner" />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('MyReservationsPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({ currentUserUri: '/users/5' });
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testEmptyReservationsShowsEmptyState', () => {
    // 1.Arrange / 2.Act
    const { container } = renderCarReservations();

    // 3.Assert
    expect(screen.getByRole('heading', { name: i18n.t('res.list.ownerCarEmpty.title') })).toBeInTheDocument();
    expect(screen.getByText(i18n.t('res.list.ownerCarEmpty.description'))).toBeInTheDocument();
    expect(container.querySelector('.search-empty-state__icon .bi-car-front')).not.toBeNull();
    expect(container.querySelector('img')).toBeNull();
  });
});
