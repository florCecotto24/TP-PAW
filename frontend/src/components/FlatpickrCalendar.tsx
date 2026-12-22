import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import flatpickr from 'flatpickr';
import type { Instance } from 'flatpickr/dist/types/instance';
import type { Options } from 'flatpickr/dist/types/options';
import { flatpickrLocale } from '../i18n/dateFormat';
import { formatCompactPrice } from '../i18n/numberFormat';

// Thin React wrapper over vanilla Flatpickr: the calendar styles target its DOM, so a native input is not used.

export interface FlatpickrCalendarProps {
  /** Opciones de Flatpickr (mode, inline, enable, onDayCreate, minDate, …). */
  options: Options;
  /** onChange unificado: recibe las fechas seleccionadas. */
  onChange?: (dates: Date[]) => void;
  /** Class of the container (owner-cal-container, detail-reservation-panel). */
  className?: string;
}

export default function FlatpickrCalendar({ options, onChange, className }: FlatpickrCalendarProps) {
  const { i18n } = useTranslation();
  const nodeRef = useRef<HTMLDivElement>(null);
  const fpRef = useRef<Instance | null>(null);
  // Keeps the latest onChange without creating the calendar again.
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;

  useEffect(() => {
    if (!nodeRef.current) return;
    const instance = flatpickr(nodeRef.current, {
      disableMobile: true,
      ...options,
      locale: flatpickrLocale(i18n.language),
      onChange: (dates, _str, fp) => {
        // Flatpickr redraws the days on every choice and leaves the focus on the discarded one.
        fp.selectedDateElem?.focus({ preventScroll: true });
        onChangeRef.current?.(dates as Date[]);
      },
    });
    fpRef.current = Array.isArray(instance) ? instance[0] : instance;
    return () => {
      fpRef.current?.destroy();
      fpRef.current = null;
    };
    // Created again only when the serializable options or the language change.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [JSON.stringify(serializableOptions(options)), i18n.language]);

  return <div className={className}><div ref={nodeRef} /></div>;
}

// Only the options that are data create the calendar again. The functions (onDayCreate) stay in the first closure, since
// JSON cannot compare them. enable and disable must be arrays here: a function in them would not be noticed.
function serializableOptions(options: Options): Record<string, unknown> {
  const { onDayCreate, onMonthChange, ...rest } = options as Record<string, unknown>;
  void onDayCreate;
  void onMonthChange;
  return rest;
}

// Helpers compartidos (portados de components.js RydenFlatpickrRange / ownerCalendar.js).

export function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

export function ymd(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** Start of the day (wall time) of a 'YYYY-MM-DD'. */
export function dayStartFromYmd(s: string): Date | null {
  if (!s || s.length < 10) return null;
  const p = s.substring(0, 10).split('-');
  if (p.length !== 3) return null;
  return new Date(Number(p[0]), Number(p[1]) - 1, Number(p[2]), 0, 0, 0, 0);
}

/** End of the day (wall time) of a 'YYYY-MM-DD'. */
export function dayEndFromYmd(s: string): Date | null {
  if (!s || s.length < 10) return null;
  const p = s.substring(0, 10).split('-');
  if (p.length !== 3) return null;
  return new Date(Number(p[0]), Number(p[1]) - 1, Number(p[2]), 23, 59, 59, 999);
}

/** Compact price for the day label (e.g. 12000 → "$12k"), in the active language. */
export function compactPrice(price: number | null | undefined): string {
  return formatCompactPrice(price);
}
