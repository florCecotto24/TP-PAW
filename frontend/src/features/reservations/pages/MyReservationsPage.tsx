import { useEffect, useMemo } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { BreadcrumbTrail, EmptyState, LoadingBlock, Pagination, SortBar } from '../../../components/ryden';
import { useCar } from '../../browse/hooks';
import MyReservationsOwnerFilterForm from '../components/MyReservationsOwnerFilterForm';
import MyReservationsRiderFilterForm from '../components/MyReservationsRiderFilterForm';
import ReservationListCard from '../components/ReservationListCard';
import {
  ownerReservationsPageCount,
  useOwnerReservationsPage,
} from '../hooks/useOwnerReservationsPage';
import {
  riderReservationsPageCount,
  useRiderReservationsPage,
} from '../hooks/useRiderReservationsPage';
import { RESERVATION_SORT_OPTIONS, currentUrlReservationSort } from '../reservationListSort';
import {
  OWNER_RESERVATIONS_PAGE_SIZE,
  filtersToOwnerSearchParams,
  hasActiveOwnerReservationFilters,
  ownerPageIndex,
  ownerReservationsBasePath,
  parseOwnerReservationFilters,
  showOwnerFilterClear,
  type OwnerReservationFilters,
} from '../ownerReservationFilters';
import {
  RIDER_RESERVATIONS_PAGE_SIZE,
  filtersToRiderSearchParams,
  hasActiveRiderReservationFilters,
  parseRiderReservationFilters,
  riderPageIndex,
  riderReservationsBasePath,
  showRiderFilterClear,
  type RiderReservationFilters,
} from '../riderReservationFilters';
import { reservationListError } from '../reservationError';
import { useCurrentUser } from '../useCurrentUser';
import { paths } from '../../../routes/paths';

type MyReservationsPageProps = {
  scope?: 'rider' | 'owner';
};

export default function MyReservationsPage({ scope = 'rider' }: MyReservationsPageProps) {
  const { t } = useTranslation();
  const { id, isAuthenticated } = useCurrentUser();
  const location = useLocation();

  if (!isAuthenticated) {
    return (
      <div className="container py-4">
        <div className="alert alert-warning">{t('res.list.needLogin')}</div>
        <Link to={paths.login} state={{ from: location.pathname + location.search }} className="btn btn-primary">
          {t('res.list.login')}
        </Link>
      </div>
    );
  }

  if (scope === 'owner') {
    return <OwnerReservationsView ownerId={id} />;
  }

  return <RiderReservationsView riderId={id} />;
}

function RiderReservationsView({ riderId }: { riderId: string | null }) {
  const { t } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const filters = useMemo(() => parseRiderReservationFilters(searchParams), [searchParams]);
  const pageIndex = riderPageIndex(searchParams);
  const list = useRiderReservationsPage(riderId, filters, pageIndex);

  const items = list.data?.items ?? [];
  const total = list.data?.total;
  const totalPages = riderReservationsPageCount(total);
  const activeFilters = hasActiveRiderReservationFilters(searchParams);
  const showFilters = items.length > 0 || activeFilters || list.isLoading;
  const baseUrl = riderReservationsBasePath(searchParams);
  const currentSort = currentUrlReservationSort(filters.sort);
  const firstItem = total != null && total > 0 ? pageIndex * RIDER_RESERVATIONS_PAGE_SIZE + 1 : 0;
  const lastItem = total != null ? Math.min((pageIndex + 1) * RIDER_RESERVATIONS_PAGE_SIZE, total) : 0;

  useEffect(() => {
    if (list.isLoading || list.isFetching || total == null) return;
    const maxPage = Math.max(0, totalPages - 1);
    if (pageIndex > maxPage) {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (maxPage <= 0) next.delete('riderPage');
          else next.set('riderPage', String(maxPage));
          return next;
        },
        { replace: true },
      );
    }
  }, [list.isLoading, list.isFetching, total, totalPages, pageIndex, setSearchParams]);

  const applyFilters = (next: RiderReservationFilters) => {
    const params = filtersToRiderSearchParams(next);
    params.set('riderPage', '0');
    setSearchParams(params);
  };

  const onSortChange = (urlSort: string) => {
    const params = filtersToRiderSearchParams({
      ...filters,
      sort: urlSort,
    });
    params.set('riderPage', '0');
    setSearchParams(params);
  };

  const heading = t('myReservations.heading');

  return (
    <div className="container pt-5 pb-4">
      <BreadcrumbTrail currentLabel={heading} />

      <section className="reservation-management-header mt-4 pt-5 mb-4">
        <h1 className="h3 fw-bold mb-2">{heading}</h1>
        <p className="text-secondary mb-0">{t('myReservations.subheading')}</p>
      </section>

      {list.isError ? <div className="alert alert-danger">{reservationListError(t, list.error)}</div> : null}
      {showFilters ? (
        <>
          <MyReservationsRiderFilterForm
            filters={filters}
            showClear={showRiderFilterClear(searchParams)}
            onChange={applyFilters}
          />
          <div className="mb-3 d-flex flex-wrap align-items-center justify-content-between gap-2">
            {total != null ? (
              <h3 className="h6 mb-0">
                {total > 0
                  ? t('myReservations.resultsRange', { from: firstItem, to: lastItem, count: total })
                  : t('myReservations.resultsCount', { count: 0 })}
              </h3>
            ) : null}
            {items.length > 0 ? (
              <SortBar
                baseUrl={baseUrl}
                options={RESERVATION_SORT_OPTIONS}
                currentSort={currentSort}
                wrapperClass="d-flex align-items-center gap-2 flex-wrap"
                onSortChange={onSortChange}
                pageParamName="riderPage"
              />
            ) : null}
          </div>
        </>
      ) : null}

      {list.isLoading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!list.isLoading && items.length === 0 ? (
        <EmptyState
          icon={activeFilters ? 'bi-search' : 'bi-calendar-event'}
          title={
            activeFilters
              ? t('myReservations.noResults.title')
              : t('myReservations.empty.title')
          }
          description={activeFilters ? undefined : t('myReservations.empty.description')}
          actions={
            activeFilters ? (
              <Link to={paths.myReservations} className="btn btn-outline-secondary">
                {t('search.filters.clear')}
              </Link>
            ) : (
              <Link to={paths.search} className="btn btn-primary btn-action btn-action-md">
                {t('myReservations.empty.reserve')}
              </Link>
            )
          }
        />
      ) : null}

      {items.length > 0 ? (
        <>
          <div className="d-flex flex-column gap-3 mb-4">
            {items.map((reservation, index) => (
              <ReservationListCard
                key={reservation.links?.self ?? `reservation-${index}`}
                reservation={reservation}
              />
            ))}
          </div>
          {totalPages > 1 ? (
            <Pagination
              currentPage={pageIndex}
              totalPages={totalPages}
              baseUrl={baseUrl}
              pageParam="riderPage"
              sortParam={currentSort}
            />
          ) : null}
        </>
      ) : null}
    </div>
  );
}

function OwnerReservationsView({ ownerId }: { ownerId: string | null }) {
  const { t } = useTranslation();
  const { carId: carIdParam } = useParams<{ carId?: string }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const filters = useMemo(() => parseOwnerReservationFilters(searchParams), [searchParams]);
  const pageIndex = ownerPageIndex(searchParams);
  const scopedToCar = carIdParam != null && carIdParam !== '';
  const location = useLocation();
  // The owner car page passes the car link in the navigation state; the route id is only for a reload.
  const carSelf = (location.state as { carSelf?: string } | null)?.carSelf;
  const carQuery = useCar(scopedToCar ? carIdParam : undefined, scopedToCar ? carSelf : undefined);
  const selectedCar = scopedToCar ? carQuery.data : null;

  // Scoped to a car: filter by its URN once it loaded (the route id is only for the deep link).
  const list = useOwnerReservationsPage(
    ownerId, filters, pageIndex, scopedToCar ? selectedCar?.links.self ?? null : undefined);

  const items = list.data?.items ?? [];
  const total = list.data?.total;
  const totalPages = ownerReservationsPageCount(total);
  const activeFilters = hasActiveOwnerReservationFilters(searchParams, scopedToCar);
  const showFilters = items.length > 0 || activeFilters || list.isLoading;
  const baseUrl = ownerReservationsBasePath(searchParams, carIdParam);
  const currentSort = currentUrlReservationSort(filters.ownerSort);
  const firstItem =
    total != null && total > 0 ? pageIndex * OWNER_RESERVATIONS_PAGE_SIZE + 1 : 0;
  const lastItem =
    total != null ? Math.min((pageIndex + 1) * OWNER_RESERVATIONS_PAGE_SIZE, total) : 0;

  useEffect(() => {
    if (list.isLoading || list.isFetching || total == null) return;
    const maxPage = Math.max(0, totalPages - 1);
    if (pageIndex > maxPage) {
      setSearchParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          if (maxPage <= 0) next.delete('page');
          else next.set('page', String(maxPage));
          return next;
        },
        { replace: true },
      );
    }
  }, [list.isLoading, list.isFetching, total, totalPages, pageIndex, setSearchParams]);

  const heading = t('res.list.ownerTitle');
  const carTitle =
    selectedCar != null ? `${selectedCar.brandName} ${selectedCar.modelName}`.trim() : null;

  const applyFilters = (next: OwnerReservationFilters) => {
    const params = filtersToOwnerSearchParams(next);
    params.set('page', '0');
    setSearchParams(params);
  };

  const onSortChange = (urlSort: string) => {
    const params = filtersToOwnerSearchParams({
      ...filters,
      ownerSort: urlSort,
    });
    params.set('page', '0');
    setSearchParams(params);
  };

  const clearHref = scopedToCar && carIdParam ? paths.ownerReservations : baseUrl.split('?')[0];

  return (
    <div className="container pt-5 pb-4">
      {scopedToCar && carTitle ? (
        <BreadcrumbTrail
          homeLabel={heading}
          homeHref={paths.ownerReservations}
          currentLabel={carTitle}
        />
      ) : (
        <BreadcrumbTrail currentLabel={heading} />
      )}

      <section className="reservation-management-header mt-4 pt-5 mb-4">
        <h1 className="h3 fw-bold mb-2">{heading}</h1>
        <p className="text-secondary mb-0">{carTitle ?? t('res.list.ownerSubheading')}</p>
      </section>

      {list.isError ? <div className="alert alert-danger">{reservationListError(t, list.error)}</div> : null}
      {showFilters ? (
        <>
          <MyReservationsOwnerFilterForm
            filters={filters}
            showClear={showOwnerFilterClear(searchParams, scopedToCar)}
            carId={carIdParam}
            onChange={applyFilters}
          />
          <div className="mb-3 d-flex flex-wrap align-items-center justify-content-between gap-2">
            {total != null ? (
              <h3 className="h6 mb-0">
                {total > 0
                  ? t('res.list.ownerResultsRange', { from: firstItem, to: lastItem, total })
                  : t('res.list.ownerResultsCount', { count: 0 })}
              </h3>
            ) : null}
            {items.length > 0 ? (
              <SortBar
                baseUrl={baseUrl}
                options={RESERVATION_SORT_OPTIONS}
                currentSort={currentSort}
                sortParamName="ownerSort"
                pageParamName="page"
                wrapperClass="d-flex align-items-center gap-2 flex-wrap"
                onSortChange={onSortChange}
              />
            ) : null}
          </div>
        </>
      ) : null}

      {list.isLoading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!list.isLoading && items.length === 0 ? (
        activeFilters ? (
          <EmptyState
            icon="bi-search"
            title={t('myReservations.noResults.title')}
            actions={(
              <Link to={clearHref} className="btn btn-outline-secondary">
                {t('search.filters.clear')}
              </Link>
            )}
          />
        ) : scopedToCar ? (
          <EmptyState
            icon="bi-car-front"
            title={t('res.list.ownerCarEmpty.title')}
            description={t('res.list.ownerCarEmpty.description')}
          />
        ) : (
          <EmptyState
            icon="bi-calendar-event"
            title={t('res.list.ownerEmpty.title')}
            description={t('res.list.ownerEmpty.description')}
            actions={(
              <div className="d-flex flex-wrap justify-content-center gap-2">
                <Link to={paths.publishCar} className="btn btn-primary btn-action btn-action-md">
                  {t('res.list.ownerEmpty.publish')}
                </Link>
                <Link to={paths.myCars} className="btn btn-outline-secondary btn-action btn-action-md">
                  {t('res.list.ownerEmpty.myCars')}
                </Link>
              </div>
            )}
          />
        )
      ) : null}

      {items.length > 0 ? (
        <>
          <div className="d-flex flex-column gap-3 mb-4">
            {items.map((reservation, index) => (
              <ReservationListCard
                key={reservation.links?.self ?? `owner-reservation-${index}`}
                reservation={reservation}
                role="owner"
              />
            ))}
          </div>
          {totalPages > 1 ? (
            <Pagination
              currentPage={pageIndex}
              totalPages={totalPages}
              baseUrl={baseUrl}
              pageParam="page"
              sortParam={currentSort}
              sortParamName="ownerSort"
            />
          ) : null}
        </>
      ) : null}
    </div>
  );
}
