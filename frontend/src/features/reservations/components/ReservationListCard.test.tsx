import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { ApiResponse } from '../../../api/client';
import i18n from '../../../i18n';
import { getCar, type CarDetailView } from '../api';
import type { ReservationSummaryDto } from '../types';
import ReservationListCard from './ReservationListCard';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCar: vi.fn(),
}));

const CARS: Record<string, Partial<CarDetailView>> = {
  '/api/cars/1': { brandName: 'Fiat', modelName: 'Cronos' },
  '/api/cars/2': {},
};

function renderCard(car: string, changes: Partial<ReservationSummaryDto> = {}, role?: 'owner') {
  const reservation: ReservationSummaryDto = {
    startDate: '2030-08-12T10:00:00Z',
    endDate: '2030-08-14T10:00:00Z',
    status: 'accepted',
    totalPrice: 100,
    paymentRefundRequired: false,
    hasRefundReceipt: false,
    links: { self: '/api/reservations/7', car },
    ...changes,
  };
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <ReservationListCard reservation={reservation} role={role} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('ReservationListCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(getCar).mockImplementation(async (uri) => {
      const car = CARS[uri];
      if (!car) throw new Error(`no car at ${uri}`);
      return { data: car } as ApiResponse<CarDetailView>;
    });
  });

  afterEach(() => {
    cleanup();
  });

  it('testTheNameOfTheCarComesFromItsLink', async () => {
    // 1.Arrange — the cars of beforeEach

    // 2.Act
    renderCard('/api/cars/1');

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Fiat Cronos' })).toBeInTheDocument();
  });

  it('testACarThatLostItsModelSaysSo', async () => {
    // 1.Arrange — /cars/2 has neither brand nor model

    // 2.Act
    renderCard('/api/cars/2');

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Auto sin marca ni modelo' })).toBeInTheDocument();
  });

  it('testACarThatCannotBeReadShowsADash', async () => {
    // 1.Arrange — /cars/3 does not answer

    // 2.Act
    renderCard('/api/cars/3');

    // 3.Assert
    expect(await screen.findByRole('heading', { name: '—' })).toBeInTheDocument();
  });

  it('testTheReservationOpensBeforeTheNameOfItsCarLoads', () => {
    // 1.Arrange — the car is still on its way

    // 2.Act
    renderCard('/api/cars/1');

    // 3.Assert
    expect(screen.getByRole('link')).toHaveAttribute('href', expect.stringMatching(/^\/my-reservations\/7\b/));
  });

  it('testTheOwnerSeesThatTheRefundReceiptIsPending', () => {
    // 1.Arrange
    const owed = { status: 'cancelled_by_owner', paymentRefundRequired: true } as const;

    // 2.Act
    renderCard('/api/cars/1', owed, 'owner');

    // 3.Assert
    expect(screen.getByText('Comprobante de reintegro pendiente')).toBeInTheDocument();
  });

  it('testAnUploadedRefundReceiptIsNotPending', () => {
    // 1.Arrange
    const refunded = { status: 'cancelled_by_owner', paymentRefundRequired: true, hasRefundReceipt: true } as const;

    // 2.Act
    renderCard('/api/cars/1', refunded, 'owner');

    // 3.Assert
    expect(screen.queryByText('Comprobante de reintegro pendiente')).not.toBeInTheDocument();
  });

  it('testTheRiderIsNotAskedForTheRefundReceipt', () => {
    // 1.Arrange
    const owed = { status: 'cancelled_by_owner', paymentRefundRequired: true } as const;

    // 2.Act
    renderCard('/api/cars/1', owed);

    // 3.Assert
    expect(screen.queryByText('Comprobante de reintegro pendiente')).not.toBeInTheDocument();
  });
});
