import type { SortValue } from '../../components/ryden';
import type { ReservationListQuery } from './api';

const DEFAULT_URL_SORT = 'date,desc';

export const RESERVATION_SORT_OPTIONS: readonly SortValue[] = [
  'date,desc',
  'date,asc',
  'price,asc',
  'price,desc',
];

export function urlReservationSortToApi(sort?: string): ReservationListQuery['sort'] {
  switch (sort) {
    case 'date,asc':
      return 'start_date';
    case 'price,asc':
      return 'price_asc';
    case 'price,desc':
      return 'price_desc';
    case 'date,desc':
    default:
      return 'recent';
  }
}

export function apiReservationSortToUrl(sort?: ReservationListQuery['sort']): string {
  switch (sort) {
    case 'start_date':
      return 'date,asc';
    case 'price_asc':
      return 'price,asc';
    case 'price_desc':
      return 'price,desc';
    case 'recent':
    default:
      return DEFAULT_URL_SORT;
  }
}

export function currentUrlReservationSort(sort?: string): string {
  return sort && sort.trim() !== '' ? sort : DEFAULT_URL_SORT;
}
