import { useTranslation } from 'react-i18next';

/** The orders of the search, with the texts of {@code SortBar}. */
const SORT_OPTIONS = [
  ['date,desc', 'search.sort.dateDesc'],
  ['date,asc', 'search.sort.dateAsc'],
  ['price,asc', 'search.sort.priceAsc'],
  ['price,desc', 'search.sort.priceDesc'],
  ['rating,desc', 'search.sort.ratingDesc'],
  ['rating,asc', 'search.sort.ratingAsc'],
] as const;

export interface SortSelectProps {
  /** The order in the URL's form ({@code price,asc}). */
  value: string;
  onChange: (urlSort: string) => void;
}

/** Native select of the search order; its visible label hides on phones, the accessible name stays. */
export default function SortSelect({ value, onChange }: SortSelectProps) {
  const { t } = useTranslation();
  return (
    <div className="ry-search-sort d-flex align-items-center">
      <label className="ry-search-muted" htmlFor="search-sort">
        {t('search.sort.label')}
      </label>
      <select
        id="search-sort"
        className="form-select ry-search-sort__select"
        aria-label={t('search.sort.label')}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      >
        {SORT_OPTIONS.map(([sort, labelKey]) => (
          <option key={sort} value={sort}>
            {t(labelKey)}
          </option>
        ))}
      </select>
    </div>
  );
}
