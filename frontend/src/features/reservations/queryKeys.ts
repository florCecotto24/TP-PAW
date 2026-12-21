import { queryOptions } from '@tanstack/react-query';

import { getCar, getReservation } from './api';

export const reservationQueries = {
  detail: (reservationUri: string | null | undefined) =>
    queryOptions({
      queryKey: ['reservations', 'detail', reservationUri],
      queryFn: () => getReservation(reservationUri as string).then((r) => r.data),
      enabled: Boolean(reservationUri),
    }),
  car: (carUri: string | null | undefined) =>
    queryOptions({
      queryKey: ['reservations', 'detail', 'car', carUri],
      queryFn: () => getCar(carUri as string).then((r) => r.data),
      enabled: Boolean(carUri),
    }),
};
