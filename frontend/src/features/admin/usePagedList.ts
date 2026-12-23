import { useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import { sessionClient } from '../../session/sessionStore';
import { ApiError } from '../../api/client';
import { rememberPageLinks, resolvePageLink } from '../../api/pageLinksCache';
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
  /** When the page was last read; it changes with every reload. */
  updatedAt: number;
  /** Reloads the current page from the server (after a mutation). */
  reload: () => void;
}

/**
 * Sets `page` (1-based) and optional `pageSize` on a collection path, keeping its other query
 * params (filters). Both are collection params of the API, not a hand-built URN.
 */
function pathWithPage(basePath: string, page: number, pageSize?: number): string {
  const [path, existing = ''] = basePath.split('?');
  const usp = new URLSearchParams(existing);
  usp.set('page', String(Math.max(1, page)));
  if (pageSize != null) {
    usp.set('pageSize', String(pageSize));
  }
  return `${path}?${usp.toString()}`;
}

/**
 * Generic URL-driven paginated list for admin screens backed by TanStack Query.
 * The caller supplies the 1-based `page` from URL search params; an empty `basePath` skips
 * fetching. Out-of-range pages fall back to page 1's total via {@link fetchPageKnowingTotal}.
 */
export function usePagedList<T>(
  basePath: string,
  accept: string,
  page: number,
  pageSize?: number,
  deps: unknown[] = [],
): PagedList<T> {
  const safePage = Math.max(1, page);
  const current = basePath ? pathWithPage(basePath, safePage, pageSize) : null;
  const scopeKey = `admin:list:${basePath}:${accept}:${pageSize ?? 'default'}`;

  const query = useQuery({
    queryKey: ['admin', 'paged-list', basePath, accept, safePage, pageSize ?? 'default', ...deps],
    enabled: Boolean(basePath),
    queryFn: () =>
      fetchPageKnowingTotal<T>(async (p) => {
        const link = resolvePageLink(scopeKey, p);
        const res = link
          ? await sessionClient.follow<T[] | undefined>(link, { accept })
          : await sessionClient.get<T[] | undefined>(pathWithPage(basePath, p, pageSize), { accept });
        rememberPageLinks(scopeKey, p, res.page);
        return res;
      }, safePage),
  });

  const refetch = query.refetch;
  const reload = useCallback(() => {
    if (basePath) void refetch();
  }, [basePath, refetch]);

  if (!basePath) {
    return { path: null, items: [], page: {}, loading: false, error: null, updatedAt: 0, reload };
  }

  return {
    path: current,
    items: query.data?.items ?? [],
    page: query.data?.page ?? {},
    loading: query.isLoading,
    error: query.error instanceof Error ? query.error : query.error ? new Error(String(query.error)) : null,
    updatedAt: query.dataUpdatedAt,
    reload,
  };
}
