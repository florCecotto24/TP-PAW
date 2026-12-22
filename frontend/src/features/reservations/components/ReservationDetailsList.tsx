import { useTranslation } from 'react-i18next';
import { statusBadgeClass } from '../../../components/ryden/reservation/ReservationCard';
import { formatDateTime, formatHandoverTime, formatPrice, statusLabelKey } from '../format';
import { visibleDeadlines } from '../reservationActions';
import type { ReservationDto } from '../types';

function pickupAddress(reservation: ReservationDto): string {
  const parts = [
    reservation.pickupStreet,
    reservation.pickupNumber,
    reservation.pickupNeighborhood,
  ].filter(Boolean);
  return parts.join(' ') || '—';
}

export default function ReservationDetailsList({ reservation }: { reservation: ReservationDto }) {
  const { t } = useTranslation();
  const deadlines = visibleDeadlines(reservation);

  return (
    <section className="ry-glass-flat rounded-4 p-4 mb-4">
      <h2 className="h5 fw-semibold mb-3">{t('res.detail.detailsTitle')}</h2>
      <dl className="row small mb-0">
        <dt className="col-sm-4 text-secondary">{t('res.detail.status')}</dt>
        <dd className="col-sm-8">
          <span className={`badge ${statusBadgeClass(reservation.status)}`}>
            {t(statusLabelKey(reservation.status))}
          </span>
        </dd>

        <dt className="col-sm-4 text-secondary">{t('res.detail.pickup')}</dt>
        <dd className="col-sm-8">{formatDateTime(reservation.startDate)}</dd>

        <dt className="col-sm-4 text-secondary">{t('res.detail.return')}</dt>
        <dd className="col-sm-8">{formatDateTime(reservation.endDate)}</dd>

        <dt className="col-sm-4 text-secondary">{t('res.detail.total')}</dt>
        <dd className="col-sm-8 fw-semibold">{formatPrice(reservation.totalPrice)}</dd>

        {(reservation.pickupStreet || reservation.pickupNeighborhood) ? (
          <>
            <dt className="col-sm-4 text-secondary">{t('res.detail.pickupLocation')}</dt>
            <dd className="col-sm-8">{pickupAddress(reservation)}</dd>
          </>
        ) : null}

        {(reservation.checkInTime || reservation.checkOutTime) ? (
          <>
            <dt className="col-sm-4 text-secondary">{t('res.detail.handoverTimes')}</dt>
            <dd className="col-sm-8">
              {t('res.detail.handoverTimesValue', {
                checkIn: formatHandoverTime(reservation.checkInTime) || '—',
                checkOut: formatHandoverTime(reservation.checkOutTime) || '—',
              })}
            </dd>
          </>
        ) : null}

        {deadlines.payment ? (
          <>
            <dt className="col-sm-4 text-secondary">{t('res.detail.paymentDeadline')}</dt>
            <dd className="col-sm-8">{formatDateTime(reservation.paymentProofDeadlineAt)}</dd>
          </>
        ) : null}

        {deadlines.refund ? (
          <>
            <dt className="col-sm-4 text-secondary">{t('res.detail.refundDeadline')}</dt>
            <dd className="col-sm-8">{formatDateTime(reservation.refundProofDeadlineAt)}</dd>
          </>
        ) : null}
      </dl>
    </section>
  );
}
