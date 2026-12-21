import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { ReviewerAvatar, displayedUser } from '../../../../components/ryden';
import { formatMonthYear } from '../../../../i18n/dateFormat';
import { formatDecimal } from '../../../../i18n/numberFormat';
import type { AppLinkTarget } from '../../../../routes/navigationState';
import type { UserDto } from '../../../../api/types';

export interface OwnerCardProps {
  owner: UserDto;
  profileLink: AppLinkTarget;
}

export default function OwnerCard({ owner, profileLink }: OwnerCardProps) {
  const { t, i18n } = useTranslation();
  const shown = displayedUser(owner, t('browse.detail.deletedUser'));

  return (
    <section className="ry-owner-card ry-glass-flat" aria-label={t('browse.detail.ownerCard.aria')}>
      <div className="ry-owner-card__who">
        <ReviewerAvatar
          forename={shown.forename}
          surname={shown.surname}
          avatarUrl={shown.avatarUrl}
          className="reviewer-avatar ry-owner-card__avatar"
        />
        <span className="ry-owner-card__text">
          <span className="ry-owner-card__name ryden-text-break">{shown.name}</span>
          <span className="ry-owner-card__role">
            {t('browse.detail.ownerCard.role')}
            {owner.ratingAsOwner != null ? (
              <>
                {' · '}
                <i className="bi bi-star-fill ry-star" aria-hidden="true"></i>
                {t('browse.detail.ownerCard.rating', { rating: formatDecimal(owner.ratingAsOwner) })}
              </>
            ) : null}
          </span>
          {owner.memberSince ? (
            <span className="ry-owner-card__since">
              {t('browse.detail.ownerCard.memberSince', {
                monthYear: formatMonthYear(owner.memberSince, i18n.language),
              })}
            </span>
          ) : null}
        </span>
      </div>
      <Link
        to={profileLink.pathname}
        state={profileLink.state}
        className="btn btn-secondary ry-btn-arrow ry-detail-pill ry-owner-card__link"
      >
        <span>{t('browse.detail.owner')}</span>
        <span className="ry-btn-arrow__badge" aria-hidden="true">
          <i className="bi bi-arrow-right"></i>
        </span>
      </Link>
    </section>
  );
}
