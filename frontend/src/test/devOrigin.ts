import { vi } from 'vitest';

/**
 * Origin of the local backend in the tests. In the browser {@link resolveApiUrl} uses the host and protocol of the page.
 */
export const DEV_ORIGIN = 'http://localhost:8080';

/** Absolute same-origin URL. */
export function devOriginUrl(path: string): string {
  return `${DEV_ORIGIN}${path.startsWith('/') ? path : `/${path}`}`;
}

/** Smallest `window` of a page open at `origin`, by default {@link DEV_ORIGIN}. */
export function stubDevWindow(origin: string = DEV_ORIGIN): void {
  vi.stubGlobal('window', { location: new URL(origin) });
}
