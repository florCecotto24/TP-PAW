import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { Instance } from 'flatpickr/dist/types/instance';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import { sessionClient, useSessionStore } from '../../../session/sessionStore';
import { ApiError, type ApiResponse } from '../../../api/client';
import {
  getCar,
  getNeighborhood,
  getPickupPeriod,
  getReservation,
  getUserContact,
  listReviews,
  patchReservation,
  submitPaymentReceipt,
  uploadReceipt,
  type UserContactView,
} from '../api';
import type { UserDto } from '../../../api/types';
import type { ReservationDto } from '../types';
import ReservationDetailPage from './ReservationDetailPage';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCar: vi.fn(),
  getNeighborhood: vi.fn(),
  getPickupPeriod: vi.fn(),
  getReservation: vi.fn(),
  getUserContact: vi.fn(),
  listReviews: vi.fn(),
  patchReservation: vi.fn(),
  submitPaymentReceipt: vi.fn(),
  uploadReceipt: vi.fn(),
}));

const RESERVATION_URI = '/paw-2026a-08/api/reservations/42';
const CAR_URI = '/paw-2026a-08/api/cars/9';
const AVAILABILITY_URI = '/paw-2026a-08/api/cars/9/availabilities/3';
const NEIGHBORHOOD_URI = '/paw-2026a-08/api/neighborhoods/14';
const SEGMENTS_URI = '/paw-2026a-08/api/cars/9/bookable-segments';
const REVIEWS_URI = '/paw-2026a-08/api/reviews?reservationId=42';
const PAYMENT_RECEIPT_URI = '/paw-2026a-08/api/reservations/42/payment-receipt';
const RIDER_URI = '/paw-2026a-08/api/users/5';
const OWNER_URI = '/paw-2026a-08/api/users/7';

const RESERVATION: ReservationDto = {
  startDate: '2026-04-01T10:00:00Z',
  endDate: '2026-04-03T18:00:00Z',
  status: 'cancelled',
  totalPrice: 100,
  carReturned: false,
  paymentRefundRequired: false,
  createdAt: '2026-03-01T10:00:00Z',
  links: {
    self: RESERVATION_URI,
    car: CAR_URI,
    rider: RIDER_URI,
    owner: OWNER_URI,
    reviews: REVIEWS_URI,
  },
};

const PENDING_RESERVATION: ReservationDto = {
  ...RESERVATION,
  startDate: '2099-04-01T13:00:00Z',
  endDate: '2099-04-05T13:00:00Z',
  status: 'pending',
  hasPaymentReceipt: false,
  links: { ...RESERVATION.links, availability: AVAILABILITY_URI },
};

const CONTACTS: Record<string, UserContactView> = {
  [RIDER_URI]: {
    forename: 'Rita',
    surname: 'Rider',
    email: 'rita@example.com',
    phoneNumber: '1155550005',
    licenseValidated: true,
    identityValidated: false,
    deleted: false,
    links: { self: RIDER_URI },
  },
  [OWNER_URI]: {
    forename: 'Olga',
    surname: 'Owner',
    email: 'olga@example.com',
    phoneNumber: '1155550007',
    licenseValidated: false,
    identityValidated: true,
    deleted: false,
    links: { self: OWNER_URI },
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

function serveContacts(contacts: Record<string, UserContactView>) {
  vi.mocked(getUserContact).mockImplementation(async (uri) => {
    if (!contacts[uri]) unexpected(uri);
    return ok(contacts[uri]);
  });
}

function serveCarAndReviews() {
  vi.mocked(getCar).mockImplementation(async (uri) => {
    if (uri !== CAR_URI) unexpected(uri);
    return ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: CAR_URI } });
  });
  vi.mocked(listReviews).mockImplementation(async (uri) => {
    if (uri !== REVIEWS_URI) unexpected(uri);
    return ok([]);
  });
}

/** The number comes only in the private view, as in the API. */
function servePickup() {
  vi.mocked(getPickupPeriod).mockImplementation(async (uri, withNumber) => {
    if (uri !== AVAILABILITY_URI) unexpected(uri);
    return ok({
      startPointStreet: 'Av. Corrientes',
      ...(withNumber ? { startPointNumber: '1234' } : {}),
      checkInTime: '10:00',
      checkOutTime: '10:00',
      links: { self: AVAILABILITY_URI, neighborhood: NEIGHBORHOOD_URI },
    });
  });
  vi.mocked(getNeighborhood).mockImplementation(async (uri) => {
    if (uri !== NEIGHBORHOOD_URI) unexpected(uri);
    return ok({ name: 'Palermo' });
  });
}

function renderAs(userUri: string, search = '') {
  useSessionStore.setState({ currentUserUri: userUri });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter
        initialEntries={[{ pathname: '/reservas/42', search, state: { reservationSelf: RESERVATION_URI } }]}
        future={{ v7_startTransition: true, v7_relativeSplatPath: true }}
      >
        <Routes>
          <Route path="/reservas/:id" element={<ReservationDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('ReservationDetailPage contact panel', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    serveReservation(RESERVATION);
    serveCarAndReviews();
    serveContacts(CONTACTS);
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ currentUserUri: null });
  });

  it.each([
    { viewer: 'rider', viewerUri: RIDER_URI, shown: CONTACTS[OWNER_URI] },
    { viewer: 'owner', viewerUri: OWNER_URI, shown: CONTACTS[RIDER_URI] },
  ])('testTheContactShownToThe $viewer IsTheOtherParticipant', async ({ viewerUri, shown }) => {
    // 1.Arrange — the reservation of beforeEach

    // 2.Act
    renderAs(viewerUri);

    // 3.Assert
    expect(await screen.findByRole('link', { name: shown.email as string })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: shown.phoneNumber as string })).toBeInTheDocument();
    expect(screen.getByText(`${shown.forename} ${shown.surname}`)).toBeInTheDocument();
  });

  it('testThePhotoThatLinksToAProfileIsNamedAfterItsPerson', async () => {
    // 1.Arrange — the reservation of beforeEach

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByRole('link', { name: 'Olga Owner' })).toBeInTheDocument();
  });

  it.each([
    { viewer: 'rider', viewerUri: RIDER_URI, license: 'No validada', identity: 'Validado' },
    { viewer: 'owner', viewerUri: OWNER_URI, license: 'Validada', identity: 'No validado' },
  ])('testTheContactShownToThe $viewer TellsWhichDocumentsAreValidated', async ({ viewerUri, license, identity }) => {
    // 1.Arrange — the reservation of beforeEach

    // 2.Act
    renderAs(viewerUri);

    // 3.Assert
    expect((await screen.findByText(/^Licencia de conducir/)).closest('p')).toHaveTextContent(
      `Licencia de conducir: ${license}`,
    );
    expect(screen.getByText(/^Documento de identidad/).closest('p')).toHaveTextContent(
      `Documento de identidad: ${identity}`,
    );
  });

  it('testADeletedOtherParticipantIsShownWithoutContactDetails', async () => {
    // 1.Arrange
    serveContacts({ [OWNER_URI]: { ...CONTACTS[OWNER_URI], email: null, phoneNumber: null, deleted: true } });

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.detail.deletedUser'))).toBeInTheDocument();
    expect(screen.queryByText('Olga Owner')).not.toBeInTheDocument();
    expect(document.querySelector('a[href^="mailto:"], a[href^="tel:"]')).toBeNull();
    expect(screen.queryByText(/^Licencia de conducir/)).not.toBeInTheDocument();
  });

  it.each([
    { stored: 'a CBU', cbu: '1234567890123456789012', shown: '1234567890123456789012' },
    { stored: 'no CBU', cbu: null, shown: 'res.detail.refund.noCbu' },
  ])('testTheOwnerWhoOwesARefundSeesWhereToSendItWith $stored', async ({ cbu, shown }) => {
    // 1.Arrange
    serveReservation({ ...RESERVATION, status: 'cancelled_by_owner', paymentRefundRequired: true });
    serveContacts({ ...CONTACTS, [RIDER_URI]: { ...CONTACTS[RIDER_URI], cbu } });

    // 2.Act
    renderAs(OWNER_URI);

    // 3.Assert
    expect(await screen.findByText(i18n.t(shown), { exact: false })).toBeInTheDocument();
  });

  it('testAReservationAnAdminCancelledDoesNotBlameTheOwner', async () => {
    // 1.Arrange
    serveReservation({ ...RESERVATION, status: 'cancelled_by_admin', paymentRefundRequired: true });

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByText(i18n.t('enum.reservation.status.cancelled_by_admin'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('enum.reservation.status.cancelled_by_owner'))).not.toBeInTheDocument();
  });

  it.each<ReservationDto['status']>(['cancelled_by_rider', 'cancelled_by_owner', 'cancelled_by_admin'])(
    'testTheRiderWaitsForTheRefundOfAReservation %s',
    async (status) => {
      // 1.Arrange
      serveReservation({ ...RESERVATION, status, paymentRefundRequired: true });

      // 2.Act
      renderAs(RIDER_URI);

      // 3.Assert
      expect(await screen.findByText(i18n.t('res.detail.refund.riderWaitingTitle'))).toBeInTheDocument();
    },
  );

  it('testARejectedContactLeavesTheRestOfTheDetail', async () => {
    // 1.Arrange
    vi.mocked(getUserContact).mockImplementation(async (uri) => {
      if (uri !== OWNER_URI) unexpected(uri);
      throw new ApiError(403);
    });

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findAllByText('Fiat Cronos')).not.toHaveLength(0);
    expect(screen.getByRole('heading', { level: 1, name: i18n.t('res.detail.title') })).toBeInTheDocument();
    expect(document.querySelector('a[href^="mailto:"]')).toBeNull();
  });

  it('testSomeoneWhoIsNotAParticipantSeesNoContact', async () => {
    // 1.Arrange — an admin may read the reservation, and the page is for its participants

    // 2.Act
    renderAs('/paw-2026a-08/api/users/1');

    // 3.Assert
    expect(await screen.findByRole('heading', { name: i18n.t('forbidden.title') })).toBeInTheDocument();
    expect(document.querySelector('a[href^="mailto:"]')).toBeNull();
  });

  it('testTheDateEditOpenInTheUrlStartsFromTheDayInTheBusinessZone', async () => {
    // 1.Arrange — 01:00 UTC on April 2 is still April 1 in Buenos Aires (a future day, so it can be picked).
    vi.mocked(getReservation).mockResolvedValue(
      ok({
        ...RESERVATION,
        status: 'pending',
        startDate: '2099-04-02T01:00:00Z',
        endDate: '2099-04-05T18:00:00Z',
        hasPaymentReceipt: false,
      }),
    );

    // 2.Act
    renderAs(RIDER_URI, '?edit=dates');

    // 3.Assert
    await screen.findByText(i18n.t('res.detail.editDatesTitle'));
    expect((document.getElementById('editStart') as HTMLInputElement).value).toBe('01/04/2099');
  });
});

describe('ReservationDetailPage review', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    serveReservation({
      ...RESERVATION,
      status: 'finished',
      startDate: new Date(Date.now() - 3 * 24 * 60 * 60 * 1000).toISOString(),
      endDate: new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString(),
    });
    serveCarAndReviews();
    serveContacts(CONTACTS);
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testTheReviewFormWaitsForTheReviewsAlreadyWritten', async () => {
    // 1.Arrange — the reviews never arrive
    vi.mocked(listReviews).mockImplementation(() => new Promise(() => {}));

    // 2.Act
    renderAs(RIDER_URI);
    await screen.findByRole('link', { name: 'olga@example.com' });

    // 3.Assert
    expect(screen.queryByRole('button', { name: i18n.t('res.review.submit') })).toBeNull();
  });

  it('testAFailedReviewLoadOffersARetryInsteadOfTheForm', async () => {
    // 1.Arrange
    vi.mocked(listReviews).mockRejectedValue(new ApiError(500));

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByText('No se pudieron cargar las reseñas.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: i18n.t('apiError.retry') })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: i18n.t('res.review.submit') })).toBeNull();
  });
});

describe('ReservationDetailPage load errors', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ currentUserUri: null });
  });

  it.each([
    { status: 404, heading: 'notFound.title' },
    { status: 403, heading: 'forbidden.title' },
  ])('testAReservationAnswering $status ShowsItsOwnPage', async ({ status, heading }) => {
    // 1.Arrange
    vi.mocked(getReservation).mockRejectedValue(new ApiError(status));

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByRole('heading', { name: i18n.t(heading) })).toBeInTheDocument();
  });

  it('testAReservationThatFailsToLoadOffersARetry', async () => {
    // 1.Arrange
    vi.mocked(getReservation).mockRejectedValue(new TypeError('Failed to fetch'));

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByRole('button', { name: i18n.t('apiError.retry') })).toBeInTheDocument();
  });
});

describe('ReservationDetailPage actions', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    serveReservation(PENDING_RESERVATION);
    serveCarAndReviews();
    serveContacts(CONTACTS);
    servePickup();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    useSessionStore.setState({ currentUserUri: null, currentUser: null, accessToken: null, refreshToken: null });
  });

  it('testAFailedDateEditShowsItsErrorBesideTheActions', async () => {
    // 1.Arrange — the server rejects these exact dates
    vi.mocked(patchReservation).mockImplementation(async (uri, body) => {
      if (
        uri !== RESERVATION_URI
        || body.startDate !== '2099-04-01'
        || body.endDate !== '2099-04-05'
      ) {
        unexpected(`${uri} ${JSON.stringify(body)}`);
      }
      throw new ApiError(400);
    });
    renderAs(RIDER_URI);
    fireEvent.click(await screen.findByRole('button', { name: i18n.t('res.detail.editDates') }));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('res.detail.saveDates') }));

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(i18n.t('res.detail.actionError.validation'));
  });

  it('testSavingTheDatesTellsTheTotalTheServerAnswers', async () => {
    // 1.Arrange
    vi.mocked(patchReservation).mockResolvedValue(ok({ ...PENDING_RESERVATION, totalPrice: 384000.5 }));
    renderAs(RIDER_URI);
    fireEvent.click(await screen.findByRole('button', { name: i18n.t('res.detail.editDates') }));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('res.detail.saveDates') }));

    // 3.Assert
    expect(await screen.findByText(/El total ahora es \$384\.000,50/)).toBeInTheDocument();
  });

  describe('when the date edit knows the bookable days of the car', () => {
    /** The calendar of a date field; Flatpickr keeps it on the hidden input before the visible one. */
    function calendarOf(fieldId: string): Instance {
      const field = document.getElementById(fieldId) as HTMLElement;
      return (field.previousElementSibling as unknown as { _flatpickr: Instance })._flatpickr;
    }

    function pick(fieldId: string, ymd: string) {
      act(() => calendarOf(fieldId).setDate(ymd, true));
    }

    beforeEach(async () => {
      // The reservation takes April 1 to 5: free from the 6th to the 10th, taken on the 11th and free again.
      const segment = { dayPrice: 1000, checkInTime: '10:00', checkOutTime: '10:00', location: '', links: {} };
      vi.mocked(getCar).mockResolvedValue(
        ok({
          brandName: 'Fiat',
          modelName: 'Cronos',
          minimumRentalDays: 2,
          links: { self: CAR_URI, 'bookable-segments': SEGMENTS_URI },
        }),
      );
      vi.spyOn(sessionClient, 'get').mockImplementation(async (uri) => {
        if (uri !== SEGMENTS_URI) unexpected(uri);
        return ok([
          { ...segment, from: '2099-04-06', to: '2099-04-10' },
          { ...segment, from: '2099-04-12', to: '2099-04-20' },
        ]) as never;
      });
      renderAs(RIDER_URI, '?edit=dates');
      await waitFor(() => expect(calendarOf('editStart').isEnabled('2099-04-11')).toBe(false));
    });

    it('testTheFreeDaysAndTheOnesOfTheReservationCanBePicked', () => {
      // 1.Arrange / 2.Act
      const { isEnabled } = calendarOf('editStart');

      // 3.Assert
      expect(['2099-04-01', '2099-04-05', '2099-04-10', '2099-04-12'].map((day) => isEnabled(day))).toEqual([
        true, true, true, true,
      ]);
    });

    it('testTheEndCannotSkipATakenDay', () => {
      // 1.Arrange / 2.Act
      const { isEnabled } = calendarOf('editEnd');

      // 3.Assert
      expect([isEnabled('2099-04-10'), isEnabled('2099-04-12')]).toEqual([true, false]);
    });

    it('testAStartPastTheEndAsksForAnotherEnd', () => {
      // 1.Arrange / 2.Act
      pick('editStart', '2099-04-12');

      // 3.Assert
      expect(screen.getByRole('alert')).toHaveTextContent(i18n.t('res.detail.datesNotFree'));
      expect(screen.getByRole('button', { name: i18n.t('res.detail.saveDates') })).toBeDisabled();
    });

    it('testFewerDaysThanTheMinimumCannotBeSaved', () => {
      // 1.Arrange / 2.Act
      pick('editEnd', '2099-04-01');

      // 3.Assert
      expect(screen.getByRole('alert')).toHaveTextContent(
        i18n.t('validation.reservationForm.minRentalDays', { count: 2 }),
      );
      expect(screen.getByRole('button', { name: i18n.t('res.detail.saveDates') })).toBeDisabled();
    });

    it('testTheNewTotalShowsWhenEveryDayHasAPrice', () => {
      // 1.Arrange / 2.Act
      pick('editStart', '2099-04-06');
      pick('editEnd', '2099-04-08');

      // 3.Assert
      expect(screen.getByText('$3.000')).toBeInTheDocument();
    });

    it('testNoNewTotalShowsWithDaysOfTheReservationItself', () => {
      // 1.Arrange / 2.Act
      pick('editEnd', '2099-04-08');

      // 3.Assert
      expect(screen.queryByText(i18n.t('res.detail.datesNewTotal'))).not.toBeInTheDocument();
      expect(screen.getByText(i18n.t('res.detail.datesRecalculated'))).toBeInTheDocument();
    });
  });

  it('testAStartAfterTheEndAsksForANewEnd', async () => {
    // 1.Arrange
    renderAs(RIDER_URI, '?edit=dates');
    await screen.findByText(i18n.t('res.detail.editDatesTitle'));
    const start = Array.from(document.querySelectorAll('input'))
      .map((input) => (input as HTMLInputElement & { _flatpickr?: { altInput?: HTMLElement; setDate: (d: string, emit: boolean) => void } })._flatpickr)
      .find((picker) => picker?.altInput?.id === 'editStart');

    // 2.Act
    act(() => start?.setDate('2099-04-10', true));

    // 3.Assert
    expect((document.getElementById('editEnd') as HTMLInputElement).value).toBe('');
    expect(screen.getByRole('button', { name: i18n.t('res.detail.saveDates') })).toBeDisabled();
  });

  it('testOpeningTheChatKeepsFollowingTheReservationLink', async () => {
    // 1.Arrange — the page came with the reservation link and the API index has no item template
    serveReservation({
      ...PENDING_RESERVATION,
      status: 'accepted',
      hasPaymentReceipt: true,
      links: { ...PENDING_RESERVATION.links, messages: `${RESERVATION_URI}/messages` },
    });
    renderAs(RIDER_URI);
    const openChat = await screen.findByRole('button', { name: i18n.t('res.detail.openChat') });

    // 2.Act
    fireEvent.click(openChat);

    // 3.Assert
    expect(await screen.findByRole('button', { name: i18n.t('res.chat.minimize') })).toBeInTheDocument();
  });

  it('testAFailedReceiptUploadShowsItsErrorOnceBesideThePicker', async () => {
    // 1.Arrange
    serveReservation({
      ...PENDING_RESERVATION,
      links: { ...PENDING_RESERVATION.links, 'payment-receipt': PAYMENT_RECEIPT_URI },
    });
    const receipt = new File(['%PDF'], 'comprobante.pdf', { type: 'application/pdf' });
    vi.mocked(submitPaymentReceipt).mockImplementation(async (links, file) => {
      if (links['payment-receipt'] !== PAYMENT_RECEIPT_URI || file !== receipt) unexpected(links.self);
      throw new ApiError(409, { status: 409, code: 'reservation.paymentReceipt.conflict', message: 'x' });
    });
    renderAs(RIDER_URI);
    const upload = await screen.findByRole('button', { name: i18n.t('res.confirmation.uploadAria') });
    fireEvent.change(document.getElementById('paymentFile') as HTMLInputElement, { target: { files: [receipt] } });

    // 2.Act
    fireEvent.click(upload);

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(
      i18n.t('error.byCode.reservation.paymentReceipt.conflict'),
    );
    expect(screen.getAllByRole('alert')).toHaveLength(1);
  });

  it('testUploadingARefundReceiptReadsTheSignedInUserAgain', async () => {
    // 1.Arrange — an owner blocked for this refund; the server no longer counts it once the file is in
    const refundUri = `${RESERVATION_URI}/refund-receipt`;
    const blockedOwner = {
      blocked: true,
      blockReason: 'refund_overdue',
      overdueRefundProofCount: 1,
      links: { self: OWNER_URI },
    } as UserDto;
    serveReservation({
      ...RESERVATION,
      status: 'cancelled_by_owner',
      paymentRefundRequired: true,
      links: { ...RESERVATION.links, 'refund-receipt': refundUri },
    });
    useSessionStore.setState({ accessToken: 'access', refreshToken: 'refresh', currentUser: blockedOwner });
    const receipt = new File(['%PDF'], 'reembolso.pdf', { type: 'application/pdf' });
    vi.mocked(uploadReceipt).mockImplementation(async (uri, file) => {
      if (uri !== refundUri || file !== receipt) unexpected(uri);
      vi.spyOn(sessionClient, 'follow').mockImplementation(async (userUri) => {
        if (userUri !== OWNER_URI) unexpected(userUri);
        return ok({ ...blockedOwner, overdueRefundProofCount: 0 }) as never;
      });
      return ok(undefined) as never;
    });
    renderAs(OWNER_URI);
    const upload = await screen.findByRole('button', { name: i18n.t('res.confirmation.uploadAria') });
    fireEvent.change(document.getElementById('refundFile') as HTMLInputElement, { target: { files: [receipt] } });

    // 2.Act
    fireEvent.click(upload);

    // 3.Assert
    await waitFor(() => expect(useSessionStore.getState().currentUser?.overdueRefundProofCount).toBe(0));
  });

  describe('when the receipt was already uploaded from another tab', () => {
    beforeEach(async () => {
      const links = { ...PENDING_RESERVATION.links, 'payment-receipt': PAYMENT_RECEIPT_URI };
      serveReservation({ ...PENDING_RESERVATION, links });
      const receipt = new File(['%PDF'], 'comprobante.pdf', { type: 'application/pdf' });
      vi.mocked(submitPaymentReceipt).mockImplementation(async (links, file) => {
        if (links['payment-receipt'] !== PAYMENT_RECEIPT_URI || file !== receipt) unexpected(links.self);
        serveReservation({ ...PENDING_RESERVATION, status: 'accepted', hasPaymentReceipt: true, links });
        throw new ApiError(409, { status: 409, code: 'reservation.paymentReceipt.conflict', message: 'x' });
      });
      renderAs(RIDER_URI);
      const upload = await screen.findByRole('button', { name: i18n.t('res.confirmation.uploadAria') });
      fireEvent.change(document.getElementById('paymentFile') as HTMLInputElement, { target: { files: [receipt] } });
      await act(async () => {
        fireEvent.click(upload);
        await new Promise((resolve) => setTimeout(resolve, 20));
      });
    });

    it('testTheDetailStopsAskingForThePayment', async () => {
      // 1.Arrange / 2.Act — the rejected receipt of beforeEach

      // 3.Assert
      expect(await screen.findByText(i18n.t('res.detail.payment.riderTitle'))).toBeInTheDocument();
      expect(screen.queryByText(i18n.t('res.detail.payment.title'))).not.toBeInTheDocument();
    });

    it('testTheReasonOfTheRejectionStaysOnScreen', async () => {
      // 1.Arrange — the rejected receipt of beforeEach

      // 2.Act
      await screen.findByText(i18n.t('res.detail.payment.riderTitle'));

      // 3.Assert
      expect(screen.getByRole('alert')).toHaveTextContent(i18n.t('error.byCode.reservation.paymentReceipt.conflict'));
    });
  });

  it('testTheOwnerOfAPendingReservationSeesWhatIsAwaitedAndCanCancel', async () => {
    // 1.Arrange — the pending reservation of beforeEach

    // 2.Act
    renderAs(OWNER_URI);

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.detail.alert.pendingPaymentOwner'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: i18n.t('res.detail.cancelAction') })).toBeInTheDocument();
  });

  it('testTheCancelDialogOfAPaidReservationTellsTheOwnerAboutTheRefund', async () => {
    // 1.Arrange
    serveReservation({ ...PENDING_RESERVATION, status: 'accepted', hasPaymentReceipt: true });
    renderAs(OWNER_URI);

    // 2.Act
    fireEvent.click(await screen.findByRole('button', { name: i18n.t('res.detail.cancelAction') }));

    // 3.Assert
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(i18n.t('res.detail.cancelModalRefundOwner'))).toBeInTheDocument();
  });

  it('testTheCancelDialogGoesBackWithVolverInsteadOfCancelar', async () => {
    // 1.Arrange
    renderAs(RIDER_URI);

    // 2.Act
    fireEvent.click(await screen.findByRole('button', { name: i18n.t('res.detail.cancelAction') }));

    // 3.Assert
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('button', { name: i18n.t('res.detail.cancelModalBack') })).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: i18n.t('res.detail.cancelEdit') })).toBeNull();
  });

  it('testTheHandoverTimesUseTheSameClockAsTheDates', async () => {
    // 1.Arrange — 13:00 UTC is 10:00 in Buenos Aires, the same wall time as the handover

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByText('01/04/2099, 10:00')).toBeInTheDocument();
    expect(await screen.findByText('Retiro 10:00 · Devolución 10:00')).toBeInTheDocument();
  });

  it.each([
    { viewer: 'rider', viewerUri: RIDER_URI, paid: false, address: 'Av. Corrientes Palermo' },
    { viewer: 'rider', viewerUri: RIDER_URI, paid: true, address: 'Av. Corrientes 1234 Palermo' },
    { viewer: 'owner', viewerUri: OWNER_URI, paid: false, address: 'Av. Corrientes 1234 Palermo' },
  ])('testTheAddressShownToThe $viewer WithReceipt $paid Is $address', async ({ viewerUri, paid, address }) => {
    // 1.Arrange
    serveReservation({ ...PENDING_RESERVATION, status: paid ? 'accepted' : 'pending', hasPaymentReceipt: paid });

    // 2.Act
    renderAs(viewerUri);

    // 3.Assert
    expect(await screen.findByText(address)).toBeInTheDocument();
  });
});
