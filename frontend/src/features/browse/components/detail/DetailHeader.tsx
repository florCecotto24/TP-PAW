import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { BreadcrumbTrail } from '../../../../components/ryden';
import { carName } from '../../../../i18n/carName';
import { formatDecimal } from '../../../../i18n/numberFormat';
import { paths } from '../../../../routes/paths';
import type { CarDto } from '../../types';

const SHARE_STATUS_MS = 4000;

/** What "Save" can do for this viewer: toggle the favorite, send to log in, or nothing (the owner). */
export type DetailSaveAction =
  | { kind: 'hidden' }
  | { kind: 'login' }
  | { kind: 'toggle'; saved: boolean; busy: boolean; error: boolean; onToggle: () => void };

/** How "Share" can hand the link over in this browser; null when it has no way. */
export function shareMethod(nav: Pick<Navigator, 'share' | 'clipboard'>): 'webShare' | 'clipboard' | null {
  if (typeof nav.share === 'function') return 'webShare';
  if (typeof nav.clipboard?.writeText === 'function') return 'clipboard';
  return null;
}

export interface DetailHeaderProps {
  car: CarDto;
  /** The car's name with its year, as the breadcrumb and the gallery name it. */
  vehicleLabel: string;
  reviewCount: number;
  reviewsAnchor: string;
  /** The query string of the search the user came from, if they came from one. */
  fromSearch?: string;
  save: DetailSaveAction;
}

export default function DetailHeader({
  car,
  vehicleLabel,
  reviewCount,
  reviewsAnchor,
  fromSearch,
  save,
}: DetailHeaderProps) {
  const { t } = useTranslation();
  const location = useLocation();
  const [shareStatus, setShareStatus] = useState('');

  useEffect(() => {
    if (!shareStatus) return undefined;
    const timer = window.setTimeout(() => setShareStatus(''), SHARE_STATUS_MS);
    return () => window.clearTimeout(timer);
  }, [shareStatus]);

  async function share() {
    const url = window.location.href;
    const method = shareMethod(navigator);
    if (method === 'webShare') {
      try {
        await navigator.share({ url });
      } catch {
        // Closing the share sheet rejects too: nothing to report.
      }
      return;
    }
    try {
      if (method !== 'clipboard') throw new Error('No clipboard');
      await navigator.clipboard.writeText(url);
      setShareStatus(t('browse.detail.shareCopied'));
    } catch {
      setShareStatus(t('browse.detail.shareFailed'));
    }
  }

  const title = carName(car, t);
  const searchHref = `${paths.search}${fromSearch ?? ''}`;
  const specLine = [
    car.type ? t(`browse.carType.${car.type}`) : null,
    t(`browse.transmission.${car.transmission}`),
    t(`browse.powertrain.${car.powertrain}`),
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <header className="ry-detail-header">
      <BreadcrumbTrail midLabel={t('nav.search')} midHref={searchHref} currentLabel={vehicleLabel} />
      <div className="ry-detail-header__row">
        <div className="ry-detail-header__text">
          <h1 className="ry-detail-header__title ryden-text-break">
            {title}
            {car.year != null ? <span className="ry-detail-header__year"> {car.year}</span> : null}
          </h1>
          <ul className="ry-detail-header__meta">
            {car.ratingAvg != null && reviewCount > 0 ? (
              <li>
                <a href={`#${reviewsAnchor}`} className="ry-detail-header__rating">
                  <i className="bi bi-star-fill ry-star" aria-hidden="true"></i>
                  {formatDecimal(car.ratingAvg)}
                  <span className="ry-detail-header__muted">
                    {t('browse.detail.reviewsCount', { count: reviewCount })}
                  </span>
                </a>
              </li>
            ) : null}
            <li>
              <i className="bi bi-car-front" aria-hidden="true"></i>
              {specLine}
            </li>
          </ul>
        </div>
        <div className="ry-detail-header__actions">
          <button type="button" className="btn btn-secondary ry-detail-pill" onClick={() => void share()}>
            <i className="bi bi-share" aria-hidden="true"></i>
            {t('browse.detail.share')}
          </button>
          {save.kind === 'toggle' ? (
            <button
              type="button"
              className="btn btn-secondary ry-detail-pill"
              aria-pressed={save.saved}
              disabled={save.busy}
              onClick={save.onToggle}
            >
              <i className={`bi ${save.saved ? 'bi-heart-fill ry-detail-pill__saved' : 'bi-heart'}`} aria-hidden="true"></i>
              {save.saved ? t('browse.detail.saved') : t('browse.detail.save')}
            </button>
          ) : null}
          {save.kind === 'login' ? (
            <Link
              to={paths.login}
              state={{ from: location.pathname + location.search }}
              className="btn btn-secondary ry-detail-pill"
            >
              <i className="bi bi-heart" aria-hidden="true"></i>
              {t('browse.detail.save')}
            </Link>
          ) : null}
        </div>
      </div>
      <p className="ry-detail-header__status" role="status">
        {shareStatus}
      </p>
      {save.kind === 'toggle' && save.error ? (
        <p className="ry-detail-header__error" role="alert">
          {t('carCard.favorite.toggleError')}
        </p>
      ) : null}
    </header>
  );
}
