import { Spanish } from 'flatpickr/dist/l10n/es.js';
import type { CustomLocale } from 'flatpickr/dist/types/locale';
import type { Options } from 'flatpickr/dist/types/options';

/** Business time zone, the one of AppTimezone.WALL_ZONE in the backend. */
export const APP_TIMEZONE = 'America/Argentina/Buenos_Aires';

/** Today's calendar date (YYYY-MM-DD) in the business wall timezone — not the browser local TZ. */
export function wallTodayYmd(now: Date = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: APP_TIMEZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(now);
  const y = parts.find((p) => p.type === 'year')?.value ?? '1970';
  const m = parts.find((p) => p.type === 'month')?.value ?? '01';
  const d = parts.find((p) => p.type === 'day')?.value ?? '01';
  return `${y}-${m}-${d}`;
}

/** The BCP 47 locale of an i18next language, for Intl. */
export function resolveIntlLocale(language: string | undefined): string {
  const lang = (language || 'es').toLowerCase();
  if (lang.startsWith('es')) return 'es-AR';
  return 'en-US';
}

export function isSpanishLanguage(language: string | undefined): boolean {
  return (language || 'es').toLowerCase().startsWith('es');
}

/** Flatpickr format of the visible input: dd/MM/yyyy in Spanish, MMM d, yyyy in English. */
export function flatpickrDisplayDateFormat(language: string | undefined): string {
  return isSpanishLanguage(language) ? 'd/m/Y' : 'M j, Y';
}

export function flatpickrLocale(language: string | undefined): CustomLocale | 'default' {
  return isSpanishLanguage(language) ? Spanish : 'default';
}

/** Flatpickr options of an input that shows the local format and keeps an ISO value. */
export function flatpickrLocalizedInputOptions(
  language: string | undefined,
): Pick<Options, 'locale' | 'dateFormat' | 'altInput' | 'altFormat'> {
  return {
    locale: flatpickrLocale(language),
    dateFormat: 'Y-m-d',
    altInput: true,
    altFormat: flatpickrDisplayDateFormat(language),
  };
}

function parseDateValue(value: string | null | undefined): Date | null {
  if (value == null || value === '') return null;
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    const [y, m, d] = value.split('-').map(Number);
    return new Date(y, m - 1, d, 12, 0, 0, 0);
  }
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
}

/** Short date: dd/mm/yyyy (es), MMM d, yyyy (en). */
export function formatDate(
  value: string | Date | null | undefined,
  language?: string,
): string {
  const d = value instanceof Date ? value : parseDateValue(value);
  if (!d || Number.isNaN(d.getTime())) {
    return typeof value === 'string' ? value : '';
  }
  const locale = resolveIntlLocale(language);
  if (isSpanishLanguage(language)) {
    return new Intl.DateTimeFormat(locale, {
      timeZone: APP_TIMEZONE,
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
    }).format(d);
  }
  return new Intl.DateTimeFormat(locale, {
    timeZone: APP_TIMEZONE,
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  }).format(d);
}

function timeOptions(language: string | undefined): Intl.DateTimeFormatOptions {
  return {
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: isSpanishLanguage(language) ? 'h23' : 'h12',
  };
}

function dateTimeText(d: Date, language: string | undefined, timeZone: string): string {
  const locale = resolveIntlLocale(language);
  // Do not mix dateStyle/timeStyle with hour/minute — V8 throws "Invalid option : option".
  if (isSpanishLanguage(language)) {
    return new Intl.DateTimeFormat(locale, {
      timeZone,
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      ...timeOptions(language),
    }).format(d);
  }
  return new Intl.DateTimeFormat(locale, {
    timeZone,
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    ...timeOptions(language),
  }).format(d);
}

/** Date and time in the business zone. */
export function formatDateTime(value: string | null | undefined, language?: string): string {
  if (!value) return '';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return dateTimeText(d, language, APP_TIMEZONE);
}

/**
 * A date and time already in the business zone, without offset ("2027-01-10T10:00"): shown as written,
 * whatever the zone of the browser. A date alone is shown without a time.
 */
export function formatWallDateTime(value: string, language?: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2}))?$/.exec(value);
  if (!match) return formatDateTime(value, language);
  const [, year, month, day, hour, minute] = match;
  const date = new Date(Date.UTC(Number(year), Number(month) - 1, Number(day), Number(hour ?? 12), Number(minute ?? 0)));
  return hour == null ? formatDate(date, language) : dateTimeText(date, language, 'UTC');
}

/**
 * A time without a date ("10:30") in the format of the language. Like the days of {@link formatWallDay}, it is built
 * and read in UTC so that no time zone shifts it.
 */
export function formatWallTime(hhmm: string | null | undefined, language?: string): string {
  if (!hhmm) return '';
  const match = /^(\d{2}):(\d{2})(?::\d{2})?$/.exec(hhmm.trim());
  if (!match) return hhmm;
  const d = new Date(Date.UTC(2000, 0, 1, Number(match[1]), Number(match[2])));
  return new Intl.DateTimeFormat(resolveIntlLocale(language), {
    ...timeOptions(language),
    timeZone: 'UTC',
  }).format(d);
}

/** Long date of the reviews and the chat ("5 ene 2026", "Jan 5, 2026"). */
export function formatDateLong(value: string | null | undefined, language?: string): string {
  if (!value) return '';
  const d = parseDateValue(value) ?? new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  const locale = resolveIntlLocale(language);
  return new Intl.DateTimeFormat(locale, {
    timeZone: APP_TIMEZONE,
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(d);
}

/** Short time in the business zone. */
export function formatTime(value: string | null | undefined, language?: string): string {
  if (!value) return '';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '';
  const locale = resolveIntlLocale(language);
  return new Intl.DateTimeFormat(locale, {
    timeZone: APP_TIMEZONE,
    ...timeOptions(language),
  }).format(d);
}

export function formatDateRange(
  start: string | null | undefined,
  end: string | null | undefined,
  language?: string,
): string {
  const left = start ? formatDate(start, language) : '…';
  const right = end ? formatDate(end, language) : '…';
  return `${left} – ${right}`;
}

/** Name of a calendar month (`YYYY-MM` or `YYYY-MM-DD`): "Julio 2026" / "July 2026". */
export function formatMonthYear(yyyyMm: string, language?: string): string {
  const match = /^(\d{4})-(\d{2})(?:-\d{2})?$/.exec(yyyyMm);
  if (!match) return yyyyMm;
  const y = Number(match[1]);
  const m = Number(match[2]);
  if (m < 1 || m > 12) return yyyyMm;
  // Noon anchor avoids month shift when formatting with APP_TIMEZONE vs local midnight.
  const d = new Date(y, m - 1, 1, 12, 0, 0, 0);
  const locale = resolveIntlLocale(language);
  const parts = new Intl.DateTimeFormat(locale, {
    month: 'long',
    year: 'numeric',
    timeZone: APP_TIMEZONE,
  }).formatToParts(d);
  const monthPart = parts.find((p) => p.type === 'month')?.value ?? '';
  const yearPart = parts.find((p) => p.type === 'year')?.value ?? '';
  const label = `${monthPart} ${yearPart}`.trim();
  return label ? label.charAt(0).toUpperCase() + label.slice(1) : yyyyMm;
}

const WALL_DAY_OPTIONS: Record<'long' | 'short' | 'weekday', Intl.DateTimeFormatOptions> = {
  long: { day: 'numeric', month: 'long' },
  short: { day: 'numeric', month: 'short' },
  weekday: { weekday: 'short', day: 'numeric', month: 'short' },
};

/** A wall day (`YYYY-MM-DD`) without its year: "8 de enero" / "8 ene" / "vie, 8 ene" (es). */
export function formatWallDay(ymd: string, style: 'long' | 'short' | 'weekday', language?: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(ymd);
  if (!match) return ymd;
  const d = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3]), 12));
  return new Intl.DateTimeFormat(resolveIntlLocale(language), {
    ...WALL_DAY_OPTIONS[style],
    timeZone: 'UTC',
  }).format(d);
}

/** Moves a `YYYY-MM` value by `delta` months. */
export function shiftMonth(yyyyMm: string, delta: number): string {
  const match = /^(\d{4})-(\d{2})$/.exec(yyyyMm);
  if (!match) return yyyyMm;
  const y = Number(match[1]);
  const m = Number(match[2]);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}
