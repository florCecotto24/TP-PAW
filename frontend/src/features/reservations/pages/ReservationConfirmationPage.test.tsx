import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import type { ApiResponse } from '../../../api/client';
import { getCar, getReservation } from '../api';
import type { ReservationDto } from '../types';
import ReservationConfirmationPage from './ReservationConfirmationPage';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCar: vi.fn(),
  getReservation: vi.fn(),
}));

const RESERVATION_URI = '/paw-2026a-08/api/reservations/42';
const CAR_URI = '/paw-2026a-08/api/cars/9';

const PENDING: ReservationDto = {
  startDate: '2099-04-01T13:00:00Z',
  endDate: '2099-04-05T13:00:00Z',
  status: 'pending',
  totalPrice: 100,
  carReturned: false,
  paymentRefundRequired: false,
  hasPaymentReceipt: false,
  paymentProofDeadlineAt: '2099-03-02T13:00:00Z',
  createdAt: '2099-03-01T13:00:00Z',
  links: {
    self: RESERVATION_URI,
    car: CAR_URI,
    rider: '/paw-2026a-08/api/users/5',
    owner: '/paw-2026a-08/api/users/7',
  },
};

function ok<T>(data: T): ApiResponse<T> {
  return { data, status: 200, page: {}, location: null, headers: new Headers() } as ApiResponse<T>;
}

function unexpected(uri: string): never {
  throw new Error(`unexpected ${uri}`);
}

function serveReservation(reservation: ReservationDto) {
  vi.mocked(getReservation).mockImplementation(async (uri) => {
    if (uri !== RESERVATION_URI) unexpected(uri);
    return ok(reservation);
  });
}

function renderConfirmation() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter
        initialEntries={[{ pathname: '/confirmacion/42', state: { reservationSelf: RESERVATION_URI } }]}
        future={{ v7_startTransition: true, v7_relativeSplatPath: true }}
      >
        <Routes>
          <Route path="/confirmacion/:id" element={<ReservationConfirmationPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const REMINDER = /^Importante: subí el comprobante de pago antes del/;

describe('ReservationConfirmationPage payment reminder', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(getCar).mockImplementation(async (uri) => {
      if (uri !== CAR_URI) unexpected(uri);
      return ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: CAR_URI } });
    });
  });

  afterEach(() => {
    cleanup();
  });

  it('testAnUnpaidReservationRemindsToUploadTheReceipt', async () => {
    // 1.Arrange
    serveReservation(PENDING);

    // 2.Act
    renderConfirmation();

    // 3.Assert
    expect(await screen.findByText(REMINDER)).toBeInTheDocument();
  });

  it('testAReservationWithItsReceiptNoLongerRemindsToUploadIt', async () => {
    // 1.Arrange — the receipt accepts the reservation; the old deadline stays in the DTO
    serveReservation({ ...PENDING, status: 'accepted', hasPaymentReceipt: true });

    // 2.Act
    renderConfirmation();

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.confirmation.uploadSuccess'))).toBeInTheDocument();
    expect(screen.queryByText(REMINDER)).toBeNull();
  });

  it('testAPendingReservationWithItsReceiptAsksToUploadItAgain', async () => {
    // 1.Arrange — the receipt was stored but the confirmation that follows it failed
    serveReservation({ ...PENDING, hasPaymentReceipt: true });

    // 2.Act
    renderConfirmation();

    // 3.Assert
    expect(
      await screen.findByText('Tu comprobante quedó guardado, pero la reserva todavía no está confirmada. Subilo de nuevo.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: i18n.t('res.confirmation.uploadAria') })).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('res.confirmation.uploadSuccess'))).toBeNull();
  });

  it('testACancelledReservationWithoutReceiptSaysItTakesNoReceipt', async () => {
    // 1.Arrange
    serveReservation({ ...PENDING, status: 'cancelled', hasPaymentReceipt: false });

    // 2.Act
    renderConfirmation();

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.confirmation.uploadClosed'))).toBeInTheDocument();
  });

  it('testACancelledReservationWithoutReceiptDoesNotClaimAnUpload', async () => {
    // 1.Arrange
    serveReservation({ ...PENDING, status: 'cancelled', hasPaymentReceipt: false });

    // 2.Act
    renderConfirmation();
    await screen.findByText(i18n.t('res.confirmation.uploadClosed'));

    // 3.Assert
    expect(screen.queryByText(i18n.t('res.confirmation.uploadSuccess'))).toBeNull();
  });
});
