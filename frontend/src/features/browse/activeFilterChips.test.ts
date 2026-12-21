import { beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../i18n';
import { activeFilterChips, type ActiveFilterCatalogs, type ActiveFilterText } from './activeFilterChips';
import { parseFilters } from './searchFilters';

const CATALOGS: ActiveFilterCatalogs = {
  neighborhoods: [
    { id: 3, name: 'Palermo' },
    { id: 7, name: 'Belgrano' },
  ],
  category: [{ key: 'suv', label: 'SUV' }],
  transmission: [{ key: 'manual', label: 'Manual' }],
  powertrain: [
    { key: 'gasoline', label: 'Nafta' },
    { key: 'hybrid', label: 'Híbrido' },
  ],
  rating: [{ key: '4', label: '4 o más' }],
  priceMarket: [{ key: 'below_market', label: 'Por debajo del mercado' }],
};

function text(): ActiveFilterText {
  return {
    t: i18n.t.bind(i18n),
    language: 'es',
    formatPrice: (value) => `$${value}`,
  };
}

function chipsOf(query: string) {
  return activeFilterChips(parseFilters(new URLSearchParams(query)), CATALOGS, text());
}

describe('activeFilterChips', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  it('testOneChipPerPowertrainValue', () => {
    // 1.Arrange
    const query = 'powertrain=gasoline&powertrain=hybrid';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips.map((chip) => chip.label)).toEqual(['Nafta', 'Híbrido']);
  });

  it('testRemovingAPowertrainKeepsTheOtherValues', () => {
    // 1.Arrange
    const chips = chipsOf('query=fiat&powertrain=gasoline&powertrain=hybrid&sort=price,asc');

    // 2.Act
    const search = chips.find((chip) => chip.label === 'Nafta')?.search.toString();

    // 3.Assert
    expect(search).toBe('query=fiat&powertrain=hybrid&sort=price%2Casc');
  });

  it('testNeighborhoodChipShowsItsName', () => {
    // 1.Arrange
    const query = 'neighborhoodId=7';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips[0]).toMatchObject({ label: 'Belgrano', icon: 'bi-geo-alt' });
  });

  it('testDatesMakeOneChipThatDropsBoth', () => {
    // 1.Arrange
    const chips = chipsOf('from=2027-01-08&until=2027-01-11&category=suv');

    // 2.Act
    const dates = chips.find((chip) => chip.key === 'dates');

    // 3.Assert
    expect(dates?.search.toString()).toBe('category=suv');
  });

  it('testDatesChipShowsDayAndMonth', () => {
    // 1.Arrange
    const query = 'from=2027-01-08&until=2027-01-11';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips[0].label).toMatch(/^8 ene.? – 11 ene.?$/);
  });

  it('testFlexibleMonthChipDropsTheFlexibleSearch', () => {
    // 1.Arrange
    const chips = chipsOf('flexible=true&flexMonth=2027-02&flexDays=5&transmission=manual');

    // 2.Act
    const flexible = chips.find((chip) => chip.key === 'flexible');

    // 3.Assert
    expect(flexible?.search.toString()).toBe('transmission=manual');
  });

  it('testFlexibleMonthChipNamesMonthAndDays', () => {
    // 1.Arrange
    const query = 'flexible=true&flexMonth=2027-02&flexDays=5';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips[0].label).toBe('Febrero 2027 · 5 días');
  });

  it('testPriceRangeIsOneChip', () => {
    // 1.Arrange
    const query = 'priceMin=10000&priceMax=50000';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips.map((chip) => chip.label)).toEqual(['$10000 – $50000 por día']);
  });

  it('testRatingAndMarketUseTheirOptionLabels', () => {
    // 1.Arrange
    const query = 'rating=4&priceMarket=below_market';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips.map((chip) => chip.label)).toEqual(['4 o más', 'Por debajo del mercado']);
  });

  it('testQueryTextIsNotAChip', () => {
    // 1.Arrange
    const query = 'query=fiat';

    // 2.Act
    const chips = chipsOf(query);

    // 3.Assert
    expect(chips).toEqual([]);
  });
});
