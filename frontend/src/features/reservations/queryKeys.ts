import { queryOptions } from '@tanstack/react-query';

import { getCar, getNeighborhood, getPickupPeriod, getReservation } from './api';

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
  pickup: (availabilityUri: string | null | undefined, withNumber: boolean) =>
    queryOptions({
      queryKey: ['reservations', 'detail', 'pickup', availabilityUri, withNumber],
      queryFn: () => getPickupPeriod(availabilityUri as string, withNumber).then((r) => r.data),
      enabled: Boolean(availabilityUri),
    }),
  neighborhood: (neighborhoodUri: string | null | undefined) =>
    queryOptions({
      queryKey: ['reservations', 'detail', 'neighborhood', neighborhoodUri],
      queryFn: () => getNeighborhood(neighborhoodUri as string).then((r) => r.data),
      enabled: Boolean(neighborhoodUri),
    }),
};
