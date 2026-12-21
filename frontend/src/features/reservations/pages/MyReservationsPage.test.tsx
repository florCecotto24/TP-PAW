import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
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

vi.mock('../hooks/useRiderReservationsPage', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../hooks/useRiderReservationsPage')>()),
  useRiderReservationsPage: () => ({
    isLoading: false,
    isFetching: false,
    isError: false,
    data: { items: [{ links: { self: '/reservations/1' } }], total: 1 },
  }),
}));

vi.mock('../components/ReservationListCard', () => ({ default: () => <div>reservation</div> }));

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

/** Shows the current URL and offers the browser's Back. */
function RiderHarness() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <MyReservationsPage />
    </>
  );
}

function renderRiderReservations(entry: string) {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/my-reservations" element={<RiderHarness />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function currentUrl(): string {
  return screen.getByLabelText('url').textContent ?? '';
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
    renderCarReservations();

    // 3.Assert
    expect(screen.getByRole('heading', { name: i18n.t('res.list.ownerCarEmpty.title') })).toBeInTheDocument();
    expect(screen.getByText(i18n.t('res.list.ownerCarEmpty.description'))).toBeInTheDocument();
  });

  it('testTickingAStatusAppliesItAndBackUndoesIt', () => {
    // 1.Arrange
    renderRiderReservations('/my-reservations?sort=price,asc');
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('enum.reservation.status.pending') }));
    const applied = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — applied without "Buscar", as its own history entry
    expect([applied, currentUrl()]).toEqual(['?riderStatus=pending&sort=price%2Casc&riderPage=0', '?sort=price,asc']);
  });
});
