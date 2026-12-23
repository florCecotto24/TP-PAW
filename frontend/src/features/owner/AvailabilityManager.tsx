import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation, useSearchParams } from 'react-router-dom';
import type { Options } from 'flatpickr/dist/types/options';
import FlatpickrCalendar, { compactPrice, dayStartFromYmd, dayEndFromYmd, ymd } from '../../components/FlatpickrCalendar';
import { ConfirmModal } from '../../components/ryden';
import { formatCurrency } from '../../api/format';
import { formatDateRange, formatMonthYear, shiftMonth, wallTodayYmd } from '../../i18n/dateFormat';
import { idFromUri } from '../../api/uri';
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
import AvailabilityForm, { type PriceInsight } from './components/AvailabilityForm';
import { useApiErrorMessage } from './hooks';
import { useUrlMode, withoutOpenedMode } from './useUrlMode';
import type {
  AvailabilityCreateDto,
  AvailabilityDto,
  CarDto,
  CarStatus,
  NeighborhoodDto,
  OfferedStretchDto,
} from './types';

// Availability calendar of the owner. It marks the bookable days of the month with their price, and a click on a day
// highlights the card of its segment. Below, the segments offered that month (days in a row that one period decides).
// Editing loads the stored period (`links.availability`); withdrawing removes only the days of the segment.

function currentMonth(): string {
  const ymd = wallTodayYmd();
  return ymd.slice(0, 7);
}

function lastDayOfMonth(month: string): string {
  const [year, monthNumber] = month.split('-').map(Number);
  return ymd(new Date(year, monthNumber, 0));
}

const MONTH_PARAM = /^\d{4}-(0[1-9]|1[0-2])$/;

/** The statuses in which the server takes a new period; the others have to be sorted out first. */
const STATUSES_THAT_TAKE_PERIODS: readonly CarStatus[] = ['active', 'paused', 'unavailable'];

const ARROW_STEPS: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };

interface AvailabilityManagerProps {
  car: CarDto;
  /** The account of the owner is blocked: the periods are only shown. */
  blocked?: boolean;
  /** Runs after days are offered, edited or withdrawn: that can change the status of the car. */
  onChanged?: () => void;
}

export default function AvailabilityManager({ car, blocked = false, onChanged }: AvailabilityManagerProps) {
  const { t, i18n } = useTranslation();
  const errorMessage = useApiErrorMessage();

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

  // A car paused by an admin or missing documents still takes changes to the periods it has.
  const takesNewPeriods = STATUSES_THAT_TAKE_PERIODS.includes(car.status);

  // null until they are read: no stretch is different from not knowing them.
  const [stretches, setStretches] = useState<OfferedStretchDto[] | null>(null);
  const periods = useMemo(
    () => stretchesInRange(stretches ?? [], `${month}-01`, lastDayOfMonth(month)),
    [stretches, month],
  );
  const [neighborhoods, setNeighborhoods] = useState<NeighborhoodDto[]>([]);
  // `?period=` names the stored period being edited; one that offers no day is ignored.
  const editMode = useUrlMode('period');
  const closeEditMode = editMode.close;
  const editingStretch = editMode.value === null
    ? undefined
    : stretches?.find((stretch) => idFromUri(stretch.links.availability) === editMode.value);
  const editingLink = editingStretch?.links.availability;
  const [period, setPeriod] = useState<AvailabilityDto | null>(null);
  const loadingPeriod = editingLink !== undefined && !period;
  const [createdCount, setCreatedCount] = useState(0);
  const [withdrawTarget, setWithdrawTarget] = useState<OfferedStretchDto | null>(null);
  const [overlapping, setOverlapping] = useState<{
    covered: OfferedStretchDto[];
    form: AvailabilityCreateDto;
  } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [reloadTick, setReloadTick] = useState(0);
  const [highlightedKey, setHighlightedKey] = useState<string | null>(null);
  const [priceInsight, setPriceInsight] = useState<PriceInsight | null>(null);
  const alertsRef = useRef<HTMLDivElement>(null);
  const formSectionRef = useRef<HTMLDivElement>(null);

  const neighborhoodOptions = useMemo(
    () =>
      neighborhoods.map((n) => {
        const nid = n.links.self.split('?')[0].replace(/\/+$/, '').split('/').pop();
        return { id: Number(nid), name: n.name, uri: n.links.self };
      }),
    [neighborhoods],
  );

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
        // One other car of the same model is enough: with min === max the card widens the bar by itself.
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
    let active = true;
    fetchNeighborhoods()
      .then((res) => { if (active) setNeighborhoods(res.data ?? []); })
      .catch(() => { /* the list stays empty */ });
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

  // The notice and the error are above the calendar, so the page scrolls to them.
  useEffect(() => {
    if (notice || error) alertsRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
  }, [notice, error]);

  // Marks the bookable days with their price; a click highlights the card that covers the day.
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
    // Flatpickr breaks when enable or disable is `undefined`, so only the one that applies is set.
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
    // When several cover the day, the newest one decides it.
    const covering = periods.filter((p) => p.from <= d && d <= p.to);
    const best = covering.length > 0 ? covering[covering.length - 1] : null;
    setHighlightedKey(best ? stretchIdentity(best) : null);
  }, [periods]);

  function scrollToForm() {
    formSectionRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
  }

  // The segment has the public location, without the street number, so the form is filled from the stored period.
  useEffect(() => {
    if (!editingLink) return undefined;
    let active = true;
    fetchAvailability(editingLink)
      .then((res) => {
        if (!active) return;
        setPeriod(res.data);
        scrollToForm();
      })
      .catch((err) => {
        if (!active) return;
        setError(errorMessage(err, 'owner.availability.errors.loadPeriodFailed'));
        closeEditMode();
      });
    return () => {
      active = false;
      setPeriod(null);
    };
  }, [editingLink, errorMessage, closeEditMode]);

  function startEdit(stretch: OfferedStretchDto) {
    const id = idFromUri(stretch.links.availability);
    if (!id) return;
    setError(null);
    setNotice(null);
    if (id === editMode.value) scrollToForm();
    else editMode.open(id);
  }

  async function onSubmit(form: AvailabilityCreateDto) {
    setError(null);
    setNotice(null);
    if (!period) {
      // A new period decides its days over the older ones, so the owner is told first.
      setBusy(true);
      try {
        const covered = stretchesInRange(
          stretches ?? await fetchOfferedStretches(car), form.startDate, form.endDate);
        if (covered.length > 0) {
          setOverlapping({ covered, form });
          return;
        }
      } catch (err) {
        setError(errorMessage(err, 'owner.availability.errors.saveFailed'));
        return;
      } finally {
        setBusy(false);
      }
    }
    await save(form);
  }

  async function save(form: AvailabilityCreateDto) {
    setOverlapping(null);
    setBusy(true);
    try {
      if (period) {
        await updateAvailability(period, form);
        closeEditMode();
      } else {
        await createAvailability(car, form);
        setCreatedCount((n) => n + 1);
      }
      setNotice(period ? t('owner.availability.updatedNotice') : t('owner.availability.createdNotice'));
      setReloadTick((n) => n + 1);
      onChanged?.();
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
      const { availability } = stretch.links;
      const periodLeft = stretches?.some((other) => other !== stretch && other.links.availability === availability);
      if (availability === editingLink && !periodLeft) closeEditMode();
      setNotice(t('owner.availability.withdrawnNotice'));
      setReloadTick((n) => n + 1);
      onChanged?.();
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
          {/* The day prices come from the onDayCreate the calendar was created with: new stretches need a new one. */}
          <FlatpickrCalendar key={JSON.stringify(periods)} options={ownerCalendarOptions} onChange={onCalendarDayClick} />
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
                {blocked ? null : (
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
                  {p.to >= wallTodayYmd() ? (
                    <button
                      type="button"
                      className="btn btn-sm btn-outline-danger"
                      onClick={() => setWithdrawTarget(p)}
                      disabled={busy}
                      aria-label={t('owner.availability.withdraw')}
                    >
                      <i className="bi bi-trash" aria-hidden="true" />
                    </button>
                  ) : null}
                </div>
                )}
              </div>
              );
            })}
          </div>
        )}

        <div className="border-top pt-4" ref={formSectionRef}>
          {blocked || (!period && !takesNewPeriods) ? (
            <p className="text-secondary small mb-0">
              {t(`owner.availability.noNewPeriods.${blocked ? 'blocked' : car.status}`)}
            </p>
          ) : (
          <>
          <h3 className="h6 fw-semibold mb-3">
            {period ? t('owner.availability.editTitle') : t('owner.availability.createTitle')}
          </h3>
          {period && editingStretch
            && (period.startDate !== editingStretch.from || period.endDate !== editingStretch.to) && (
            <div className="alert alert-info py-2 small" role="note">
              {t('owner.availability.editWholePeriod', {
                range: formatDateRange(period.startDate, period.endDate, i18n.language),
              })}
            </div>
          )}
          <AvailabilityForm
            key={period?.links.self ?? `new-${createdCount}`}
            editing={period}
            neighborhoodOptions={neighborhoodOptions}
            priceInsight={priceInsight}
            busy={busy || loadingPeriod}
            onSubmit={(form) => { void onSubmit(form); }}
            onCancel={editMode.close}
          />
          </>
          )}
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
            ranges: overlapping.covered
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
          if (overlapping) void save(overlapping.form);
        }}
      />
    </article>
  );
}
