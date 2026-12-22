import i18n from 'i18next';
import { getClientConfig } from '../api/clientConfig';
import { currencyPrefix } from '../api/format';
import { resolveIntlLocale } from './dateFormat';

const FORMATTERS = new Map<string, Intl.NumberFormat>();

function decimalFormatter(locale: string, digits: number, fixed = false): Intl.NumberFormat {
  const key = `${locale}|${digits}|${fixed}`;
  let formatter = FORMATTERS.get(key);
  if (!formatter) {
    formatter = new Intl.NumberFormat(locale, {
      minimumFractionDigits: fixed ? digits : 0,
      maximumFractionDigits: digits,
      useGrouping: fixed,
    });
    FORMATTERS.set(key, formatter);
  }
  return formatter;
}

function activeLocale(): string {
  return resolveIntlLocale(i18n.language);
}

/** Decimal in the active language, always with `digits` decimals: 4.85 → "4,9" (es) / "4.9" (en). */
export function formatDecimal(value: number, digits = 1): string {
  return decimalFormatter(activeLocale(), digits, true).format(value);
}

/** Compact price of the calendar labels: "$95k", "$12,3k", "$1,2M", in the money locale whatever the language. */
export function formatCompactPrice(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value)) return '';
  const { currency, formatLocale } = getClientConfig().money;
  const prefix = currencyPrefix(currency);
  const formatter = decimalFormatter(formatLocale, 1);
  const n = Math.round(value);
  const thousands = Math.round(n / 100) / 10;
  if (thousands >= 1000) return `${prefix}${formatter.format(Math.round(n / 100_000) / 10)}M`;
  if (n >= 1000) return `${prefix}${formatter.format(thousands)}k`;
  return `${prefix}${n}`;
}
