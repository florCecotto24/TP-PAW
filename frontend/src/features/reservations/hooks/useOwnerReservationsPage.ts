import { useQuery } from '@tanstack/react-query';
import { useSessionStore } from '../../../session/sessionStore';
import { pageCount } from '../../browse/hooks';
import { listReservations, type ReservationListQuery } from '../api';
import { jspReservationSortToApi } from '../reservationListSort';
import {
  OWNER_RESERVATIONS_PAGE_SIZE,
  type OwnerReservationFilters,
} from '../ownerReservationFilters';
import type { ReservationSummaryDto } from '../types';

function filtersToApiQuery(
  filters: OwnerReservationFilters,
  pageIndex: number,
  car?: string,
): ReservationListQuery {
  return {
    car,
    page: pageIndex + 1,
    pageSize: OWNER_RESERVATIONS_PAGE_SIZE,
    q: filters.ownerQ,
    status: filters.ownerStatus,
    category: filters.ownerCategory,
    transmission: filters.ownerTransmission,
    powertrain: filters.ownerPowertrain,
    priceMin: filters.ownerPriceMin,
    priceMax: filters.ownerPriceMax,
    rating: filters.ownerRating,
    sort: jspReservationSortToApi(filters.ownerSort),
  };
}

/**
 * `car`: the URN (`links.self`) of the car the list is scoped to; `null` while that car is still loading
 * (the query waits), `undefined` for every car of the owner.
 */
export function useOwnerReservationsPage(
  ownerId: string | number | null | undefined,
  filters: OwnerReservationFilters,
  pageIndex: number,
  car?: string | null,
) {
  const ownedReservationsLink = useSessionStore(
    (s) => s.currentUser?.links?.['owned-reservations'],
  );
  return useQuery({
    queryKey: ['reservations', 'owner-page', ownedReservationsLink, ownerId, car, filters, pageIndex],
    enabled: !!ownedReservationsLink && ownerId != null && car !== null,
    queryFn: async () => {
      if (!ownedReservationsLink) throw new Error('reservations.list.missingLink');
      const res = await listReservations(
        filtersToApiQuery(filters, pageIndex, car ?? undefined),
        ownedReservationsLink,
      );
      return {
        items: (res.data ?? []) as ReservationSummaryDto[],
        total: res.page.total,
      };
    },
  });
}

export function ownerReservationsPageCount(total: number | undefined): number {
  return pageCount(total, OWNER_RESERVATIONS_PAGE_SIZE);
}
