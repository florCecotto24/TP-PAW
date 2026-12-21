import { cleanup, fireEvent, render, screen } from '@testing-library/react';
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

vi.mock('../components/ExploreSearchForm', () => ({ default: () => null }));
vi.mock('../components/BrowseCarCard', () => ({ default: () => <div>car</div> }));
vi.mock('../hooks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks')>();
  return {
    ...actual,
    useSearchCarsPage: () => search.state,
  };
});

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
  });

  afterEach(() => {
    cleanup();
  });

  it('testBackUndoesASortChange', async () => {
    // 1.Arrange
    render(
      <MemoryRouter initialEntries={['/search?q=fiat']}>
        <Routes>
          <Route path="/search" element={<Harness />} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Precio: menor a mayor' }));
    expect(screen.getByLabelText('url').textContent).toContain('sort=');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — the sort change was its own history entry
    expect(screen.getByLabelText('url')).toHaveTextContent('?q=fiat');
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
    expect(screen.queryByRole('heading', { level: 2 })).not.toBeInTheDocument();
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
    expect(screen.queryByRole('heading', { level: 2 })).not.toBeInTheDocument();
    expect(screen.queryByText(/autos? disponibles?/i)).not.toBeInTheDocument();
  });
});
