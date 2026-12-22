import { totalPagesOf } from './pageParam';
import type { PageLinks } from './types';

const MAX_SCOPES = 50;
const linksByScope = new Map<string, Map<number, string>>();

function parsePositiveIntQueryParam(rawUrl: string | null | undefined, param: string): number | null {
  if (!rawUrl) return null;
  const queryStart = rawUrl.indexOf('?');
  if (queryStart < 0) return null;
  const queryPart = rawUrl.slice(queryStart + 1).split('#')[0];
  const value = new URLSearchParams(queryPart).get(param);
  if (!value) return null;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

function scopeMap(scopeKey: string): Map<number, string> {
  const existing = linksByScope.get(scopeKey);
  if (existing) {
    return existing;
  }
  if (linksByScope.size >= MAX_SCOPES) {
    const oldestKey = linksByScope.keys().next().value;
    if (oldestKey !== undefined) {
      linksByScope.delete(oldestKey);
    }
  }
  const created = new Map<number, string>();
  linksByScope.set(scopeKey, created);
  return created;
}

/**
 * Records RFC 5988 pagination URLs returned by the server for a collection scope so subsequent
 * navigations follow server-issued `Link` targets instead of reconstructing page query params.
 */
export function rememberPageLinks(
  scopeKey: string,
  currentPage: number,
  page: PageLinks | undefined,
): void {
  if (!scopeKey || !page) return;
  const safeCurrent = Math.max(1, currentPage);
  const map = scopeMap(scopeKey);
  if (page.first) map.set(1, page.first);
  if (page.prev && safeCurrent > 1) map.set(safeCurrent - 1, page.prev);
  if (page.next) map.set(safeCurrent + 1, page.next);
  if (page.last) {
    const lastPage = parsePositiveIntQueryParam(page.last, 'page');
    if (lastPage != null) {
      map.set(lastPage, page.last);
    }
  }
}

/** Returns the cached server `Link` URL for `targetPage` (1-based) in `scopeKey`, if known. */
export function resolvePageLink(scopeKey: string, targetPage: number): string | null {
  if (!scopeKey || targetPage < 1) return null;
  return linksByScope.get(scopeKey)?.get(targetPage) ?? null;
}

/** Derives total page count from `Link: rel="last"` when present, otherwise from `X-Total-Count`. */
export function totalPagesFromLinks(
  page: PageLinks | undefined,
  fallbackPageSize: number,
): number {
  const lastPage = parsePositiveIntQueryParam(page?.last, 'page');
  if (lastPage != null) {
    return lastPage;
  }
  return totalPagesOf(page?.total, fallbackPageSize);
}

/** Derives page size from pagination `Link` headers when available, else `fallbackPageSize`. */
export function pageSizeFromLinks(
  page: PageLinks | undefined,
  fallbackPageSize: number,
): number {
  const sample = page?.first ?? page?.last ?? page?.next ?? page?.prev;
  return parsePositiveIntQueryParam(sample, 'pageSize') ?? fallbackPageSize;
}

/** Clears cached pagination links (for tests and sign-out). */
export function clearPageLinksCache(): void {
  linksByScope.clear();
}
