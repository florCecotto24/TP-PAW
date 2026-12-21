import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  CarouselNavPair,
  LoadingBlock,
  Pagination,
  ReviewCard,
  chunk,
  displayedUser,
} from '../../../components/ryden';
import { apiAssetUrl, imageAssetUrl } from '../../../api/uri';
import { formatDateLong } from '../../../i18n/dateFormat';
import { useUserBrief } from '../hooks';
import type { ReviewDto } from '../types';

const REVIEWS_CAROUSEL_ID = 'carDetailReviewsCarousel';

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

export interface CarDetailReviewsSectionProps {
  carRouteId: string | undefined;
  reviews: ReviewDto[];
  isLoading: boolean;
  isListView: boolean;
  reviewPage: number;
  reviewPageCount: number;
  reviewPageParam: string;
  baseUrl: string;
  hasMoreThanOnePage: boolean;
  toggleHref: string | null;
}

export default function CarDetailReviewsSection({
  carRouteId,
  reviews,
  isLoading,
  isListView,
  reviewPage,
  reviewPageCount,
  reviewPageParam,
  baseUrl,
  hasMoreThanOnePage,
  toggleHref,
}: CarDetailReviewsSectionProps) {
  const { t } = useTranslation();
  const reviewSlides = useMemo(() => chunk(reviews, 2), [reviews]);
  const [reviewSlide, setReviewSlide] = useState(0);

  useEffect(() => {
    setReviewSlide(0);
  }, [carRouteId, isListView, reviews.length]);

  const reviewSlideSafe =
    reviewSlides.length === 0 ? 0 : Math.min(reviewSlide, reviewSlides.length - 1);
  const canPrevReviewSlide = reviewSlideSafe > 0;
  const canNextReviewSlide = reviewSlideSafe < reviewSlides.length - 1;

  return (
    <section className="card bg-white rounded-4 shadow-sm border-0 p-4 mt-4" id="listing-reviews">
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
        <h2 className="h5 fw-bold mb-0">{t('carDetail.reviews.title')}</h2>
        <div className="d-flex align-items-center gap-2">
          {!isListView && reviewSlides.length > 1 ? (
            <div className="carouselHeader">
              <CarouselNavPair
                showPrev={canPrevReviewSlide}
                showNext={canNextReviewSlide}
                onPrev={() => setReviewSlide((s) => Math.max(0, s - 1))}
                onNext={() => setReviewSlide((s) => Math.min(reviewSlides.length - 1, s + 1))}
                prevLabel={t('carDetail.reviews.carousel.prev')}
                nextLabel={t('carDetail.reviews.carousel.next')}
              />
            </div>
          ) : null}
          {hasMoreThanOnePage && toggleHref ? (
            <Link className="btn btn-sm btn-link text-decoration-none" to={toggleHref}>
              {isListView
                ? t('carDetail.reviews.viewLess')
                : t('carDetail.reviews.viewAll')}
            </Link>
          ) : null}
        </div>
      </div>

      {isLoading ? <LoadingBlock variant="inline" /> : null}

      {reviews.length === 0 && !isLoading ? (
        <p className="text-secondary mb-0">{t('carDetail.reviews.empty')}</p>
      ) : null}

      {isListView && reviews.length > 0 ? (
        <>
          <div className="row row-cols-1 row-cols-md-2 g-3 mb-3">
            {reviews.map((review) => (
              <div className="col" key={review.links.self}>
                <ReviewCardWithAuthor review={review} />
              </div>
            ))}
          </div>
          <Pagination
            currentPage={reviewPage}
            totalPages={reviewPageCount}
            baseUrl={baseUrl}
            pageParam={reviewPageParam}
          />
        </>
      ) : null}

      {!isListView && reviews.length > 0 ? (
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
  );
}
