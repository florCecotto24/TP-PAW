import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import SearchPage from './SearchPage';

const LOADED = {
  isLoading: false,
  isError: false,
  data: { items: [{ links: { self: '/cars/1' } }], page: { total: 1 } },
};

/** What `useSearchCarsPage` returns in each test. */
const search = vi.hoisted(() => ({ state: {} as Record<string, unknown> }));
const bar = vi.hoisted(() => ({ real: false }));

vi.mock('../components/ExploreSearchForm', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../components/ExploreSearchForm')>();
  const Real = actual.default;
  return { default: (props: React.ComponentProps<typeof Real>) => (bar.real ? <Real {...props} /> : null) };
});
vi.mock('../components/BrowseCarCard', () => ({ default: () => <div>car</div> }));
vi.mock('../hooks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks')>();
  return {
    ...actual,
    useSearchCarsPage: () => search.state,
    useNeighborhoods: () => ({ data: [] }),
  };
});

// jsdom has no matchMedia: the filter drawer (an offcanvas) asks for its breakpoint.
function stubMatchMedia() {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }));
}

/** The search page at {@code entry}, with the current URL and the browser's Back. */
function renderAt(entry: string) {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route path="/search" element={<Harness />} />
      </Routes>
    </MemoryRouter>,
  );
}

function currentUrl(): string {
  return screen.getByLabelText('url').textContent ?? '';
}

/** Shows the current URL and offers the browser's Back. */
function Harness() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <SearchPage />
    </>
  );
}

describe('SearchPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    search.state = LOADED;
    bar.real = false;
    stubMatchMedia();
  });

  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('testBackUndoesASortChange', () => {
    // 1.Arrange
    renderAt('/search?q=fiat');
    fireEvent.change(screen.getByRole('combobox', { name: 'Ordenar por' }), {
      target: { value: 'price,asc' },
    });
    const sorted = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — the sort change was its own history entry
    expect(sorted).toContain('sort=price%2Casc');
    expect(currentUrl()).toBe('?q=fiat');
  });

  it.each([
    ['the last page', { last: '/cars?page=2&pageSize=6' }, '?q=fiat&page=1'],
    ['the first page when there are no results', {}, '?q=fiat'],
  ])('testAPagePastTheEndGoesTo %s', async (_case, page, url) => {
    // 1.Arrange — past the end the API answers 204, without a total
    search.state = { isLoading: false, isError: false, isSuccess: true, isFetching: false, data: { items: [], page } };

    // 2.Act
    renderAt('/search?q=fiat&page=9');

    // 3.Assert
    await waitFor(() => expect(currentUrl()).toBe(url));
  });

  it('testNoCountWhileLoading', () => {
    // 1.Arrange
    search.state = { isLoading: true, isError: false, data: undefined };

    // 2.Act
    render(
      <MemoryRouter initialEntries={['/search']}>
        <SearchPage />
      </MemoryRouter>,
    );

    // 3.Assert — neither a count nor the empty state
    expect(screen.queryByText(/autos? disponibles?/i)).not.toBeInTheDocument();
    expect(screen.queryByText('Todavía no se publicó ningún auto')).not.toBeInTheDocument();
  });

  it('testResultsRangeSingular', () => {
    // 1.Arrange / 2.Act
    renderAt('/search');

    // 3.Assert
    expect(screen.getByText('Mostrando 1–1 de 1 resultado')).toBeInTheDocument();
  });

  it('testResultsRangeSingularInEnglish', async () => {
    // 1.Arrange
    await i18n.changeLanguage('en');
    try {
      // 2.Act
      renderAt('/search');

      // 3.Assert
      expect(screen.getByText('Showing 1–1 of 1 result')).toBeInTheDocument();
    } finally {
      await i18n.changeLanguage('es');
    }
  });

  it('testResultsRangePlural', () => {
    // 1.Arrange
    search.state = { ...LOADED, data: { ...LOADED.data, page: { total: 3 } } };

    // 2.Act
    renderAt('/search');

    // 3.Assert
    expect(screen.getByText(/^Mostrando 1–\d+ de 3 resultados$/)).toBeInTheDocument();
  });

  it('testErrorHidesEmptyState', () => {
    // 1.Arrange
    search.state = { isLoading: false, isError: true, data: undefined };

    // 2.Act
    render(
      <MemoryRouter initialEntries={['/search']}>
        <SearchPage />
      </MemoryRouter>,
    );

    // 3.Assert — only the error
    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText('Todavía no se publicó ningún auto')).not.toBeInTheDocument();
    expect(screen.queryByText(/autos? disponibles?/i)).not.toBeInTheDocument();
  });

  it('testTogglingAChipAddsAHistoryEntry', () => {
    // 1.Arrange
    renderAt('/search?query=fiat');
    fireEvent.click(screen.getByRole('button', { name: 'Nafta', pressed: false }));
    const filtered = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — Back undoes the chip alone
    expect(filtered).toContain('powertrain=gasoline');
    expect(currentUrl()).toBe('?query=fiat');
  });

  it('testRemovingAnActiveChipDropsItFromUrl', () => {
    // 1.Arrange
    renderAt('/search?powertrain=gasoline&powertrain=hybrid');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Quitar filtro: Nafta' }));

    // 3.Assert
    expect(currentUrl()).toBe('?powertrain=hybrid&page=0');
  });

  it('testPriceRangeIsOneHistoryEntry', () => {
    // 1.Arrange
    renderAt('/search?query=fiat');
    const minimum = screen.getByLabelText('Mínimo');
    const maximum = screen.getByLabelText('Máximo');

    // 2.Act — the minimum, then the maximum, then the focus leaves the pair
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.blur(minimum, { relatedTarget: maximum });
    fireEvent.change(maximum, { target: { value: '900' } });
    fireEvent.blur(maximum, { relatedTarget: null });
    const applied = currentUrl();
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — one entry: a single Back returns to the search before the range
    expect([applied, currentUrl()]).toEqual(['?query=fiat&priceMin=500&priceMax=900&page=0', '?query=fiat']);
  });

  it('testEscapeInDrawerAppliesTypedPrice', () => {
    // 1.Arrange
    renderAt('/search?query=fiat');
    fireEvent.click(screen.getByRole('button', { name: 'Filtros' }));
    const maximum = within(screen.getByRole('dialog')).getByLabelText('Máximo');
    maximum.focus();
    fireEvent.change(maximum, { target: { value: '900' } });

    // 2.Act
    fireEvent.keyDown(maximum, { key: 'Escape', code: 'Escape', keyCode: 27 });

    // 3.Assert
    expect(currentUrl()).toBe('?query=fiat&priceMax=900&page=0');
  });

  it('testClearFiltersDropsQueryAndDates', () => {
    // 1.Arrange
    renderAt('/search?query=fiat&from=2027-01-08&until=2027-01-11&powertrain=gasoline&sort=price,asc');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Limpiar filtros' }));

    // 3.Assert — query, dates, filters and order all go
    expect(currentUrl()).toBe('?page=0');
  });

  it('testPriceMinAboveMaxDoesNotApply', () => {
    // 1.Arrange
    renderAt('/search?priceMax=100');
    const minimum = screen.getByLabelText('Mínimo');

    // 2.Act
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.keyDown(minimum, { key: 'Enter' });

    // 3.Assert — the URL keeps its range and the field says why
    expect(currentUrl()).toBe('?priceMax=100');
    expect(screen.getByRole('alert')).toHaveTextContent('El máximo no puede ser menor que el mínimo.');
  });

  it('testSearchBarKeepsPanelFilters', () => {
    // 1.Arrange
    bar.real = true;
    renderAt('/search?powertrain=gasoline');

    // 2.Act
    fireEvent.change(screen.getByLabelText('Buscar por marca, modelo o ubicación'), {
      target: { value: 'fiat' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }));

    // 3.Assert — the panel's filter survives the bar's search
    expect(currentUrl()).toContain('powertrain=gasoline');
    expect(currentUrl()).toContain('query=fiat');
  });

  it('testSortOffersOnlyOrdersTheApiUnderstands', () => {
    // 1.Arrange
    renderAt('/search');
    const select = screen.getByRole('combobox', { name: 'Ordenar por' }) as HTMLSelectElement;
    const offered = Array.from(select.options).map((option) => option.value);

    // 2.Act — pick each offered order
    const kept = offered.map((sort) => {
      fireEvent.change(select, { target: { value: sort } });
      return select.value;
    });

    // 3.Assert — the select never snaps back to another order
    expect(offered).toEqual(['date,desc', 'price,asc', 'price,desc', 'rating,desc']);
    expect(kept).toEqual(offered);
  });
});
