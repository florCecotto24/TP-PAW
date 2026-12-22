import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { ApiResponse } from '../../../api/client';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import { formatPrice } from '../format';
import NewReservationPage from './NewReservationPage';

const CAR_URI = '/cars/9';

function ok<T>(data: T): ApiResponse<T> {
  return { data, status: 200, page: {}, location: null, headers: new Headers() } as ApiResponse<T>;
}

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCarSummary: async () =>
    ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: CAR_URI, owner: '/users/7', 'bookable-segments': '/cars/9/bookable-segments' } }),
  getUser: async () => ok({ forename: 'Rita', surname: 'Rider', email: 'rita@example.com', links: { self: '/users/5' } }),
}));

vi.mock('../../browse/hooks', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../browse/hooks')>()),
  useCarBookableSegments: () => ({
    isLoading: false,
    isError: false,
    data: [
      { from: '2027-01-08', to: '2027-01-10', dayPrice: 95000, checkInTime: '10:00', checkOutTime: '18:00', location: 'Palermo', links: { availability: '/availabilities/1' } },
      { from: '2027-01-11', to: '2027-01-15', dayPrice: 99000, checkInTime: '10:00', checkOutTime: '18:00', location: 'Palermo', links: { availability: '/availabilities/2' } },
    ],
  }),
}));

function renderAt(search: string) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[`/cars/9/reservation/new${search}`]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/cars/:carId/reservation/new" element={<NewReservationPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('NewReservationPage', () => {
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

  it('testTotalIgnoresTotalFromUrl', async () => {
    // 1.Arrange — an old or forged link that still carries a total
    const search = '?self=/cars/9&fromDateTime=2027-01-08T10:00&untilDateTime=2027-01-11T18:00&reservationTotal=1';

    // 2.Act
    renderAt(search);

    // 3.Assert — the per-day sum, not the URL's 1
    expect(await screen.findByText(formatPrice(384000))).toBeInTheDocument();
    expect(screen.queryByText(formatPrice(1))).not.toBeInTheDocument();
  });

  it('testWithoutDatesTheMessageSaysTheDetailsAreMissing', async () => {
    // 2.Act
    renderAt('?self=/cars/9');

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.new.missingParams'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('browse.detail.noAvailability'))).not.toBeInTheDocument();
  });

  it('testDatesWithoutAvailabilitySayThereAreNoPeriods', async () => {
    // 2.Act
    renderAt('?self=/cars/9&fromDateTime=2027-02-01T10:00&untilDateTime=2027-02-03T18:00');

    // 3.Assert
    expect(await screen.findByText(i18n.t('browse.detail.noAvailability'))).toBeInTheDocument();
  });
});
