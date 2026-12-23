import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

import ReviewerAvatar from './ReviewerAvatar';
import ReviewStarsRow from './ReviewStarsRow';
import { starsFromRating } from './starsFromRating';

export interface ReviewCardProps {
  forename: string;
  surname: string;
  dateLabel: string;
  rating: number;
  comment?: string | null;
  /** Picture attached to the review, in full size: the target of the link. */
  imageUrl?: string | null;
  /** Reduced copy that the card shows; `imageUrl` when missing. */
  imagePreviewUrl?: string | null;
  /** Profile picture of the author; the initials when missing. */
  avatarUrl?: string | null;
  /** What the review is about, where the page does not say it. */
  subject?: ReactNode;
}

export default function ReviewCard({
  forename,
  surname,
  dateLabel,
  rating,
  comment,
  imageUrl,
  imagePreviewUrl,
  avatarUrl,
  subject,
}: ReviewCardProps) {
  const { t } = useTranslation();
  const starProps = starsFromRating(rating);

  return (
    <article className="card listing-review-card">
      <div className="card-body p-4 d-flex flex-column gap-2">
        <div className="d-flex align-items-center gap-3 min-w-0">
          <ReviewerAvatar forename={forename} surname={surname} avatarUrl={avatarUrl} />
          <div className="min-w-0">
            <p className="fw-semibold mb-0 ryden-text-break">
              {forename} {surname}
            </p>
            <p className="text-secondary small mb-0">{dateLabel}</p>
            {subject}
          </div>
        </div>
        <div aria-label={t('reviewCard.ratingAria')}>
          <ReviewStarsRow {...starProps} />
        </div>
        {comment ? (
          <p className="mb-0 small ryden-multiline-plaintext">{comment}</p>
        ) : (
          <p className="mb-0 small text-secondary">{t('reviewCard.noComment')}</p>
        )}
        {imageUrl ? (
          <a href={imageUrl} target="_blank" rel="noopener noreferrer" className="d-block mt-2">
            <img
              src={imagePreviewUrl ?? imageUrl}
              alt={t('reviewCard.image.alt')}
              className="img-fluid rounded-3 listing-review-card-image"
              loading="lazy"
            />
          </a>
        ) : null}
      </div>
    </article>
  );
}
