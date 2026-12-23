import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { carName } from '../../../i18n/carName';
import { reservationQueries } from '../queryKeys';

/**
 * Name of the car of a reservation, read from its `links.car`: null while it loads, a dash when the car cannot
 * be read.
 */
export function useReservationCarName(carUri: string | undefined): string | null {
  const { t } = useTranslation();
  const carQuery = useQuery(reservationQueries.car(carUri));
  if (carQuery.isLoading) return null;
  return carQuery.data ? carName(carQuery.data, t) : '—';
}
