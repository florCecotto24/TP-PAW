import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import CarCard from './CarCard';

function renderCard(reviewCount: number, minimumRentalDays: number, price: number | null = 38500) {
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <CarCard
        model="Cronos"
        brand="Fiat"
        price={price}
        year={2021}
        pricePeriod="day"
        ratingAvg={4.8}
        reviewCount={reviewCount}
        minimumRentalDays={minimumRentalDays}
        href="/cars/3"
      />
    </MemoryRouter>,
  );
}

describe('CarCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testRatingUsesDecimalCommaAndPluralReviews', () => {
    // 1.Arrange / 2.Act
    renderCard(12, 3);

    // 3.Assert
    expect(screen.getByText('4,8')).toBeInTheDocument();
    expect(screen.getByText('(12 reseñas)')).toBeInTheDocument();
  });

  it('testSingularReviewAndMinimumDay', () => {
    // 1.Arrange / 2.Act
    renderCard(1, 1);

    // 3.Assert
    expect(screen.getByText('(1 reseña)')).toBeInTheDocument();
    expect(screen.getByText('· Mínimo 1 día')).toBeInTheDocument();
  });

  it('testViewLinkNamesTheCar', () => {
    // 1.Arrange / 2.Act
    renderCard(0, 2);

    // 3.Assert
    expect(screen.getByRole('link', { name: 'Ver Fiat Cronos (2021)' })).toHaveAttribute('href', '/cars/3');
  });

  it('testTitleIsBrandAndModelInOneLine', () => {
    // 1.Arrange / 2.Act
    renderCard(0, 2);

    // 3.Assert
    expect(screen.getByRole('heading', { level: 3 })).toHaveTextContent(/^Fiat Cronos$/);
    expect(screen.getByText('2021')).toBeInTheDocument();
  });

  it('testCarWithoutPriceShowsNoPrice', () => {
    // 1.Arrange / 2.Act
    renderCard(0, 2, null);

    // 3.Assert
    expect(screen.queryByText(/desde/)).not.toBeInTheDocument();
    expect(screen.queryByText(/\$/)).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Ver Fiat Cronos (2021)' })).toBeInTheDocument();
  });
});
