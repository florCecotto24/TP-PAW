import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useNavigate, type NavigateFunction } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import type { CarDto, ReviewDto } from '../types';
import CarDetailPage from './CarDetailPage';

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
  expandItemTemplate: (name: string, id: string) => `/${name}/${id}`,
}));

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { follow: vi.fn(), get: vi.fn() } };
});

const CAR = {
  brandName: 'Toyota',
  modelName: 'Etios',
  status: 'active',
  links: { self: '/cars/999999', reviews: '/reviews?car=/cars/999999' },
} as unknown as CarDto;

function reviewOf(id: number): ReviewDto {
  return { rating: 5, comment: `Reseña ${id}`, links: { self: `/reviews/${id}` } } as unknown as ReviewDto;
}

/** A car with ten reviews: the server sends as many as asked for, six by default. */
function answerWithTenReviews() {
  vi.mocked(sessionClient.follow).mockImplementation((async (link: string, options?: { query?: { pageSize?: number } }) => {
    if (link === CAR.links.reviews) {
      const sent = Array.from({ length: options?.query?.pageSize ?? 6 }, (_, i) => reviewOf(i + 1));
      return { data: sent, status: 200, page: { total: 10 } };
    }
    return link.startsWith('/cars/999999')
      ? { data: CAR, status: 200, page: {} }
      : { data: [], status: 200, page: { total: 0 } };
  }) as unknown as typeof sessionClient.follow);
}

/** Two cars with the same offered days. */
function answerWithTwoCars() {
  vi.mocked(sessionClient.follow).mockImplementation((async (link: string) => {
    const uri = link.split('?')[0];
    const car = /^\/cars\/\d+$/.test(uri)
      ? { ...CAR, links: { self: uri, 'bookable-segments': `${uri}/bookable-segments` } }
      : null;
    return car ? { data: car, status: 200, page: {} } : { data: [], status: 200, page: { total: 0 } };
  }) as unknown as typeof sessionClient.follow);
  vi.mocked(sessionClient.get).mockImplementation((async (link: string) => ({
    data: link.endsWith('/bookable-segments')
      ? [{ from: '2031-01-05', to: '2031-01-10', dayPrice: 95000, checkInTime: '10:00', checkOutTime: '18:00', location: 'Palermo', links: {} }]
      : [],
    status: 200,
    page: {},
  })) as unknown as typeof sessionClient.get);
}

let navigate: NavigateFunction;

function CaptureNavigate() {
  navigate = useNavigate();
  return null;
}

function pickupDate(): string | undefined {
  return document.querySelector<HTMLInputElement>('input[name="fromDateTime"]')?.value;
}

function renderPage(entry = '/cars/999999') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <CaptureNavigate />
        <Routes>
          <Route path="/cars/:id" element={<CarDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('CarDetailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testA404ShowsTheUnavailableNoticeNotALoadError', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockRejectedValue(new ApiError(404));
    renderPage();

    // 2.Act
    const title = await screen.findByRole('heading', { name: 'Esta publicación no está disponible' });

    // 3.Assert
    expect(title).toBeInTheDocument();
    expect(screen.queryByText('No se pudo cargar el auto.')).toBeNull();
    expect(screen.getByRole('link', { name: 'Volver a la búsqueda' })).toBeInTheDocument();
  });

  it('testAnyOtherErrorKeepsTheLoadError', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockRejectedValue(new ApiError(500));
    renderPage();

    // 2.Act
    const alert = await screen.findByRole('alert');

    // 3.Assert
    expect(alert).toHaveTextContent('No se pudo cargar el auto.');
  });

  it('testAnotherCarStartsWithoutTheDatesOfThePreviousOne', async () => {
    // 1.Arrange — the second car is already cached when the visitor comes back to it
    answerWithTwoCars();
    renderPage('/cars/888888');
    await waitFor(() => expect(pickupDate()).toBe(''));
    act(() => navigate('/cars/999999?from=2031-01-06&until=2031-01-08'));
    await waitFor(() => expect(pickupDate()).toBe('2031-01-06T10:00'));

    // 2.Act
    act(() => navigate('/cars/888888'));

    // 3.Assert
    expect(pickupDate()).toBe('');
  });

  it('testAFailedAvailabilityLoadIsNotShownAsNoPeriods', async () => {
    // 1.Arrange
    answerWithTwoCars();
    vi.mocked(sessionClient.get).mockRejectedValue(new ApiError(500));

    // 2.Act
    renderPage();
    const errors = await screen.findAllByText('No se pudo cargar la disponibilidad.');

    // 3.Assert
    expect(errors).toHaveLength(2);
    expect(screen.queryByText('Sin períodos disponibles.')).toBeNull();
  });

  it.each([
    ['reviews', '/reviews', 'No se pudieron cargar las reseñas.', 'carDetail.reviews.empty'],
    ['similar', '/cars?similarTo', 'No se pudieron cargar los autos.', 'carDetail.similarCarsWhenAvailable'],
  ])('testAFailedListIsNotShownAsEmpty_%s', async (_list, failing, error, emptyKey) => {
    // 1.Arrange
    const car = { ...CAR, links: { ...CAR.links, similar: '/cars?similarTo=/cars/999999' } };
    vi.mocked(sessionClient.follow).mockImplementation((async (link: string) => {
      if (link.startsWith(failing)) throw new ApiError(500);
      return link.split('?')[0] === '/cars/999999'
        ? { data: car, status: 200, page: {} }
        : { data: [], status: 200, page: { total: 0 } };
    }) as unknown as typeof sessionClient.follow);

    // 2.Act
    renderPage();

    // 3.Assert
    expect(await screen.findByText(error)).toBeInTheDocument();
    expect(screen.queryByText(i18n.t(emptyKey))).toBeNull();
  });

  it('testRetryingAFailedAvailabilityLoadShowsTheCalendar', async () => {
    // 1.Arrange
    answerWithTwoCars();
    vi.mocked(sessionClient.get).mockRejectedValueOnce(new ApiError(500));
    renderPage();
    const retry = await screen.findByRole('button', { name: 'Reintentar' });

    // 2.Act
    fireEvent.click(retry);

    // 3.Assert
    await waitFor(() => expect(pickupDate()).toBe(''));
  });

  it.each([
    ['ThePreviewAsksForTheReviewsItShows', '/cars/999999', 4],
    ['TheListAsksForAWholePage', '/cars/999999?reviewsView=list', 6],
  ])('test%s', async (_name, entry, shown) => {
    // 1.Arrange
    answerWithTenReviews();
    renderPage(entry);

    // 2.Act
    const reviews = await screen.findAllByText(/^Reseña \d+$/);

    // 3.Assert
    expect(reviews).toHaveLength(shown);
  });

  it('testTheReviewsStayOnScreenWhileTheListLoads', async () => {
    // 1.Arrange — the list never arrives
    answerWithTenReviews();
    renderPage();
    await screen.findByText('Reseña 1');
    vi.mocked(sessionClient.follow).mockImplementation(() => new Promise(() => {}));
    const toggle = document.querySelector<HTMLAnchorElement>('a[href*="reviewsView=list"]');

    // 2.Act
    fireEvent.click(toggle as HTMLAnchorElement);

    // 3.Assert
    await waitFor(() => expect(document.querySelector('a[href*="reviewsView=carousel"]')).not.toBeNull());
    expect(screen.getByText('Reseña 1')).toBeInTheDocument();
  });
});
