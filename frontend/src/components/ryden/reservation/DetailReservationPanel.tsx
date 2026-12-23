import type { FormEvent, ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { formatCurrency } from '../../../api/format';
import { formatWallDay } from '../../../i18n/dateFormat';
import { formatCompactPrice } from '../../../i18n/numberFormat';
import { myCarDetail, newReservation } from '../../../routes/paths';
import Button from '../primitives/Button';

export interface DetailReservationPanelProps {
  carId: number;
  carName: string;
  dailyPrice: number | null;
  priceFrom?: boolean;
  marketInsight?: { averagePrice: number; sampleCount: number } | null;
  maxBillableDays: number;
  minimumRentalDays?: number | null;
  blockReason?: 'owner' | 'loadError' | 'blocked' | 'noDates' | null;
  /** Asks for the dates again when they failed to load. */
  onRetry?: () => void;
  similarHref?: string;
  /** Slot for the inline Flatpickr calendar (rendered after the anchor input). */
  calendarSlot?: ReactNode;
  fromDateTime?: string;
  untilDateTime?: string;
  reservationTotal?: string;
  submitDisabled?: boolean;
  pickupTimeLabel?: string;
  returnTimeLabel?: string;
  pickupLocationLabel?: string;
  returnLocationLabel?: string;
  priceGroups?: { dayPrice: number; days: number }[];
  totalAmount?: number | null;
  showPricingSummary?: boolean;
  showDateAlert?: boolean;
  /** The dates the visitor came with are not offered, so none is selected. */
  showUnavailableDatesAlert?: boolean;
  showMaxBillableAlert?: boolean;
  minRentalDaysAlert?: string | null;
  onSubmit?: (e: FormEvent<HTMLFormElement>) => void;
  actionHref?: string;
}

const NO_VALUE = '\u2014';

function TimeTile({ label, dateTime, timeKey, time }: { label: string; dateTime: string; timeKey: string; time: string }) {
  const { t, i18n } = useTranslation();
  const day = dateTime ? formatWallDay(dateTime, 'weekday', i18n.language) : null;
  return (
    <div className="ry-booking__tile">
      <span className="ry-booking__tile-label">{label}</span>
      {day ? (
        <>
          <span className="ry-booking__tile-day">{day}</span>
          {time !== NO_VALUE ? <span className="ry-booking__tile-time">{t(timeKey, { time })}</span> : null}
        </>
      ) : (
        <span className="ry-booking__tile-time">{t('detailReservationPanel.pickDate')}</span>
      )}
    </div>
  );
}

function Notice({ icon, title, children }: { icon: string; title: string; children?: ReactNode }) {
  return (
    <div className="ry-booking__notice">
      <i className={`bi ${icon} ry-booking__notice-icon`} aria-hidden="true"></i>
      <div className="ry-booking__notice-text">
        <p className="ry-booking__notice-title">{title}</p>
        {children}
      </div>
    </div>
  );
}

/** The car detail's booking panel ({@code #reservar}): price, market note, calendar, times, total and CTA. */
export default function DetailReservationPanel({
  carId,
  carName,
  dailyPrice,
  priceFrom = false,
  marketInsight,
  maxBillableDays,
  minimumRentalDays,
  blockReason = null,
  onRetry,
  similarHref,
  calendarSlot,
  fromDateTime = '',
  untilDateTime = '',
  reservationTotal = '',
  submitDisabled = false,
  pickupTimeLabel = NO_VALUE,
  returnTimeLabel = NO_VALUE,
  pickupLocationLabel = NO_VALUE,
  returnLocationLabel = NO_VALUE,
  priceGroups = [],
  totalAmount,
  showPricingSummary = false,
  showDateAlert = false,
  showUnavailableDatesAlert = false,
  showMaxBillableAlert = false,
  minRentalDaysAlert,
  onSubmit,
  actionHref,
}: DetailReservationPanelProps) {
  const { t } = useTranslation();
  const action = actionHref ?? newReservation(carId);
  const competitive = dailyPrice != null && marketInsight != null && dailyPrice <= marketInsight.averagePrice;
  const samePlace = pickupLocationLabel === returnLocationLabel || returnLocationLabel === NO_VALUE;
  const showMinimum = minimumRentalDays != null && minimumRentalDays > 1;
  const hasHead = dailyPrice != null || marketInsight != null || showMinimum;

  const head = (
    <div className="ry-booking__head">
      {dailyPrice != null ? (
        <p className="ry-booking__price">
          {priceFrom ? <span className="ry-booking__muted">{t('detailReservationPanel.priceFrom')}</span> : null}
          <span className="ry-booking__amount">{formatCurrency(dailyPrice)}</span>
          <span className="ry-booking__per">{t('detailReservationPanel.perDay')}</span>
        </p>
      ) : null}
      {marketInsight ? (
        <div className="ry-booking__market">
          {competitive ? <span className="ry-booking__badge">{t('detailReservationPanel.market.competitive')}</span> : null}
          <span className="ry-booking__muted">
            {t('detailReservationPanel.market.average', {
              price: formatCurrency(Math.round(marketInsight.averagePrice)),
              count: marketInsight.sampleCount,
            })}
          </span>
        </div>
      ) : null}
      {showMinimum ? (
        <p className="ry-booking__min">
          <i className="bi bi-calendar-check" aria-hidden="true"></i>
          {t('carDetail.minRentalDays', { count: minimumRentalDays })}
        </p>
      ) : null}
    </div>
  );

  let body: ReactNode;
  if (blockReason === 'owner') {
    body = (
      <Notice icon="bi-key" title={t('detailReservationPanel.owner.title')}>
        <p className="ry-booking__notice-body">{t('detailReservationPanel.owner.body')}</p>
        <Button variant="primary" withArrow href={myCarDetail(carId)}>
          {t('detailReservationPanel.owner.manage')}
        </Button>
      </Notice>
    );
  } else if (blockReason === 'loadError') {
    body = (
      <Notice icon="bi-exclamation-triangle" title={t('browse.detail.availabilityError')}>
        <button type="button" className="btn btn-light" onClick={onRetry}>
          {t('apiError.retry')}
        </button>
      </Notice>
    );
  } else if (blockReason === 'noDates') {
    body = (
      <Notice icon="bi-calendar-x" title={t('browse.detail.noAvailability')}>
        {similarHref ? (
          <a className="btn btn-light" href={similarHref}>
            {t('detailReservationPanel.noDates.similar')}
          </a>
        ) : null}
      </Notice>
    );
  } else {
    body = (
      <form action={action} method="get" id="detailReservationForm" className="ry-booking__form" onSubmit={onSubmit}>
        <input type="hidden" name="carName" value={carName} />
        <input type="hidden" name="reservationTotal" id="detail_reservation_total_hint" value={reservationTotal} />

        <div className="ry-booking__dates">
          <span className="ry-booking__label" id="detail_dates_label">
            {t('detailReservationPanel.pickupReturnDates')}
          </span>
          <span className="ry-booking__muted">
            {t('detailReservationPanel.maxBillableDays.hint', { days: maxBillableDays })}
          </span>
        </div>

        <div className="ry-booking-cal" role="group" aria-labelledby="detail_dates_label">
          <input
            type="text"
            id="detail_daterange"
            className="detail-daterange-anchor"
            readOnly
            aria-hidden="true"
            tabIndex={-1}
            aria-label={t('detailReservationPanel.dates.ariaLabel')}
          />
          {calendarSlot}
          <div className="ry-booking-cal__legend">
            <span className="ry-booking-cal__key">
              <span className="ry-booking-cal__swatch" aria-hidden="true"></span>
              {t('detailReservationPanel.calendar.legendSelection')}
            </span>
            <span className="ry-booking-cal__key">
              <span className="ry-booking-cal__sample ry-booking-cal__sample--off" aria-hidden="true">12</span>
              {t('detailReservationPanel.calendar.legendUnavailable')}
            </span>
            {dailyPrice != null ? (
              <span className="ry-booking-cal__key">
                <span className="ry-booking-cal__sample" aria-hidden="true">{formatCompactPrice(dailyPrice)}</span>
                {t('detailReservationPanel.calendar.legendPrice')}
              </span>
            ) : null}
          </div>
          <input type="hidden" name="fromDateTime" id="detail_from_hidden" value={fromDateTime} />
          <input type="hidden" name="untilDateTime" id="detail_until_hidden" value={untilDateTime} />
        </div>

        <div className="ry-booking__tiles">
          <TimeTile
            label={t('detailReservationPanel.pickupTile')}
            dateTime={fromDateTime}
            timeKey="detailReservationPanel.pickupTime"
            time={pickupTimeLabel}
          />
          <TimeTile
            label={t('detailReservationPanel.returnTile')}
            dateTime={untilDateTime}
            timeKey="detailReservationPanel.returnTime"
            time={returnTimeLabel}
          />
        </div>

        {pickupLocationLabel !== NO_VALUE ? (
          <div className="ry-booking__place">
            <i className="bi bi-geo-alt" aria-hidden="true"></i>
            <div className="ry-booking__place-lines">
              {samePlace ? (
                <span className="ry-booking__place-line">
                  <span className="ry-booking__tile-label">{t('detailReservationPanel.place')}</span>
                  <span className="ry-booking__place-value ryden-text-break">{pickupLocationLabel}</span>
                </span>
              ) : (
                <>
                  <span className="ry-booking__place-line">
                    <span className="ry-booking__tile-label">{t('detailReservationPanel.pickupLocation')}</span>
                    <span className="ry-booking__place-value ryden-text-break">{pickupLocationLabel}</span>
                  </span>
                  <span className="ry-booking__place-line">
                    <span className="ry-booking__tile-label">{t('detailReservationPanel.returnLocation')}</span>
                    <span className="ry-booking__place-value ryden-text-break">{returnLocationLabel}</span>
                  </span>
                </>
              )}
            </div>
          </div>
        ) : null}

        {showPricingSummary && totalAmount != null ? (
          <>
            <hr className="ry-booking__rule" />
            <div className="ry-booking__total" id="detail_pricing_summary">
              <span className="ry-booking__total-text">
                <span className="ry-booking__label">{t('detailReservationPanel.total')}</span>
                {priceGroups.map((group) => (
                  <span className="ry-booking__muted" key={group.dayPrice}>
                    {t('detailReservationPanel.totalLine', { count: group.days, price: formatCurrency(group.dayPrice) })}
                  </span>
                ))}
              </span>
              <span className="ry-booking__total-amount" id="detail_total_amount">
                {formatCurrency(totalAmount)}
              </span>
            </div>
          </>
        ) : null}

        {showUnavailableDatesAlert ? (
          <div className="alert alert-warning mb-0" role="alert">
            {t('detailReservationPanel.unavailableDatesAlert')}
          </div>
        ) : null}
        <div className="alert alert-danger mb-0" id="detail_date_alert" role="alert" hidden={!showDateAlert}>
          {t('detailReservationPanel.dateAlert')}
        </div>
        <div className="alert alert-danger mb-0" id="detail_max_billable_alert" role="alert" hidden={!showMaxBillableAlert}>
          {t('validation.reservationForm.maxBillableDays', { days: maxBillableDays })}
        </div>
        <div className="alert alert-warning mb-0" id="detail_min_rental_days_alert" role="alert" hidden={!minRentalDaysAlert}>
          {minRentalDaysAlert}
        </div>

        {blockReason === 'blocked' ? (
          <Notice icon="bi-lock" title={t('detailReservationPanel.blocked.title')}>
            <p className="ry-booking__notice-body">{t('detailReservationPanel.blocked.body')}</p>
          </Notice>
        ) : (
          <>
            <Button
              withArrow
              type="submit"
              variant="primary"
              size="lg"
              cssClass="ry-booking__cta"
              id="detailReservationSubmitBtn"
              disabled={submitDisabled}
            >
              {t('detailReservationPanel.startReservation')}
            </Button>
            <div className="ry-booking__notes">
              <p>
                <i className="bi bi-info-circle" aria-hidden="true"></i>
                {t('detailReservationPanel.disclaimer')}
              </p>
              <p>
                <i className="bi bi-receipt" aria-hidden="true"></i>
                {t('detailReservationPanel.transferNote')}
              </p>
            </div>
          </>
        )}
      </form>
    );
  }

  return (
    <section id="reservar" className="ry-booking ry-glass" aria-labelledby="detail-booking-title">
      <h2 className="ry-visually-hidden" id="detail-booking-title">
        {t('detailReservationPanel.title')}
      </h2>
      {hasHead ? (
        <>
          {head}
          <hr className="ry-booking__rule" />
        </>
      ) : null}
      {body}
    </section>
  );
}
