import { useQuery } from '@tanstack/react-query';

import { getCar, getReservation } from '../api';

export interface OverdueRefundReservationSummary {
  carName: string;
  startDate: string;
  endDate: string;
}

/**
 * The car and dates of the reservation a refund-overdue block points at
 * (`links.blocked-overdue-reservation`). Shares the detail page's query keys, so opening the reservation
 * reuses what the banner already loaded and an upload there refreshes the banner too.
 */
export function useOverdueRefundReservation(
  reservationUri: string | null | undefined,
): OverdueRefundReservationSummary | null {
  const reservationQuery = useQuery({
    queryKey: ['reservations', 'detail', reservationUri],
    queryFn: () => getReservation(reservationUri as string).then((r) => r.data),
    enabled: Boolean(reservationUri),
  });
  const carUri = reservationQuery.data?.links?.car;
  const carQuery = useQuery({
    queryKey: ['reservations', 'detail', 'car', carUri],
    queryFn: () => getCar(carUri as string).then((r) => r.data),
    enabled: Boolean(carUri),
  });

  const reservation = reservationQuery.data;
  const car = carQuery.data;
  if (!reservation || !car) return null;
  return {
    carName: `${car.brandName} ${car.modelName}`,
    startDate: reservation.startDate,
    endDate: reservation.endDate,
  };
}
