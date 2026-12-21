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
  defaultDates: Date[];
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

/** Inline range calendar bound to {@code #detail_daterange}, with each free day's price under its number. */
export default function DetailReservationInlineCalendar({
  segments,
  defaultDates,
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
      defaultDate: defaultDates.length > 0 ? defaultDates : undefined,
      locale: flatpickrLocale(locale),
      disableMobile: true,
      // Closing on select would move focus to the hidden 0x0 anchor input and draw its focus ring in the corner.
      closeOnSelect: false,
      enable: enable.length > 0 ? enable : [() => false],
      onDayCreate: (selectedDates, _dateStr, _fp, dayElem) => {
        const date = dayElem.dateObj;
        if (!date || dayElem.classList.contains('prevMonthDay') || dayElem.classList.contains('nextMonthDay')) {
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
          startYmd: selectedDates[0] ? ymdFromDate(selectedDates[0]) : undefined,
          endYmd: selectedDates[1] ? ymdFromDate(selectedDates[1]) : undefined,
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
      onMonthChange: (_dates, _dateStr, fp) => letTabReachOneDay(fp),
      onYearChange: (_dates, _dateStr, fp) => letTabReachOneDay(fp),
    });
    letTabReachOneDay(instance);

    const longPrices = segments.some(
      (s) => s.dayPrice != null && formatCompactPrice(s.dayPrice).length > SHORT_PRICE_LENGTH,
    );
    instance.calendarContainer.classList.toggle('ry-cal--long-prices', longPrices);

    const jump = defaultDates.length === 0 ? monthStartFromParam(defaultMonth) : null;
    if (jump) {
      instance.jumpToDate(jump, false);
    }

    return () => {
      instance.destroy();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [segmentsKey, defaultMonth, locale, defaultDates.length]);

  return null;
}
