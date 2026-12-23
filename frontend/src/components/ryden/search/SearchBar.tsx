import { useRef, type FormEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useAnimatedSearchPlaceholder } from './useAnimatedSearchPlaceholder';
import { paths } from '../../../routes/paths';

export interface SearchBarProps {
  formId?: string;
  formClass?: string;
  actionPath?: string;
  query?: string;
  from?: string;
  until?: string;
  flexible?: boolean;
  allowFlexibleSearch?: boolean;
  datePickerSlot?: ReactNode;
  flexControlsSlot?: ReactNode;
  onSubmit?: (e: FormEvent<HTMLFormElement>) => void;
  onQueryChange?: (value: string) => void;
  onFlexibleChange?: (enabled: boolean) => void;
}

/** Search bar. The date pickers and the flexible controls come in as slots. */
export default function SearchBar({
  formId = 'exploreSearchForm',
  formClass = 'search-menu w-100',
  actionPath = paths.search,
  query = '',
  from = '',
  until = '',
  flexible = false,
  allowFlexibleSearch = false,
  datePickerSlot,
  flexControlsSlot,
  onSubmit,
  onQueryChange,
  onFlexibleChange,
}: SearchBarProps) {
  const { t } = useTranslation();
  const queryRef = useRef<HTMLInputElement>(null);
  const { placeholder, animating } = useAnimatedSearchPlaceholder(queryRef, query);

  return (
    <form id={formId} className={formClass} method="get" action={actionPath} onSubmit={onSubmit}>
      <div className="container">
        <div className="bg-white rounded-4 px-3 py-2 shadow-sm">
          <div className="d-flex align-items-stretch gap-2 flex-wrap">
            <div
              className={`flex-grow-1${animating ? ' placeholder-anim' : ''}`}
              style={{ minWidth: '12rem' }}
            >
              <label className="form-label small text-secondary text-uppercase mb-1" htmlFor={`search_query_${formId}`}>
                {t('searchBar.query.label')}
              </label>
              <input
                ref={queryRef}
                type="text"
                className="form-control form-control-sm border-0 shadow-none"
                aria-label={t('searchBar.query.ariaLabel')}
                id={`search_query_${formId}`}
                name="query"
                value={query}
                placeholder={placeholder}
                onChange={(e) => onQueryChange?.(e.target.value)}
              />
            </div>

            <div className="vr flex-shrink-0 d-none d-md-block" />

            <div className="flex-grow-1" style={{ minWidth: '14rem' }}>
              <div className="ryden-date-stack">
                <div className={flexible ? 'js-exact-date-range js-date-mode-hidden' : 'js-exact-date-range'}>
                  {datePickerSlot}
                </div>
                {allowFlexibleSearch ? (
                  <div className={flexible ? 'js-flexible-controls' : 'js-flexible-controls js-date-mode-hidden'}>
                    {flexControlsSlot}
                  </div>
                ) : null}
              </div>
              <input type="hidden" name="from" id={`search_from_hidden_${formId}`} value={from} readOnly />
              <input type="hidden" name="until" id={`search_until_hidden_${formId}`} value={until} readOnly />
              {allowFlexibleSearch ? (
                <div className="form-check form-switch d-flex align-items-center gap-2 mt-2 ps-0">
                  <input
                    className="form-check-input flex-shrink-0 ms-0 js-flexible-toggle"
                    type="checkbox"
                    role="switch"
                    id={`search_flex_${formId}`}
                    name="flexible"
                    value="true"
                    style={{ cursor: 'pointer' }}
                    checked={flexible}
                    onChange={(e) => onFlexibleChange?.(e.target.checked)}
                  />
                  <label className="form-check-label small text-secondary mb-0" htmlFor={`search_flex_${formId}`}>
                    {t('search.flexible.toggle')}
                  </label>
                </div>
              ) : null}
            </div>

            <div className="vr flex-shrink-0 d-none d-md-block" />

            <div className="ryden-search-submit ms-md-auto flex-shrink-0 align-self-center">
              <button
                type="submit"
                className="btn btn-primary rounded-3 p-2"
                aria-label={t('searchBar.submit.ariaLabel')}
              >
                <i className="bi bi-search fs-5 search-btn" aria-hidden="true"></i>
              </button>
            </div>
          </div>
        </div>
      </div>
    </form>
  );
}
