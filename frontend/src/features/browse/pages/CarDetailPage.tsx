import { useMemo, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { LoadingBlock, SimilarVehiclesHeader, type GalleryMediaItem } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { pageIndexFromParams, pagelessUrl, totalPagesOf } from '../../../api/pageParam';
import { apiAssetUrl, idFromUri, imageAssetUrl, sameResource } from '../../../api/uri';
import { useSessionStore } from '../../../session/sessionStore';
import { carDetail, paths } from '../../../routes/paths';
import { publicProfileTo, type CarDetailLocationState } from '../../../routes/navigationState';
import DetailReservationForm, { type BookingRangeSummary } from '../components/DetailReservationForm';
import BrowseCarCard from '../components/BrowseCarCard';
import DetailHeader, { type DetailSaveAction } from '../components/detail/DetailHeader';
import DetailGallery from '../components/detail/DetailGallery';
import DetailSpecs from '../components/detail/DetailSpecs';
import DetailAvailabilityList from '../components/detail/DetailAvailabilityList';
import DetailReviews from '../components/detail/DetailReviews';
import OwnerCard from '../components/detail/OwnerCard';
import DetailAdminActions from '../components/detail/DetailAdminActions';
import MobileBookingBar from '../components/detail/MobileBookingBar';
import { reservationBlockReason } from '../detailReservationFormLogic';
import { wallTodayYmd } from '../../../i18n/dateFormat';
import {
  CAR_REVIEWS_PAGE_SIZE,
  useCar,
  useCarAvailabilities,
  useCarBookableSegments,
  useCarOwner,
  useCarPictures,
  useCarReviewsPage,
  useIsFavorite,
  useSimilarCars,
  useToggleFavorite,
} from '../hooks';
import type { AvailabilityDto, PictureDto, ReviewDto } from '../types';

const REVIEW_PAGE_PARAM = 'reviewPage';
const REVIEWS_ANCHOR = 'listing-reviews';
/** Stable empty fallback so `useMemo` deps do not churn each render. */
const EMPTY_REVIEW_ITEMS: ReviewDto[] = [];

function minOfferedPrice(availabilities: AvailabilityDto[]): number | null {
  const prices = availabilities
    .filter((a) => a.kind === 'offered')
    .map((a) => a.dayPrice)
    .filter((p) => Number.isFinite(p));
  return prices.length > 0 ? Math.min(...prices) : null;
}

function isVariablePrice(availabilities: AvailabilityDto[]): boolean {
  const prices = availabilities
    .filter((a) => a.kind === 'offered')
    .map((a) => a.dayPrice);
  return new Set(prices).size > 1;
}

function picturesToGalleryMedia(pictures: PictureDto[]): GalleryMediaItem[] {
  return pictures.map((pic) => ({
    url: apiAssetUrl(pic.links.self),
    previewUrl: pic.kind === 'video' ? undefined : imageAssetUrl(pic.links.self, 'medium'),
    video: pic.kind === 'video',
    contentType: pic.contentType,
  }));
}

/** The search query string the card link carried, only if it looks like one. */
function fromSearchOf(state: CarDetailLocationState | null): string | undefined {
  const value = state?.fromSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : undefined;
}

export default function CarDetailPage() {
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
  // Admin pide vista privada del dueño para saber el rol (el DTO público no lo expone).
  const ownerQuery = useCarOwner(car?.links?.owner, isAdmin);
  const availQuery = useCarAvailabilities(car?.links?.availabilities);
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

  const reviewsQuery = useCarReviewsPage(car?.links?.reviews, reviewPage, CAR_REVIEWS_PAGE_SIZE);
  const reviewItems = reviewsQuery.data?.items ?? EMPTY_REVIEW_ITEMS;
  const reviewTotal = reviewsQuery.data?.page.total ?? 0;
  const reviewPageCount = totalPagesOf(reviewTotal, CAR_REVIEWS_PAGE_SIZE);
  useClampedPage({
    pageIndex: reviewPage,
    totalPages: reviewPageCount,
    ready: reviewsQuery.isSuccess && !reviewsQuery.isFetching,
    pageParam: REVIEW_PAGE_PARAM,
  });

  const offeredAvailabilities = useMemo(
    () => (availQuery.data ?? []).filter((a) => a.kind === 'offered'),
    [availQuery.data],
  );
  const minPrice = useMemo(() => minOfferedPrice(offeredAvailabilities), [offeredAvailabilities]);
  const priceFrom = isVariablePrice(offeredAvailabilities);
  const galleryMedia = useMemo(
    () => picturesToGalleryMedia(picturesQuery.data ?? []),
    [picturesQuery.data],
  );

  // Preferir car.links.owner (siempre en el DTO) frente a esperar el GET del dueño;
  // el fetch privado del admin no debe condicionar si se puede favoritar.
  const ownerUri = car?.links?.owner ?? ownerQuery.data?.links?.self;
  const isOwnerRequesting = sameResource(ownerUri, currentUser?.links?.self);
  const today = wallTodayYmd();
  const blockReason = reservationBlockReason({
    viewerIsOwner: isOwnerRequesting,
    viewerBlocked: currentUser?.blocked === true,
    hasSegments: segmentsQuery.isLoading || (segmentsQuery.data ?? []).some((s) => s.to >= today),
  });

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

  if (carQuery.isError || !car) {
    return (
      <div className="car-detail-page container pb-4">
        <div className="alert alert-danger rounded-3 mt-3" role="alert">
          {t('browse.detail.loadError')}
        </div>
        <Link to={paths.search} className="btn btn-link ps-0">
          {t('browse.detail.backToSearch')}
        </Link>
      </div>
    );
  }

  const title = [car.brandName, car.modelName].filter(Boolean).join(' ').trim();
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
          />

          <DetailReviews
            anchorId={REVIEWS_ANCHOR}
            reviews={reviewItems}
            total={reviewTotal}
            loading={reviewsQuery.isLoading}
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
        <SimilarVehiclesHeader seeAllHref={`${paths.search}?category=${car.type}`} titleId="detail-similar-title" />
        {similarQuery.isLoading ? <LoadingBlock variant="grid" /> : null}
        {(similarQuery.data ?? []).length === 0 && !similarQuery.isLoading ? (
          <p className="ry-similar__empty">{t('carDetail.similarCarsWhenAvailable')}</p>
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
