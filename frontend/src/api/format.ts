// Display formatters shared by the features. The locale and the currency come from GET /config (see clientConfig.ts).

import { getClientConfig } from './clientConfig';

const AMOUNT_FORMATTERS = new Map<string, Intl.NumberFormat>();

function amountFormatter(locale: string): Intl.NumberFormat {
  let formatter = AMOUNT_FORMATTERS.get(locale);
  if (!formatter) {
    formatter = new Intl.NumberFormat(locale, {
      minimumFractionDigits: 0,
      maximumFractionDigits: 0,
    });
    AMOUNT_FORMATTERS.set(locale, formatter);
  }
  return formatter;
}

export function currencyPrefix(currency: string): string {
  if (currency === 'ARS') return '$';
  return `${currency} `;
}

/** An amount in the currency of the app, like "$12.000". An empty or invalid value gives an empty string. */
export function formatCurrency(amount: number | null | undefined): string {
  if (amount == null || Number.isNaN(amount)) return '';
  const { currency, formatLocale } = getClientConfig().money;
  return `${currencyPrefix(currency)}${amountFormatter(formatLocale).format(amount)}`;
}
