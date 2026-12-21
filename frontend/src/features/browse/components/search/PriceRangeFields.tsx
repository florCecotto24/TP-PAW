import { useEffect, useRef, useState, type KeyboardEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useClientConfig } from '../../../../api/clientConfig';
import { currencyPrefix } from '../../../../api/format';

/** Typing pause after which the price applies by itself. */
export const PRICE_APPLY_DELAY_MS = 600;

export interface PriceRangeFieldsProps {
  idPrefix: string;
  priceMin?: number;
  priceMax?: number;
  /** Applies the range: called once per change of the values, never per keystroke. */
  onApply: (priceMin: number | undefined, priceMax: number | undefined) => void;
}

function toText(value: number | undefined): string {
  return value != null ? String(value) : '';
}

function toValue(text: string): number | undefined {
  return text ? Number(text) : undefined;
}

/** Minimum and maximum price per day: they apply on blur, on Enter, or after a pause in the typing. */
export default function PriceRangeFields({ idPrefix, priceMin, priceMax, onApply }: PriceRangeFieldsProps) {
  const { t } = useTranslation();
  const prefix = currencyPrefix(useClientConfig().money.currency);
  const [minText, setMinText] = useState(toText(priceMin));
  const [maxText, setMaxText] = useState(toText(priceMax));
  const [rejected, setRejected] = useState(false);
  const timer = useRef<number | undefined>(undefined);
  const latest = useRef({ priceMin, priceMax, onApply });
  latest.current = { priceMin, priceMax, onApply };

  useEffect(() => setMinText(toText(priceMin)), [priceMin]);
  useEffect(() => setMaxText(toText(priceMax)), [priceMax]);
  useEffect(() => () => window.clearTimeout(timer.current), []);

  const apply = (min: number | undefined, max: number | undefined) => {
    window.clearTimeout(timer.current);
    const current = latest.current;
    if (min === current.priceMin && max === current.priceMax) return;
    if (min != null && max != null && min > max) {
      setRejected(true);
      return;
    }
    current.onApply(min, max);
  };

  const onType = (nextMin: string, nextMax: string) => {
    setMinText(nextMin);
    setMaxText(nextMax);
    setRejected(false);
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => apply(toValue(nextMin), toValue(nextMax)), PRICE_APPLY_DELAY_MS);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') apply(toValue(minText), toValue(maxText));
  };

  const digits = (value: string) => value.replace(/\D/g, '');
  const minId = `${idPrefix}-price-min`;
  const maxId = `${idPrefix}-price-max`;
  const errorId = `${idPrefix}-price-error`;

  return (
    <fieldset>
      <legend className="ry-filter-group__legend">{t('search.panel.priceLegend')}</legend>
      <div className="ry-filter-price">
        <div className="ry-filter-price__field">
          <label className="ry-search-muted" htmlFor={minId}>
            {t('search.panel.priceMin')}
          </label>
          <span className="ry-filter-price__box">
            <span aria-hidden="true">{prefix}</span>
            <input
              id={minId}
              className="ry-filter-price__input"
              type="text"
              inputMode="numeric"
              autoComplete="off"
              placeholder="0"
              value={minText}
              onChange={(e) => onType(digits(e.target.value), maxText)}
              onBlur={() => apply(toValue(minText), toValue(maxText))}
              onKeyDown={onKeyDown}
            />
          </span>
        </div>
        <div className="ry-filter-price__field">
          <label className="ry-search-muted" htmlFor={maxId}>
            {t('search.panel.priceMax')}
          </label>
          <span className="ry-filter-price__box">
            <span aria-hidden="true">{prefix}</span>
            <input
              id={maxId}
              className="ry-filter-price__input"
              type="text"
              inputMode="numeric"
              autoComplete="off"
              placeholder={t('search.panel.priceMaxPlaceholder')}
              value={maxText}
              aria-invalid={rejected || undefined}
              aria-describedby={rejected ? errorId : undefined}
              onChange={(e) => onType(minText, digits(e.target.value))}
              onBlur={() => apply(toValue(minText), toValue(maxText))}
              onKeyDown={onKeyDown}
            />
          </span>
        </div>
      </div>
      {rejected ? (
        <p className="text-danger small mt-2 mb-0" id={errorId} role="alert">
          {t('search.panel.priceInvalid')}
        </p>
      ) : null}
    </fieldset>
  );
}
