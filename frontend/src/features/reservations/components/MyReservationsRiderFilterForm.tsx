import type { FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { ExploreFilterDropdown, PriceFilterDropdown } from '../../../components/ryden';
import { useUrlDraft } from '../../../components/ryden/search/useUrlDraft';
import { paths } from '../../../routes/paths';
import {
  riderCarFilterOptions,
  reservationStatusFilterOptions,
  type RiderReservationFilters,
} from '../riderReservationFilters';

export interface MyReservationsRiderFilterFormProps {
  filters: RiderReservationFilters;
  showClear: boolean;
  onChange: (filters: RiderReservationFilters) => void;
}

type MultiFilter = 'riderStatus' | 'category' | 'transmission' | 'powertrain' | 'rating';

export default function MyReservationsRiderFilterForm({
  filters,
  showClear,
  onChange,
}: MyReservationsRiderFilterFormProps) {
  const { t } = useTranslation();
  const carOptions = riderCarFilterOptions(t);
  const [query, setQuery] = useUrlDraft(filters.q ?? '');

  const onSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    onChange({ ...filters, q: query.trim() || undefined });
  };

  const onMultiChange = (param: string, values: string[]) =>
    onChange({ ...filters, [param as MultiFilter]: values.length ? values : undefined });

  return (
    <div className="mb-3">
      <form
        id="myReservationsRiderFilterForm"
        className="d-flex justify-content-center mb-3"
        method="get"
        action={paths.myReservations}
        onSubmit={onSubmit}
      >
        <div className="d-flex align-items-center gap-2 w-100" style={{ maxWidth: 600 }}>
          <div className="d-flex align-items-center ryden-search-pill rounded-4 px-3 py-1 flex-grow-1 gap-2">
            <i className="bi bi-search text-secondary flex-shrink-0" aria-hidden="true"></i>
            <input
              type="search"
              className="form-control"
              id="myReservations_q"
              name="q"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={t('myCars.filter.query.placeholder')}
              aria-label={t('myCars.filter.query.placeholder')}
            />
          </div>
          <button type="submit" className="btn btn-primary rounded-3 flex-shrink-0">
            {t('myCars.filter.search')}
          </button>
          {showClear ? (
            <Link to={paths.myReservations} className="btn btn-outline-secondary flex-shrink-0">
              {t('search.filters.clear')}
            </Link>
          ) : null}
        </div>
      </form>
      <div className="d-flex justify-content-center">
        <div className="d-flex flex-wrap align-items-center justify-content-center gap-0 pt-1">
          <ExploreFilterDropdown
            filterLabel={t('myReservations.filter.status')}
            paramName="riderStatus"
            ariaGroup="rider-status"
            options={reservationStatusFilterOptions(t)}
            selectedKeys={filters.riderStatus ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.category.label')}
            paramName="category"
            ariaGroup="rider-category"
            options={carOptions.category}
            selectedKeys={filters.category ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.transmission.label')}
            paramName="transmission"
            ariaGroup="rider-transmission"
            options={carOptions.transmission}
            selectedKeys={filters.transmission ?? []}
            onChange={onMultiChange}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.powertrain.label')}
            paramName="powertrain"
            ariaGroup="rider-powertrain"
            options={carOptions.powertrain}
            selectedKeys={filters.powertrain ?? []}
            onChange={onMultiChange}
          />
          <PriceFilterDropdown
            idPrefix="myReservations"
            priceMin={filters.priceMin}
            priceMax={filters.priceMax}
            legend={t('res.list.priceLegend')}
            onApply={(priceMin, priceMax) => onChange({ ...filters, priceMin, priceMax })}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.rating')}
            paramName="rating"
            ariaGroup="rider-rating"
            options={carOptions.rating}
            selectedKeys={filters.rating ?? []}
            onChange={onMultiChange}
          />
        </div>
      </div>
    </div>
  );
}
