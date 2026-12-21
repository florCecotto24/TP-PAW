import { useQuery } from '@tanstack/react-query';
import { useSessionStore } from '../../../session/sessionStore';
import { pageCount } from '../../browse/hooks';
import { listReservations, type ReservationListQuery } from '../api';
import { urlReservationSortToApi } from '../reservationListSort';
import {
  RIDER_RESERVATIONS_PAGE_SIZE,
  type RiderReservationFilters,
} from '../riderReservationFilters';
import type { ReservationSummaryDto } from '../types';

/** The API query for one page of the rider list: the statuses picked go in `status`. */
export function riderFiltersToApiQuery(
  filters: RiderReservationFilters,
  pageIndex: number,
): ReservationListQuery {
  return {
    page: pageIndex + 1,
    pageSize: RIDER_RESERVATIONS_PAGE_SIZE,
    q: filters.q,
    status: filters.riderStatus,
    category: filters.category,
    transmission: filters.transmission,
    powertrain: filters.powertrain,
    priceMin: filters.priceMin,
    priceMax: filters.priceMax,
    rating: filters.rating,
    sort: urlReservationSortToApi(filters.sort),
  };
}

export function useRiderReservationsPage(
  riderId: string | number | null | undefined,
  filters: RiderReservationFilters,
  pageIndex: number,
) {
  const reservationsLink = useSessionStore((s) => s.currentUser?.links?.reservations);
  return useQuery({
    queryKey: ['reservations', 'rider-page', reservationsLink, riderId, filters, pageIndex],
    enabled: !!reservationsLink && riderId != null,
    queryFn: async () => {
      if (!reservationsLink) throw new Error('reservations.list.missingLink');
      const query = riderFiltersToApiQuery(filters, pageIndex);
      const res = await listReservations(query, reservationsLink);
      return {
        items: (res.data ?? []) as ReservationSummaryDto[],
        total: res.page.total,
      };
    },
  });
}

export function riderReservationsPageCount(total: number | undefined): number {
  return pageCount(total, RIDER_RESERVATIONS_PAGE_SIZE);
}
