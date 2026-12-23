import { paths } from '../../routes/paths';
import {
  categoryFilterOptions,
  powertrainFilterOptions,
  ratingFilterOptions,
  transmissionFilterOptions,
} from '../browse/exploreSearch';
import { CAR_TYPES, POWERTRAINS, TRANSMISSIONS, type CarType, type Powertrain, type Transmission } from '../browse/types';
import { getClientConfig } from '../../api/clientConfig';
import type { ReservationStatus } from './types';
import { RESERVATION_SORT_OPTIONS } from './reservationListSort';

/** Rows per page of both reservation lists: the API's default, since the lists send no `pageSize`. */
export function reservationsPageSize(): number {
  return getClientConfig().pagination.defaultPageSize;
}

// No generic `cancelled`: its variants cover it, and offering both lists "Cancelada" twice.
export const RESERVATION_FILTER_STATUSES: readonly ReservationStatus[] = [
  'pending',
  'accepted',
  'started',
  'cancelled_by_rider',
  'cancelled_by_owner',
  'cancelled_by_admin',
  'cancelled_due_to_missing_payment_proof',
  'finished',
];

const URL_SORTS = new Set<string>(RESERVATION_SORT_OPTIONS);

export interface RiderReservationFilters {
  q?: string;
  riderStatus?: ReservationStatus[];
  category?: CarType[];
  transmission?: Transmission[];
  powertrain?: Powertrain[];
  priceMin?: number;
  priceMax?: number;
  rating?: string[];
  sort?: string;
}

function readAll(params: URLSearchParams, key: string): string[] {
  return params.getAll(key).map((v) => v.trim()).filter(Boolean);
}

function inEnumList<T extends string>(values: string[], allowed: readonly T[]): T[] {
  const out: T[] = [];
  for (const value of values) {
    if ((allowed as readonly string[]).includes(value)) {
      out.push(value as T);
    }
  }
  return out;
}

function toNonNegativeNumber(value: string | null): number | undefined {
  if (value == null || value.trim() === '') return undefined;
  const n = Number(value);
  return Number.isFinite(n) && n >= 0 ? n : undefined;
}

export function parseRiderReservationFilters(params: URLSearchParams): RiderReservationFilters {
  const q = params.get('q')?.trim();
  const sortRaw = params.get('sort')?.trim();
  const sort = sortRaw && URL_SORTS.has(sortRaw) ? sortRaw : undefined;

  const filters: RiderReservationFilters = {
    q: q || undefined,
    riderStatus: inEnumList(readAll(params, 'riderStatus'), RESERVATION_FILTER_STATUSES),
    category: inEnumList(readAll(params, 'category'), CAR_TYPES),
    transmission: inEnumList(readAll(params, 'transmission'), TRANSMISSIONS),
    powertrain: inEnumList(readAll(params, 'powertrain'), POWERTRAINS),
    priceMin: toNonNegativeNumber(params.get('priceMin')),
    priceMax: toNonNegativeNumber(params.get('priceMax')),
    rating: readAll(params, 'rating').filter((r) => ['3', '4', '5'].includes(r)),
    sort,
  };

  if (
    filters.priceMin !== undefined &&
    filters.priceMax !== undefined &&
    filters.priceMin > filters.priceMax
  ) {
    delete filters.priceMin;
    delete filters.priceMax;
  }

  return filters;
}

export function riderPageIndex(params: URLSearchParams): number {
  const raw = Number(params.get('riderPage') ?? '0');
  return Number.isFinite(raw) && raw >= 0 ? Math.floor(raw) : 0;
}

export function hasActiveRiderReservationFilters(params: URLSearchParams): boolean {
  const f = parseRiderReservationFilters(params);
  return Boolean(
    f.q ||
      f.riderStatus?.length ||
      f.category?.length ||
      f.transmission?.length ||
      f.powertrain?.length ||
      f.priceMin !== undefined ||
      f.priceMax !== undefined ||
      f.rating?.length,
  );
}

export function riderReservationsBasePath(params: URLSearchParams): string {
  const copy = new URLSearchParams(params);
  copy.delete('riderPage');
  copy.delete('sort');
  const qs = copy.toString();
  return qs ? `${paths.myReservations}?${qs}` : paths.myReservations;
}

export function filtersToRiderSearchParams(filters: RiderReservationFilters): URLSearchParams {
  const params = new URLSearchParams();
  if (filters.q) params.set('q', filters.q);
  filters.riderStatus?.forEach((s) => params.append('riderStatus', s));
  filters.category?.forEach((c) => params.append('category', c));
  filters.transmission?.forEach((t) => params.append('transmission', t));
  filters.powertrain?.forEach((p) => params.append('powertrain', p));
  if (filters.priceMin !== undefined) params.set('priceMin', String(filters.priceMin));
  if (filters.priceMax !== undefined) params.set('priceMax', String(filters.priceMax));
  filters.rating?.forEach((r) => params.append('rating', r));
  if (filters.sort) params.set('sort', filters.sort);
  return params;
}

export function reservationStatusFilterOptions(t: (key: string) => string) {
  return RESERVATION_FILTER_STATUSES.map((key) => ({
    key,
    label: t(`enum.reservation.status.${key}`),
  }));
}

export function riderCarFilterOptions(t: (key: string) => string) {
  return {
    category: categoryFilterOptions(t),
    transmission: transmissionFilterOptions(t),
    powertrain: powertrainFilterOptions(t),
    rating: ratingFilterOptions(),
  };
}

export function showRiderFilterClear(params: URLSearchParams): boolean {
  const sort = params.get('sort');
  return hasActiveRiderReservationFilters(params) || Boolean(sort && sort !== 'date,desc');
}
