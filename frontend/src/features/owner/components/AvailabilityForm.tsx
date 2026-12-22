import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from 'react-bootstrap';
import flatpickr from 'flatpickr';
import type { Instance } from 'flatpickr/dist/types/instance';
import { dayStartFromYmd, ymd } from '../../../components/FlatpickrCalendar';
import { NeighborhoodPicker } from '../../../components/ryden';
import PriceMarketInsightCard from '../../../components/ryden/car/PriceMarketInsightCard';
import { formatDateRange, flatpickrLocale } from '../../../i18n/dateFormat';
import { useClientConfig } from '../../../api/clientConfig';
import { minAvailabilityStartDateYmd, availabilityDatesError, availabilityPriceError, availabilityStreetError, availabilityNumberError, availabilityNeighborhoodError, availabilityCheckTimesError, type AvailabilityValidationError } from '../availabilityValidation';
import type { AvailabilityCreateDto, AvailabilityDto } from '../types';

const EMPTY_FORM: AvailabilityCreateDto = {
  startDate: '',
  endDate: '',
  dayPrice: 0,
  startPointStreet: '',
  startPointNumber: '',
  neighborhoodUri: '',
  checkInTime: '10:00',
  checkOutTime: '20:00',
};

function formOf(period: AvailabilityDto): AvailabilityCreateDto {
  return {
    startDate: period.startDate,
    endDate: period.endDate,
    dayPrice: period.dayPrice,
    startPointStreet: period.startPointStreet,
    startPointNumber: period.startPointNumber ?? '',
    neighborhoodUri: period.links.neighborhood ?? '',
    checkInTime: period.checkInTime,
    checkOutTime: period.checkOutTime,
  };
}

export interface NeighborhoodOption {
  id: number;
  name: string;
  uri: string;
}

export interface PriceInsight {
  minPrice: number;
  maxPrice: number;
  averagePrice: number;
}

interface AvailabilityFormProps {
  /** The stored period to edit; null offers a new one. The form starts from it: give each one its own `key`. */
  editing: AvailabilityDto | null;
  neighborhoodOptions: NeighborhoodOption[];
  priceInsight: PriceInsight | null;
  busy: boolean;
  onSubmit: (form: AvailabilityCreateDto) => void;
  onCancel: () => void;
}

/** The fields of a period, checked before they are handed to `onSubmit`. */
export default function AvailabilityForm({
  editing,
  neighborhoodOptions,
  priceInsight,
  busy,
  onSubmit,
  onCancel,
}: AvailabilityFormProps) {
  const { t, i18n } = useTranslation();
  const { listing: listingLimits, pickupLeadHours } = useClientConfig();
  const [form, setForm] = useState<AvailabilityCreateDto>(() => (editing ? formOf(editing) : EMPTY_FORM));
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<
    'dates' | 'dayPrice' | 'street' | 'number' | 'neighborhood' | 'checkOut',
    string
  >>>({});
  const rangePickerRef = useRef<HTMLDivElement>(null);
  const rangeFpRef = useRef<Instance | null>(null);

  const selectedNeighborhoodId = useMemo(() => {
    if (!form.neighborhoodUri) return null;
    const match = neighborhoodOptions.find((n) => n.uri === form.neighborhoodUri);
    return match?.id ?? null;
  }, [form.neighborhoodUri, neighborhoodOptions]);

  const minStartDate = useMemo(
    () => minAvailabilityStartDateYmd(form.checkInTime, pickupLeadHours),
    [form.checkInTime, pickupLeadHours],
  );
  const pickerMinStartDate = editing && editing.startDate < minStartDate ? editing.startDate : minStartDate;

  useEffect(() => {
    const node = rangePickerRef.current;
    if (!node) return undefined;
    rangeFpRef.current?.destroy();
    const defaultDates: Date[] = [];
    if (form.startDate) {
      const start = dayStartFromYmd(form.startDate);
      if (start) defaultDates.push(start);
    }
    if (form.endDate) {
      const end = dayStartFromYmd(form.endDate);
      if (end) defaultDates.push(end);
    }
    rangeFpRef.current = flatpickr(node, {
      locale: flatpickrLocale(i18n.language),
      disableMobile: true,
      mode: 'range',
      inline: true,
      minDate: pickerMinStartDate,
      dateFormat: 'Y-m-d',
      defaultDate: defaultDates.length > 0 ? defaultDates : undefined,
      onChange: (dates) => {
        if (dates.length >= 1) update('startDate', ymd(dates[0]));
        if (dates.length >= 2) update('endDate', ymd(dates[1]));
        else if (dates.length === 1) update('endDate', '');
      },
    });
    return () => {
      rangeFpRef.current?.destroy();
      rangeFpRef.current = null;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [i18n.language, pickerMinStartDate]);

  useEffect(() => {
    const fp = rangeFpRef.current;
    if (!fp) return;
    if (form.startDate && form.endDate) {
      const start = dayStartFromYmd(form.startDate);
      const end = dayStartFromYmd(form.endDate);
      if (start && end) fp.setDate([start, end], false);
    } else if (form.startDate) {
      const start = dayStartFromYmd(form.startDate);
      if (start) fp.setDate([start], false);
    } else {
      fp.clear(false);
    }
  }, [form.startDate, form.endDate]);

  function availabilityErrorText(code: AvailabilityValidationError | null): string | null {
    if (!code) return null;
    return t(`owner.availability.errors.${code}`, {
      min: listingLimits.pricePerDayMin,
      integer: listingLimits.pricePerDayIntegerDigits,
      fraction: listingLimits.pricePerDayFractionDigits,
      minDate: minStartDate,
      hours: pickupLeadHours,
    });
  }

  function fieldErrorPatch(
    key: keyof AvailabilityCreateDto,
    next: AvailabilityCreateDto,
  ): Partial<typeof fieldErrors> {
    const leadMin = editing && next.startDate === editing.startDate ? undefined : minStartDate;
    if (key === 'startDate' || key === 'endDate') {
      return { dates: availabilityErrorText(availabilityDatesError(next, leadMin)) ?? undefined };
    }
    if (key === 'dayPrice') {
      return { dayPrice: availabilityErrorText(availabilityPriceError(next.dayPrice)) ?? undefined };
    }
    if (key === 'startPointStreet') {
      return { street: availabilityErrorText(availabilityStreetError(next.startPointStreet)) ?? undefined };
    }
    if (key === 'startPointNumber') {
      return { number: availabilityErrorText(availabilityNumberError(next.startPointNumber)) ?? undefined };
    }
    if (key === 'neighborhoodUri') {
      return {
        neighborhood: availabilityErrorText(availabilityNeighborhoodError(next.neighborhoodUri)) ?? undefined,
      };
    }
    if (key === 'checkInTime' || key === 'checkOutTime') {
      return {
        checkOut: availabilityErrorText(
          availabilityCheckTimesError(next.checkInTime, next.checkOutTime),
        ) ?? undefined,
      };
    }
    return {};
  }

  function update<K extends keyof AvailabilityCreateDto>(key: K, value: AvailabilityCreateDto[K]) {
    setForm((f) => {
      const next = { ...f, [key]: value };
      const patch = fieldErrorPatch(key, next);
      setFieldErrors((prev) => {
        const merged = { ...prev, ...patch };
        (Object.keys(patch) as (keyof typeof patch)[]).forEach((k) => {
          if (!merged[k]) delete merged[k];
        });
        return merged;
      });
      return next;
    });
  }

  function validateAllFields(): boolean {
    const leadMinStartDate = editing && form.startDate === editing.startDate ? undefined : minStartDate;
    const next: typeof fieldErrors = {};
    const dates = availabilityErrorText(availabilityDatesError(form, leadMinStartDate));
    const dayPrice = availabilityErrorText(availabilityPriceError(form.dayPrice));
    const street = availabilityErrorText(availabilityStreetError(form.startPointStreet));
    const number = availabilityErrorText(availabilityNumberError(form.startPointNumber));
    const neighborhood = availabilityErrorText(availabilityNeighborhoodError(form.neighborhoodUri));
    const checkOut = availabilityErrorText(
      availabilityCheckTimesError(form.checkInTime, form.checkOutTime),
    );
    if (dates) next.dates = dates;
    if (dayPrice) next.dayPrice = dayPrice;
    if (street) next.street = street;
    if (number) next.number = number;
    if (neighborhood) next.neighborhood = neighborhood;
    if (checkOut) next.checkOut = checkOut;
    setFieldErrors(next);
    return Object.keys(next).length === 0;
  }

  function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (validateAllFields()) {
      onSubmit(form);
      return;
    }
    const leadMinStartDate = editing && form.startDate === editing.startDate ? undefined : minStartDate;
    // Keep top alert empty for field rules; only focus first invalid.
    if (availabilityDatesError(form, leadMinStartDate)) {
      document.getElementById('availFormRangePicker')?.focus();
    } else if (availabilityPriceError(form.dayPrice)) {
      document.getElementById('availPrice')?.focus();
    } else if (availabilityStreetError(form.startPointStreet)) {
      document.getElementById('availStreet')?.focus();
    } else if (availabilityNumberError(form.startPointNumber)) {
      document.getElementById('availNumber')?.focus();
    } else if (availabilityNeighborhoodError(form.neighborhoodUri)) {
      document.getElementById('nb_dd_btn_availNeighborhood')?.focus();
    } else {
      document.getElementById('availCheckOut')?.focus();
    }
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      <div className="mb-3">
        <label className="form-label required-label" htmlFor="availFormRangePicker">
          {t('owner.availability.dateRange')}
        </label>
        <div
          id="availFormRangePicker"
          ref={rangePickerRef}
          className={`owner-cal-container${fieldErrors.dates ? ' is-invalid' : ''}`}
          tabIndex={-1}
        />
        {(form.startDate || form.endDate) && (
          <p className="small text-secondary mt-2 mb-0">
            {formatDateRange(form.startDate, form.endDate, i18n.language)}
          </p>
        )}
        {fieldErrors.dates ? (
          <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.dates}</div>
        ) : null}
      </div>

      <div className="mb-3">
        <PriceMarketInsightCard
          insight={priceInsight}
          priceInputId="availPrice"
          value={form.dayPrice > 0 ? form.dayPrice : null}
          onPriceChange={(price) => update('dayPrice', price)}
        >
          <input
            id="availPrice"
            type="number"
            min={0}
            step="0.01"
            className={`form-control js-listing-price-decimal${fieldErrors.dayPrice ? ' is-invalid' : ''}`}
            style={{ maxWidth: '12rem' }}
            value={form.dayPrice === 0 ? '' : form.dayPrice}
            aria-invalid={fieldErrors.dayPrice ? true : undefined}
            onChange={(e) => {
              const raw = e.target.value;
              update('dayPrice', raw === '' ? 0 : Number(raw));
            }}
            onBlur={() => {
              setFieldErrors((prev) => {
                const msg = availabilityErrorText(availabilityPriceError(form.dayPrice));
                if (!msg) {
                  const next = { ...prev };
                  delete next.dayPrice;
                  return next;
                }
                return { ...prev, dayPrice: msg };
              });
            }}
            required
          />
        </PriceMarketInsightCard>
        {fieldErrors.dayPrice ? (
          <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.dayPrice}</div>
        ) : null}
      </div>

      <div className="mb-3">
        <label className="form-label" htmlFor="nb_dd_btn_availNeighborhood">
          {t('owner.availability.neighborhood')}
        </label>
        <NeighborhoodPicker
          pickerId="availNeighborhood"
          neighborhoodList={neighborhoodOptions}
          anyLabel={t('owner.publish.selectPlaceholder')}
          searchPlaceholder={t('search.filter.neighborhood.search')}
          selectFieldLabel={t('owner.availability.neighborhood')}
          toggleAriaLabel={t('owner.availability.neighborhood')}
          allowMultiple={false}
          selectedNeighborhoodId={selectedNeighborhoodId}
          onSelectionChange={(ids) => {
            const raw = ids[0];
            const match = neighborhoodOptions.find((n) => String(n.id) === String(raw));
            update('neighborhoodUri', match?.uri ?? '');
          }}
        />
        {fieldErrors.neighborhood ? (
          <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.neighborhood}</div>
        ) : null}
      </div>

      <div className="row g-3 mb-3">
        <div className="col-md-8">
          <label className="form-label required-label" htmlFor="availStreet">{t('owner.availability.street')}</label>
          <input
            id="availStreet"
            className={`form-control${fieldErrors.street ? ' is-invalid' : ''}`}
            maxLength={listingLimits.addressStreetMaxLength}
            value={form.startPointStreet}
            aria-invalid={fieldErrors.street ? true : undefined}
            onChange={(e) => update('startPointStreet', e.target.value)}
            onBlur={() => {
              const msg = availabilityErrorText(availabilityStreetError(form.startPointStreet));
              setFieldErrors((prev) => {
                if (!msg) {
                  const next = { ...prev };
                  delete next.street;
                  return next;
                }
                return { ...prev, street: msg };
              });
            }}
            required
          />
          {fieldErrors.street ? (
            <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.street}</div>
          ) : null}
        </div>
        <div className="col-md-4">
          <label className="form-label" htmlFor="availNumber">{t('owner.availability.streetNumber')}</label>
          <input
            id="availNumber"
            className={`form-control${fieldErrors.number ? ' is-invalid' : ''}`}
            maxLength={listingLimits.addressNumberMaxLength}
            value={form.startPointNumber ?? ''}
            aria-invalid={fieldErrors.number ? true : undefined}
            onChange={(e) => update('startPointNumber', e.target.value)}
            onBlur={() => {
              const msg = availabilityErrorText(availabilityNumberError(form.startPointNumber));
              setFieldErrors((prev) => {
                if (!msg) {
                  const next = { ...prev };
                  delete next.number;
                  return next;
                }
                return { ...prev, number: msg };
              });
            }}
          />
          {fieldErrors.number ? (
            <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.number}</div>
          ) : null}
        </div>
      </div>

      <div className="row g-3 mb-3">
        <div className="col-md-6">
          <label className="form-label required-label" htmlFor="availCheckIn">{t('owner.availability.checkIn')}</label>
          <input
            id="availCheckIn"
            type="time"
            className={`form-control${fieldErrors.checkOut ? ' is-invalid' : ''}`}
            value={form.checkInTime}
            onChange={(e) => update('checkInTime', e.target.value)}
            required
          />
        </div>
        <div className="col-md-6">
          <label className="form-label required-label" htmlFor="availCheckOut">{t('owner.availability.checkOut')}</label>
          <input
            id="availCheckOut"
            type="time"
            className={`form-control${fieldErrors.checkOut ? ' is-invalid' : ''}`}
            value={form.checkOutTime}
            aria-invalid={fieldErrors.checkOut ? true : undefined}
            onChange={(e) => update('checkOutTime', e.target.value)}
            required
          />
          {fieldErrors.checkOut ? (
            <div className="text-danger d-block small mt-1" role="alert">{fieldErrors.checkOut}</div>
          ) : null}
        </div>
      </div>

      <div className="d-flex justify-content-end gap-2 mt-4">
        {editing && (
          <Button type="button" variant="outline-secondary" onClick={onCancel} disabled={busy}>
            {t('owner.availability.cancelEdit')}
          </Button>
        )}
        <Button type="submit" variant="primary" disabled={busy}>
          <i className="bi bi-check-lg me-1" aria-hidden="true" />
          {editing ? t('owner.availability.saveEdit') : t('owner.availability.create')}
        </Button>
      </div>
    </form>
  );
}
