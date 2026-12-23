// Display formatters shared by the features. The locale and the currency come from GET /config (see clientConfig.ts).

import { getClientConfig } from './clientConfig';

const AMOUNT_FORMATTERS = new Map<string, Intl.NumberFormat>();

function amountFormatter(locale: string, digits: number): Intl.NumberFormat {
  const key = `${locale}|${digits}`;
  let formatter = AMOUNT_FORMATTERS.get(key);
  if (!formatter) {
    formatter = new Intl.NumberFormat(locale, {
      minimumFractionDigits: digits,
      maximumFractionDigits: digits,
    });
    AMOUNT_FORMATTERS.set(key, formatter);
  }
  return formatter;
}

export function currencyPrefix(currency: string): string {
  if (currency === 'ARS') return '$';
  return `${currency} `;
}

/**
 * An amount in the currency of the app, like "$12.000", or "$12.000,50" when it has cents.
 * An empty or invalid value gives an empty string.
 */
export function formatCurrency(amount: number | null | undefined): string {
  if (amount == null || Number.isNaN(amount)) return '';
  const { currency, formatLocale } = getClientConfig().money;
  const digits = Math.round(amount * 100) % 100 === 0 ? 0 : 2;
  return `${currencyPrefix(currency)}${amountFormatter(formatLocale, digits).format(amount)}`;
}
