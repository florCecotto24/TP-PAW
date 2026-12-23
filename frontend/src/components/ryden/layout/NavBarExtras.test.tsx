import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import { CLIENT_CONFIG_FALLBACK } from '../../../api/clientConfig';
import { getCar, getReservation } from '../../../features/reservations/api';
import type { CarDetailView } from '../../../features/reservations/api';
import type { ReservationDto } from '../../../features/reservations/types';
import { BlockedUserBanner } from './NavBarExtras';

vi.mock('../../../features/reservations/api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../features/reservations/api')>()),
  getReservation: vi.fn(),
  getCar: vi.fn(),
}));

const RESERVATION_URI = '/paw-2026a-08/api/reservations/23';
const CAR_URI = '/paw-2026a-08/api/cars/16';

const RESERVATION: ReservationDto = {
  startDate: '2026-12-10T15:00:00Z',
  endDate: '2026-12-12T15:00:00Z',
  status: 'cancelled_by_rider',
  totalPrice: 80,
  carReturned: false,
  paymentRefundRequired: true,
  refundProofDeadlineAt: '2026-12-17T15:00:00Z',
  createdAt: '2026-12-01T15:00:00Z',
  links: { self: RESERVATION_URI, car: CAR_URI },
};

const CAR: CarDetailView = { brandName: 'Toyota', modelName: 'Yaris', links: { self: CAR_URI } };

function renderBanner(props: Parameters<typeof BlockedUserBanner>[0]) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <BlockedUserBanner {...props} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('BlockedUserBanner', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(getReservation).mockResolvedValue({ data: RESERVATION, status: 200 } as never);
    vi.mocked(getCar).mockResolvedValue({ data: CAR, status: 200 } as never);
  });

  it('testAdminBlockGivesTheSupportEmailAndNoUploadAction', () => {
    // 1.Arrange
    const email = CLIENT_CONFIG_FALLBACK.supportEmail;

    // 2.Act
    renderBanner({ blockReason: 'admin' });

    // 3.Assert
    expect(screen.getByRole('link', { name: email })).toHaveAttribute('href', `mailto:${email}`);
    expect(screen.queryByText('Subir comprobante de reembolso')).not.toBeInTheDocument();
    expect(screen.queryByText(/Toyota Yaris/)).not.toBeInTheDocument();
  });

  it('testARefundBlockWithoutOverdueProofsSaysItLiftsItselfAndAsksForNoUpload', () => {
    // 1.Arrange
    const waiting = i18n.t('navbar.blockedBanner.bodyWaiting');

    // 2.Act
    renderBanner({ blockReason: 'refund_overdue', overdueRefundProofCount: 0 });

    // 3.Assert
    expect(screen.getByText(waiting)).toBeInTheDocument();
    expect(screen.queryByText(/No subiste a tiempo/)).not.toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('testSingleOverdueRefundNamesTheReservationAndLinksTheUpload', async () => {
    // 1.Arrange
    const detail = '/my-reservations/23?role=OWNER';

    // 2.Act
    renderBanner({
      blockReason: 'refund_overdue',
      blockedOverdueReservationUri: RESERVATION_URI,
      overdueRefundProofCount: 1,
    });

    // 3.Assert
    const reservation = await screen.findByRole('link', { name: /Toyota Yaris · 10\/12\/2026 – 12\/12\/2026/ });
    expect(reservation).toHaveAttribute('href', detail);
    expect(screen.getByRole('link', { name: /Subir comprobante de reembolso/ })).toHaveAttribute('href', detail);
    expect(screen.queryByText(/más/)).not.toBeInTheDocument();
  });

  it('testSameDayReservationShowsASingleDate', async () => {
    // 1.Arrange
    vi.mocked(getReservation).mockResolvedValue({
      data: { ...RESERVATION, startDate: '2026-05-01T13:00:00Z', endDate: '2026-05-01T21:00:00Z' },
      status: 200,
    } as never);

    // 2.Act
    renderBanner({
      blockReason: 'refund_overdue',
      blockedOverdueReservationUri: RESERVATION_URI,
      overdueRefundProofCount: 1,
    });

    // 3.Assert
    expect(await screen.findByRole('link', { name: 'Toyota Yaris · 01/05/2026' })).toBeInTheDocument();
  });

  it('testSeveralOverdueRefundsNameTheFirstAndCountTheRest', async () => {
    // 1.Arrange
    const count = 3;

    // 2.Act
    renderBanner({
      blockReason: 'refund_overdue',
      blockedOverdueReservationUri: RESERVATION_URI,
      overdueRefundProofCount: count,
    });

    // 3.Assert
    expect(await screen.findByRole('link', { name: /Toyota Yaris/ })).toBeInTheDocument();
    expect(screen.getByText(/de 3 reservas/)).toBeInTheDocument();
    expect(screen.getByText(/y 2 más/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Ir a reservas de mis autos/ })).toHaveAttribute(
      'href',
      '/my-cars/reservations',
    );
  });
});
