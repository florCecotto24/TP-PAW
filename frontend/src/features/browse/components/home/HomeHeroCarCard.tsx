import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { formatCurrency } from '../../../../api/format';
import { imageAssetUrl } from '../../../../api/uri';
import { formatDecimal } from '../../../../i18n/numberFormat';
import { isAppLinkTarget } from '../../../../routes/navigationState';
import { carDetailHref } from '../../carCardAdapter';
import type { CarSummaryDto } from '../../types';

/** The hero's floating card: one real car (the cheapest) with its live cover, linked to its detail. */
export default function HomeHeroCarCard({ car }: { car: CarSummaryDto }) {
  const { t } = useTranslation();
  const target = carDetailHref(car);
  if (!target) return null;
  const name = `${car.brandName ?? ''} ${car.modelName ?? ''}`.replace(/\s+/g, ' ').trim();
  const cover = car.links.cover ? imageAssetUrl(car.links.cover, 'thumb') : null;

  return (
    <Link
      to={isAppLinkTarget(target) ? target.pathname : target}
      state={isAppLinkTarget(target) ? target.state : undefined}
      className="carcard carcard--clickable ry-home-hero__card"
    >
      <span className="ry-home-hero__card-top">
        {cover ? (
          <img className="ry-home-hero__card-img" src={cover} alt={name} width={92} height={74} />
        ) : (
          <span className="ry-home-hero__card-img no-image-badge" aria-hidden="true">
            <i className="bi bi-car-front"></i>
          </span>
        )}
        <span className="ry-home-hero__card-text">
          <span className="carcard-model">{name}</span>
          <span className="carcard-meta">
            {car.year != null ? <span>{car.year}</span> : null}
            {car.ratingAvg != null ? (
              <span>
                <i className="bi bi-star-fill carcard-star" aria-hidden="true"></i>{' '}
                <span className="carcard-rating-value">{formatDecimal(car.ratingAvg)}</span>
              </span>
            ) : null}
          </span>
        </span>
      </span>
      <span className="carcard-footer">
        <span className="carcard-price">
          <span className="carcard-price-amount">{formatCurrency(car.dayPrice ?? 0)}</span> / {t('common.day')}
        </span>
        <span className="btn btn-primary ry-btn-arrow carcard-view" aria-hidden="true">
          <span>{t('carCard.view')}</span>
          <span className="ry-btn-arrow__badge">
            <i className="bi bi-arrow-right"></i>
          </span>
        </span>
      </span>
    </Link>
  );
}
