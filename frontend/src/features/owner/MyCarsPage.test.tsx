import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyCarsPage from './MyCarsPage';

const paging = vi.hoisted(() => ({ total: 1 as number | undefined, totalPages: 1, pageSize: 6 }));

function carOf(id: number, modelName: string, model?: string) {
  return {
    brandName: 'Fiat',
    modelName,
    status: 'active',
    minimumRentalDays: 1,
    links: { self: `/cars/${id}`, ...(model ? { model } : {}) },
  };
}

let cars = [carOf(9, 'Cronos')];

vi.mock('./hooks', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./hooks')>()),
  useMyCarsPage: () => ({
    isLoading: false,
    isError: false,
    isSuccess: true,
    isFetching: false,
    data: {
      items: cars,
      ...paging,
    },
  }),
}));

/** Shows the current URL and offers the browser's Back. */
function Harness() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <MyCarsPage />
    </>
  );
}

function renderAt(entry: string) {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/my-cars" element={<Harness />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function currentUrl(): string {
  return screen.getByLabelText('url').textContent ?? '';
}

function queryField(): HTMLInputElement {
  return screen.getByRole('searchbox', { name: i18n.t('myCars.filter.query.placeholder') }) as HTMLInputElement;
}

describe('MyCarsPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({ currentUserUri: '/users/5' });
    Object.assign(paging, { total: 1, totalPages: 1, pageSize: 6 });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    cars = [carOf(9, 'Cronos')];
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testNoHeadingLevelIsSkipped', () => {
    // 1.Arrange / 2.Act
    renderAt('/my-cars');

    // 3.Assert
    const levels = screen.getAllByRole('heading').map((heading) => Number(heading.tagName.slice(1)));
    expect(levels[0]).toBe(1);
    expect(levels.every((level, i) => i === 0 || level <= levels[i - 1] + 1)).toBe(true);
  });

  it('testTheRangeAndThePagesUseTheSizeOfTheServer', () => {
    // 1.Arrange
    Object.assign(paging, { total: 13, totalPages: 3, pageSize: 6 });

    // 2.Act
    renderAt('/my-cars?page=1');

    // 3.Assert
    expect(screen.getByText(i18n.t('myCars.resultsRange', { from: 7, to: 12, count: 13 }))).toBeTruthy();
    expect(screen.getByRole('link', { name: i18n.t('pagination.pageAria', { page: 3 }) })).toBeTruthy();
  });

  it.each([
    ['the last page', 2, '?q=fiat&page=1'],
    ['the first page when there are no cars', 1, '?q=fiat'],
  ])('testAPagePastTheEndGoesTo %s', async (_case, totalPages, url) => {
    // 1.Arrange — past the end the API answers 204, without a total
    cars = [];
    Object.assign(paging, { total: undefined, totalPages });

    // 2.Act
    renderAt('/my-cars?q=fiat&page=9');

    // 3.Assert
    await waitFor(() => expect(currentUrl()).toBe(url));
  });

  it('testTickingAStatusIsOneHistoryEntry', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('owner.enums.status.paused') }));
    const applied = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — applied without "Buscar", as its own history entry
    expect([applied, currentUrl()]).toEqual(['?q=fiat&listingStatus=paused&page=0', '?q=fiat']);
  });

  it('testTypedTextAppliesWithTheSearchButton', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });
    const beforeApply = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('myCars.filter.search') }));

    // 3.Assert
    expect([beforeApply, currentUrl()]).toEqual(['?q=fiat', '?q=ford&page=0']);
  });

  it('testEnterInTheQuerySubmitsTheForm', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });

    // 2.Act
    fireEvent.submit(queryField().form as HTMLFormElement);

    // 3.Assert
    expect(currentUrl()).toBe('?q=ford&page=0');
  });

  it('testBackShowsTheQueryOfTheUrlNotTheUnappliedText', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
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
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'unapplied' } });

    // 2.Act
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('owner.enums.status.paused') }));

    // 3.Assert
    expect(queryField().value).toBe('fiat');
  });

  it('testTwoCarsOfAPendingModelShareOneReadOfIt', async () => {
    // 1.Arrange — the model is approved right after its first read, so a second one would not say pending
    cars = [carOf(9, 'Cronos', '/brands/1/models/7'), carOf(10, 'Cronos', '/brands/1/models/7')];
    let validated = false;
    vi.stubGlobal('fetch', async (url: string) => {
      if (!url.includes('/brands/1/models/7')) return new Response(null, { status: 404 });
      const model = { name: 'Cronos', validated };
      validated = true;
      return new Response(JSON.stringify(model), { status: 200 });
    });

    // 2.Act
    renderAt('/my-cars');

    // 3.Assert
    expect(await screen.findAllByText(i18n.t('owner.detail.modelPending'))).toHaveLength(2);
  });

  it('testAModelThatCannotBeReadLeavesItsRowWithoutTheNote', async () => {
    // 1.Arrange — one model was just deleted, the other one is pending
    cars = [carOf(9, 'Cronos', '/brands/1/models/7'), carOf(10, 'Toro', '/brands/1/models/8')];
    vi.stubGlobal('fetch', async (url: string) =>
      url.includes('/brands/1/models/7')
        ? new Response(JSON.stringify({ status: 404 }), { status: 404 })
        : new Response(JSON.stringify({ name: 'Toro', validated: false }), { status: 200 }));

    // 2.Act
    renderAt('/my-cars');

    // 3.Assert
    const note = await screen.findByText(i18n.t('owner.detail.modelPending'));
    expect(note.closest('a')).toHaveTextContent('Toro');
    expect(screen.getByRole('heading', { name: 'Fiat Cronos' })).toBeInTheDocument();
  });

  it('testACarWhoseModelWasRejectedStillHasAName', () => {
    // 1.Arrange
    cars = [{ ...carOf(9, ''), brandName: '' }];

    // 2.Act
    renderAt('/my-cars');

    // 3.Assert
    expect(screen.getByRole('heading', { name: 'Auto sin marca ni modelo' })).toBeInTheDocument();
  });
});
