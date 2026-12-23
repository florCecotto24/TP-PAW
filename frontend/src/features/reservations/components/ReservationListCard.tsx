import { CarReservationCard } from '../../../components/ryden';
import { idFromUri } from '../../../api/uri';
import { formatDateTime, formatPrice } from '../format';
import { useReservationCarName } from '../hooks/useReservationCarName';
import { isRefundPending } from '../reservationActions';
import type { ReservationSummaryDto } from '../types';
import { myReservationDetailTo } from '../../../routes/navigationState';

/** Reservation card: renders {@link CarReservationCard} with the data of the summary and the name of its car. */
export default function ReservationListCard({
  reservation,
  role,
}: {
  reservation: ReservationSummaryDto;
  role?: 'owner';
}) {
  const reservationId = idFromUri(reservation.links?.self);
  const carId = idFromUri(reservation.links?.car);
  const detailQuery =
    role === 'owner'
      ? { role: 'OWNER', ...(carId ? { fromCar: carId } : {}) }
      : undefined;
  const linkTarget = reservationId
    ? myReservationDetailTo(reservationId, reservation.links?.self, detailQuery)
    : '#';

  const coverUri = reservation.links?.cover ?? null;
  const carName = useReservationCarName(reservation.links?.car);

  return (
    <CarReservationCard
      reservation={{
        statusKey: reservation.status,
        carName,
        coverUri,
        pickupDateTime: formatDateTime(reservation.startDate),
        returnDateTime: formatDateTime(reservation.endDate),
        totalPrice: formatPrice(reservation.totalPrice),
      }}
      to={linkTarget}
      refundReceiptPending={role === 'owner' && isRefundPending(reservation)}
    />
  );
}
