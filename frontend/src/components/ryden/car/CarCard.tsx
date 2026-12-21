import type { ReactNode } from 'react';
import { Link, type To } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { formatCurrency } from '../../../api/format';
import { formatDecimal } from '../../../i18n/numberFormat';
import { isAppLinkTarget, type AppLinkTarget } from '../../../routes/navigationState';

/** From "$1.234.567" on, the price and the "Ver" label no longer share the footer of a narrow card. */
const LONG_PRICE_LENGTH = 10;

export type PriceMarketPosition = 'below_market' | 'at_market' | 'above_market';

export interface CarCardProps {
  model: string;
  brand: string;
  price: number | null;
  image?: string | null;
  pricePeriod?: 'hour' | 'day';
  href?: To | AppLinkTarget | null;
  year?: number | null;
  ratingAvg?: number | null;
  reviewCount?: number | null;
  priceMarketPositionModifier?: PriceMarketPosition | null;
  marketAveragePrice?: number | null;
  marketSampleCount?: number | null;
  minimumRentalDays?: number | null;
  carId?: number | null;
  showFavoriteButton?: boolean;
  favorited?: boolean;
  favoriteBusy?: boolean;
  /** The last favorite toggle failed. */
  favoriteError?: boolean;
  onToggleFavorite?: (carId: number) => void;
  imageSlot?: ReactNode;
  overlay?: ReactNode;
}

/**
 * Mirror of {@code ryden-car:carCard}: glass card with photo, brand and model with the year, rating,
 * minimum days, price (none without a period), optional market badge and the "Ver" arrow pill, whose link covers the whole card.
 * {@code imageSlot} injects {@link CarCardImage}.
 */
export default function CarCard({
  model,
  brand,
  price,
  image,
  pricePeriod = 'hour',
  href,
  year,
  ratingAvg,
  reviewCount,
  priceMarketPositionModifier,
  marketAveragePrice,
  marketSampleCount,
  minimumRentalDays,
  carId,
  showFavoriteButton = false,
  favorited = false,
  favoriteBusy = false,
  favoriteError = false,
  onToggleFavorite,
  imageSlot,
  overlay,
}: CarCardProps) {
  const { t } = useTranslation();
  const trimmedModel = collapseCardLabel(model);
  const trimmedBrand = collapseCardLabel(brand);
  const yearLabel = year != null && Number.isFinite(year) ? String(year) : null;
  const modelWithYear = yearLabel ? `${trimmedModel} (${yearLabel})` : trimmedModel;
  const brandAndModel = [trimmedBrand, trimmedModel].filter(Boolean).join(' ');
  const priceLabel = price != null ? formatCurrency(price) : null;
  const hasFavoriteButton = showFavoriteButton && carId != null;
  const pricePeriodLabel = pricePeriod === 'day' ? t('common.day') : t('common.hour');
  const hasReviews = reviewCount != null && reviewCount > 0;

  const marketBadgeKey = priceMarketPositionModifier
    ? ({
        below_market: 'carCard.priceMarket.below',
        at_market: 'carCard.priceMarket.at',
        above_market: 'carCard.priceMarket.above',
      }[priceMarketPositionModifier] ?? null)
    : null;

  return (
    <article className={`carcard${href ? ' carcard--clickable' : ''}`}>
      <div className="carcard-media">
        <div className="carcard-image">
          {imageSlot ??
            (image ? (
              <img src={image} alt={`${trimmedBrand} ${modelWithYear}`} />
            ) : (
              <div className="no-image-badge">
                <i className="bi bi-car-front" aria-hidden="true"></i>
              </div>
            ))}
        </div>
        {priceMarketPositionModifier && marketBadgeKey ? (
          <span
            className={`carcard-market-badge carcard-market-badge--${priceMarketPositionModifier}`}
            title={t('carCard.priceMarket.tooltip', {
              avg: formatCurrency(marketAveragePrice ?? 0),
              count: marketSampleCount ?? 0,
            })}
          >
            {t(marketBadgeKey)}
          </span>
        ) : null}
        {hasFavoriteButton ? (
          <form
            className="carcard-favorite-form"
            onSubmit={(e) => {
              e.preventDefault();
              onToggleFavorite?.(carId!);
            }}
          >
            <button
              type="submit"
              className={`carcard-favorite-btn${favorited ? ' carcard-favorite-btn--on' : ''}`}
              disabled={favoriteBusy}
              aria-label={t(favorited ? 'carCard.favorite.remove' : 'carCard.favorite.add')}
              title={t(favorited ? 'carCard.favorite.remove' : 'carCard.favorite.add')}
            >
              <i className={`bi bi-heart${favorited ? '-fill' : ''}`} aria-hidden="true"></i>
            </button>
          </form>
        ) : null}
      </div>
      {hasFavoriteButton && favoriteError ? (
        <p className="carcard-favorite-error small text-danger mb-0" role="alert">
          {t('carCard.favorite.toggleError')}
        </p>
      ) : null}
      {overlay}

      <div className="carcard-body">
        <div className="carcard-title-row">
          <h3 className="carcard-model" title={`${trimmedBrand} ${modelWithYear}`}>
            {brandAndModel}
          </h3>
          {yearLabel ? <span className="carcard-year">{yearLabel}</span> : null}
        </div>
        <p className="carcard-meta">
          {ratingAvg != null ? (
            <span className="carcard-rating">
              <i className="bi bi-star-fill carcard-star" aria-hidden="true"></i>
              <span className="carcard-rating-value">{formatDecimal(ratingAvg)}</span>
              {hasReviews ? <span> ({t('carCard.reviews', { count: reviewCount })})</span> : null}
            </span>
          ) : (
            <span>{t('carCard.noReviews')}</span>
          )}
          {minimumRentalDays != null && minimumRentalDays > 0 ? (
            <span>· {t('search.card.minRentalDays', { count: minimumRentalDays })}</span>
          ) : null}
        </p>
      </div>

      <div className={`carcard-footer${priceLabel && priceLabel.length >= LONG_PRICE_LENGTH ? ' carcard-footer--long-price' : ''}`}>
        {priceLabel ? (
          <p className="carcard-price">
            <span className="carcard-price-from">{t('carCard.priceFrom')} </span>
            <span className="carcard-price-value">
              <span className="carcard-price-amount">{priceLabel}</span>
              <span> / {pricePeriodLabel}</span>
            </span>
          </p>
        ) : null}
        {href ? (
          <Link
            to={isAppLinkTarget(href) ? href.pathname : href}
            state={isAppLinkTarget(href) ? href.state : undefined}
            className="btn btn-primary ry-btn-arrow carcard-view stretched-link"
            aria-label={t('carCard.viewAriaLabel', { brand: trimmedBrand, model: modelWithYear })}
          >
            <span className="carcard-view__label">{t('carCard.view')}</span>
            <span className="ry-btn-arrow__badge" aria-hidden="true">
              <i className="bi bi-arrow-right"></i>
            </span>
          </Link>
        ) : null}
      </div>
    </article>
  );
}

/** Collapses internal whitespace/newlines from catalog free-text (custom brand/model). */
function collapseCardLabel(value: string): string {
  return value.replace(/\s+/g, ' ').trim();
}
