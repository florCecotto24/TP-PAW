import { useCallback, useEffect, useRef, useState } from 'react';
import { sessionClient } from '../../session/sessionStore';
import { ApiError } from '../../api/client';
import type { PageLinks } from '../../api/types';
import { fetchPageKnowingTotal } from '../../api/pageParam';

/** Size of the admin lists: the server's default collection page (`app.pagination.default-page-size`). */
export const ADMIN_PAGE_SIZE = 8;

/** Size of the admin chat inspector: the server's `app.pagination.admin-reservation-chat-page-size`. */
export const ADMIN_CHAT_PAGE_SIZE = 50;

interface PagedState<T> {
  /** Request the state belongs to; while it differs from the current one the list is loading. */
  path: string | null;
  items: T[];
  page: PageLinks;
  loading: boolean;
  error: ApiError | Error | null;
}

export interface PagedList<T> extends PagedState<T> {
  /** Recarga la página actual desde el servidor (tras una mutación). */
  reload: () => void;
}

/**
 * Sets `page` (1-based) and `pageSize` on a collection path, keeping its other query params
 * (filters). Both are legitimate collection params of the API, not a hand-built URN.
 */
function pathWithPage(basePath: string, page: number, pageSize: number): string {
  const [path, existing = ''] = basePath.split('?');
  const usp = new URLSearchParams(existing);
  usp.set('page', String(Math.max(1, page)));
  usp.set('pageSize', String(pageSize));
  return `${path}?${usp.toString()}`;
}

/**
 * Lista paginada genérica del área admin, URL-driven: la PÁGINA la decide el
 * caller (que la lee de la URL vía useSearchParams) y se la pasa por `page`
 * (1-based). El hook hace el GET a `basePath?page=N` con el `accept` dado. La navegación entre páginas es re-render por cambio de `page`
 * (no se siguen los links del header, pero `res.page` se expone para
 * habilitar/inhabilitar prev/next y mostrar el total). Un 204 (sin resultados)
 * -> lista vacía; `basePath` vacío -> lista vacía sin fetch (guards, sin id).
 * Past the last page the list carries page 1's total (`fetchPageKnowingTotal`), so the screen
 * can clamp to the last page.
 *
 * `deps` reinicia la carga cuando cambian (p.ej. filtros).
 */
export function usePagedList<T>(
  basePath: string,
  accept: string,
  page: number,
  pageSize: number,
  deps: unknown[] = [],
): PagedList<T> {
  const [state, setState] = useState<PagedState<T>>({
    path: null,
    items: [],
    page: {},
    loading: true,
    error: null,
  });
  const requestSeq = useRef(0);

  const fetchPath = useCallback(
    async (basePathToFetch: string, pageToFetch: number, pageSizeToFetch: number) => {
      const path = pathWithPage(basePathToFetch, pageToFetch, pageSizeToFetch);
      const seq = ++requestSeq.current;
      setState((s) => ({ ...s, loading: true, error: null }));
      try {
        const res = await fetchPageKnowingTotal<T>(
          (p) =>
            sessionClient.get<T[] | undefined>(pathWithPage(basePathToFetch, p, pageSizeToFetch), { accept }),
          Math.max(1, pageToFetch),
        );
        if (seq !== requestSeq.current) return;
        setState({ path, items: res.items, page: res.page, loading: false, error: null });
      } catch (err) {
        if (seq !== requestSeq.current) return;
        setState((s) => ({
          ...s,
          path,
          loading: false,
          error: err instanceof Error ? err : new Error(String(err)),
        }));
      }
    },
    [accept],
  );

  useEffect(() => {
    if (!basePath) {
      requestSeq.current += 1;
      setState({ path: null, items: [], page: {}, loading: false, error: null });
      return;
    }
    void fetchPath(basePath, page, pageSize);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [basePath, accept, page, pageSize, ...deps]);

  const reload = useCallback(() => {
    if (basePath) void fetchPath(basePath, page, pageSize);
  }, [fetchPath, basePath, page, pageSize]);

  // Right after the page or filters change the old response is still in state: not loaded yet.
  const current = basePath ? pathWithPage(basePath, page, pageSize) : null;
  return { ...state, loading: state.loading || state.path !== current, reload };
}
