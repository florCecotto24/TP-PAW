import { useEffect, useMemo, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { Offcanvas } from 'react-bootstrap';
import { BreadcrumbTrail, EmptyState, LoadingBlock, Pagination } from '../../../components/ryden';
import BrowseCarCard from '../components/BrowseCarCard';
import ExploreSearchForm from '../components/ExploreSearchForm';
import ActiveFilters from '../components/search/ActiveFilters';
import SearchFilterPanel from '../components/search/SearchFilterPanel';
import SortSelect from '../components/search/SortSelect';
import {
  SEARCH_PAGE_SIZE,
  apiSortToUrlSort,
  categoryFilterOptions,
  hasActiveSearchFilters,
  neighborhoodOptions,
  powertrainFilterOptions,
  priceMarketFilterOptions,
  ratingChipOptions,
  searchBasePath,
  transmissionFilterOptions,
  urlSortToApiSort,
} from '../exploreSearch';
import {
  activeFilterChips,
  type ActiveFilterCatalogs,
  type ActiveFilterChipModel,
} from '../activeFilterChips';
import { useNeighborhoods, useSearchCarsPage } from '../hooks';
import { filtersToSearchParams, parseFilters, type SearchFilters } from '../searchFilters';
import { paths } from '../../../routes/paths';
import { pageIndexFromParams, withPageIndex } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';
import { formatCurrency } from '../../../api/format';

const RESULTS_TITLE_ID = 'search-results-title';
const BAR_CHIP_KEYS = ['dates', 'flexible'];

export default function SearchPage() {
  const { t, i18n } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const filters = useMemo(() => parseFilters(searchParams), [searchParams]);
  const pageIndex = pageIndexFromParams(searchParams);
  const search = useSearchCarsPage(filters, pageIndex + 1);
  const neighborhoods = useNeighborhoods();
  const [drawerOpen, setDrawerOpen] = useState(false);
  const cars = search.data?.items ?? [];
  const total = search.data?.page.total;
  const effectivePageSize = pageSizeFromLinks(search.data?.page, SEARCH_PAGE_SIZE);
  const totalPages = totalPagesFromLinks(search.data?.page, effectivePageSize);
  const loaded = !search.isLoading && !search.isError;

  useEffect(() => {
    if (search.isLoading || total == null) return;
    const maxPage = Math.max(0, totalPages - 1);
    if (pageIndex > maxPage) {
      setSearchParams(withPageIndex(searchParams, maxPage), { replace: true });
    }
  }, [search.isLoading, total, totalPages, pageIndex, searchParams, setSearchParams]);

  const catalogs = useMemo<ActiveFilterCatalogs>(
    () => ({
      neighborhoods: neighborhoodOptions(neighborhoods.data),
      category: categoryFilterOptions(t),
      transmission: transmissionFilterOptions(t),
      powertrain: powertrainFilterOptions(t),
      rating: ratingChipOptions(t),
      priceMarket: priceMarketFilterOptions(t),
    }),
    [neighborhoods.data, t],
  );

  const chips = useMemo(
    () =>
      activeFilterChips(filters, catalogs, {
        t,
        language: i18n.language,
        formatPrice: formatCurrency,
      }),
    [filters, catalogs, t, i18n.language],
  );
  const panelCount = chips.filter((chip) => !BAR_CHIP_KEYS.includes(chip.key)).length;

  const pushParams = (params: URLSearchParams) => {
    params.set('page', '0');
    setSearchParams(params);
  };
  const applyFilters = (next: SearchFilters) => pushParams(filtersToSearchParams(next));
  const removeChip = (chip: ActiveFilterChipModel) => pushParams(new URLSearchParams(chip.search));
  const clearFilters = () => pushParams(new URLSearchParams());
  const onSortChange = (urlSort: string) => applyFilters({ ...filters, sort: urlSortToApiSort(urlSort) });
  const closeDrawer = () => setDrawerOpen(false);
  // Escape closes the drawer with the focus still inside: the blur applies a typed price first.
  const leaveDrawerField = () => {
    if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
  };

  const baseUrl = searchBasePath(searchParams);
  const activeFilters = hasActiveSearchFilters(searchParams);
  const firstItem = total != null && total > 0 ? pageIndex * effectivePageSize + 1 : 0;
  const lastItem = total != null ? Math.min((pageIndex + 1) * effectivePageSize, total) : 0;

  const panelProps = { filters, catalogs, onChange: applyFilters };

  return (
    <>
      <ExploreSearchForm
        formId="exploreSearchForm"
        formClass="search-menu ry-search-bar w-100"
        actionPath={paths.search}
        allowFlexibleSearch
        clearFiltersHref={paths.search}
        initial={filters}
        onApply={applyFilters}
        showFilters={false}
      />

      <div className="container pt-3 pb-5">
        <div className="ry-search-head d-flex flex-column gap-3">
          <BreadcrumbTrail currentLabel={t('nav.search')} />
          {/* No count until the results are in: never "0 cars" while loading or after an error. */}
          {loaded ? (
            <h1 className="ry-search-head__title">{t('search.title', { count: total ?? 0 })}</h1>
          ) : (
            <h1 className="ry-visually-hidden">{t('nav.search')}</h1>
          )}
          {search.isLoading ? (
            <p className="placeholder-glow mb-0" aria-hidden="true">
              <span className="placeholder col-6 col-md-4 rounded-pill ry-search-head__placeholder" />
            </p>
          ) : null}
          <ActiveFilters
            chips={chips}
            canClear={activeFilters}
            onRemove={removeChip}
            onClear={clearFilters}
            fallbackFocusId={RESULTS_TITLE_ID}
          />
        </div>

        <div className="ry-search-layout d-flex flex-wrap align-items-start">
          <aside
            className="ry-search-layout__panel ry-filter-panel ry-glass"
            aria-labelledby="search-panel-title"
          >
            <SearchFilterPanel idPrefix="search-panel" {...panelProps} />
          </aside>

          <section className="ry-search-results d-flex flex-column" aria-labelledby={RESULTS_TITLE_ID}>
            <h2 className="ry-visually-hidden" id={RESULTS_TITLE_ID} tabIndex={-1}>
              {t('search.resultsHeading')}
            </h2>
            <div className="ry-search-toolbar d-flex flex-wrap align-items-center justify-content-between">
              <button
                type="button"
                className="btn btn-light ry-filters-toggle"
                aria-haspopup="dialog"
                aria-expanded={drawerOpen}
                aria-label={panelCount > 0 ? t('search.panel.openAria', { count: panelCount }) : undefined}
                onClick={() => setDrawerOpen(true)}
              >
                <i className="bi bi-sliders" aria-hidden="true"></i>
                {t('search.panel.title')}
                {panelCount > 0 ? (
                  <span className="badge rounded-pill text-bg-primary" aria-hidden="true">
                    {panelCount}
                  </span>
                ) : null}
              </button>
              <p className="ry-search-muted" role="status">
                {loaded && total != null && total > 0
                  ? t('search.resultsRange', {
                      from: firstItem,
                      to: lastItem,
                      count: total,
                    })
                  : null}
                {loaded && !total ? (
                  <span className="ry-visually-hidden">{t('search.title', { count: 0 })}</span>
                ) : null}
              </p>
              {cars.length > 0 ? (
                <SortSelect value={apiSortToUrlSort(filters.sort)} onChange={onSortChange} />
              ) : null}
            </div>

            {search.isError ? (
              <div className="alert alert-danger" role="alert">
                {t('browse.search.loadError')}
              </div>
            ) : null}
            {search.isLoading ? <LoadingBlock variant="grid" /> : null}

            {loaded && cars.length === 0 ? (
              activeFilters ? (
                <EmptyState
                  icon="bi-search"
                  title={t('search.empty.title')}
                  description={t('search.empty.description')}
                  actions={
                    <Link to={paths.search} className="btn btn-primary btn-action btn-action-md">
                      {t('search.empty.reset')}
                    </Link>
                  }
                />
              ) : (
                <EmptyState
                  icon="bi-search"
                  title={t('search.empty.noCars.title')}
                  description={t('search.empty.noCars.description')}
                  actions={
                    <Link to={paths.publishCar} className="btn btn-primary btn-action btn-action-md">
                      {t('search.empty.noCars.cta')}
                    </Link>
                  }
                />
              )
            ) : null}

            {cars.length > 0 ? (
              <div className="ry-search-grid">
                {cars.map((car) => (
                  <BrowseCarCard
                    key={car.links.self}
                    car={car}
                    fromSearch={location.search}
                    searchQuery={
                      filters.flexible && filters.flexMonth
                        ? { flexMonth: filters.flexMonth }
                        : {
                            ...(filters.from ? { from: filters.from } : {}),
                            ...(filters.until ? { until: filters.until } : {}),
                          }
                    }
                  />
                ))}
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
          </section>
        </div>
      </div>

      <Offcanvas
        show={drawerOpen}
        onHide={closeDrawer}
        onEscapeKeyDown={leaveDrawerField}
        placement="start"
        className="ry-filter-drawer"
        aria-labelledby="search-drawer-title"
      >
        <Offcanvas.Body className="ry-filter-panel">
          <SearchFilterPanel
            idPrefix="search-drawer"
            {...panelProps}
            headerAction={
              <button
                type="button"
                className="btn btn-light ry-filter-panel__close"
                aria-label={t('search.panel.close')}
                onClick={closeDrawer}
              >
                <i className="bi bi-x-lg" aria-hidden="true"></i>
              </button>
            }
            footer={
              <button
                type="button"
                className="btn btn-primary btn-lg w-100 ry-filter-panel__apply"
                onClick={closeDrawer}
              >
                {loaded
                  ? t('search.panel.showResults', { count: total ?? 0 })
                  : t('search.panel.showResultsPending')}
              </button>
            }
          />
        </Offcanvas.Body>
      </Offcanvas>
    </>
  );
}
