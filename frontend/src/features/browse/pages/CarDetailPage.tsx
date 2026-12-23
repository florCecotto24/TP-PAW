import { useMemo, useState } from 'react';
import { useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { ApiErrorView, LoadingBlock, SimilarVehiclesHeader } from '../../../components/ryden';
import { ApiError } from '../../../api/client';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { pageIndexFromParams, pagelessUrl } from '../../../api/pageParam';
import { totalPagesFromLinks } from '../../../api/pageLinksCache';
import { idFromUri, sameResource } from '../../../api/uri';
import { carName } from '../../../i18n/carName';
import { useSessionStore } from '../../../session/sessionStore';
import { carDetail, paths } from '../../../routes/paths';
import { publicProfileTo, type CarDetailLocationState } from '../../../routes/navigationState';
import DetailReservationForm, { type BookingRangeSummary } from '../components/DetailReservationForm';
import BrowseCarCard from '../components/BrowseCarCard';
import DetailHeader, { type DetailSaveAction } from '../components/detail/DetailHeader';
import CarUnavailable from '../components/detail/CarUnavailable';
import DetailGallery from '../components/detail/DetailGallery';
import DetailSpecs from '../components/detail/DetailSpecs';
import DetailAvailabilityList from '../components/detail/DetailAvailabilityList';
import DetailReviews, { DETAIL_REVIEWS_PREVIEW } from '../components/detail/DetailReviews';
import OwnerCard from '../components/detail/OwnerCard';
import DetailAdminActions from '../components/detail/DetailAdminActions';
import MobileBookingBar from '../components/detail/MobileBookingBar';
import { priceSummary, reservationBlockReason, toBookableSegments } from '../detailReservationFormLogic';
import { wallTodayYmd } from '../../../i18n/dateFormat';
import {
  CAR_REVIEWS_PAGE_SIZE,
  useCar,
  useCarBookableSegments,
  useCarOwner,
  useCarPictures,
  useCarReviewsPage,
  useIsFavorite,
  useSimilarCars,
  useToggleFavorite,
} from '../hooks';
import { picturesToGalleryMedia } from '../galleryMedia';
import type { ReviewDto } from '../types';

const REVIEW_PAGE_PARAM = 'reviewPage';
const REVIEWS_ANCHOR = 'listing-reviews';
/** Stable empty fallback so `useMemo` deps do not churn each render. */
const EMPTY_REVIEW_ITEMS: ReviewDto[] = [];

/** The search query string the card link carried, only if it looks like one. */
function fromSearchOf(state: CarDetailLocationState | null): string | undefined {
  const value = state?.fromSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : undefined;
}

/** The route keeps the page mounted between cars: the key drops the picked dates and the rest of the previous one. */
export default function CarDetailPage() {
  const { id } = useParams<{ id: string }>();
  return <CarDetail key={id} />;
}

function CarDetail() {
  const { t } = useTranslation();
  const [searchParams] = useSearchParams();
  const { id: resolvedId } = useParams<{ id: string }>();
  const location = useLocation();
  const navState = location.state as CarDetailLocationState | null;
  const carQuery = useCar(resolvedId, navState?.carSelf, searchParams.get('self'));
  const car = carQuery.data;
  const picturesQuery = useCarPictures(car?.links?.pictures);
  const isLoggedIn = useSessionStore((s) => s.status === 'authenticated');
  const currentUser = useSessionStore((s) => s.currentUser);
  const isAdmin = currentUser?.role === 'admin';
  // The admin reads the owner's private view to learn the role; the public DTO hides it.
  const ownerQuery = useCarOwner(car?.links?.owner, isAdmin);
  const segmentsQuery = useCarBookableSegments(car?.links?.['bookable-segments']);
  const similarQuery = useSimilarCars(car);
  const favoriteQuery = useIsFavorite(car?.links?.self);
  const toggleFavorite = useToggleFavorite();
  const [bookingRange, setBookingRange] = useState<BookingRangeSummary | null>(null);

  const src = searchParams.get('src');
  const fromParam = searchParams.get('from') ?? undefined;
  const untilParam = searchParams.get('until') ?? undefined;
  const reviewPage = pageIndexFromParams(searchParams, REVIEW_PAGE_PARAM);
  const reviewsIsListView = searchParams.get('reviewsView') === 'list';

  const reviewsQuery = useCarReviewsPage(
    car?.links?.reviews,
    reviewsIsListView ? reviewPage : 0,
    reviewsIsListView ? undefined : DETAIL_REVIEWS_PREVIEW,
  );
  const reviewItems = reviewsQuery.data?.items ?? EMPTY_REVIEW_ITEMS;
  const reviewTotal = reviewsQuery.data?.page.total ?? 0;
  const reviewPageCount = totalPagesFromLinks(reviewsQuery.data?.page, CAR_REVIEWS_PAGE_SIZE);
  useClampedPage({
    pageIndex: reviewPage,
    totalPages: reviewPageCount,
    ready: reviewsQuery.isSuccess && !reviewsQuery.isFetching,
    pageParam: REVIEW_PAGE_PARAM,
  });

  const carStatus = car?.status;
  const galleryMedia = useMemo(
    () => picturesToGalleryMedia(picturesQuery.data ?? [], carStatus),
    [picturesQuery.data, carStatus],
  );

  // car.links.owner is always present: the admin's private owner GET must not gate favoriting.
  const ownerUri = car?.links?.owner ?? ownerQuery.data?.links?.self;
  const isOwnerRequesting = sameResource(ownerUri, currentUser?.links?.self);
  const today = wallTodayYmd();
  const blockReason = reservationBlockReason({
    viewerIsOwner: isOwnerRequesting,
    viewerBlocked: currentUser?.blocked === true,
    loadFailed: segmentsQuery.isLoadingError,
    hasSegments: segmentsQuery.isLoading || (segmentsQuery.data ?? []).some((s) => s.to >= today),
  });
  const { minPrice, variable: priceFrom } = priceSummary(toBookableSegments(segmentsQuery.data), today);

  const preservedParams = useMemo(() => {
    const q: Record<string, string> = {};
    if (src === 'search') q.src = 'search';
    if (fromParam) q.from = fromParam;
    if (untilParam) q.until = untilParam;
    return q;
  }, [src, fromParam, untilParam]);

  if (carQuery.isLoading) {
    return (
      <div className="car-detail-page container pb-4">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }

  if (carQuery.error instanceof ApiError && carQuery.error.status === 404) {
    return <CarUnavailable />;
  }

  if (carQuery.isError || !car) {
    return (
      <ApiErrorView
        error={carQuery.error}
        fallbackMessage={t('browse.detail.loadError')}
        onRetry={() => void carQuery.refetch()}
        backHref={paths.search}
        backLabel={t('browse.detail.backToSearch')}
      />
    );
  }

  const title = carName(car, t);
  const titleWithYear = car.year != null ? `${title} (${car.year})` : title;
  // The owner's id is only for the SPA route of their profile.
  const ownerRouteId = idFromUri(ownerUri);
  const ownerProfileLink =
    ownerRouteId != null
      ? publicProfileTo(ownerRouteId, car.links.owner, { carId: String(resolvedId) })
      : null;

  const isFavorited = favoriteQuery.data ?? false;
  let save: DetailSaveAction = { kind: 'hidden' };
  if (!isLoggedIn) {
    save = { kind: 'login' };
  } else if (!isOwnerRequesting) {
    save = {
      kind: 'toggle',
      saved: isFavorited,
      busy: toggleFavorite.isPending || favoriteQuery.isLoading,
      error: toggleFavorite.isError,
      onToggle: () => toggleFavorite.mutate({ car, makeFavorite: !isFavorited }),
    };
  }

  const reviewsToggleHref = resolvedId
    ? carDetail(resolvedId, {
        ...preservedParams,
        reviewsView: reviewsIsListView ? 'carousel' : 'list',
        ...(reviewsIsListView ? { reviewPage: '0' } : {}),
      })
    : null;

  return (
    <div className="car-detail-page container pb-5">
      <DetailHeader
        car={car}
        vehicleLabel={titleWithYear}
        reviewCount={reviewTotal}
        reviewsAnchor={REVIEWS_ANCHOR}
        fromSearch={fromSearchOf(navState)}
        save={save}
      />

      <div className="row g-4 align-items-start">
        <div className="col-lg-8 d-flex flex-column gap-4">
          <DetailGallery
            mediaItems={galleryMedia}
            loading={picturesQuery.isLoading}
            vehicleLabel={titleWithYear}
          />

          {car.description ? (
            <section className="ry-detail-panel ry-glass-flat" aria-labelledby="detail-description-title">
              <h2 className="ry-detail-panel__title" id="detail-description-title">
                {t('carDetail.description')}
              </h2>
              <p className="ry-detail-panel__body ryden-multiline-plaintext">{car.description}</p>
            </section>
          ) : null}

          <DetailSpecs car={car} />

          <DetailAvailabilityList
            segments={segmentsQuery.data ?? []}
            loading={segmentsQuery.isLoading}
            failed={segmentsQuery.isLoadingError}
          />

          <DetailReviews
            anchorId={REVIEWS_ANCHOR}
            reviews={reviewItems}
            total={reviewTotal}
            loading={reviewsQuery.isLoading}
            failed={reviewsQuery.isLoadingError}
            rating={car.ratingAvg}
            listView={reviewsIsListView}
            toggleHref={reviewsToggleHref}
            page={reviewPage}
            pageCount={reviewPageCount}
            paginationBaseUrl={pagelessUrl(location.pathname, searchParams, REVIEW_PAGE_PARAM)}
            pageParam={REVIEW_PAGE_PARAM}
          />
        </div>

        <div className="col-lg-4 d-flex flex-column gap-4 align-self-stretch">
          {ownerQuery.data && ownerProfileLink ? (
            <OwnerCard owner={ownerQuery.data} profileLink={ownerProfileLink} />
          ) : ownerQuery.isLoading ? (
            <div className="ry-owner-card ry-owner-card--loading ry-glass-flat" aria-hidden="true" />
          ) : null}
          {isAdmin ? (
            <DetailAdminActions
              car={car}
              vehicleLabel={titleWithYear}
              ownerLoaded={!!ownerQuery.data}
              ownerIsAdmin={ownerQuery.data?.role === 'admin'}
            />
          ) : null}
          {resolvedId ? (
            <DetailReservationForm
              bookableSegmentsLink={car.links['bookable-segments']}
              priceInsightLink={car.links['price-insight']}
              carId={Number(resolvedId)}
              carSelf={car.links.self}
              carName={titleWithYear}
              dailyPrice={minPrice}
              priceFrom={priceFrom}
              blockReason={blockReason}
              similarHref="#detail-similar-title"
              minimumRentalDays={car.minimumRentalDays}
              onRangeChange={setBookingRange}
            />
          ) : null}
        </div>
      </div>

      <section className="ry-similar" aria-labelledby="detail-similar-title">
        <SimilarVehiclesHeader
          seeAllHref={car.type ? `${paths.search}?category=${car.type}` : paths.search}
          titleId="detail-similar-title"
        />
        {similarQuery.isLoading ? <LoadingBlock variant="grid" /> : null}
        {(similarQuery.data ?? []).length === 0 && !similarQuery.isLoading ? (
          <p className="ry-similar__empty">
            {t(similarQuery.isLoadingError ? 'browse.home.loadError' : 'carDetail.similarCarsWhenAvailable')}
          </p>
        ) : (
          <div className="ry-similar__grid">
            {(similarQuery.data ?? []).map((similar) => (
              <BrowseCarCard car={similar} key={similar.links.self} />
            ))}
          </div>
        )}
      </section>

      {blockReason === null ? (
        <MobileBookingBar dailyPrice={minPrice} priceFrom={priceFrom} range={bookingRange} />
      ) : null}
    </div>
  );
}
