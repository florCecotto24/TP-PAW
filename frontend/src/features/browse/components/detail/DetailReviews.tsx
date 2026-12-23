import { useTranslation } from 'react-i18next';
import { Button, LoadingBlock, Pagination, ReviewCard, displayedUser } from '../../../../components/ryden';
import { apiAssetUrl, imageAssetUrl } from '../../../../api/uri';
import { formatDateLong } from '../../../../i18n/dateFormat';
import { formatDecimal } from '../../../../i18n/numberFormat';
import { useUserBrief } from '../../hooks';
import type { ReviewDto } from '../../types';

/** Reviews shown before "See all". */
export const DETAIL_REVIEWS_PREVIEW = 4;

function ReviewCardWithAuthor({ review }: { review: ReviewDto }) {
  const { t, i18n } = useTranslation();
  const authorQuery = useUserBrief(review.links.author);
  const { forename, surname, avatarUrl } = displayedUser(authorQuery.data, t('browse.detail.deletedUser'));

  return (
    <ReviewCard
      forename={forename}
      surname={surname}
      dateLabel={formatDateLong(review.createdAt, i18n.language)}
      rating={review.rating ?? 0}
      comment={review.comment}
      imageUrl={review.links.image ? apiAssetUrl(review.links.image) : null}
      imagePreviewUrl={review.links.image ? imageAssetUrl(review.links.image, 'thumb') : null}
      avatarUrl={avatarUrl}
    />
  );
}

export interface DetailReviewsProps {
  anchorId: string;
  reviews: ReviewDto[];
  total: number;
  loading: boolean;
  failed: boolean;
  rating?: number | null;
  listView: boolean;
  /** "See all" / "See less": the same detail URL with the other view. */
  toggleHref: string | null;
  page: number;
  pageCount: number;
  paginationBaseUrl: string;
  pageParam: string;
}

export default function DetailReviews({
  anchorId,
  reviews,
  total,
  loading,
  failed,
  rating,
  listView,
  toggleHref,
  page,
  pageCount,
  paginationBaseUrl,
  pageParam,
}: DetailReviewsProps) {
  const { t } = useTranslation();
  const showToggle = toggleHref != null && (listView || total > DETAIL_REVIEWS_PREVIEW);

  return (
    <section className="ry-detail-panel ry-glass-flat" id={anchorId} aria-labelledby="detail-reviews-title">
      <div className="ry-detail-reviews__header">
        <div className="ry-detail-reviews__heading">
          <h2 className="ry-detail-panel__title" id="detail-reviews-title">
            {t('carDetail.reviews.title')}
          </h2>
          {rating != null && total > 0 ? (
            <span className="ry-detail-reviews__summary">
              <i className="bi bi-star-fill ry-star" aria-hidden="true"></i>
              {formatDecimal(rating)}
              <span className="ry-detail-header__muted">
                {t('browse.detail.reviewsCount', { count: total })}
              </span>
            </span>
          ) : null}
        </div>
        {showToggle ? (
          <Button
            withArrow
            variant="secondary"
            to={toggleHref}
            icon={listView ? 'bi-arrow-up' : 'bi-arrow-right'}
            cssClass="ry-detail-pill"
          >
            {listView ? t('carDetail.reviews.viewLess') : t('carDetail.reviews.viewAll')}
          </Button>
        ) : null}
      </div>

      {loading ? <LoadingBlock variant="inline" /> : null}
      {!loading && reviews.length === 0 ? (
        <p className="ry-detail-panel__lead">
          {t(failed ? 'browse.detail.reviewsError' : 'carDetail.reviews.empty')}
        </p>
      ) : null}
      {reviews.length > 0 ? (
        <div className="ry-detail-reviews__grid">
          {reviews.map((review) => (
            <ReviewCardWithAuthor review={review} key={review.links.self} />
          ))}
        </div>
      ) : null}
      {listView ? (
        <Pagination
          currentPage={page}
          totalPages={pageCount}
          baseUrl={paginationBaseUrl}
          pageParam={pageParam}
        />
      ) : null}
    </section>
  );
}
