import { useCallback, useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import flatpickr from 'flatpickr';
import type { Instance } from 'flatpickr/dist/types/instance';
import { flatpickrLocalizedInputOptions, wallTodayYmd } from '../../../i18n/dateFormat';
import { dayStartFromYmd } from '../../../components/FlatpickrCalendar';

function formatYmd(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

/** flatpickr hides the input and shows a copy of it that does not take its `aria-label`. */
function nameVisibleField(_dates: Date[], _value: string, fp: Instance) {
  const label = fp.input.getAttribute('aria-label');
  if (label) fp.altInput?.setAttribute('aria-label', label);
}

/**
 * From/until picker pair.
 * Returns {@code clearPickers} to empty the visible inputs when the bar is reset.
 */
export function useSearchDatePickers(
  formId: string,
  from: string,
  until: string,
  onFromChange: (v: string) => void,
  onUntilChange: (v: string) => void,
) {
  const { i18n } = useTranslation();
  const fromFp = useRef<Instance | null>(null);
  const untilFp = useRef<Instance | null>(null);
  const onFromChangeRef = useRef(onFromChange);
  const onUntilChangeRef = useRef(onUntilChange);
  onFromChangeRef.current = onFromChange;
  onUntilChangeRef.current = onUntilChange;

  const clearPickers = useCallback(() => {
    fromFp.current?.clear();
    untilFp.current?.clear();
    if (untilFp.current) {
      untilFp.current.set('minDate', wallTodayYmd());
    }
    onFromChangeRef.current('');
    onUntilChangeRef.current('');
  }, []);

  useEffect(() => {
    const fpLocale = flatpickrLocalizedInputOptions(i18n.language);
    const fromPicker = document.getElementById(`search_from_picker_${formId}`);
    const untilPicker = document.getElementById(`search_until_picker_${formId}`);
    if (!fromPicker || !untilPicker) return;

    fromFp.current?.destroy();
    untilFp.current?.destroy();

    fromFp.current = flatpickr(fromPicker, {
      ...fpLocale,
      disableMobile: true,
      onReady: nameVisibleField,
      minDate: wallTodayYmd(),
      onChange: (dates) => {
        onFromChangeRef.current(dates[0] ? formatYmd(dates[0]) : '');
        if (dates[0] && untilFp.current) {
          untilFp.current.set('minDate', dates[0]);
          if (untilFp.current.selectedDates.length === 0) {
            // A day before the new minimum is dropped from the field without onChange: forget it too.
            onUntilChangeRef.current('');
            untilFp.current.open();
          }
        }
      },
    });

    untilFp.current = flatpickr(untilPicker, {
      ...fpLocale,
      disableMobile: true,
      onReady: nameVisibleField,
      minDate: wallTodayYmd(),
      onChange: (dates) => onUntilChangeRef.current(dates[0] ? formatYmd(dates[0]) : ''),
    });

    return () => {
      fromFp.current?.destroy();
      untilFp.current?.destroy();
      fromFp.current = null;
      untilFp.current = null;
    };
  }, [formId, i18n.language]);

  useEffect(() => {
    const fp = fromFp.current;
    if (!fp) return;
    const date = from ? dayStartFromYmd(from) : null;
    fp.setDate(date ?? [], false);
    if (date && untilFp.current) {
      untilFp.current.set('minDate', date);
    } else if (!from && untilFp.current) {
      untilFp.current.set('minDate', wallTodayYmd());
    }
  }, [from]);

  useEffect(() => {
    const fp = untilFp.current;
    if (!fp) return;
    const date = until ? dayStartFromYmd(until) : null;
    fp.setDate(date ?? [], false);
  }, [until]);

  return { clearPickers };
}
