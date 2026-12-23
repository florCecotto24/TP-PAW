import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { PageLinks, UserDto } from '../../../api/types';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import MyReservationsPage from './MyReservationsPage';

/**
 * With `pastTheEnd` the hooks are the real ones, and the API answers every page with a 204 that has these links,
 * or fails with `failure`. `carFailure` makes the car of the owner's list fail to load.
 */
const api = vi.hoisted(() => ({
  pastTheEnd: null as PageLinks | null,
  failure: null as Error | null,
  carFailure: null as Error | null,
}));

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  listReservations: async () => {
    if (api.failure) throw api.failure;
    return { data: undefined, status: 204, page: api.pastTheEnd, headers: new Headers() };
  },
}));

vi.mock('../hooks/useOwnerReservationsPage', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks/useOwnerReservationsPage')>();
  return {
    ...actual,
    useOwnerReservationsPage: (...args: Parameters<typeof actual.useOwnerReservationsPage>) => (api.pastTheEnd
      ? actual.useOwnerReservationsPage(...args)
      : {
        isPending: false, isSuccess: true, isFetching: false, isError: false,
        data: { items: [], total: 0, totalPages: 1 },
      }),
  };
});

vi.mock('../hooks/useRiderReservationsPage', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks/useRiderReservationsPage')>();
  return {
    ...actual,
    useRiderReservationsPage: (...args: Parameters<typeof actual.useRiderReservationsPage>) => (api.pastTheEnd
      ? actual.useRiderReservationsPage(...args)
      : {
        isPending: false, isSuccess: true, isFetching: false, isError: false,
        data: { items: [{ links: { self: '/reservations/1' } }], total: 1, totalPages: 1 },
      }),
  };
});

vi.mock('../components/ReservationListCard', () => ({ default: () => <div>reservation</div> }));

vi.mock('../../browse/hooks', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../browse/hooks')>()),
  useCar: () => (api.carFailure
    ? { isError: true, error: api.carFailure }
    : { isError: false, data: { brandName: 'Fiat', modelName: 'Cronos', links: { self: '/cars/9' } } }),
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
function ListHarness({ scope }: { scope?: 'owner' }) {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <MyReservationsPage scope={scope} />
    </>
  );
}

function renderList(entry: string, scope?: 'owner') {
  const path = scope === 'owner' ? '/my-cars/reservations' : '/my-reservations';
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path={path} element={<ListHarness scope={scope} />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function queryField(): HTMLInputElement {
  return screen.getByRole('searchbox', { name: i18n.t('myCars.filter.query.placeholder') }) as HTMLInputElement;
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
    api.pastTheEnd = null;
    api.failure = null;
    api.carFailure = null;
    useSessionStore.setState({ currentUserUri: null, currentUser: null });
  });

  it('testEmptyReservationsShowsEmptyState', () => {
    // 1.Arrange / 2.Act
    renderCarReservations();

    // 3.Assert
    expect(screen.getByRole('heading', { name: i18n.t('res.list.ownerCarEmpty.title') })).toBeInTheDocument();
    expect(screen.getByText(i18n.t('res.list.ownerCarEmpty.description'))).toBeInTheDocument();
  });

  it.each<[string, 'owner' | undefined, string]>([
    ['rider', undefined, '/my-reservations'],
    ['owner', 'owner', '/my-cars/reservations'],
  ])('testNoHeadingLevelIsSkipped %s', (_case, scope, entry) => {
    // 1.Arrange / 2.Act
    renderList(entry, scope);

    // 3.Assert
    const levels = screen.getAllByRole('heading').map((heading) => Number(heading.tagName.slice(1)));
    expect(levels[0]).toBe(1);
    expect(levels.every((level, i) => i === 0 || level <= levels[i - 1] + 1)).toBe(true);
  });

  it('testAFailedListIsNotShownAsEmpty', async () => {
    // 1.Arrange
    api.pastTheEnd = {};
    api.failure = new Error('down');
    useSessionStore.setState({ currentUser: { links: { self: '/users/5', reservations: '/reservations' } } as UserDto });

    // 2.Act
    renderList('/my-reservations');

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.list.error'))).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: i18n.t('myReservations.empty.title') })).not.toBeInTheDocument();
  });

  it('testAListWaitingForTheAccountShowsTheLoading', () => {
    // 1.Arrange — after a reload the account, which has the link of the list, is still on its way
    api.pastTheEnd = {};

    // 2.Act
    renderList('/my-reservations');

    // 3.Assert
    expect(screen.getByText(i18n.t('app.loading'))).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: i18n.t('myReservations.empty.title') })).not.toBeInTheDocument();
  });

  it('testACarThatFailsToLoadShowsTheErrorInsteadOfAnEmptyList', () => {
    // 1.Arrange
    api.pastTheEnd = {};
    api.carFailure = new Error('gone');
    useSessionStore.setState({
      currentUser: { links: { self: '/users/5', 'owned-reservations': '/reservations' } } as UserDto,
    });

    // 2.Act
    renderCarReservations();

    // 3.Assert
    expect(screen.getByText(i18n.t('res.list.error'))).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: i18n.t('res.list.ownerCarEmpty.title') })).not.toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it.each<[string, 'owner' | undefined, PageLinks, string, string]>([
    ['rider', undefined, { last: '/reservations?page=2&pageSize=6' }, '/my-reservations?q=fiat&riderPage=9', '?q=fiat&riderPage=1'],
    ['rider without reservations', undefined, {}, '/my-reservations?q=fiat&riderPage=9', '?q=fiat'],
    ['owner', 'owner', { last: '/reservations?page=2&pageSize=6' }, '/my-cars/reservations?ownerQ=fiat&page=9', '?ownerQ=fiat&page=1'],
    ['owner without reservations', 'owner', {}, '/my-cars/reservations?ownerQ=fiat&page=9', '?ownerQ=fiat'],
  ])('testAPagePastTheEndGoesToTheLastOne %s', async (_case, scope, links, entry, url) => {
    // 1.Arrange — past the end the API answers 204, without a total
    api.pastTheEnd = links;
    useSessionStore.setState({
      currentUser: { links: { self: '/users/5', reservations: '/reservations', 'owned-reservations': '/reservations' } } as UserDto,
    });

    // 2.Act
    renderList(entry, scope);

    // 3.Assert
    await waitFor(() => expect(currentUrl()).toBe(url), { timeout: 3000 });
  });

  it('testTickingAStatusIsOneHistoryEntry', () => {
    // 1.Arrange
    renderList('/my-reservations?sort=price,asc');
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('enum.reservation.status.pending') }));
    const applied = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — applied without "Buscar", as its own history entry
    expect([applied, currentUrl()]).toEqual(['?riderStatus=pending&sort=price%2Casc&riderPage=0', '?sort=price,asc']);
  });

  it('testTypedTextAppliesWithTheSearchButton', () => {
    // 1.Arrange
    renderList('/my-reservations?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });
    const beforeApply = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('myCars.filter.search') }));

    // 3.Assert
    expect([beforeApply, currentUrl()]).toEqual(['?q=fiat', '?q=ford&riderPage=0']);
  });

  it('testEnterInTheQuerySubmitsTheForm', () => {
    // 1.Arrange
    renderList('/my-reservations?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });

    // 2.Act
    fireEvent.submit(queryField().form as HTMLFormElement);

    // 3.Assert
    expect(currentUrl()).toBe('?q=ford&riderPage=0');
  });

  it('testBackShowsTheQueryOfTheUrlNotTheUnappliedText', () => {
    // 1.Arrange
    renderList('/my-reservations?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });
    fireEvent.click(screen.getByRole('button', { name: i18n.t('myCars.filter.search') }));
    fireEvent.change(queryField(), { target: { value: 'unapplied' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert
    expect([currentUrl(), queryField().value]).toEqual(['?q=fiat', 'fiat']);
  });

  it('testAnotherFilterDropsTheUnappliedText', () => {
    // 1.Arrange
    renderList('/my-reservations?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'unapplied' } });

    // 2.Act
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('enum.reservation.status.pending') }));

    // 3.Assert
    expect(queryField().value).toBe('fiat');
  });

  it.each<[string, 'owner' | undefined, string]>([
    ['rider', undefined, '/my-reservations'],
    ['owner', 'owner', '/my-cars/reservations?ownerStatus=pending'],
  ])('testThePriceFilterSaysItIsTheTotalOfTheReservation %s', (_case, scope, entry) => {
    // 1.Arrange / 2.Act
    renderList(entry, scope);

    // 3.Assert
    expect(screen.getByText(i18n.t('res.list.priceLegend'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('search.panel.priceLegend'))).not.toBeInTheDocument();
  });

  it('testOwnerViewAddsOneHistoryEntryPerChange', () => {
    // 1.Arrange
    renderList('/my-cars/reservations?ownerStatus=pending', 'owner');
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('enum.reservation.status.accepted') }));
    const applied = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert
    expect([applied, currentUrl()]).toEqual([
      '?ownerStatus=pending&ownerStatus=accepted&page=0',
      '?ownerStatus=pending',
    ]);
  });
});
