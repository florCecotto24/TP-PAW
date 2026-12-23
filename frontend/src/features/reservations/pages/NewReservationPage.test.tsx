import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError, type ApiResponse } from '../../../api/client';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import { getCarSummary, getUser, uploadUserDocument, type CarSummaryView } from '../api';
import { formatDateTime } from '../../../i18n/dateFormat';
import { formatPrice } from '../format';
import NewReservationPage from './NewReservationPage';

const CAR_URI = '/cars/9';

function ok<T>(data: T): ApiResponse<T> {
  return { data, status: 200, page: {}, location: null, headers: new Headers() } as ApiResponse<T>;
}

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  uploadUserDocument: vi.fn(),
  getCarSummary: vi.fn(async () =>
    ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: CAR_URI, owner: '/users/7', 'bookable-segments': '/cars/9/bookable-segments' } })),
  getUser: vi.fn(async () => ok({ forename: 'Rita', surname: 'Rider', email: 'rita@example.com', links: { self: '/users/5' } })),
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

const SEARCH = '?self=/cars/9&fromDateTime=2027-01-08T10:00&untilDateTime=2027-01-11T18:00';

/** Confirms, picks a license and an identity file of that size in the dialog and saves them. */
async function saveDocumentsOfSize(bytes: number) {
  renderAt(SEARCH);
  fireEvent.click(await screen.findByRole('button', { name: i18n.t('res.new.confirm') }));
  for (const id of ['licenseFile', 'identityFile']) {
    const file = new File([new Uint8Array(bytes)], `${id}.png`, { type: 'image/png' });
    fireEvent.change(document.getElementById(id) as HTMLInputElement, { target: { files: [file] } });
  }
  fireEvent.click(screen.getByRole('button', { name: i18n.t('res.new.docs.save') }));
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
    vi.unstubAllEnvs();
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

  it('testTheHoursAreTheChosenOnesInABrowserOfAnotherZone', async () => {
    // 1.Arrange
    vi.stubEnv('TZ', 'Asia/Tokyo');
    const pickup = formatDateTime('2027-01-08T10:00:00-03:00', 'es');
    const dropOff = formatDateTime('2027-01-11T18:00:00-03:00', 'es');

    // 2.Act
    renderAt(SEARCH);
    const line = (await screen.findByText(i18n.t('res.new.pickupReturn'))).parentElement;

    // 3.Assert
    expect(line).toHaveTextContent(`${pickup} → ${dropOff}`);
  });

  it('testAUserThatFailsToLoadOffersARetry', async () => {
    // 1.Arrange
    vi.mocked(getUser).mockRejectedValueOnce(new ApiError(500));

    // 2.Act
    renderAt(SEARCH);

    // 3.Assert
    expect(await screen.findByRole('button', { name: i18n.t('apiError.retry') })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: i18n.t('res.new.confirm') })).toBeNull();
  });

  it('testTheOwnerOfTheCarIsToldWhyTheyCannotConfirm', async () => {
    // 1.Arrange
    vi.mocked(getCarSummary).mockResolvedValueOnce(
      ok({ brandName: 'Fiat', modelName: 'Cronos', links: { self: CAR_URI, owner: '/users/5', 'bookable-segments': '/cars/9/bookable-segments' } } as unknown as CarSummaryView),
    );

    // 2.Act
    renderAt(SEARCH);

    // 3.Assert
    expect(await screen.findByText('No podés reservar tu propio auto.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: i18n.t('res.new.confirm') })).toBeDisabled();
  });

  it('testADocumentOverTheLimitSaysTheMaximum', async () => {
    // 1.Arrange / 2.Act
    await saveDocumentsOfSize(5 * 1024 * 1024 + 1);

    // 3.Assert
    expect(await screen.findByText('El archivo puede pesar hasta 5 MB.')).toBeInTheDocument();
  });

  it('testARejectedDocumentShowsWhatTheApiSays', async () => {
    // 1.Arrange
    vi.mocked(uploadUserDocument).mockRejectedValue(
      new ApiError(400, { status: 400, code: 'user.profile.document.invalid', message: 'invalid' }),
    );

    // 2.Act
    await saveDocumentsOfSize(10);

    // 3.Assert
    expect(await screen.findByText(i18n.t('error.byCode.user.profile.document.invalid'))).toBeInTheDocument();
  });

  it('testWithoutDatesTheMessageSaysTheDetailsAreMissing', async () => {
    // 1.Arrange / 2.Act
    renderAt('?self=/cars/9');

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.new.missingParams'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('browse.detail.noAvailability'))).not.toBeInTheDocument();
  });

  it('testDatesWithoutAvailabilitySayThereAreNoPeriods', async () => {
    // 1.Arrange / 2.Act
    renderAt('?self=/cars/9&fromDateTime=2027-02-01T10:00&untilDateTime=2027-02-03T18:00');

    // 3.Assert
    expect(await screen.findByText(i18n.t('browse.detail.noAvailability'))).toBeInTheDocument();
  });
});
