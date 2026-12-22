import { useTranslation } from 'react-i18next';
import { ReviewCard, displayedUser } from '../../../components/ryden';
import { apiAssetUrl, imageAssetUrl } from '../../../api/uri';
import { formatDateLong } from '../../../i18n/dateFormat';
import { useUserBrief } from '../../browse/hooks';
import type { ReviewDto } from '../types';

/** A review in the reservation detail, with its image inline as in the shared review card. */
export default function ReservationReviewItem({ review }: { review: ReviewDto }) {
  const { t, i18n } = useTranslation();
  const authorQuery = useUserBrief(review.links.author);
  const { forename, surname, avatarUrl } = displayedUser(authorQuery.data, t('res.detail.deletedUser'));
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
