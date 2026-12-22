import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import * as ownerApi from '../api';
import type { CarEarningsDto } from '../types';
import CarEarningsDashboard from './CarEarningsDashboard';

vi.mock('../api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api')>();
  return {
    ...actual,
    fetchCarEarnings: vi.fn(),
  };
});

const EARNINGS_LINK = '/api/cars/42/earnings';

function renderDashboard(earningsLink?: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <CarEarningsDashboard earningsLink={earningsLink} />
    </QueryClientProvider>,
  );
}

function earningsResponse(data: CarEarningsDto) {
  return {
    status: 200,
    headers: new Headers(),
    location: null,
    data,
    page: {},
  };
}

describe('CarEarningsDashboard', () => {
  beforeEach(async () => {
    vi.clearAllMocks();
    await i18n.changeLanguage('es');
  });

  it('testRendersEarningsMetricsNextReservationAndStatusCounts', async () => {
    // 1.Arrange
    vi.mocked(ownerApi.fetchCarEarnings).mockResolvedValueOnce(
      earningsResponse({
        totalEarnings: 10000,
        pendingEarnings: 6000,
        totalDaysRented: 4,
        reservationsThisMonth: 3,
        totalReservations: 6,
        nextReservationDate: '2026-12-31T13:00:00Z',
        reservationsByStatus: {
          pending: 1,
          accepted: 1,
          started: 1,
          finished: 1,
          cancelled: 2,
        },
        links: {
          self: EARNINGS_LINK,
          car: '/api/cars/42',
        },
      }),
    );

    // 2.Act
    renderDashboard(EARNINGS_LINK);

    // 3.Assert
    expect(await screen.findByText('$10.000')).toBeInTheDocument();
    expect(screen.getByText('$6.000')).toBeInTheDocument();
    expect(screen.getByText('6 reservas')).toBeInTheDocument();
    expect(screen.getByText('33,3%')).toBeInTheDocument();
    expect(screen.getByText('Canceladas: 2')).toBeInTheDocument();
    expect(screen.getByText('Finalizadas: 1')).toBeInTheDocument();
    expect(screen.queryByText('Sin próximas reservas')).not.toBeInTheDocument();
  });

  it('testRendersZeroStateWithoutNanWhenThereAreNoReservations', async () => {
    // 1.Arrange
    vi.mocked(ownerApi.fetchCarEarnings).mockResolvedValueOnce(
      earningsResponse({
        totalEarnings: 0,
        pendingEarnings: 0,
        totalDaysRented: 0,
        reservationsThisMonth: 0,
        totalReservations: 0,
        nextReservationDate: null,
        reservationsByStatus: {
          pending: 0,
          accepted: 0,
          started: 0,
          finished: 0,
          cancelled: 0,
        },
        links: {
          self: EARNINGS_LINK,
          car: '/api/cars/42',
        },
      }),
    );

    // 2.Act
    renderDashboard(EARNINGS_LINK);

    // 3.Assert
    expect(await screen.findByText('0 reservas')).toBeInTheDocument();
    expect(screen.getByText('0,0%')).toBeInTheDocument();
    expect(screen.getByText('Sin próximas reservas')).toBeInTheDocument();
  });

  it('testRendersErrorAlertAndRetriesOnClick', async () => {
    // 1.Arrange
    vi.mocked(ownerApi.fetchCarEarnings)
      .mockRejectedValueOnce(new Error('network failure'))
      .mockResolvedValueOnce(
        earningsResponse({
          totalEarnings: 2500,
          pendingEarnings: 0,
          totalDaysRented: 2,
          reservationsThisMonth: 1,
          totalReservations: 1,
          nextReservationDate: null,
          reservationsByStatus: {
            pending: 0,
            accepted: 0,
            started: 0,
            finished: 1,
            cancelled: 0,
          },
          links: {
            self: EARNINGS_LINK,
            car: '/api/cars/42',
          },
        }),
      );
    renderDashboard(EARNINGS_LINK);

    // 2.Act
    const retryButton = await screen.findByRole('button', { name: 'Reintentar' });
    fireEvent.click(retryButton);

    // 3.Assert
    await waitFor(() => {
      expect(screen.getByText('$2.500')).toBeInTheDocument();
    });
  });
});
