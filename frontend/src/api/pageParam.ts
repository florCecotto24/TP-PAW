// =============================================================================
// Helpers para llevar la PÁGINA al estado de la URL (bookmarkeable).
// -----------------------------------------------------------------------------
// La cátedra exige que el estado navegable (filtros, tabs y PÁGINA) viva en la
// URL. Espejamos la convención de SearchPage: el índice de página en la URL es
// 0-based (`?page=0` = primera) y la capa de datos lo convierte al `page`
// 1-based que espera la API (@QueryParam("page") @DefaultValue("1"), §1.6/§16).
// Estos helpers leen/escriben `?page=N` de forma pura (testeable) y MERGEAN sin
// pisar los filtros.
// =============================================================================

import type { ApiResponse } from './client';
import type { PageLinks } from './types';

export const PAGE_PARAM = 'page';

/**
 * Índice de página 0-based leído de la URL (espeja SearchPage). Tolerante:
 * ausente, no numérico, <0 o no entero -> 0 (primera). Así un deep-link roto
 * (?page=abc) no rompe la pantalla.
 */
export function pageIndexFromParams(params: URLSearchParams, paramName: string = PAGE_PARAM): number {
  const raw = params.get(paramName);
  if (raw == null || raw.trim() === '') return 0;
  const n = Number(raw);
  return Number.isInteger(n) && n >= 0 ? n : 0;
}

/**
 * Copia de los search params con `?<paramName>=N` seteado (o eliminado si es la
 * página 0, para no ensuciar la URL inicial). MERGEA: conserva los demás params
 * (filtros, tabs). No muta el original.
 */
export function withPageIndex(
  params: URLSearchParams,
  pageIndex: number,
  paramName: string = PAGE_PARAM,
): URLSearchParams {
  const next = new URLSearchParams(params);
  if (pageIndex <= 0) next.delete(paramName);
  else next.set(paramName, String(pageIndex));
  return next;
}

/** Number of pages for a total, at least 1 (an empty or unknown list still has its first page). */
export function totalPagesOf(total: number | undefined, pageSize: number): number {
  if (total == null || total <= 0) return 1;
  return Math.ceil(total / pageSize);
}

function positiveIntParam(params: URLSearchParams, name: string): number | undefined {
  const n = Number(params.get(name));
  return Number.isInteger(n) && n > 0 ? n : undefined;
}

/**
 * Number of pages and page size the server used, read from its `last` link: a screen that leaves
 * `pageSize` out needs no copy of the server's default.
 */
export function pagingFromLinks(page: PageLinks): { totalPages: number; pageSize?: number } {
  const params = new URLSearchParams(page.last?.split('?')[1] ?? '');
  return { totalPages: positiveIntParam(params, 'page') ?? 1, pageSize: positiveIntParam(params, 'pageSize') };
}

/** URL of the current screen without one page param, as the `baseUrl` of the shared pagination. */
export function pagelessUrl(pathname: string, params: URLSearchParams, paramName: string = PAGE_PARAM): string {
  const next = new URLSearchParams(params);
  next.delete(paramName);
  const qs = next.toString();
  return qs ? `${pathname}?${qs}` : pathname;
}

/** One page of a collection: its items and the paging data of its headers. */
export interface FetchedPage<T> {
  items: T[];
  page: PageLinks;
}

/**
 * Fetches a page (1-based) of a collection. Past the last page the API answers 204 without a
 * total, so in that case it asks page 1 for the total: the screen can then clamp to the last page
 * instead of the first. Only out-of-range pages pay the second request.
 */
export async function fetchPageKnowingTotal<T>(
  fetchPage: (page: number) => Promise<ApiResponse<T[] | undefined>>,
  page: number,
): Promise<FetchedPage<T>> {
  const res = await fetchPage(page);
  if (res.status === 204 && page > 1) {
    const first = await fetchPage(1);
    return { items: [], page: { total: first.page.total } };
  }
  return { items: Array.isArray(res.data) ? res.data : [], page: res.page };
}
