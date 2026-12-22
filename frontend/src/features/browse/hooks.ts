// Hooks de fetching de BROWSE (react-query sobre el sessionClient hypermedia).
//
// Convenciones del cliente (ver ../../api/client):
//   - GET de colección: accept MediaTypes.carSummary -> res.data es el ARRAY; la
//     paginación vive en res.page (NO en el body).
//   - próxima página = navegar res.page.next (otra request a esa URL absoluta).
//   - hipervínculos: se navega car.links.* (follow), no se arman URLs.

import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
  type InfiniteData,
} from '@tanstack/react-query';
import { sessionClient, useSessionStore } from '../../session/sessionStore';
import { getCollectionPath } from '../../api/apiDiscovery';
import { resolveResourceUri } from '../../api/resourceUri';
import { MediaTypes } from '../../api/mediaTypes';
import { ApiError, followAllPages } from '../../api/client';
import { rememberPageLinks, resolvePageLink } from '../../api/pageLinksCache';
import type { UserDto } from '../../api/types';
import { hrefToRelativeApiPath } from '../../api/uri';
import { fetchPageKnowingTotal } from '../../api/pageParam';
import { addFavorite, findFavorite, listAllFavorites, removeFavorite } from './favoritesApi';
import { patchCarStatus } from '../admin/api';
import { fetchPriceMarketInsight } from './api';
import { filtersToApiParams, type SearchFilters } from './searchFilters';
import { isCarFavoritable } from './carCardAdapter';
import type {
  CarDto,
  CarSummaryDto,
  NeighborhoodDto,
  PictureDto,
  ReviewDto,
} from './types';

const CARS_PATH = () => getCollectionPath('cars');

export const HOME_CAROUSEL_PAGE_SIZE = 4;

// --- Home: two sections of cars (HOME_CAROUSEL_PAGE_SIZE per page, 0-based page index in URL) ---
function useCarCarousel(sort: string, pageIndex: number) {
  const apiPage = pageIndex + 1;
  const scopeKey = `browse:carousel:${sort}`;
  return useQuery({
    queryKey: ['browse', 'cars', 'carousel', sort, pageIndex],
    queryFn: async () => {
      const link = resolvePageLink(scopeKey, apiPage);
      const res = link
        ? await sessionClient.follow<CarSummaryDto[]>(link, { accept: MediaTypes.carSummary })
        : await sessionClient.get<CarSummaryDto[]>(CARS_PATH(), {
            accept: MediaTypes.carSummary,
            query: { sort, page: apiPage, pageSize: HOME_CAROUSEL_PAGE_SIZE },
          });
      rememberPageLinks(scopeKey, apiPage, res.page);
      return {
        items: res.data ?? [],
        page: res.page,
      };
    },
  });
}

export function useCheapestCars(pageIndex = 0) {
  return useCarCarousel('price_asc', pageIndex);
}

export function useRecentCars(pageIndex = 0) {
  return useCarCarousel('recent', pageIndex);
}

// --- Búsqueda paginada (navega res.page.next/prev) ---------------------------
// pageParam = URL absoluta de la página (null = primera, usa CARS_PATH+filtros).
export function useSearchCars(filters: SearchFilters, pageSize = 12) {
  const hasNeighborhoodFilter = Boolean(filters.neighborhoodIds?.length);
  const neighborhoodsQuery = useNeighborhoods();
  const apiParams = filtersToApiParams(filters, neighborhoodsQuery.data ?? []);
  return useInfiniteQuery({
    queryKey: ['browse', 'cars', 'search', apiParams, pageSize],
    initialPageParam: null as string | null,
    enabled: !hasNeighborhoodFilter || !neighborhoodsQuery.isLoading,
    queryFn: async ({ pageParam }) => {
      if (pageParam) {
        // Página subsiguiente: navego el link tal cual lo dio la API.
        const res = await sessionClient.follow<CarSummaryDto[]>(pageParam, { accept: MediaTypes.carSummary });
        return { items: res.data ?? [], page: res.page };
      }
      const res = await sessionClient.get<CarSummaryDto[]>(CARS_PATH(), {
        accept: MediaTypes.carSummary,
        query: { ...apiParams, pageSize },
      });
      return { items: res.data ?? [], page: res.page };
    },
    getNextPageParam: (last) => last.page.next ?? undefined,
    getPreviousPageParam: (first) => first.page.prev ?? undefined,
  });
}

/** Aplana las páginas de useSearchCars en una sola lista de autos. */
export function flattenCars(
  data: InfiniteData<{ items: CarSummaryDto[] }> | undefined,
): CarSummaryDto[] {
  return data?.pages.flatMap((p) => p.items) ?? [];
}

/** Total de resultados (X-Total-Count de la primera página). */
export function searchTotal(
  data: InfiniteData<{ page: { total?: number } }> | undefined,
): number | undefined {
  return data?.pages[0]?.page.total;
}

/** Paginated search (one page, relying on server default page size unless explicitly provided). */
export function useSearchCarsPage(filters: SearchFilters, page: number, pageSize?: number) {
  const hasNeighborhoodFilter = Boolean(filters.neighborhoodIds?.length);
  const neighborhoodsQuery = useNeighborhoods();
  const apiParams = filtersToApiParams(filters, neighborhoodsQuery.data ?? []);
  const scopeKey = `browse:search:${JSON.stringify(apiParams)}:${pageSize ?? 'default'}`;
  return useQuery({
    queryKey: ['browse', 'cars', 'search-page', apiParams, page, pageSize ?? 'default'],
    enabled: !hasNeighborhoodFilter || !neighborhoodsQuery.isLoading,
    queryFn: async () => {
      const link = resolvePageLink(scopeKey, page);
      const res = link
        ? await sessionClient.follow<CarSummaryDto[]>(link, { accept: MediaTypes.carSummary })
        : await sessionClient.get<CarSummaryDto[]>(CARS_PATH(), {
            accept: MediaTypes.carSummary,
            query: { ...apiParams, page, ...(pageSize != null ? { pageSize } : {}) },
          });
      rememberPageLinks(scopeKey, page, res.page);
      return { items: res.data ?? [], page: res.page };
    },
  });
}

export function pageCount(total: number | undefined, pageSize: number): number {
  if (total == null || total <= 0) return 0;
  return Math.ceil(total / pageSize);
}

// --- Detalle de auto ---------------------------------------------------------
export function useCar(
  id: string | undefined,
  carSelf?: string | undefined,
  querySelf?: string | null,
) {
  return useQuery({
    // Key by route id so list→detail (with state.self) and F5 (id-only) share cache
    // and do not remount into isLoading when location.state is dropped.
    queryKey: ['browse', 'car', id],
    enabled: !!(carSelf || querySelf || id),
    queryFn: async () => {
      const uri = resolveResourceUri({
        stateUri: carSelf,
        querySelf,
        routeId: id,
        collection: 'cars',
      });
      if (!uri) throw new Error('missing car uri');
      const res = await sessionClient.follow<CarDto>(uri, { accept: MediaTypes.car });
      return res.data;
    },
  });
}

/** Galería: navega car.links.pictures y sigue res.page.next si hay más de una página. */
export function useCarPictures(picturesLink: string | undefined) {
  return useQuery({
    queryKey: ['browse', 'pictures', picturesLink],
    enabled: !!picturesLink,
    queryFn: async () => {
      const res = await followAllPages<PictureDto>(sessionClient, picturesLink as string, {
        accept: MediaTypes.picture,
      });
      return (res.data ?? []).sort((a, b) => a.displayOrder - b.displayOrder);
    },
  });
}

const USER_BRIEF_STALE_TIME_MS = 10 * 60 * 1000;

/**
 * Car owner fetched from car.links.owner.
 * With privateView (admin only), requests UserPrivateDto to read role and blocked status.
 */
export function useCarOwner(ownerLink: string | undefined, privateView = false) {
  const canonicalPath = ownerLink ? hrefToRelativeApiPath(ownerLink) : undefined;
  const accept = privateView ? MediaTypes.userPrivate : MediaTypes.user;
  return useQuery({
    queryKey: privateView ? ['user', canonicalPath, 'private'] : ['user', canonicalPath],
    enabled: !!canonicalPath,
    staleTime: USER_BRIEF_STALE_TIME_MS,
    queryFn: async () => {
      const res = await sessionClient.follow<UserDto>(ownerLink as string, { accept });
      return res.data;
    },
  });
}

/** Reseñas paginadas: navega car.links.reviews y luego res.page.next. */
export function useCarReviews(reviewsLink: string | undefined) {
  return useInfiniteQuery({
    queryKey: ['browse', 'reviews', reviewsLink],
    enabled: !!reviewsLink,
    initialPageParam: reviewsLink ?? null,
    queryFn: async ({ pageParam }) => {
      const res = await sessionClient.follow<ReviewDto[]>(pageParam as string, {
        accept: MediaTypes.review,
      });
      return { items: res.data ?? [], page: res.page };
    },
    getNextPageParam: (last) => last.page.next ?? undefined,
  });
}

/** Total de reseñas (X-Total-Count de la primera página de reviews, si vino). */
export function reviewsTotal(
  data: InfiniteData<{ page: { total?: number } }> | undefined,
): number | undefined {
  return data?.pages[0]?.page.total;
}

// --- Barrios para el filtro de búsqueda --------------------------------------
export function useNeighborhoods() {
  return useQuery({
    queryKey: ['browse', 'neighborhoods'],
    staleTime: 60 * 60 * 1000, // catálogo casi estático
    queryFn: async () => {
      const res = await sessionClient.get<NeighborhoodDto[]>(getCollectionPath('neighborhoods'), {
        accept: MediaTypes.neighborhood,
      });
      return res.data ?? [];
    },
  });
}

// --- Favorites: resources under currentUser.links.favorites ----------------
// POST adds (car URN in the body), DELETE on the favorite's self removes it.

async function loadFavoritedCarPaths(favoritesLink: string): Promise<Set<string>> {
  const paths = new Set<string>();
  for (const favorite of await listAllFavorites(favoritesLink)) {
    const carUri = favorite.links?.car;
    if (carUri) paths.add(hrefToRelativeApiPath(carUri));
  }
  return paths;
}

/** Canonical car paths favorited by the signed-in user (for browse grids). */
export function useFavoritedCarIds() {
  const favoritesLink = useSessionStore((s) => s.currentUser?.links?.favorites);
  const userSelf = useSessionStore((s) => s.currentUser?.links?.self);
  return useQuery({
    queryKey: ['browse', 'favorites', 'paths', userSelf],
    enabled: !!favoritesLink && !!userSelf,
    queryFn: async () => {
      try {
        return await loadFavoritedCarPaths(favoritesLink as string);
      } catch (err) {
        if (err instanceof ApiError && err.status === 401) {
          return new Set<string>();
        }
        throw err;
      }
    },
  });
}

/**
 * Is this car a favorite? Asks the favorites collection with `?car=<car URN>` (0 or 1 items),
 * so it also works for cars the full listing hides (e.g. admin_paused opened from the admin panel).
 */
export function useIsFavorite(carSelf: string | undefined) {
  const favoritesLink = useSessionStore((s) => s.currentUser?.links?.favorites);
  const userSelf = useSessionStore((s) => s.currentUser?.links?.self);
  return useQuery({
    queryKey: ['browse', 'favorites', userSelf, carSelf],
    enabled: !!carSelf && !!favoritesLink && !!userSelf,
    queryFn: async () => (await findFavorite(favoritesLink as string, carSelf as string)) !== null,
  });
}

/** Estado del corazón en tarjetas de browse (home, búsqueda, similares, perfil público). */
export function useBrowseCarFavorite(car: CarSummaryDto) {
  const isLoggedIn = useSessionStore((s) => s.status === 'authenticated');
  const userSelf = useSessionStore((s) => s.currentUser?.links?.self);
  const favoritable = isCarFavoritable(car, isLoggedIn, userSelf);
  const carPath = car.links?.self ? hrefToRelativeApiPath(car.links.self) : '';
  const favIdsQuery = useFavoritedCarIds();
  const favorited =
    favoritable && carPath !== '' && (favIdsQuery.data?.has(carPath) ?? false);
  const toggleFavorite = useToggleFavorite();

  return {
    favoritable,
    favorited,
    favoriteBusy: toggleFavorite.isPending || favIdsQuery.isLoading,
    favoriteError: toggleFavorite.isError,
    onToggleFavorite: () => {
      toggleFavorite.mutate({ car, makeFavorite: !favorited });
    },
  };
}

export function useToggleFavorite() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ car, makeFavorite }: { car: CarSummaryDto; makeFavorite: boolean }) => {
      const favoritesLink = useSessionStore.getState().currentUser?.links?.favorites;
      if (!favoritesLink) throw new Error('browse.favorite.noSession');
      const carSelf = car.links?.self ?? '';
      if (makeFavorite) {
        await addFavorite(favoritesLink, carSelf);
      } else {
        await removeFavorite(favoritesLink, carSelf);
      }
    },
    // onSettled, not onSuccess: after a 409 (already a favorite, e.g. from another tab) or any other
    // failure, re-read the favorites so the heart shows the server's state instead of a stale one.
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: ['browse', 'favorites'] });
      void qc.invalidateQueries({ queryKey: ['profile', 'favorites'] });
    },
  });
}

/** Public reviews for car detail (one page, 1-based API page param). */
export const CAR_REVIEWS_PAGE_SIZE = 6;

/**
 * Página de reseñas del auto siguiendo {@code car.links.reviews} (canónico
 * {@code /reviews?carId=…}), no una URI armada a mano.
 */
export function useCarReviewsPage(
  reviewsLink: string | undefined,
  page: number,
  pageSize?: number,
) {
  const scopeKey = `browse:reviews:${reviewsLink ?? ''}:${pageSize ?? 'default'}`;
  return useQuery({
    queryKey: ['browse', 'reviews-page', reviewsLink, page, pageSize ?? 'default'],
    enabled: !!reviewsLink,
    queryFn: () =>
      fetchPageKnowingTotal<ReviewDto>(async (p) => {
        const link = resolvePageLink(scopeKey, p);
        const res = link
          ? await sessionClient.follow<ReviewDto[] | undefined>(link, { accept: MediaTypes.review })
          : await sessionClient.follow<ReviewDto[] | undefined>(reviewsLink as string, {
              accept: MediaTypes.review,
              query: { page: p, ...(pageSize != null ? { pageSize } : {}) },
            });
        rememberPageLinks(scopeKey, p, res.page);
        return res;
      }, page + 1),
  });
}

/** Active bookable cars of the same category, excluding the current listing: follows
 *  {@code car.links.similar} ({@code GET /cars?similarTo=<car URN>}), which returns summaries. */
export function useSimilarCars(car: CarDto | CarSummaryDto | undefined, limit = 4) {
  const similarLink = car?.links?.similar;
  return useQuery({
    queryKey: ['browse', 'similar', similarLink, limit],
    enabled: !!similarLink,
    queryFn: async () => {
      const res = await sessionClient.follow<CarSummaryDto[]>(similarLink as string, {
        accept: MediaTypes.carSummary,
        query: { pageSize: limit },
      });
      return res.data ?? [];
    },
  });
}

/** Admin: pausar/reactivar una publicación desde el detalle del auto (`PATCH /cars/{id}`). */
export function useAdminSetCarStatus() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      carSelfLink,
      status,
    }: {
      carSelfLink: string;
      status: 'active' | 'admin_paused';
    }) => patchCarStatus(carSelfLink, status),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['browse', 'car'] });
    },
  });
}

/** Shared cached user fetch keyed by canonical URN for review authors and car owners. */
export function useUserBrief(userLink: string | undefined) {
  const canonicalPath = userLink ? hrefToRelativeApiPath(userLink) : undefined;
  return useQuery({
    queryKey: ['user', canonicalPath],
    enabled: !!canonicalPath,
    staleTime: USER_BRIEF_STALE_TIME_MS,
    queryFn: async () => {
      const res = await sessionClient.follow<UserDto>(userLink!, { accept: MediaTypes.user });
      return res.data;
    },
  });
}

export interface BookableSegmentDto {
  from: string;
  to: string;
  dayPrice: number | null;
  checkInTime: string | null;
  checkOutTime: string | null;
  location: string;
  links: {
    neighborhood?: string;
    availability?: string;
    car?: string;
  };
}

/** Rider bookable wall-day segments for the car-detail reservation picker. */
export function useCarBookableSegments(bookableSegmentsLink: string | undefined) {
  return useQuery({
    queryKey: ['browse', 'bookable-segments', bookableSegmentsLink],
    enabled: !!bookableSegmentsLink,
    queryFn: async () => {
      const res = await sessionClient.get<BookableSegmentDto[]>(bookableSegmentsLink!, {
        accept: MediaTypes.bookableSegment,
      });
      return res.data ?? [];
    },
  });
}

/** The market average of the car's model, without the car itself; null when there is nothing to compare. */
export function useCarPriceInsight(priceInsightLink: string | undefined) {
  return useQuery({
    queryKey: ['browse', 'price-insight', priceInsightLink],
    enabled: !!priceInsightLink,
    queryFn: async () => {
      const res = await fetchPriceMarketInsight(priceInsightLink!);
      return res.data != null && res.data.sampleCount > 0 ? res.data : null;
    },
  });
}
