import { vi } from 'vitest';

/**
 * Origin of the local backend in the tests. In the browser {@link resolveApiUrl} uses {@code window.location.origin}.
 */
export const DEV_ORIGIN = 'http://localhost:8080';

/** URL absoluta same-origin para escenarios de test. */
export function devOriginUrl(path: string): string {
  return `${DEV_ORIGIN}${path.startsWith('/') ? path : `/${path}`}`;
}

/** Smallest `window` that agrees with {@link DEV_ORIGIN}. */
export function stubDevWindow(): void {
  vi.stubGlobal('window', { location: { origin: DEV_ORIGIN } });
}
