import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import { SearchBar } from '../../../components/ryden';
import { paths } from '../../../routes/paths';
import { useSearchDatePickers } from '../hooks/useSearchDatePickers';
import { buildFlexMonthOptions } from '../flexibleSearch';
import FlexibleDateControls from './FlexibleDateControls';
import { filtersToSearchParams, type SearchFilters } from '../searchFilters';

export interface ExploreSearchFormProps {
  formId: string;
  formClass?: string;
  actionPath?: string;
  allowFlexibleSearch?: boolean;
  /** Initial values (e.g. from URL on /search). */
  initial?: SearchFilters;
  /** If set, it does not navigate: it hands the filters to the caller (the search page). */
  onApply?: (filters: SearchFilters) => void;
}

const EMPTY_INITIAL: SearchFilters = {};

/**
 * The search bar of the home and the search page: query and dates, exact or flexible.
 * "Buscar" keeps the other filters of {@code initial} (the ones of the search page's panel).
 */
export default function ExploreSearchForm({
  formId,
  formClass = 'search-menu w-100',
  actionPath = paths.search,
  allowFlexibleSearch = true,
  initial = EMPTY_INITIAL,
  onApply,
}: ExploreSearchFormProps) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();

  const [query, setQuery] = useState(initial.q ?? '');
  const [from, setFrom] = useState(initial.from ?? '');
  const [until, setUntil] = useState(initial.until ?? '');
  const [flexible, setFlexible] = useState(Boolean(initial.flexible));
  const [flexMonth, setFlexMonth] = useState(initial.flexMonth ?? '');
  const [flexDays, setFlexDays] = useState(
    initial.flexDays != null ? String(initial.flexDays) : '',
  );

  // Keep the draft fields aligned with the URL (back/forward, parent updates). They only follow their
  // own values, so a filter applied elsewhere keeps what is being typed.
  const barKey = JSON.stringify([initial.q, initial.from, initial.until, initial.flexible, initial.flexMonth, initial.flexDays]);
  useEffect(() => {
    setQuery(initial.q ?? '');
    setFrom(initial.from ?? '');
    setUntil(initial.until ?? '');
    setFlexible(Boolean(initial.flexible));
    setFlexMonth(initial.flexMonth ?? '');
    setFlexDays(initial.flexDays != null ? String(initial.flexDays) : '');
    // eslint-disable-next-line react-hooks/exhaustive-deps -- sync when URL/applied filters change
  }, [barKey]);

  const onFromChange = useCallback((v: string) => setFrom(v), []);
  const onUntilChange = useCallback((v: string) => setUntil(v), []);
  useSearchDatePickers(
    formId,
    flexible ? '' : from,
    flexible ? '' : until,
    onFromChange,
    onUntilChange,
  );

  const datePickerSlot = (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: '.5rem' }}>
      <div>
        <label className="form-label small text-secondary mb-1" htmlFor={`search_from_picker_${formId}`}>
          {t('searchBar.from.label')}
        </label>
        <input
          type="text"
          className="form-control form-control-sm border-0 shadow-none"
          id={`search_from_picker_${formId}`}
          readOnly
          placeholder={t('searchBar.date.placeholder')}
          aria-label={t('searchBar.from.ariaLabel')}
        />
      </div>
      <div>
        <label className="form-label small text-secondary mb-1" htmlFor={`search_until_picker_${formId}`}>
          {t('searchBar.until.label')}
        </label>
        <input
          type="text"
          className="form-control form-control-sm border-0 shadow-none"
          id={`search_until_picker_${formId}`}
          readOnly
          placeholder={t('searchBar.date.placeholder')}
          aria-label={t('searchBar.until.ariaLabel')}
        />
      </div>
    </div>
  );

  const buildFilters = (): SearchFilters => {
    // The URL sync on mount can wipe the month FlexibleDateControls preselected: fall back to the one it shows.
    const month = flexMonth || buildFlexMonthOptions(i18n.language)[0]?.value;
    const bar: SearchFilters = {
      q: query.trim() || undefined,
      from: flexible ? undefined : from || undefined,
      until: flexible ? undefined : until || undefined,
      flexible: flexible || undefined,
      flexMonth: flexible && month ? month : undefined,
      flexDays: flexible && flexDays ? Number(flexDays) : undefined,
    };
    return { ...initial, ...bar };
  };

  const onFlexibleChange = (enabled: boolean) => {
    setFlexible(enabled);
    if (enabled) {
      setFrom('');
      setUntil('');
    } else {
      setFlexDays('');
    }
  };

  const handleSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const filters = buildFilters();
    if (onApply) {
      onApply(filters);
      return;
    }
    navigate(`${actionPath}?${filtersToSearchParams(filters)}`);
  };

  return (
    <SearchBar
      formId={formId}
      formClass={formClass}
      actionPath={actionPath}
      allowFlexibleSearch={allowFlexibleSearch}
      query={query}
      from={from}
      until={until}
      flexible={flexible}
      datePickerSlot={datePickerSlot}
      flexControlsSlot={
        <FlexibleDateControls
          formId={formId}
          flexMonth={flexMonth}
          flexDays={flexDays}
          onFlexMonthChange={setFlexMonth}
          onFlexDaysChange={setFlexDays}
        />
      }
      onSubmit={handleSubmit}
      onQueryChange={setQuery}
      onFlexibleChange={onFlexibleChange}
    />
  );
}
