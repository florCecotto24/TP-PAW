import type { ExploreFilterOption, NeighborhoodOption } from '../../components/ryden';
import { formatMonthYear, formatWallDay } from '../../i18n/dateFormat';
import { filtersToSearchParams, type SearchFilters } from './searchFilters';

/** The labels each filter value shows: the same catalogs the filter panel renders. */
export interface ActiveFilterCatalogs {
  neighborhoods: readonly NeighborhoodOption[];
  category: readonly ExploreFilterOption[];
  transmission: readonly ExploreFilterOption[];
  powertrain: readonly ExploreFilterOption[];
  rating: readonly ExploreFilterOption[];
  priceMarket: readonly ExploreFilterOption[];
}

export interface ActiveFilterText {
  t: (key: string, options?: Record<string, unknown>) => string;
  language: string;
  formatPrice: (value: number) => string;
}

/** One applied filter value: what the chip says and the search params of the URL without it. */
export interface ActiveFilterChipModel {
  key: string;
  label: string;
  /** Bootstrap Icons name without the {@code bi-} prefix. */
  icon?: string;
  search: URLSearchParams;
}

const VEHICLE_FILTERS = ['category', 'transmission', 'powertrain'] as const;

function labelOf(options: readonly ExploreFilterOption[], key: string): string {
  return options.find((option) => option.key === key)?.label ?? key;
}

function datesLabel(filters: SearchFilters, text: ActiveFilterText): string {
  const from = filters.from ? formatWallDay(filters.from, 'short', text.language) : '';
  const until = filters.until ? formatWallDay(filters.until, 'short', text.language) : '';
  if (from && until) return `${from} – ${until}`;
  if (from) return text.t('search.activeFilters.fromDate', { date: from });
  return text.t('search.activeFilters.untilDate', { date: until });
}

function flexibleLabel(filters: SearchFilters, text: ActiveFilterText): string {
  const month = formatMonthYear(filters.flexMonth ?? '', text.language);
  if (filters.flexDays == null) return month;
  return text.t('search.activeFilters.flexDays', {
    month,
    count: filters.flexDays,
  });
}

function priceLabel(filters: SearchFilters, text: ActiveFilterText): string {
  const { priceMin, priceMax } = filters;
  if (priceMin != null && priceMax != null) {
    return text.t('search.activeFilters.priceRange', {
      min: text.formatPrice(priceMin),
      max: text.formatPrice(priceMax),
    });
  }
  if (priceMin != null)
    return text.t('search.activeFilters.priceFrom', {
      min: text.formatPrice(priceMin),
    });
  return text.t('search.activeFilters.priceUpTo', {
    max: text.formatPrice(priceMax ?? 0),
  });
}

/**
 * One chip per applied value of the search (neighborhood, dates or flexible month, each category,
 * transmission, fuel, price range, rating and market position), each with the URL that drops it.
 * The query text is not a chip: it stays in the search bar.
 */
export function activeFilterChips(
  filters: SearchFilters,
  catalogs: ActiveFilterCatalogs,
  text: ActiveFilterText,
): ActiveFilterChipModel[] {
  const chips: ActiveFilterChipModel[] = [];
  const without = (key: string, label: string, remaining: SearchFilters, icon?: string) =>
    chips.push({ key, label, icon, search: filtersToSearchParams(remaining) });

  for (const id of filters.neighborhoodIds ?? []) {
    const name =
      catalogs.neighborhoods.find((n) => String(n.id) === String(id))?.name ??
      text.t('search.filter.neighborhood.label');
    const rest = filters.neighborhoodIds?.filter((other) => other !== id);
    without(
      `neighborhood-${id}`,
      name,
      { ...filters, neighborhoodIds: rest?.length ? rest : undefined },
      'bi-geo-alt',
    );
  }

  if (filters.flexible && filters.flexMonth) {
    without(
      'flexible',
      flexibleLabel(filters, text),
      {
        ...filters,
        flexible: undefined,
        flexMonth: undefined,
        flexDays: undefined,
      },
      'bi-calendar3',
    );
  } else if (filters.from || filters.until) {
    without(
      'dates',
      datesLabel(filters, text),
      { ...filters, from: undefined, until: undefined },
      'bi-calendar3',
    );
  }

  for (const name of VEHICLE_FILTERS) {
    const values: readonly string[] = filters[name] ?? [];
    for (const value of values) {
      const rest = values.filter((other) => other !== value);
      without(`${name}-${value}`, labelOf(catalogs[name], value), {
        ...filters,
        [name]: rest.length ? rest : undefined,
      });
    }
  }

  if (filters.priceMin != null || filters.priceMax != null) {
    without('price', priceLabel(filters, text), {
      ...filters,
      priceMin: undefined,
      priceMax: undefined,
    });
  }

  for (const value of filters.rating ?? []) {
    const rest = filters.rating?.filter((other) => other !== value) ?? [];
    without(
      `rating-${value}`,
      labelOf(catalogs.rating, value),
      {
        ...filters,
        rating: rest.length ? rest : undefined,
      },
      'bi-star-fill',
    );
  }

  for (const value of filters.priceMarket ?? []) {
    const rest = filters.priceMarket?.filter((other) => other !== value) ?? [];
    without(`priceMarket-${value}`, labelOf(catalogs.priceMarket, value), {
      ...filters,
      priceMarket: rest.length ? rest : undefined,
    });
  }

  return chips;
}
