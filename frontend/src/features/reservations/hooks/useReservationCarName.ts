import { useQuery } from '@tanstack/react-query';
import { reservationQueries } from '../queryKeys';

/**
 * Brand and model of the car of a reservation, read from its `links.car`: null while they load, a dash when
 * the car has none or cannot be read.
 * A reservation only links its car and does not copy its name; rows of the same car share one cached request.
 */
export function useReservationCarName(carUri: string | undefined): string | null {
  const carQuery = useQuery(reservationQueries.car(carUri));
  if (carQuery.isLoading) return null;
  return [carQuery.data?.brandName, carQuery.data?.modelName].filter(Boolean).join(' ') || '—';
}
