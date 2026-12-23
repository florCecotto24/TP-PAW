import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import flatpickr from 'flatpickr';
import type { Instance } from 'flatpickr/dist/types/instance';
import { formatCurrency, currencyPrefix } from '../../../api/format';
import { getClientConfig } from '../../../api/clientConfig';
import { flatpickrLocale, formatWallDay, wallTodayYmd } from '../../../i18n/dateFormat';
import { formatCompactPrice } from '../../../i18n/numberFormat';
import {
  dayDecoration,
  dayEndFromYmd,
  dayStartFromYmd,
  monthStartFromParam,
  ymdFromDate,
  type BookableSegment,
  type DayKind,
} from '../detailReservationFormLogic';

export interface DetailReservationInlineCalendarProps {
  segments: BookableSegment[];
  /** Days to show each time the calendar is built; between builds it keeps its own selection. */
  selectedDates: Date[];
  defaultMonth?: string;
  locale: string;
  onChange: (dates: Date[]) => void;
}

const ARIA_KEY: Record<DayKind, string> = {
  start: 'detailReservationPanel.calendar.dayStart',
  end: 'detailReservationPanel.calendar.dayEnd',
  startEnd: 'detailReservationPanel.calendar.dayStartEnd',
  inRange: 'detailReservationPanel.calendar.dayInRange',
  free: 'detailReservationPanel.calendar.day',
  unavailable: 'detailReservationPanel.calendar.dayUnavailable',
};

/** A compact price longer than "$95k" may not fit a phone's day column: the calendar then drops the "$" there. */
const SHORT_PRICE_LENGTH = 4;

function priceLabel(price: number): HTMLSpanElement {
  const text = formatCompactPrice(price);
  const prefix = currencyPrefix(getClientConfig().money.currency);
  const label = document.createElement('span');
  label.className = 'fp-day-price';
  label.setAttribute('aria-hidden', 'true');
  if (text.startsWith(prefix)) {
    const symbol = document.createElement('span');
    symbol.className = 'fp-day-price__sym';
    symbol.textContent = prefix;
    label.append(symbol, text.slice(prefix.length));
  } else {
    label.textContent = text;
  }
  return label;
}

/** Flatpickr leaves every day out of the Tab order: one of them (the pickup, else the first free day) goes back in. */
function letTabReachOneDay(instance: Instance) {
  const days = Array.from(
    instance.calendarContainer.querySelectorAll<HTMLElement>(
      '.flatpickr-day:not(.flatpickr-disabled):not(.prevMonthDay):not(.nextMonthDay)',
    ),
  );
  const target = days.find((d) => d.classList.contains('startRange')) ?? days[0];
  target?.setAttribute('tabindex', '0');
}

function makeMonthNavKeyboardButtons(instance: Instance, prevLabel: string, nextLabel: string) {
  const navs: [HTMLElement | undefined, string][] = [
    [instance.prevMonthNav, prevLabel],
    [instance.nextMonthNav, nextLabel],
  ];
  for (const [nav, label] of navs) {
    if (!nav) continue;
    const disabled = nav.classList.contains('flatpickr-disabled');
    nav.setAttribute('role', 'button');
    nav.setAttribute('aria-label', label);
    nav.setAttribute('tabindex', disabled ? '-1' : '0');
    if (disabled) {
      nav.setAttribute('aria-disabled', 'true');
    } else {
      nav.removeAttribute('aria-disabled');
    }
  }
}

/** Inline range calendar bound to {@code #detail_daterange}, with each free day's price under its number. */
export default function DetailReservationInlineCalendar({
  segments,
  selectedDates,
  defaultMonth,
  locale,
  onChange,
}: DetailReservationInlineCalendarProps) {
  const { t } = useTranslation();
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;
  const segmentsKey = JSON.stringify(segments);

  useEffect(() => {
    const anchor = document.getElementById('detail_daterange');
    if (!anchor) return;
    const prevLabel = t('detailReservationPanel.calendar.prevMonth');
    const nextLabel = t('detailReservationPanel.calendar.nextMonth');

    const enable = segments
      .map((s) => ({
        from: dayStartFromYmd(s.from),
        to: dayEndFromYmd(s.to),
      }))
      .filter((r): r is { from: Date; to: Date } => r.from != null && r.to != null);

    const instance: Instance = flatpickr(anchor, {
      mode: 'range',
      inline: true,
      showMonths: 1,
      monthSelectorType: 'static',
      dateFormat: 'Y-m-d',
      minDate: wallTodayYmd(),
      defaultDate: selectedDates.length > 0 ? selectedDates : undefined,
      locale: flatpickrLocale(locale),
      disableMobile: true,
      // Closing on select would move focus to the hidden 0x0 anchor input and draw its focus ring in the corner.
      closeOnSelect: false,
      enable: enable.length > 0 ? enable : [() => false],
      onDayCreate: (dates, _dateStr, _fp, dayElem) => {
        const date = dayElem.dateObj;
        if (!date || dayElem.classList.contains('prevMonthDay') || dayElem.classList.contains('nextMonthDay')) {
          // The arrow keys skip "hidden" days and then change month instead of focusing an invisible one.
          dayElem.classList.add('hidden');
          return;
        }
        const enabled = !dayElem.classList.contains('flatpickr-disabled');
        dayElem.setAttribute('role', 'button');
        if (!enabled) {
          dayElem.setAttribute('aria-disabled', 'true');
        }
        const ymd = ymdFromDate(date);
        const decoration = dayDecoration(ymd, segments, {
          enabled,
          startYmd: dates[0] ? ymdFromDate(dates[0]) : undefined,
          endYmd: dates[1] ? ymdFromDate(dates[1]) : undefined,
        });
        const dayLabel = formatWallDay(ymd, 'long', locale);
        if (decoration.price != null) {
          dayElem.appendChild(priceLabel(decoration.price));
          dayElem.setAttribute(
            'aria-label',
            t(ARIA_KEY[decoration.kind], { date: dayLabel, price: formatCurrency(decoration.price) }),
          );
        } else {
          dayElem.setAttribute(
            'aria-label',
            decoration.kind === 'unavailable' ? t(ARIA_KEY.unavailable, { date: dayLabel }) : dayLabel,
          );
        }
      },
      onChange: (dates, _dateStr, fp) => {
        letTabReachOneDay(fp);
        onChangeRef.current(dates as Date[]);
      },
      onMonthChange: (_dates, _dateStr, fp) => {
        letTabReachOneDay(fp);
        // Flatpickr marks the arrows disabled only after this hook returns.
        queueMicrotask(() => makeMonthNavKeyboardButtons(fp, prevLabel, nextLabel));
      },
      onYearChange: (_dates, _dateStr, fp) => letTabReachOneDay(fp),
    });

    const longPrices = segments.some(
      (s) => s.dayPrice != null && formatCompactPrice(s.dayPrice).length > SHORT_PRICE_LENGTH,
    );
    instance.calendarContainer.classList.toggle('ry-cal--long-prices', longPrices);

    const jump = selectedDates.length === 0 ? monthStartFromParam(defaultMonth) : null;
    if (jump) {
      instance.jumpToDate(jump, false);
    }
    letTabReachOneDay(instance);
    makeMonthNavKeyboardButtons(instance, prevLabel, nextLabel);

    const container = instance.calendarContainer;
    const onNavKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Enter' && e.key !== ' ') return;
      const nav = (e.target as Element).closest('.flatpickr-prev-month, .flatpickr-next-month');
      if (!nav) return;
      e.preventDefault();
      e.stopPropagation();
      (nav as HTMLElement).click();
    };
    const keepShiftTabNative = (e: KeyboardEvent) => {
      if (e.key === 'Tab' && e.shiftKey && instance.daysContainer?.contains(e.target as Node)) {
        e.stopPropagation();
      }
    };
    const keepFocusInCalendar = () => {
      const target =
        container.querySelector<HTMLElement>('.flatpickr-day[tabindex="0"]') ??
        container.querySelector<HTMLElement>(
          '.flatpickr-next-month[tabindex="0"], .flatpickr-prev-month[tabindex="0"]',
        );
      target?.focus();
    };
    container.addEventListener('keydown', onNavKeyDown, true);
    container.addEventListener('keydown', keepShiftTabNative, true);
    anchor.addEventListener('focus', keepFocusInCalendar);

    return () => {
      container.removeEventListener('keydown', onNavKeyDown, true);
      container.removeEventListener('keydown', keepShiftTabNative, true);
      anchor.removeEventListener('focus', keepFocusInCalendar);
      instance.destroy();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [segmentsKey, defaultMonth, locale]);

  return null;
}
