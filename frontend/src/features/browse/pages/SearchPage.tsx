import { useEffect, useMemo } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Pagination, SortBar, LoadingBlock } from '../../../components/ryden';
import BrowseCarCard from '../components/BrowseCarCard';
import ExploreSearchForm from '../components/ExploreSearchForm';
import {
  SEARCH_PAGE_SIZE,
  apiSortToUrlSort,
  hasActiveSearchFilters,
  urlSortToApiSort,
  searchBasePath,
} from '../exploreSearch';
import { useSearchCarsPage } from '../hooks';
import { filtersToSearchParams, parseFilters } from '../searchFilters';
import { paths } from '../../../routes/paths';
import { pageIndexFromParams, withPageIndex } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';

export default function SearchPage() {
  const { t } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const filters = useMemo(() => parseFilters(searchParams), [searchParams]);
  const pageIndex = pageIndexFromParams(searchParams);
  const search = useSearchCarsPage(filters, pageIndex + 1);
  const cars = search.data?.items ?? [];
  const total = search.data?.page.total;
  const effectivePageSize = pageSizeFromLinks(search.data?.page, SEARCH_PAGE_SIZE);
  const totalPages = totalPagesFromLinks(search.data?.page, effectivePageSize);

  useEffect(() => {
    if (search.isLoading || total == null) return;
    const maxPage = Math.max(0, totalPages - 1);
    if (pageIndex > maxPage) {
      setSearchParams(withPageIndex(searchParams, maxPage), { replace: true });
    }
  }, [search.isLoading, total, totalPages, pageIndex, searchParams, setSearchParams]);

  const applyFilters = (next: typeof filters) => {
    const params = filtersToSearchParams(next);
    params.set('page', '0');
    setSearchParams(params);
  };

  const onSortChange = (urlSort: string) => {
    const params = filtersToSearchParams({ ...filters, sort: urlSortToApiSort(urlSort) });
    params.set('page', '0');
    setSearchParams(params);
  };

  const baseUrl = searchBasePath(searchParams);
  const activeFilters = hasActiveSearchFilters(searchParams);
  const firstItem = total != null && total > 0 ? pageIndex * effectivePageSize + 1 : 0;
  const lastItem = total != null ? Math.min((pageIndex + 1) * effectivePageSize, total) : 0;

  return (
    <>
      <ExploreSearchForm
        formId="exploreSearchForm"
        formClass="search-menu sticky-top w-100"
        actionPath={paths.search}
        allowFlexibleSearch
        clearFiltersHref={paths.search}
        initial={filters}
        onApply={applyFilters}
      />

      <div className="container">
        <div className="mb-3 pt-5 d-flex flex-wrap align-items-center justify-content-between gap-2">
          {/* No count until the results are in: never "0 cars" while loading or after an error. */}
          {search.isLoading ? (
            <p className="placeholder-glow flex-grow-1 mb-0" aria-hidden="true">
              <span className="placeholder col-6 col-md-3 rounded-2" />
            </p>
          ) : null}
          {!search.isLoading && !search.isError ? (
            <h4 className="fw-semibold mb-0">
              {total != null && total > 0
                ? t('search.resultsRange', { from: firstItem, to: lastItem, total })
                : t('search.resultsCount', { count: 0 })}
            </h4>
          ) : null}
          {cars.length > 0 ? (
            <SortBar
              baseUrl={baseUrl}
              currentSort={apiSortToUrlSort(filters.sort)}
              onSortChange={onSortChange}
            />
          ) : null}
        </div>

        {search.isError ? (
          <div className="alert alert-danger" role="alert">
            {t('browse.search.loadError')}
          </div>
        ) : null}
        {search.isLoading ? <LoadingBlock variant="grid" /> : null}

        {!search.isLoading && !search.isError && cars.length === 0 ? (
          <div className="search-empty-state text-center">
            <div className="search-empty-state__icon" aria-hidden="true">
              <i className="bi bi-search"></i>
            </div>
            {activeFilters ? (
              <>
                <h2 className="h4 fw-semibold mb-2">{t('search.empty.title')}</h2>
                <p className="text-secondary mb-2 search-empty-state__text">{t('search.empty.description')}</p>
                <div className="search-empty-state__actions">
                  <Link to={paths.search} className="btn btn-primary btn-action btn-action-md">
                    {t('search.empty.reset')}
                  </Link>
                </div>
              </>
            ) : (
              <>
                <h2 className="h4 fw-semibold mb-2">{t('search.empty.noCars.title')}</h2>
                <p className="text-secondary mb-0 search-empty-state__text">
                  {t('search.empty.noCars.description')}
                </p>
                <div className="search-empty-state__actions mt-4">
                  <Link to={paths.search} className="btn btn-primary btn-action btn-action-md">
                    {t('search.empty.noCars.cta')}
                  </Link>
                </div>
              </>
            )}
          </div>
        ) : null}

        {cars.length > 0 ? (
          <div className="text-center">
            <div className="row row-cols-1 row-cols-md-2 row-cols-lg-4 pt-4 g-3">
              {cars.map((car) => (
                <div key={car.links.self} className="col d-flex justify-content-center">
                  <BrowseCarCard
                    car={car}
                    searchQuery={
                      filters.flexible && filters.flexMonth
                        ? { flexMonth: filters.flexMonth }
                        : {
                            ...(filters.from ? { from: filters.from } : {}),
                            ...(filters.until ? { until: filters.until } : {}),
                          }
                    }
                  />
                </div>
              ))}
            </div>
          </div>
        ) : null}

        {totalPages > 1 ? (
          <Pagination
            currentPage={pageIndex}
            totalPages={totalPages}
            baseUrl={baseUrl}
            sortParam={apiSortToUrlSort(filters.sort)}
            pageParam="page"
            sortParamName="sort"
          />
        ) : null}
      </div>
    </>
  );
}
