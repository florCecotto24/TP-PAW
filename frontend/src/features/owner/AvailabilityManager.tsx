import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from 'react-bootstrap';
import { useLocation, useSearchParams } from 'react-router-dom';
import flatpickr from 'flatpickr';
import type { Instance } from 'flatpickr/dist/types/instance';
import type { Options } from 'flatpickr/dist/types/options';
import FlatpickrCalendar, { compactPrice, dayStartFromYmd, dayEndFromYmd, ymd } from '../../components/FlatpickrCalendar';
import { ConfirmModal, NeighborhoodPicker } from '../../components/ryden';
import PriceMarketInsightCard from '../../components/ryden/car/PriceMarketInsightCard';
import { formatCurrency } from '../../api/format';
import { formatDateRange, flatpickrLocale, formatMonthYear, shiftMonth, wallTodayYmd } from '../../i18n/dateFormat';
import { useClientConfig } from '../../api/clientConfig';
import { minAvailabilityStartDateYmd, availabilityDatesError, availabilityPriceError, availabilityStreetError, availabilityNumberError, availabilityNeighborhoodError, availabilityCheckTimesError, type AvailabilityValidationError } from './availabilityValidation';
import {
  createAvailability,
  fetchAvailability,
  fetchNeighborhoods,
  fetchOfferedStretches,
  stretchesInRange,
  stretchIdentity,
  updateAvailability,
  withdrawStretch,
} from './api';
import { fetchPriceMarketInsight } from '../browse/api';
import { useApiErrorMessage } from './hooks';
import { withoutOpenedMode } from './useUrlMode';
import type {
  AvailabilityCreateDto,
  AvailabilityDto,
  CarDto,
  NeighborhoodDto,
  OfferedStretchDto,
} from './types';

// Calendario de disponibilidad (reimplementa el viejo managePeriods/ownerCalendar):
// dibuja un calendario inline read-only del mes (vía Flatpickr) con los días
// reservables marcados y su precio por día; al clickear un día resalta la tarjeta
// del tramo que lo cubre. Debajo lista los tramos ofrecidos del mes (días seguidos
// que decide un mismo período). Editar carga el período guardado del que sale el
// tramo (`links.availability`); retirar quita solo los días del tramo.

function currentMonth(): string {
  const ymd = wallTodayYmd();
  return ymd.slice(0, 7);
}

function lastDayOfMonth(month: string): string {
  const [year, monthNumber] = month.split('-').map(Number);
  return ymd(new Date(year, monthNumber, 0));
}

const MONTH_PARAM = /^\d{4}-(0[1-9]|1[0-2])$/;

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

const ARROW_STEPS: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };

export default function AvailabilityManager({ car }: { car: CarDto }) {
  const { t, i18n } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const { listing: listingLimits, pickupLeadHours } = useClientConfig();

  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const monthParam = searchParams.get('month');
  const month = monthParam && MONTH_PARAM.test(monthParam) ? monthParam : currentMonth();
  function changeMonth(next: string) {
    if (next === month) return;
    const params = new URLSearchParams(searchParams);
    params.set('month', next);
    setSearchParams(params, { state: withoutOpenedMode(location.state) });
  }
  // The calendar keeps the handler it was created with, and a mode opened since then is in the URL too.
  const changeMonthRef = useRef(changeMonth);
  changeMonthRef.current = changeMonth;
  const goToMonth = useCallback((next: string) => changeMonthRef.current(next), []);
  // null until they are read: no stretch is different from not knowing them.
  const [stretches, setStretches] = useState<OfferedStretchDto[] | null>(null);
  const periods = useMemo(
    () => stretchesInRange(stretches ?? [], `${month}-01`, lastDayOfMonth(month)),
    [stretches, month],
  );
  const [neighborhoods, setNeighborhoods] = useState<NeighborhoodDto[]>([]);
  const [form, setForm] = useState<AvailabilityCreateDto>(EMPTY_FORM);
  // Período guardado que se edita, y el tramo desde el que se abrió la edición.
  const [editing, setEditing] = useState<AvailabilityDto | null>(null);
  const [editingStretch, setEditingStretch] = useState<OfferedStretchDto | null>(null);
  const [withdrawTarget, setWithdrawTarget] = useState<OfferedStretchDto | null>(null);
  const [overlapping, setOverlapping] = useState<OfferedStretchDto[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<
    'dates' | 'dayPrice' | 'street' | 'number' | 'neighborhood' | 'checkOut',
    string
  >>>({});
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [reloadTick, setReloadTick] = useState(0);
  const [highlightedKey, setHighlightedKey] = useState<string | null>(null);
  const [priceInsight, setPriceInsight] = useState<{
    minPrice: number;
    maxPrice: number;
    averagePrice: number;
  } | null>(null);
  const rangePickerRef = useRef<HTMLDivElement>(null);
  const alertsRef = useRef<HTMLDivElement>(null);
  const formSectionRef = useRef<HTMLDivElement>(null);
  const rangeFpRef = useRef<Instance | null>(null);

  const neighborhoodOptions = useMemo(
    () =>
      neighborhoods.map((n) => {
        const nid = n.links.self.split('?')[0].replace(/\/+$/, '').split('/').pop();
        return { id: Number(nid), name: n.name, uri: n.links.self };
      }),
    [neighborhoods],
  );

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

  const priceInsightLink = car.links['price-insight'];
  useEffect(() => {
    let active = true;
    if (!priceInsightLink) {
      setPriceInsight(null);
      return undefined;
    }
    fetchPriceMarketInsight(priceInsightLink)
      .then((res) => {
        if (!active) return;
        const data = res.data;
        // Basta 1 peer del mismo modelo (min===max es válido;
        // PriceMarketInsightCard expande la barra a 0…2×mercado sin spread).
        if (data != null && data.sampleCount >= 1) {
          setPriceInsight({
            minPrice: data.minPrice,
            maxPrice: data.maxPrice,
            averagePrice: data.averagePrice,
          });
        } else {
          setPriceInsight(null);
        }
      })
      .catch(() => { if (active) setPriceInsight(null); });
    return () => { active = false; };
  }, [priceInsightLink]);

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
  }, [i18n.language, editing, pickerMinStartDate]);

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

  useEffect(() => {
    let active = true;
    fetchNeighborhoods()
      .then((res) => { if (active) setNeighborhoods(res.data ?? []); })
      .catch(() => { /* opcional */ });
    return () => { active = false; };
  }, []);

  useEffect(() => {
    let active = true;
    setError(null);
    fetchOfferedStretches(car)
      .then((offered) => { if (active) setStretches(offered); })
      .catch((err) => { if (active) setError(errorMessage(err)); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [car.links['bookable-segments'], reloadTick]);

  // El aviso de guardado o el error quedan arriba del calendario: se traen a la vista.
  useEffect(() => {
    if (notice || error) alertsRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
  }, [notice, error]);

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

  // Calendario inline read-only del mes: marca los días reservables con su precio
  // por día y, al hacer clic en un día, resalta la tarjeta del período que lo cubre
  // (réplica de ownerCalendar.js). El cambio de mes recarga los períodos del mes.
  const ownerCalendarOptions = useMemo<Options>(() => {
    const enable = periods
      .map((p) => {
        const from = dayStartFromYmd(p.from);
        const to = dayEndFromYmd(p.to);
        return from && to ? { from, to } : null;
      })
      .filter((r): r is { from: Date; to: Date } => r != null);
    const monthStart = `${month}-01`;
    const firstDay = periods
      .map((p) => (p.from < monthStart ? monthStart : p.from))
      .sort()[0];
    // OJO: flatpickr rompe si enable/disable llegan === undefined (parseDateRules
    // hace .slice sobre undefined). Sólo seteamos la clave que corresponde.
    const opts: Options = {
      inline: true,
      mode: 'single',
      clickOpens: false,
      showMonths: 1,
      defaultDate: monthStart,
      // defaultDate also selects the 1st when it is enabled, and is dropped when no day is: clear it and jump explicitly.
      onReady: (_dates, _str, fp) => {
        fp.clear(false);
        fp.jumpToDate(monthStart, false);
      },
      onMonthChange: (_dates, _str, fp) =>
        goToMonth(`${fp.currentYear}-${String(fp.currentMonth + 1).padStart(2, '0')}`),
      onDayCreate: (selected, _s, _fp, dayElem) => {
        const date = (dayElem as HTMLElement & { dateObj?: Date }).dateObj;
        if (!date) return;
        const d = ymd(date);
        const seg = periods.find((p) => p.from <= d && d <= p.to);
        if (seg) {
          const priceEl = document.createElement('span');
          priceEl.className = 'fp-day-price';
          priceEl.textContent = compactPrice(seg.dayPrice);
          dayElem.appendChild(priceEl);
          dayElem.setAttribute('role', 'button');
          // One Tab stop for the whole grid; the arrows move between days.
          if (d === (selected.length > 0 ? ymd(selected[0]) : firstDay)) dayElem.tabIndex = 0;
          dayElem.addEventListener('keydown', (e: KeyboardEvent) => {
            if (e.key === ' ') {
              e.preventDefault();
              dayElem.click();
            } else if (e.key === 'Tab') {
              // Flatpickr cancels Shift+Tab to focus its input, which here is a div: focus would be trapped.
              e.stopPropagation();
            } else if (e.key in ARROW_STEPS && !e.ctrlKey) {
              // Flatpickr's own arrows change the month when they find no enabled day, and the focus is lost.
              e.preventDefault();
              e.stopPropagation();
              const days = Array.from<Element>(dayElem.parentElement?.children ?? []);
              const step = ARROW_STEPS[e.key];
              let to = days.indexOf(dayElem) + step;
              while (days[to]?.matches('.flatpickr-disabled, .prevMonthDay, .nextMonthDay')) to += step;
              const target = days[to];
              if (target instanceof HTMLElement) target.focus();
            }
          });
        }
      },
    };
    if (enable.length > 0) opts.enable = enable;
    else opts.disable = [() => true];
    return opts;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [periods, month, goToMonth]);

  const onCalendarDayClick = useCallback((dates: Date[]) => {
    if (dates.length === 0) return;
    const d = ymd(dates[0]);
    // Si varios períodos cubren el día, gana el más reciente (último en la lista).
    const covering = periods.filter((p) => p.from <= d && d <= p.to);
    const best = covering.length > 0 ? covering[covering.length - 1] : null;
    setHighlightedKey(best ? stretchIdentity(best) : null);
  }, [periods]);

  // El tramo trae sus propias fechas y la ubicación pública (sin número): el
  // formulario se llena con el período guardado, que es el recurso que se edita.
  async function startEdit(stretch: OfferedStretchDto) {
    const link = stretch.links.availability;
    if (!link) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const period = (await fetchAvailability(link)).data;
      if (!period?.links.self) throw new Error('owner.availability.missingSelfLink');
      setEditing(period);
      setEditingStretch(stretch);
      setFieldErrors({});
      setForm({
        startDate: period.startDate,
        endDate: period.endDate,
        dayPrice: period.dayPrice,
        startPointStreet: period.startPointStreet,
        startPointNumber: period.startPointNumber ?? '',
        neighborhoodUri: period.links.neighborhood ?? '',
        checkInTime: period.checkInTime,
        checkOutTime: period.checkOutTime,
      });
      formSectionRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    } catch (err) {
      setError(errorMessage(err, 'owner.availability.errors.loadPeriodFailed'));
    } finally {
      setBusy(false);
    }
  }

  function resetForm() {
    setEditing(null);
    setEditingStretch(null);
    setForm(EMPTY_FORM);
    setFieldErrors({});
  }

  const editingCoversMore = editing != null && editingStretch != null
    && (editing.startDate !== editingStretch.from || editing.endDate !== editingStretch.to);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setNotice(null);
    if (!validateAllFields()) {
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
      return;
    }
    if (!editing) {
      // Un período nuevo decide sus días por encima de los que ya están: se avisa antes.
      setBusy(true);
      try {
        const covered = stretchesInRange(
          stretches ?? await fetchOfferedStretches(car), form.startDate, form.endDate);
        if (covered.length > 0) {
          setOverlapping(covered);
          return;
        }
      } catch (err) {
        setError(errorMessage(err, 'owner.availability.errors.saveFailed'));
        return;
      } finally {
        setBusy(false);
      }
    }
    await save();
  }

  async function save() {
    setOverlapping(null);
    setBusy(true);
    try {
      if (editing) await updateAvailability(editing, form);
      else await createAvailability(car, form);
      resetForm();
      setNotice(editing ? t('owner.availability.updatedNotice') : t('owner.availability.createdNotice'));
      setReloadTick((n) => n + 1);
    } catch (err) {
      setError(errorMessage(err, 'owner.availability.errors.saveFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function onWithdraw(stretch: OfferedStretchDto) {
    setWithdrawTarget(null);
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      await withdrawStretch(car, stretch);
      if (editingStretch && stretchIdentity(editingStretch) === stretchIdentity(stretch)) resetForm();
      setNotice(t('owner.availability.withdrawnNotice'));
      setReloadTick((n) => n + 1);
    } catch (err) {
      setError(errorMessage(err, 'owner.availability.errors.withdrawFailed'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <article className="card ry-glass-flat rounded-4 mb-4" id="availabilityDisplaySection">
      <div className="card-body p-4">
        <div className="d-flex align-items-center justify-content-between gap-2 mb-3 flex-wrap">
          <h2 className="h5 fw-semibold mb-0">{t('owner.availability.title')}</h2>
          <div className="d-flex align-items-center gap-2" role="group" aria-labelledby="availMonthLabel">
            <span id="availMonthLabel" className="form-label small mb-0 text-secondary">
              {t('owner.availability.month')}
            </span>
            <div className="d-flex align-items-center gap-1">
              <button
                type="button"
                className="btn btn-sm btn-outline-secondary"
                aria-label={t('owner.availability.prevMonth')}
                onClick={() => goToMonth(shiftMonth(month, -1))}
              >
                <i className="bi bi-chevron-left" aria-hidden="true" />
              </button>
              <span className="small fw-semibold text-nowrap px-1" id="availMonth">
                {formatMonthYear(month, i18n.language)}
              </span>
              <button
                type="button"
                className="btn btn-sm btn-outline-secondary"
                aria-label={t('owner.availability.nextMonth')}
                onClick={() => goToMonth(shiftMonth(month, 1))}
              >
                <i className="bi bi-chevron-right" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>

        <div ref={alertsRef}>
          {error && <div className="alert alert-danger py-2 small" role="alert">{error}</div>}
          {notice && <div className="alert alert-success py-2 small" role="status">{notice}</div>}
        </div>

        <div className="owner-cal-container owner-cal-readonly mb-3">
          <FlatpickrCalendar options={ownerCalendarOptions} onChange={onCalendarDayClick} />
        </div>

        {periods.length === 0 ? (
          <p className="text-secondary mb-4">{t('owner.availability.empty')}</p>
        ) : (
          <div className="d-flex flex-column gap-2 mb-4">
            {periods.map((p) => {
              const key = stretchIdentity(p);
              return (
              <div
                key={key}
                aria-current={highlightedKey === key ? 'true' : undefined}
                className={`manage-period-card p-3 border rounded-3 bg-light d-flex align-items-center justify-content-between gap-2 flex-wrap${highlightedKey === key ? ' period-highlighted' : ''}`}
              >
                <div className="d-flex align-items-center gap-2 min-w-0">
                  <i className="bi bi-calendar-range text-primary flex-shrink-0" aria-hidden="true" />
                  <div className="min-w-0">
                    <span className="fw-medium d-block">{formatDateRange(p.from, p.to, i18n.language)}</span>
                    <span className="small text-secondary">
                      {formatCurrency(p.dayPrice)}/{t('owner.availability.perDay')} · {p.location} · {p.checkInTime}&ndash;{p.checkOutTime}
                    </span>
                  </div>
                </div>
                <div className="d-flex align-items-center gap-2 flex-shrink-0">
                  <button
                    type="button"
                    className="btn btn-sm btn-outline-secondary"
                    onClick={() => startEdit(p)}
                    disabled={busy}
                    aria-label={t('owner.availability.edit')}
                  >
                    <i className="bi bi-pencil" aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    className="btn btn-sm btn-outline-danger"
                    onClick={() => setWithdrawTarget(p)}
                    disabled={busy}
                    aria-label={t('owner.availability.withdraw')}
                  >
                    <i className="bi bi-trash" aria-hidden="true" />
                  </button>
                </div>
              </div>
              );
            })}
          </div>
        )}

        <div className="border-top pt-4" ref={formSectionRef}>
          <h3 className="h6 fw-semibold mb-3">
            {editing ? t('owner.availability.editTitle') : t('owner.availability.createTitle')}
          </h3>
          {editing && editingCoversMore && (
            <div className="alert alert-info py-2 small" role="note">
              {t('owner.availability.editWholePeriod', {
                range: formatDateRange(editing.startDate, editing.endDate, i18n.language),
              })}
            </div>
          )}
          <form onSubmit={onSubmit} noValidate>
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
                <Button type="button" variant="outline-secondary" onClick={resetForm} disabled={busy}>
                  {t('owner.availability.cancelEdit')}
                </Button>
              )}
              <Button type="submit" variant="primary" disabled={busy}>
                <i className="bi bi-check-lg me-1" aria-hidden="true" />
                {editing ? t('owner.availability.saveEdit') : t('owner.availability.create')}
              </Button>
            </div>
          </form>
        </div>
      </div>

      <ConfirmModal
        id="availabilityWithdrawModal"
        title={t('owner.availability.withdrawTitle')}
        message={withdrawTarget
          ? t('owner.availability.withdrawConfirm', {
            range: formatDateRange(withdrawTarget.from, withdrawTarget.to, i18n.language),
          })
          : ''}
        action="#"
        cancelLabel={t('owner.availability.cancelEdit')}
        confirmLabel={t('owner.availability.withdraw')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        open={withdrawTarget != null}
        onOpenChange={(open) => { if (!open) setWithdrawTarget(null); }}
        onSubmit={(e) => {
          e.preventDefault();
          if (withdrawTarget) void onWithdraw(withdrawTarget);
        }}
      />

      <ConfirmModal
        id="availabilityOverlapModal"
        title={t('owner.availability.overlapTitle')}
        message={overlapping
          ? t('owner.availability.overlapConfirm', {
            ranges: overlapping
              .map((s) => formatDateRange(s.from, s.to, i18n.language))
              .join(', '),
          })
          : ''}
        action="#"
        cancelLabel={t('owner.availability.cancelEdit')}
        confirmLabel={t('owner.availability.create')}
        open={overlapping != null}
        onOpenChange={(open) => { if (!open) setOverlapping(null); }}
        onSubmit={(e) => {
          e.preventDefault();
          void save();
        }}
      />
    </article>
  );
}
