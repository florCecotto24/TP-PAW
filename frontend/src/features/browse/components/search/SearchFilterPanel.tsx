import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { FilterChip, NeighborhoodPicker, type ExploreFilterOption } from '../../../../components/ryden';
import type { ActiveFilterCatalogs } from '../../activeFilterChips';
import type { SearchFilters } from '../../searchFilters';
import PriceRangeFields from './PriceRangeFields';

type ChipFilter = 'category' | 'transmission' | 'powertrain' | 'rating' | 'priceMarket';

export interface SearchFilterPanelProps {
  /** Prefix of the ids: the panel and the phone drawer can both be in the page. */
  idPrefix: string;
  /** The applied filters, read from the URL. */
  filters: SearchFilters;
  catalogs: ActiveFilterCatalogs;
  /** Applies the filters at once (a new history entry). */
  onChange: (next: SearchFilters) => void;
  /** Next to the title: the drawer's close button. */
  headerAction?: ReactNode;
  /** After the last group: the drawer's "Ver N autos". */
  footer?: ReactNode;
}

interface ChipGroupProps {
  legend: string;
  options: readonly ExploreFilterOption[];
  selected: readonly string[];
  onToggle: (key: string) => void;
  lead?: ReactNode;
}

function ChipGroup({ legend, options, selected, onToggle, lead }: ChipGroupProps) {
  return (
    <fieldset>
      <legend className="ry-filter-group__legend">{legend}</legend>
      <div className="d-flex flex-wrap gap-2">
        {options.map((option) => (
          <FilterChip
            key={option.key}
            label={option.label}
            pressed={selected.includes(option.key)}
            onToggle={() => onToggle(option.key)}
            lead={lead}
          />
        ))}
      </div>
    </fieldset>
  );
}

/** The search filters: every change applies at once, and what is on comes only from {@code filters}. */
export default function SearchFilterPanel({
  idPrefix,
  filters,
  catalogs,
  onChange,
  headerAction,
  footer,
}: SearchFilterPanelProps) {
  const { t } = useTranslation();

  const toggle = (name: ChipFilter, key: string) => {
    const current: readonly string[] = filters[name] ?? [];
    const next = current.includes(key) ? current.filter((value) => value !== key) : [...current, key];
    onChange({ ...filters, [name]: next.length ? next : undefined });
  };

  const onNeighborhoodChange = (ids: Array<number | string>) => {
    const next = ids.map(Number).filter((id) => Number.isInteger(id) && id > 0);
    onChange({ ...filters, neighborhoodIds: next.length ? next : undefined });
  };

  const group = (name: ChipFilter, legend: string, lead?: ReactNode) => (
    <ChipGroup
      legend={legend}
      options={catalogs[name]}
      selected={filters[name] ?? []}
      onToggle={(key) => toggle(name, key)}
      lead={lead}
    />
  );

  return (
    <>
      <div className="d-flex align-items-center justify-content-between gap-2">
        <h2 className="ry-filter-panel__title fw-bold" id={`${idPrefix}-title`}>
          {t('search.panel.title')}
        </h2>
        {headerAction}
      </div>
      <div className="d-flex flex-column gap-2">
        <label className="ry-filter-group__legend mb-0" htmlFor={`nb_dd_btn_${idPrefix}`}>
          {t('search.filter.neighborhood.label')}
        </label>
        <NeighborhoodPicker
          pickerId={idPrefix}
          neighborhoodList={[...catalogs.neighborhoods]}
          anyLabel={t('search.filter.neighborhood.any')}
          searchPlaceholder={t('search.filter.neighborhood.search')}
          selectFieldLabel={t('search.filter.neighborhood.label')}
          toggleAriaLabel={t('search.filter.neighborhood.label')}
          allowMultiple
          selectedNeighborhoodIds={filters.neighborhoodIds ?? []}
          onSelectionChange={onNeighborhoodChange}
        />
      </div>
      <hr />
      {group('category', t('search.filter.category.label'))}
      <hr />
      {group('transmission', t('search.filter.transmission.label'))}
      <hr />
      {group('powertrain', t('search.panel.powertrain'))}
      <hr />
      <PriceRangeFields
        idPrefix={idPrefix}
        priceMin={filters.priceMin}
        priceMax={filters.priceMax}
        onApply={(priceMin, priceMax) => onChange({ ...filters, priceMin, priceMax })}
      />
      <hr />
      {group(
        'rating',
        t('search.filter.rating'),
        <i className="bi bi-star-fill ry-star" aria-hidden="true"></i>,
      )}
      <hr />
      {group('priceMarket', t('search.panel.priceMarket'))}
      {footer}
    </>
  );
}
