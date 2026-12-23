import type { FocusEvent, KeyboardEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useClientConfig } from '../../../api/clientConfig';
import { currencyPrefix } from '../../../api/format';
import { useUrlDraft } from './useUrlDraft';

export interface PriceRangeFieldsProps {
  idPrefix: string;
  priceMin?: number;
  priceMax?: number;
  /** What the two numbers bound, when it is not the price per day. */
  legend?: string;
  /** Applies the range: called once per change of the range, never per field or keystroke. */
  onApply: (priceMin: number | undefined, priceMax: number | undefined) => void;
}

interface PriceDraft {
  min: string;
  max: string;
  rejected: boolean;
}

function toText(value: number | undefined): string {
  return value != null ? String(value) : '';
}

function toValue(text: string): number | undefined {
  return text ? Number(text) : undefined;
}

const digits = (value: string) => value.replace(/\D/g, '');

/** Minimum and maximum price (per day unless `legend` says otherwise): the range applies when the focus leaves the pair, or on Enter. */
export default function PriceRangeFields({ idPrefix, priceMin, priceMax, legend, onApply }: PriceRangeFieldsProps) {
  const { t } = useTranslation();
  const prefix = currencyPrefix(useClientConfig().money.currency);
  const [draft, edit] = useUrlDraft<PriceDraft>({ min: toText(priceMin), max: toText(priceMax), rejected: false });

  const apply = () => {
    const min = toValue(draft.min);
    const max = toValue(draft.max);
    if (min === priceMin && max === priceMax) return;
    if (min != null && max != null && min > max) {
      edit({ ...draft, rejected: true });
      return;
    }
    onApply(min, max);
  };

  const onBlur = (event: FocusEvent<HTMLFieldSetElement>) => {
    if (event.currentTarget.contains(event.relatedTarget as Node | null)) return;
    apply();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key !== 'Enter') return;
    // Inside a form, Enter would also submit it, and that submit would push the old range back.
    event.preventDefault();
    apply();
  };

  const minId = `${idPrefix}-price-min`;
  const maxId = `${idPrefix}-price-max`;
  const errorId = `${idPrefix}-price-error`;

  return (
    <fieldset onBlur={onBlur}>
      <legend className="ry-filter-group__legend">{legend ?? t('search.panel.priceLegend')}</legend>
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
              value={draft.min}
              onChange={(e) => edit({ min: digits(e.target.value), max: draft.max, rejected: false })}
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
              value={draft.max}
              aria-invalid={draft.rejected || undefined}
              aria-describedby={draft.rejected ? errorId : undefined}
              onChange={(e) => edit({ min: draft.min, max: digits(e.target.value), rejected: false })}
              onKeyDown={onKeyDown}
            />
          </span>
        </div>
      </div>
      {draft.rejected ? (
        <p className="text-danger small mt-2 mb-0" id={errorId} role="alert">
          {t('search.panel.priceInvalid')}
        </p>
      ) : null}
    </fieldset>
  );
}
