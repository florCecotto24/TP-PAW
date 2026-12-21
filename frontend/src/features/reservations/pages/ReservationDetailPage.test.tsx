import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import { ApiError, type ApiResponse } from '../../../api/client';
import { getCar, getReservation, getUserContact, listReviews, type UserContactView } from '../api';
import type { ReservationDto } from '../types';
import ReservationDetailPage from './ReservationDetailPage';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  getCar: vi.fn(),
  getReservation: vi.fn(),
  getUserContact: vi.fn(),
  listReviews: vi.fn(),
}));

const RESERVATION_URI = '/paw-2026a-08/api/reservations/42';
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
    car: '/paw-2026a-08/api/cars/9',
    rider: RIDER_URI,
    owner: OWNER_URI,
    reviews: '/paw-2026a-08/api/reviews?reservationId=42',
  },
};

const CONTACTS: Record<string, UserContactView> = {
  [RIDER_URI]: {
    forename: 'Rita',
    surname: 'Rider',
    email: 'rita@example.com',
    phoneNumber: '1155550005',
    deleted: false,
    links: { self: RIDER_URI },
  },
  [OWNER_URI]: {
    forename: 'Olga',
    surname: 'Owner',
    email: 'olga@example.com',
    phoneNumber: '1155550007',
    deleted: false,
    links: { self: OWNER_URI },
  },
};

function ok<T>(data: T): ApiResponse<T> {
  return { data, status: 200, page: {}, location: null, headers: new Headers() } as ApiResponse<T>;
}

function renderAs(userUri: string) {
  useSessionStore.setState({ currentUserUri: userUri });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter
        initialEntries={[{ pathname: '/reservas/42', state: { reservationSelf: RESERVATION_URI } }]}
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
    vi.mocked(getReservation).mockResolvedValue(ok(RESERVATION));
    vi.mocked(getCar).mockResolvedValue(
      ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: '/paw-2026a-08/api/cars/9' } }),
    );
    vi.mocked(listReviews).mockResolvedValue(ok([]));
    vi.mocked(getUserContact).mockImplementation(async (uri) => ok(CONTACTS[uri]));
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

  it('testADeletedOtherParticipantIsShownWithoutContactDetails', async () => {
    // 1.Arrange
    vi.mocked(getUserContact).mockResolvedValue(
      ok({ ...CONTACTS[OWNER_URI], email: null, phoneNumber: null, deleted: true }),
    );

    // 2.Act
    renderAs(RIDER_URI);

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.detail.deletedUser'))).toBeInTheDocument();
    expect(screen.queryByText('Olga Owner')).not.toBeInTheDocument();
    expect(document.querySelector('a[href^="mailto:"], a[href^="tel:"]')).toBeNull();
  });

  it('testARejectedContactLeavesTheRestOfTheDetail', async () => {
    // 1.Arrange
    vi.mocked(getUserContact).mockRejectedValue(new ApiError(403));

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
