import type { FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { ExploreFilterDropdown } from '../../../components/ryden';
import PriceFilterDropdown from '../../../components/ryden/search/PriceFilterDropdown';
import { useUrlDraft } from '../../../components/ryden/search/useUrlDraft';
import { paths } from '../../../routes/paths';
import { myCarsFilterOptions, type MyCarsFilters } from '../myCarsFilters';

export interface MyCarsFilterFormProps {
  filters: MyCarsFilters;
  showClear: boolean;
  onChange: (filters: MyCarsFilters) => void;
}

const MULTI_FILTERS = {
  listingStatus: 'status',
  category: 'category',
  transmission: 'transmission',
  powertrain: 'powertrain',
  rating: 'rating',
} as const;

export default function MyCarsFilterForm({ filters, showClear, onChange }: MyCarsFilterFormProps) {
  const { t } = useTranslation();
  const options = myCarsFilterOptions(t);
  const [query, setQuery] = useUrlDraft(filters.q ?? '');

  const onSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    onChange({ ...filters, q: query.trim() || undefined });
  };

  const onMultiChange = (param: string, values: string[]) =>
    onChange({
      ...filters,
      [MULTI_FILTERS[param as keyof typeof MULTI_FILTERS]]: values.length ? values : undefined,
    });

  return (
    <div className="mb-4">
      <form
        id="myListingsFilterForm"
        className="d-flex justify-content-center mb-3"
        method="get"
        action={paths.myCars}
        onSubmit={onSubmit}
      >
        <div className="d-flex align-items-center gap-2 w-100" style={{ maxWidth: 600 }}>
          <div className="d-flex align-items-center ryden-search-pill rounded-4 px-3 py-1 flex-grow-1 gap-2">
            <i className="bi bi-search text-secondary flex-shrink-0" aria-hidden="true"></i>
            <input
              type="search"
              className="form-control"
              id="myListings_q"
              name="q"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={t('myCars.filter.query.placeholder')}
            />
          </div>
          <button type="submit" className="btn btn-primary rounded-3 flex-shrink-0">
            {t('myCars.filter.search')}
          </button>
          {showClear ? (
            <Link to={paths.myCars} className="btn btn-outline-secondary flex-shrink-0">
              {t('search.filters.clear')}
            </Link>
          ) : null}
        </div>
      </form>

      <div className="d-flex justify-content-center">
        <div className="d-flex flex-wrap align-items-center justify-content-center gap-0 pt-1">
          <ExploreFilterDropdown
            filterLabel={t('myCars.filter.status')}
            paramName="listingStatus"
            ariaGroup="lst-status"
            options={options.status}
            selectedKeys={filters.status ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.category.label')}
            paramName="category"
            ariaGroup="lst-category"
            options={options.category}
            selectedKeys={filters.category ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.transmission.label')}
            paramName="transmission"
            ariaGroup="lst-transmission"
            options={options.transmission}
            selectedKeys={filters.transmission ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.powertrain.label')}
            paramName="powertrain"
            ariaGroup="lst-powertrain"
            options={options.powertrain}
            selectedKeys={filters.powertrain ?? []}
            onChange={onMultiChange}
          />
          <PriceFilterDropdown
            idPrefix="myListings"
            priceMin={filters.priceMin}
            priceMax={filters.priceMax}
            onApply={(priceMin, priceMax) => onChange({ ...filters, priceMin, priceMax })}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.rating')}
            paramName="rating"
            ariaGroup="lst-rating"
            options={options.rating}
            selectedKeys={filters.rating ?? []}
            onChange={onMultiChange}
          />
        </div>
      </div>
    </div>
  );
}
