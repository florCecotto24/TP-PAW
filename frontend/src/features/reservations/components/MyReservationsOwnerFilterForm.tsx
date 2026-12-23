import type { FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { ExploreFilterDropdown, PriceFilterDropdown } from '../../../components/ryden';
import { useUrlDraft } from '../../../components/ryden/search/useUrlDraft';
import { ownerReservationsCar, paths } from '../../../routes/paths';
import {
  ownerCarFilterOptions,
  type OwnerReservationFilters,
} from '../ownerReservationFilters';

export interface MyReservationsOwnerFilterFormProps {
  filters: OwnerReservationFilters;
  showClear: boolean;
  carId?: string | null;
  onChange: (filters: OwnerReservationFilters) => void;
}

type MultiFilter = 'ownerStatus' | 'ownerCategory' | 'ownerTransmission' | 'ownerPowertrain' | 'ownerRating';

export default function MyReservationsOwnerFilterForm({
  filters,
  showClear,
  carId,
  onChange,
}: MyReservationsOwnerFilterFormProps) {
  const { t } = useTranslation();
  const carOptions = ownerCarFilterOptions(t);
  const scopedToCar = carId != null && carId !== '';
  const listPath = scopedToCar ? ownerReservationsCar(carId) : paths.ownerReservations;
  const [query, setQuery] = useUrlDraft(filters.ownerQ ?? '');

  const onSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    onChange({ ...filters, ownerQ: query.trim() || undefined });
  };

  const onMultiChange = (param: string, values: string[]) =>
    onChange({ ...filters, [param as MultiFilter]: values.length ? values : undefined });

  return (
    <div className="mb-3">
      {!scopedToCar ? (
        <form
          id="ownerResAllFilterForm"
          className="d-flex justify-content-center mb-3"
          method="get"
          action={listPath}
          onSubmit={onSubmit}
        >
          <div className="d-flex align-items-center gap-2 w-100" style={{ maxWidth: 600 }}>
            <div className="d-flex align-items-center ryden-search-pill rounded-4 px-3 py-1 flex-grow-1 gap-2">
              <i className="bi bi-search text-secondary flex-shrink-0" aria-hidden="true"></i>
              <input
                type="search"
                className="form-control"
                id="ownerRes_q"
                name="ownerQ"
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
              <Link to={listPath} className="btn btn-outline-secondary flex-shrink-0">
                {t('search.filters.clear')}
              </Link>
            ) : null}
          </div>
        </form>
      ) : null}

      <div className="d-flex justify-content-center">
        <div className="d-flex flex-wrap align-items-center justify-content-center gap-0 pt-1">
          <ExploreFilterDropdown
            filterLabel={t('myReservations.filter.status')}
            paramName="ownerStatus"
            ariaGroup="own-status"
            options={carOptions.status}
            selectedKeys={filters.ownerStatus ?? []}
            onChange={onMultiChange}
          />
          {!scopedToCar ? (
            <>
              <ExploreFilterDropdown
                filterLabel={t('search.filter.category.label')}
                paramName="ownerCategory"
                ariaGroup="own-category"
                options={carOptions.category}
                selectedKeys={filters.ownerCategory ?? []}
                onChange={onMultiChange}
              />
              <ExploreFilterDropdown
                filterLabel={t('search.filter.transmission.label')}
                paramName="ownerTransmission"
                ariaGroup="own-transmission"
                options={carOptions.transmission}
                selectedKeys={filters.ownerTransmission ?? []}
                onChange={onMultiChange}
              />
              <ExploreFilterDropdown
                filterLabel={t('search.filter.powertrain.label')}
                paramName="ownerPowertrain"
                ariaGroup="own-powertrain"
                options={carOptions.powertrain}
                selectedKeys={filters.ownerPowertrain ?? []}
                onChange={onMultiChange}
              />
            </>
          ) : null}
          <PriceFilterDropdown
            idPrefix="ownerRes"
            priceMin={filters.ownerPriceMin}
            priceMax={filters.ownerPriceMax}
            legend={t('res.list.priceLegend')}
            onApply={(ownerPriceMin, ownerPriceMax) => onChange({ ...filters, ownerPriceMin, ownerPriceMax })}
          />
          <ExploreFilterDropdown
            filterLabel={t('search.filter.rating')}
            paramName="ownerRating"
            ariaGroup="own-rating"
            options={carOptions.rating}
            selectedKeys={filters.ownerRating ?? []}
            onChange={onMultiChange}
          />
          {scopedToCar && showClear ? (
            <Link to={listPath} className="btn btn-outline-secondary rounded-4 mx-1 my-1 flex-shrink-0">
              {t('search.filters.clear')}
            </Link>
          ) : null}
        </div>
      </div>
    </div>
  );
}
