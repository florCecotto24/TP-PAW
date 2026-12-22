// Helpers de URN/URI compartidos.
// -----------------------------------------------------------------------------

import { appBasePath } from '../appBasePath';

/** JAX-RS servlet filter mount point ({@code web.xml} {@code /api/*}). */
export const API_BASE = '/api';

export function apiBasePath(): string {
  return joinBaseAndPath(appBasePath(), API_BASE);
}

function pathUnderApi(pathname: string, ctx: string): boolean {
  const apiRoot = joinBaseAndPath(ctx, API_BASE);
  return (
    pathname === apiRoot
    || pathname.startsWith(`${apiRoot}/`)
    || (ctx === '' && (pathname === API_BASE || pathname.startsWith(`${API_BASE}/`)))
  );
}

/** Ensures a servlet path includes the {@link API_BASE} segment (Jersey lives under /api/*). */
function ensureApiPath(pathname: string, ctx: string): string {
  const collapsed = collapseDuplicateSlashes(pathname);
  if (pathUnderApi(collapsed, ctx)) {
    return collapsed;
  }
  const apiRoot = joinBaseAndPath(ctx, API_BASE);
  if (collapsed === API_BASE || collapsed === `${API_BASE}/`) {
    return apiRoot;
  }
  if (ctx && (collapsed === ctx || collapsed.startsWith(`${ctx}/`))) {
    const suffix = collapsed.slice(ctx.length) || '/';
    if (suffix === API_BASE || suffix === `${API_BASE}/`) {
      return apiRoot;
    }
    return joinBaseAndPath(apiRoot, suffix);
  }
  return joinBaseAndPath(apiRoot, collapsed.startsWith('/') ? collapsed : `/${collapsed}`);
}

/**
 * Último segmento "limpio" de una URN (p.ej. "/users/42?x=1/" -> "42").
 * Descarta query string y barras finales. Devuelve "" si no hay segmento.
 * Usar cuando el caller asume que SIEMPRE hay un self (no admite ausencia).
 */
export function lastPathSegment(uri: string): string {
  const clean = uri.split('?')[0].replace(/\/+$/, '');
  return clean.substring(clean.lastIndexOf('/') + 1);
}

/**
 * Igual que {@link lastPathSegment} pero tolerante a la ausencia de URN:
 * devuelve `null` si la URN es nula/vacía o no tiene segmento. Usar cuando el
 * link es opcional (links.* que no toda vista trae).
 */
export function idFromUri(uri: string | undefined | null): string | null {
  if (!uri) return null;
  return lastPathSegment(uri) || null;
}

/** Colapsa barras duplicadas en un path (Spring StrictHttpFirewall rechaza {@code //}). */
export function collapseDuplicateSlashes(pathname: string): string {
  return pathname.replace(/\/{2,}/g, '/');
}

/** Une context path + URN sin duplicar prefijo ni generar {@code //}. */
export function joinBaseAndPath(base: string, path: string): string {
  const normalizedBase = base.replace(/\/+$/, '');
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  if (!normalizedBase) {
    return collapseDuplicateSlashes(normalizedPath);
  }
  if (normalizedPath === normalizedBase || normalizedPath.startsWith(`${normalizedBase}/`)) {
    return collapseDuplicateSlashes(normalizedPath);
  }
  return collapseDuplicateSlashes(`${normalizedBase}${normalizedPath}`);
}

/**
 * Resuelve una URN de la API (relativa o absoluta) a URL usable en fetch / `<img src>`.
 * Jersey suele emitir links absolutos; hay que usarlos tal cual (no volver a prefijar el context path).
 * Si el link absoluto omite el context path del WAR (`/webapp` o `/paw-2026a-08`), se corrige cuando el origen coincide.
 */
export function resolveApiUrl(uri: string): string {
  if (!uri) {
    return uri;
  }
  if (uri.startsWith('http://') || uri.startsWith('https://')) {
    const ctx = appBasePath();
    if (typeof window !== 'undefined') {
      try {
        const parsed = new URL(uri);
        if (parsed.origin === window.location.origin) {
          let pathname = parsed.pathname;
          if (ctx && !pathname.startsWith(`${ctx}/`) && pathname !== ctx) {
            pathname = joinBaseAndPath(ctx, pathname);
          } else {
            pathname = collapseDuplicateSlashes(pathname);
          }
          parsed.pathname = ensureApiPath(pathname, ctx);
          return parsed.toString();
        }
      } catch {
        /* keep original */
      }
    }
    return uri;
  }
  const ctx = appBasePath();
  const path = uri.startsWith('/') ? uri : `/${uri}`;
  return ensureApiPath(path, ctx);
}

/**
 * Whether two URIs name the same API resource, whatever their form (absolute or relative). Identity
 * checks ("is this my car?") compare URIs like this, never ids taken out of them.
 */
export function sameResource(a: string | null | undefined, b: string | null | undefined): boolean {
  if (!a || !b) return false;
  return hrefToRelativeApiPath(a) === hrefToRelativeApiPath(b);
}

function normalizeCanonicalPath(pathname: string): string {
  const collapsed = collapseDuplicateSlashes(pathname).replace(/\/+$/, '');
  return collapsed || '/';
}

/** Converts an absolute or relative API URI to a canonical JAX-RS-relative path (e.g. `/cars`). */
export function hrefToRelativeApiPath(href: string): string {
  const resolved = resolveApiUrl(href);
  const apiRoot = apiBasePath();
  if (resolved.startsWith('http://') || resolved.startsWith('https://')) {
    try {
      const pathname = collapseDuplicateSlashes(new URL(resolved).pathname);
      if (pathname === apiRoot) {
        return '/';
      }
      if (pathname.startsWith(`${apiRoot}/`)) {
        return normalizeCanonicalPath(pathname.slice(apiRoot.length));
      }
      return normalizeCanonicalPath(pathname);
    } catch {
      return href;
    }
  }
  const withoutQueryOrHash = resolved.split(/[?#]/, 1)[0];
  if (withoutQueryOrHash === apiRoot) {
    return '/';
  }
  if (withoutQueryOrHash.startsWith(`${apiRoot}/`)) {
    return normalizeCanonicalPath(withoutQueryOrHash.slice(apiRoot.length));
  }
  const relative = withoutQueryOrHash.startsWith('/') ? withoutQueryOrHash : `/${withoutQueryOrHash}`;
  return normalizeCanonicalPath(relative);
}

/** Resuelve una URN relativa de la API (p.ej. `/cars/3/pictures/7`) a URL absoluta para `<img src>`. */
export function apiAssetUrl(uri: string): string {
  return resolveApiUrl(uri);
}

/**
 * Reduced copies the API keeps of every uploaded image (`size` query param on the image's own URN):
 * `thumb` (longest side up to 320 px: cards, avatars, strips) and `medium` (up to 1024 px: a detail's
 * main picture). Without it the API serves the original.
 */
/** The same link without one of its query params, to replace a filter the link already carries. */
export function withoutQueryParam(uri: string, param: string): string {
  const [path, query = ''] = uri.split('?', 2);
  const params = new URLSearchParams(query);
  params.delete(param);
  const rest = params.toString();
  return rest ? `${path}?${rest}` : path;
}

export type ImageSize = 'thumb' | 'medium';

/**
 * `<img src>` for an image link at `size`: the link the API gave plus its documented `size` param.
 * The client never builds the path; when that copy does not exist the API answers with the original.
 */
export function imageAssetUrl(uri: string, size: ImageSize): string {
  const resolved = apiAssetUrl(uri);
  const absolute = /^https?:\/\//.test(resolved);
  const url = new URL(resolved, 'http://relative.invalid');
  url.searchParams.set('size', size);
  return absolute ? url.toString() : `${url.pathname}${url.search}${url.hash}`;
}

/**
 * Cover thumbnail for a car. A missing {@code links.cover} means the representation
 * has no cover; callers must not fabricate a sub-resource URI.
 */
export function carCoverAssetUrl(
  _carSelfUri: string | null | undefined,
  coverLink?: string | null,
): string | null {
  if (coverLink) return apiAssetUrl(coverLink);
  return null;
}

/** Profile picture link from a hypermedia `links` block, or null when absent. */
export function profilePictureAssetUrl(
  links: { profilePicture?: string; [rel: string]: string | undefined } | null | undefined,
): string | null {
  const path = links?.profilePicture;
  // Avatars are always small: the thumb copy, never the original upload.
  return path ? imageAssetUrl(path, 'thumb') : null;
}

/**
 * Kept for source compatibility only. A user self URI is not a typed
 * profile-picture relation, so this intentionally never manufactures a URL.
 */
export function profilePictureAssetUrlFromSelf(_selfUri: string | null | undefined): string | null {
  return null;
}

/**
 * Resolves a profile picture from its typed link. Until the user representation
 * is loaded there is intentionally no image URL: a client cannot infer ACLs or
 * sub-resource paths from {@code self}.
 */
export function resolveProfilePictureAssetUrl(
  links: { profilePicture?: string; [rel: string]: string | undefined } | null | undefined,
  _sessionUserUri?: string | null,
): string | null {
  return profilePictureAssetUrl(links);
}

/**
 * Normalizes a user URN from {@code authenticated-user} (often absolute and missing
 * {@code /api}) to a relative JAX-RS path such as {@code /users/42}.
 */
export function canonicalApiUserPath(uri: string): string {
  const resolved = resolveApiUrl(uri);
  const apiRoot = apiBasePath();
  if (resolved.startsWith('http://') || resolved.startsWith('https://')) {
    try {
      const pathname = new URL(resolved).pathname;
      if (pathname === apiRoot) return '/';
      if (pathname.startsWith(`${apiRoot}/`)) {
        return pathname.slice(apiRoot.length);
      }
      return pathname;
    } catch {
      return uri;
    }
  }
  if (resolved === apiRoot) return '/';
  if (resolved.startsWith(`${apiRoot}/`)) {
    return resolved.slice(apiRoot.length);
  }
  return resolved.startsWith('/') ? resolved : `/${resolved}`;
}


