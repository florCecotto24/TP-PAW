// Helpers compartidos por las páginas OWNER.

import { useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { sessionClient, useSessionStore } from '../../session/sessionStore';
import { ownerErrorMessage } from './ownerErrorMessage';
import { followAllPages } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { pagingFromLinks } from '../../api/pageParam';
import { listReservations } from '../reservations/api';
import type { ReservationSummaryDto } from '../reservations/types';
import { fetchCarEarnings, fetchModel, fetchOwnerCars, idFromUri } from './api';
import { pickCarReservationPreview } from './carReservationPreview';
import { urlSortToApiSort, type MyCarsFilters } from './myCarsFilters';
import type { CarSummaryDto } from './types';
import type { UserDto } from '../../api/types';

// Owner screens change cars through plain API calls that invalidate no query: refetch on every mount.
const OWNER_STALE_TIME_MS = 0;

/** id numérico del usuario logueado, derivado de su URN (currentUserUri). */
export function useCurrentUserId(): string | null {
  const uri = useSessionStore((s) => s.currentUserUri);
  return idFromUri(uri);
}

/** Un CBU cargado en el perfil (no vacío). */
export function hasCbu(user: UserDto | null | undefined): boolean {
  return !!user?.cbu && user.cbu.trim().length > 0;
}

/** Turns an API error into text for the owner screens: validation, code, 403/409 of the area, then `fallbackKey`. */
export function useApiErrorMessage(): (err: unknown, fallbackKey?: string) => string {
  const { t } = useTranslation();
  return useCallback(
    (err, fallbackKey = 'owner.errors.generic') => ownerErrorMessage(t, err, fallbackKey),
    [t],
  );
}

/** Página de "Mis autos" con filtros avanzados + paginación numerada. */
export function useMyCarsPage(
  filters: MyCarsFilters,
  pageIndex: number,
) {
  const carsLink = useSessionStore((s) => s.currentUser?.links?.['owned-cars']);
  return useQuery({
    queryKey: ['owner', 'cars', 'page', carsLink, filters, pageIndex],
    staleTime: OWNER_STALE_TIME_MS,
    enabled: !!carsLink,
    queryFn: async () => {
      const res = await fetchOwnerCars(carsLink as string, {
        page: pageIndex + 1,
        q: filters.q,
        status: filters.status,
        category: filters.category,
        transmission: filters.transmission,
        powertrain: filters.powertrain,
        priceMin: filters.priceMin,
        priceMax: filters.priceMax,
        rating: filters.rating,
        sort: urlSortToApiSort(filters.sort ?? 'date,desc'),
      });
      return {
        items: (res.data ?? []) as CarSummaryDto[],
        total: res.page.total,
        ...pagingFromLinks(res.page),
      };
    },
  });
}

/** Aggregated earnings and reservation counts for the owner's car detail page. */
export function useCarEarnings(earningsLink: string | null | undefined) {
  return useQuery({
    queryKey: ['owner', 'car-earnings', earningsLink],
    staleTime: OWNER_STALE_TIME_MS,
    enabled: !!earningsLink,
    queryFn: async () => {
      const res = await fetchCarEarnings(earningsLink as string);
      return res.data;
    },
  });
}

/** Vista previa de reservas activas del auto (en curso o próximas) para el detalle owner. */
export function useCarReservationPreview(carUri: string | null | undefined) {
  const ownedReservationsLink = useSessionStore(
    (s) => s.currentUser?.links?.['owned-reservations'],
  );
  return useQuery({
    queryKey: ['owner', 'car-reservations-preview', ownedReservationsLink, carUri],
    staleTime: OWNER_STALE_TIME_MS,
    enabled: !!ownedReservationsLink && carUri != null,
    queryFn: async () => {
      if (!ownedReservationsLink) throw new Error('reservations.list.missingLink');
      const res = await listReservations(
        {
          car: carUri as string,
          status: ['pending', 'accepted', 'started'],
        },
        ownedReservationsLink,
      );
      const rest = res.page.next
        ? await followAllPages<ReservationSummaryDto>(sessionClient, res.page.next, {
            accept: MediaTypes.reservationSummary,
          })
        : null;
      const items = [...(res.data ?? []), ...(rest?.data ?? [])];
      return {
        preview: pickCarReservationPreview(items),
        total: res.page.total,
      };
    },
  });
}

/** The model a car links to. Cars of the same model share the query; a car without a model asks for nothing. */
export function useCarModel(modelLink: string | undefined) {
  return useQuery({
    queryKey: ['owner', 'model', modelLink],
    enabled: !!modelLink,
    queryFn: async () => (await fetchModel(modelLink as string)).data,
  });
}
