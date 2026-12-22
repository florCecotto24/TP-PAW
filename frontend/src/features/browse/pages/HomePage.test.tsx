import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { formatCurrency } from '../../../api/format';
import HomePage from './HomePage';
import type { CarSummaryDto } from '../types';

function car(id: number, brandName: string, modelName: string, dayPrice: number): CarSummaryDto {
  return {
    brandName,
    modelName,
    dayPrice,
    year: 2021,
    links: { self: `/api/cars/${id}` },
  } as CarSummaryDto;
}

function loaded(items: CarSummaryDto[], next?: string) {
  return { isLoading: false, isError: false, isSuccess: true, data: { items, page: { total: 12, next } } };
}

/** What `useCheapestCars` returns for each 0-based page. */
const cars = vi.hoisted(() => ({ cheapest: {} as Record<number, unknown> }));

vi.mock('../components/BrowseCarCard', () => ({
  default: ({ car: c }: { car: CarSummaryDto }) => <div>{`card ${c.modelName}`}</div>,
}));
vi.mock('../hooks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks')>();
  return {
    ...actual,
    useCheapestCars: (page = 0) => cars.cheapest[page] ?? loaded([]),
    useRecentCars: () => loaded([]),
    useNeighborhoods: () => ({ data: [] }),
  };
});

/** The app at {@code entry}: the home at "/", the current location, Back, and "/search". */
function renderAt(entry: string) {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route path="/" element={<Harness />} />
        <Route path="/search" element={<Location />} />
      </Routes>
    </MemoryRouter>,
  );
}

function Location() {
  const location = useLocation();
  return <output aria-label="location">{`${location.pathname}${location.search}`}</output>;
}

function Harness() {
  const navigate = useNavigate();
  return (
    <>
      <Location />
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <HomePage />
    </>
  );
}

function currentLocation(): string {
  return screen.getByLabelText('location').textContent ?? '';
}

describe('HomePage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    cars.cheapest = {
      0: loaded([car(7, 'Toyota', 'Yaris', 38500), car(8, 'Fiat', 'Cronos', 41000)], '/api/cars?page=2'),
      1: loaded([car(9, 'Ford', 'Ka', 45000)]),
    };
  });

  afterEach(() => {
    cleanup();
  });

  it('testHeroCardShowsCheapestCar', () => {
    // 1.Arrange — the cheapest page starts with the Yaris

    // 2.Act
    renderAt('/');

    // 3.Assert — the floating card is the first car, with its own price
    const card = screen.getByRole('link', { name: /Toyota Yaris/ });
    expect(card.getAttribute('href')).toMatch(/^\/cars\/7\b/);
    expect(within(card).getByText(formatCurrency(38500))).toBeInTheDocument();
  });

  it('testHeroCardHiddenWithoutCars', () => {
    // 1.Arrange
    cars.cheapest = { 0: loaded([]) };

    // 2.Act
    renderAt('/');

    // 3.Assert — no car, no card (and never made-up numbers)
    expect(screen.queryByText(/\/ día/)).not.toBeInTheDocument();
  });

  it('testSearchFromHomeGoesToSearchWithQuery', () => {
    // 1.Arrange
    renderAt('/');
    fireEvent.change(screen.getByLabelText('Buscar por marca, modelo o ubicación'), {
      target: { value: 'yaris' },
    });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }));

    // 3.Assert
    expect(currentLocation()).toBe('/search?query=yaris');
  });

  it('testCarouselNextPageAddsHistoryEntry', () => {
    // 1.Arrange
    renderAt('/');
    const section = screen.getByRole('region', { name: 'Los más económicos' });
    fireEvent.click(within(section).getByRole('button', { name: 'Página siguiente' }));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — the page change was its own history entry
    expect(currentLocation()).toBe('/');
  });

  it('testCarouselNextPageWritesPageToUrl', () => {
    // 1.Arrange
    renderAt('/');
    const section = screen.getByRole('region', { name: 'Los más económicos' });

    // 2.Act
    fireEvent.click(within(section).getByRole('button', { name: 'Página siguiente' }));

    // 3.Assert
    expect(currentLocation()).toBe('/?cheapestPage=1');
  });

  it('testHeroCardKeepsFirstPageCarOnLaterPage', () => {
    // 1.Arrange — the section is on page 2, whose first car is the Ka

    // 2.Act
    renderAt('/?cheapestPage=1');

    // 3.Assert — the hero still shows the cheapest car overall
    expect(screen.getByRole('link', { name: /Toyota Yaris/ })).toBeInTheDocument();
  });

  it('testSectionShowsPageFromUrl', () => {
    // 1.Arrange
    renderAt('/?cheapestPage=1');

    // 2.Act
    const section = screen.getByRole('region', { name: 'Los más económicos' });

    // 3.Assert
    expect(within(section).getByText('card Ka')).toBeInTheDocument();
    expect(within(section).getByText('Página 2 de 3')).toBeInTheDocument();
  });

  it('testPageBeyondLastIsClampedInUrl', () => {
    // 1.Arrange — 12 cars, 4 per page: the last page is index 2
    cars.cheapest = { 9: loaded([]) };

    // 2.Act
    renderAt('/?cheapestPage=9');

    // 3.Assert
    expect(currentLocation()).toBe('/?cheapestPage=2');
  });
});
