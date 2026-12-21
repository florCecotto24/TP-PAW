import { useQuery } from '@tanstack/react-query';

import { reservationQueries } from '../queryKeys';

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
  const reservationQuery = useQuery(reservationQueries.detail(reservationUri));
  const carQuery = useQuery(reservationQueries.car(reservationQuery.data?.links?.car));

  const reservation = reservationQuery.data;
  const car = carQuery.data;
  if (!reservation || !car) return null;
  return {
    carName: `${car.brandName} ${car.modelName}`,
    startDate: reservation.startDate,
    endDate: reservation.endDate,
  };
}
