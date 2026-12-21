import { useEffect, useMemo, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { sameResource } from '../../../api/uri';
import { useTranslation } from 'react-i18next';
import {
  ApiErrorView,
  BreadcrumbTrail,
  CarDetailGalleryGrid,
  CarDetailGalleryModal,
  CarouselNavPair,
  ConfirmModal,
  DetailListingMeta,
  LoadingBlock,
  Pagination,
  ReviewCard,
  SimilarVehiclesHeader,
  SpecCard,
  chunk,
  displayedUser,
  type GalleryMediaItem,
} from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { pageIndexFromParams, pagelessUrl } from '../../../api/pageParam';
import { totalPagesFromLinks } from '../../../api/pageLinksCache';
import { apiAssetUrl, idFromUri, imageAssetUrl } from '../../../api/uri';
import { ApiError } from '../../../api/client';
import { formatDateLong } from '../../../i18n/dateFormat';
import { useSessionStore } from '../../../session/sessionStore';
import { apiErrorMessage } from '../../auth/errorMessage';
import { carDetail, paths } from '../../../routes/paths';
import { publicProfileTo, type CarDetailLocationState } from '../../../routes/navigationState';
import DetailReservationForm from '../components/DetailReservationForm';
import BrowseCarCard from '../components/BrowseCarCard';
import {
  CAR_REVIEWS_PAGE_SIZE,
  useAdminSetCarStatus,
  useCar,
  useCarAvailabilities,
  useCarOwner,
  useCarPictures,
  useCarReviewsPage,
  useIsFavorite,
  useSimilarCars,
  useToggleFavorite,
  useUserBrief,
} from '../hooks';
import type { AvailabilityDto, PictureDto, ReviewDto } from '../types';

const GALLERY_MODAL_ID = 'carDetailGalleryModal';
const REVIEWS_CAROUSEL_ID = 'carDetailReviewsCarousel';
const REVIEW_PAGE_PARAM = 'reviewPage';
const PHOTO_PARAM = 'photo';
/** Stable empty fallback so `useMemo` deps do not churn each render. */
const EMPTY_REVIEW_ITEMS: ReviewDto[] = [];

function parsePhotoIndex(raw: string | null, total: number): number | null {
  if (raw == null || raw.trim() === '' || total <= 0) return null;
  const n = Number(raw);
  if (!Number.isInteger(n) || n < 1) return null;
  return Math.min(n - 1, total - 1);
}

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

function ReviewCardWithAuthor({ review }: { review: ReviewDto }) {
  const { t, i18n } = useTranslation();
  const authorQuery = useUserBrief(review.links.author);
  const { forename, surname, avatarUrl } = displayedUser(authorQuery.data, t('browse.detail.deletedUser'));
  const imageUrl = review.links.image ? apiAssetUrl(review.links.image) : null;
  const imagePreviewUrl = review.links.image ? imageAssetUrl(review.links.image, 'thumb') : null;

  return (
    <ReviewCard
      forename={forename}
      surname={surname}
      dateLabel={formatDateLong(review.createdAt, i18n.language)}
      rating={review.rating ?? 0}
      comment={review.comment}
      imageUrl={imageUrl}
      imagePreviewUrl={imagePreviewUrl}
      avatarUrl={avatarUrl}
    />
  );
}

export default function CarDetailPage() {
  const { t } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const { id: resolvedId } = useParams<{ id: string }>();
  const location = useLocation();
  const carSelfFromNav = (location.state as CarDetailLocationState | null)?.carSelf;
  const carSelfFromQuery = searchParams.get('self');
  const carQuery = useCar(resolvedId, carSelfFromNav, carSelfFromQuery);
  const car = carQuery.data;
  const picturesQuery = useCarPictures(car?.links?.pictures);
  const isLoggedIn = useSessionStore((s) => s.status === 'authenticated');
  const currentUser = useSessionStore((s) => s.currentUser);
  const isAdmin = currentUser?.role === 'admin';
  // Admin pide vista privada del dueño para saber el rol (el DTO público no lo expone).
  const ownerQuery = useCarOwner(car?.links?.owner, isAdmin);
  const availQuery = useCarAvailabilities(car?.links?.availabilities);
  const similarQuery = useSimilarCars(car);
  const favoriteQuery = useIsFavorite(car?.links?.self);
  const toggleFavorite = useToggleFavorite();
  const adminSetCarStatus = useAdminSetCarStatus();
  const ownerIsAdmin = ownerQuery.data?.role === 'admin';

  const src = searchParams.get('src');
  const fromParam = searchParams.get('from') ?? undefined;
  const untilParam = searchParams.get('until') ?? undefined;
  const reviewsView = searchParams.get('reviewsView');
  const reviewPage = pageIndexFromParams(searchParams, REVIEW_PAGE_PARAM);
  const reviewsIsListView = reviewsView === 'list';

  const reviewsQuery = useCarReviewsPage(car?.links?.reviews, reviewPage);
  const reviewItems = reviewsQuery.data?.items ?? EMPTY_REVIEW_ITEMS;
  const reviewTotal = reviewsQuery.data?.page.total;
  const reviewPageCount = totalPagesFromLinks(reviewsQuery.data?.page, CAR_REVIEWS_PAGE_SIZE);
  const reviewsHasMoreThanOnePage = reviewPageCount > 1;
  useClampedPage({
    pageIndex: reviewPage,
    totalPages: reviewPageCount,
    ready: reviewsQuery.isSuccess && !reviewsQuery.isFetching,
    pageParam: REVIEW_PAGE_PARAM,
  });
  const [confirmPauseOpen, setConfirmPauseOpen] = useState(false);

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
  const photoIndex = parsePhotoIndex(searchParams.get(PHOTO_PARAM), galleryMedia.length);

  function openGalleryAt(index: number) {
    const next = new URLSearchParams(searchParams);
    next.set(PHOTO_PARAM, String(index + 1));
    setSearchParams(next);
  }

  function selectGalleryPhoto(index: number) {
    const next = new URLSearchParams(searchParams);
    next.set(PHOTO_PARAM, String(index + 1));
    setSearchParams(next, { replace: true });
  }

  function closeGallery() {
    const next = new URLSearchParams(searchParams);
    next.delete(PHOTO_PARAM);
    setSearchParams(next, { replace: true });
  }

  // Preferir car.links.owner (siempre en el DTO) frente a esperar el GET del dueño;
  // el fetch privado del admin no debe condicionar si se puede favoritar.
  const ownerUri = car?.links?.owner ?? ownerQuery.data?.links?.self;
  const isOwnerRequesting = sameResource(ownerUri, currentUser?.links?.self);
  const carIsFavoritable = isLoggedIn && !isOwnerRequesting;

  const preservedParams = useMemo(() => {
    const q: Record<string, string> = {};
    if (src === 'search') q.src = 'search';
    if (fromParam) q.from = fromParam;
    if (untilParam) q.until = untilParam;
    return q;
  }, [src, fromParam, untilParam]);
  const reviewSlides = useMemo(() => chunk(reviewItems, 2), [reviewItems]);
  const [reviewSlide, setReviewSlide] = useState(0);
  useEffect(() => {
    setReviewSlide(0);
  }, [resolvedId, reviewsIsListView, reviewItems.length]);

  function detailHref(extra: Record<string, string | number | undefined>): string | null {
    if (!resolvedId) return null;
    const merged: Record<string, string> = { ...preservedParams };
    for (const [k, v] of Object.entries(extra)) {
      if (v !== undefined && v !== '') merged[k] = String(v);
    }
    return carDetail(resolvedId, merged);
  }

  if (carQuery.isLoading) {
    return (
      <main className="car-detail-page container pb-4">
        <LoadingBlock variant="page" className="py-4" />
      </main>
    );
  }

  if (carQuery.isError || !car) {
    return (
      <ApiErrorView
        error={carQuery.error}
        onRetry={() => void carQuery.refetch()}
        backHref={paths.search}
        backLabel={t('browse.detail.backToSearch')}
      />
    );
  }

  const title = [car.brandName, car.modelName].filter(Boolean).join(' ').trim();
  const titleWithYear = car.year != null ? `${title} (${car.year})` : title;
  const titleHeading =
    car.year != null ? (
      <>
        {title}{' '}
        <span className="text-secondary fw-normal">({car.year})</span>
      </>
    ) : (
      title
    );
  const ratingLabel = car.ratingAvg != null ? car.ratingAvg.toFixed(1) : undefined;
  const reviewCountLabel = reviewTotal ?? 0;
  const favoriteBusy = toggleFavorite.isPending;
  const isFavorited = favoriteQuery.data ?? false;
  const favoriteAria = isFavorited ? t('carCard.favorite.remove') : t('carCard.favorite.add');
  const similarSearchHref = `${paths.search}?category=${car.type}`;
  // The owner's id is only for the SPA route of their profile.
  const ownerRouteId = idFromUri(ownerUri);
  const ownerProfileLink =
    ownerRouteId != null
      ? publicProfileTo(ownerRouteId, car.links.owner, { carId: String(resolvedId) })
      : null;
  const owner = displayedUser(ownerQuery.data, t('browse.detail.deletedUser'));
  const ownerProfileImageUrl = owner.avatarUrl;

  const reviewsToggleView = reviewsIsListView ? 'carousel' : 'list';
  const reviewsToggleHref = detailHref({
    reviewsView: reviewsToggleView,
    ...(reviewsIsListView ? { reviewPage: 0 } : {}),
  });
  const reviewSlideSafe =
    reviewSlides.length === 0 ? 0 : Math.min(reviewSlide, reviewSlides.length - 1);
  const canPrevReviewSlide = reviewSlideSafe > 0;
  const canNextReviewSlide = reviewSlideSafe < reviewSlides.length - 1;

  return (
    <main className="car-detail-page container pb-4">
      {src === 'search' ? (
        <BreadcrumbTrail
          midLabel={t('nav.search')}
          midHref={paths.search}
          currentLabel={titleWithYear}
        />
      ) : (
        <BreadcrumbTrail currentLabel={titleWithYear} />
      )}

      <div className="d-flex flex-column flex-lg-row justify-content-between align-items-start gap-3 mb-4">
        <div className="flex-grow-1 min-w-0">
          <div className="d-flex align-items-center gap-2 flex-wrap">
            <h1 className="h2 fw-bold mb-0 ryden-text-break">{titleHeading}</h1>
            {carIsFavoritable ? (
              <form className="mb-0 car-detail-favorite-form" onSubmit={(e) => e.preventDefault()}>
                <button
                  type="button"
                  className={`car-detail-favorite-btn${isFavorited ? ' car-detail-favorite-btn--on' : ''}`}
                  aria-label={favoriteAria}
                  title={favoriteAria}
                  disabled={favoriteBusy || favoriteQuery.isLoading}
                  onClick={() =>
                    toggleFavorite.mutate({
                      car,
                      makeFavorite: !isFavorited,
                    })
                  }
                >
                  <i className={`bi bi-heart${isFavorited ? '-fill' : ''}`} aria-hidden="true"></i>
                </button>
              </form>
            ) : null}
            {carIsFavoritable && toggleFavorite.isError ? (
              <p className="small text-danger mb-0" role="alert">
                {t('carCard.favorite.toggleError')}
              </p>
            ) : null}
          </div>
          <DetailListingMeta rating={ratingLabel} reviewCount={reviewCountLabel} />
        </div>
      </div>

      <div className="row g-4 align-items-start">
        <div className="col-lg-8 order-1 d-flex flex-column gap-4">
          {picturesQuery.isLoading ? (
            <LoadingBlock variant="inline" />
          ) : (
            <CarDetailGalleryGrid
              modalId={GALLERY_MODAL_ID}
              mediaItems={galleryMedia}
              vehicleLabel={titleWithYear}
              onOpenAtIndex={openGalleryAt}
            />
          )}

          {ownerQuery.data && ownerProfileLink ? (
            <div className="d-flex align-items-center gap-2">
              <Link
                to={ownerProfileLink.pathname}
                state={ownerProfileLink.state}
                className="d-flex align-items-center gap-2 text-decoration-none text-reset"
              >
                {ownerProfileImageUrl ? (
                  <img
                    src={ownerProfileImageUrl}
                    alt={t('carDetail.owner.profileImageAlt')}
                    className="rounded-circle border"
                    style={{ width: 40, height: 40, objectFit: 'cover' }}
                  />
                ) : (
                  <span
                    className="d-inline-flex align-items-center justify-content-center rounded-circle border bg-white text-secondary"
                    style={{ width: 40, height: 40 }}
                    aria-hidden="true"
                  >
                    <i className="bi bi-person-fill fs-5"></i>
                  </span>
                )}
                <span
                  className="fw-semibold text-decoration-underline ryden-text-break"
                  aria-label={t('carDetail.owner.nameAriaLabel')}
                >
                  {owner.name}
                </span>
              </Link>
            </div>
          ) : null}

          {car.description ? (
            <section className="card bg-white rounded-4 shadow-sm border-0 p-4">
              <h2 className="h5 fw-bold mb-3">{t('carDetail.description')}</h2>
              <p className="mb-0 ryden-multiline-plaintext">{car.description}</p>
            </section>
          ) : null}

          <section className="card bg-white rounded-4 shadow-sm border-0 p-4">
            <h2 className="h5 fw-bold mb-3">{t('carDetail.specification')}</h2>
            <div className="row row-cols-2 row-cols-md-3 g-3">
              <div className="col">
                <SpecCard icon="car-front" label={t(`browse.carType.${car.type}`)} />
              </div>
              <div className="col">
                <SpecCard
                  icon="gear-wide-connected"
                  label={t(`browse.transmission.${car.transmission}`)}
                />
              </div>
              <div className="col">
                <SpecCard icon="fuel-pump" label={t(`browse.powertrain.${car.powertrain}`)} />
              </div>
            </div>
          </section>

          <section className="card bg-white rounded-4 shadow-sm border-0 p-4 mt-4" id="listing-reviews">
            <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
              <h2 className="h5 fw-bold mb-0">{t('carDetail.reviews.title')}</h2>
              <div className="d-flex align-items-center gap-2">
                {!reviewsIsListView && reviewSlides.length > 1 ? (
                  <div className="carouselHeader">
                    <CarouselNavPair
                      showPrev={canPrevReviewSlide}
                      showNext={canNextReviewSlide}
                      onPrev={() => setReviewSlide((s) => Math.max(0, s - 1))}
                      onNext={() =>
                        setReviewSlide((s) => Math.min(reviewSlides.length - 1, s + 1))
                      }
                      prevLabel={t('carDetail.reviews.carousel.prev')}
                      nextLabel={t('carDetail.reviews.carousel.next')}
                    />
                  </div>
                ) : null}
                {reviewsHasMoreThanOnePage && reviewsToggleHref ? (
                  <Link className="btn btn-sm btn-link text-decoration-none" to={reviewsToggleHref}>
                    {reviewsIsListView
                      ? t('carDetail.reviews.viewLess')
                      : t('carDetail.reviews.viewAll')}
                  </Link>
                ) : null}
              </div>
            </div>

            {reviewsQuery.isLoading ? <LoadingBlock variant="inline" /> : null}

            {reviewItems.length === 0 && !reviewsQuery.isLoading ? (
              <p className="text-secondary mb-0">{t('carDetail.reviews.empty')}</p>
            ) : null}

            {reviewsIsListView && reviewItems.length > 0 ? (
              <>
                <div className="row row-cols-1 row-cols-md-2 g-3 mb-3">
                  {reviewItems.map((review) => (
                    <div className="col" key={review.links.self}>
                      <ReviewCardWithAuthor review={review} />
                    </div>
                  ))}
                </div>
                <Pagination
                  currentPage={reviewPage}
                  totalPages={reviewPageCount}
                  baseUrl={pagelessUrl(location.pathname, searchParams, REVIEW_PAGE_PARAM)}
                  pageParam={REVIEW_PAGE_PARAM}
                />
              </>
            ) : null}

            {!reviewsIsListView && reviewItems.length > 0 ? (
              <div id={REVIEWS_CAROUSEL_ID} className="carousel slide ryden-review-carousel">
                <div className="carousel-inner">
                  {reviewSlides.map((slideReviews, slideIndex) => (
                    <div
                      key={slideIndex}
                      className={`carousel-item${slideIndex === reviewSlideSafe ? ' active' : ''}`}
                      aria-hidden={slideIndex !== reviewSlideSafe}
                    >
                      <div className="row row-cols-1 row-cols-md-2 g-3 pb-2 align-items-stretch">
                        {slideReviews.map((review) => (
                          <div className="col d-flex" key={review.links.self}>
                            <ReviewCardWithAuthor review={review} />
                          </div>
                        ))}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            ) : null}
          </section>
        </div>

        <div className="col-lg-4 order-2">
          {isAdmin && car ? (
            <div className="card bg-white border-0 shadow-sm rounded-4 mb-3 p-3">
              <h6 className="fw-semibold mb-2">{t('carDetail.admin.sectionTitle')}</h6>
              {ownerIsAdmin ? (
                <p className="small text-secondary mb-0">{t('carDetail.admin.ownerIsAdmin')}</p>
              ) : (
                <>
                  {adminSetCarStatus.isSuccess ? (
                    <div className="alert alert-success py-2 small mb-2">
                      {adminSetCarStatus.variables?.status === 'active'
                        ? t('carDetail.admin.resumedSuccess')
                        : t('carDetail.admin.pausedSuccess')}
                    </div>
                  ) : null}
                  {adminSetCarStatus.isError ? (
                    <div className="alert alert-danger py-2 small mb-2">
                      {adminSetCarStatus.error instanceof ApiError
                        || adminSetCarStatus.error instanceof Error
                        ? apiErrorMessage(t, adminSetCarStatus.error)
                        : t('carDetail.admin.error')}
                    </div>
                  ) : null}
                  {car.status === 'active' || car.status === 'paused' ? (
                    <button
                      type="button"
                      className="btn btn-warning btn-sm rounded-3 w-100"
                      disabled={adminSetCarStatus.isPending || !ownerQuery.data}
                      onClick={() => setConfirmPauseOpen(true)}
                    >
                      {t('carDetail.admin.pause')}
                    </button>
                  ) : null}
                  {car.status === 'admin_paused' ? (
                    <button
                      type="button"
                      className="btn btn-success btn-sm rounded-3 w-100"
                      disabled={adminSetCarStatus.isPending}
                      onClick={() =>
                        adminSetCarStatus.mutate({ carSelfLink: car.links.self, status: 'active' })
                      }
                    >
                      {t('carDetail.admin.resume')}
                    </button>
                  ) : null}
                </>
              )}
            </div>
          ) : null}
          <div className="detail-reservation-sticky">
            {resolvedId ? (
              <DetailReservationForm
                bookableSegmentsLink={car.links['bookable-segments']}
                carId={Number(resolvedId)}
                carSelf={car.links.self}
                carName={titleWithYear}
                dailyPrice={minPrice ?? 0}
                priceFrom={priceFrom}
                isOwnerRequesting={isOwnerRequesting}
                minimumRentalDays={car.minimumRentalDays}
              />
            ) : null}
          </div>
        </div>
      </div>

      <section
        className="similarVehiclesSection mt-5 pt-5 border-top border-secondary-subtle"
        id="similarVehiclesSection"
      >
        <SimilarVehiclesHeader seeAllHref={similarSearchHref} />
        {similarQuery.isLoading ? <LoadingBlock variant="grid" /> : null}
        {(similarQuery.data ?? []).length === 0 && !similarQuery.isLoading ? (
          <p className="text-secondary text-center mb-0">{t('carDetail.similarCarsWhenAvailable')}</p>
        ) : (
          <div className="row row-cols-1 row-cols-md-2 row-cols-lg-4 g-3">
            {(similarQuery.data ?? []).map((similar) => (
              <div className="col d-flex justify-content-center" key={similar.links.self}>
                <BrowseCarCard car={similar} />
              </div>
            ))}
          </div>
        )}
      </section>

      <ConfirmModal
        id="carDetailAdminPauseModal"
        title={t('admin.cars.pauseModal.title')}
        // The plate is only exposed to the owner, so the admin sees the car named by its title.
        message={t('admin.cars.pauseModal.message', { plate: car.plate ?? titleWithYear })}
        action="#"
        cancelLabel={t('admin.cars.pauseModal.back')}
        confirmLabel={t('admin.cars.pauseModal.confirm')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        open={confirmPauseOpen}
        onOpenChange={setConfirmPauseOpen}
        onSubmit={(e) => {
          e.preventDefault();
          setConfirmPauseOpen(false);
          adminSetCarStatus.mutate({ carSelfLink: car.links.self, status: 'admin_paused' });
        }}
      />

      {galleryMedia.length > 0 ? (
        <CarDetailGalleryModal
          modalId={GALLERY_MODAL_ID}
          open={photoIndex !== null}
          activeIndex={photoIndex ?? 0}
          onSelectIndex={selectGalleryPhoto}
          onClose={closeGallery}
          mediaItems={galleryMedia}
          vehicleLabel={titleWithYear}
        />
      ) : null}
    </main>
  );
}
