import { MediaTypes } from './mediaTypes';
import type { ErrorDto, PageLinks } from './types';
import { resolveApiUrl } from './uri';

// =============================================================================
// Ryden hypermedia client
// -----------------------------------------------------------------------------
// Thin layer over `fetch` that implements the API contract:
//   - sets Accept/Content-Type to the `vnd.paw.*` vendor MIME types.
//   - stateless auth through the Authorization header:
//             * "login" = Basic base64(email:password) to a neutral endpoint;
//               the response carries X-Access-Token / X-Refresh-Token and a
//               Link rel="authenticated-user" header with the signed-in user's URN.
//             * regular requests = Bearer <accessToken>.
//             * on a 401, retries ONCE with Bearer <refreshToken> to the SAME
//               endpoint; the response carries a new token pair in headers.
//             * one refresh at a time: the 401s that arrive while it is in flight wait for
//               it and repeat their request with the new access token.
//             * if the refresh is rejected too, the session is gone: the store drops it
//               (onSessionExpired) and the request is repeated without Authorization.
//   - pagination ONLY through the `Link` header (RFC 5988) + X-Total-Count.
//   - hyperlinks: navigation follows the DTOs' `links` (follow); URLs are never
//     built by hand.
//   - conditional GET: when an earlier response carried an `ETag`, refetches send
//     `If-None-Match` and a `304` reuses the body cached in memory.
//
// Token state does NOT live here: it is injected through callbacks (getAccessToken /
// getRefreshToken / onTokens / onAuthenticatedUser) so the sessionStore (zustand)
// is the single source of truth and this client stays testable.
// =============================================================================

export interface TokenAccessors {
  getAccessToken: () => string | null;
  getRefreshToken: () => string | null;
  /** Persists a freshly issued token pair (after Basic or refresh). */
  onTokens: (access: string, refresh: string) => void;
  /** Reports the signed-in user's URN (Link rel="authenticated-user"). */
  onAuthenticatedUser?: (userUri: string) => void;
  /** The server rejected this refresh token (expired, password changed, account gone): drop the session. */
  onSessionExpired?: (rejectedRefresh: string) => void;
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

// Provider of the active language for the `Accept-Language` header. Injected by
// the i18n layer (setAcceptLanguageProvider) so this client is not coupled to i18next; by default it
// adds no header (tests / contexts without i18n).
let acceptLanguageProvider: () => string | null = () => null;

/** Registers the provider of the active language sent in `Accept-Language`. */
export function setAcceptLanguageProvider(provider: () => string | null): void {
  acceptLanguageProvider = provider;
}

export interface RequestOptions {
  method?: HttpMethod;
  /** MIME type sent in `Accept` (reads). Default: none. */
  accept?: string;
  /** MIME type sent in `Content-Type` (JSON writes). */
  contentType?: string;
  /** Body: an object (serialized to JSON) or a ready-made BodyInit (multipart). */
  body?: unknown;
  /** Query params; arrays append repeated keys. */
  query?: Record<string, string | number | boolean | string[] | undefined | null>;
  /** When true, adds no Authorization (anonymous endpoints: sign-up, etc.). */
  anonymous?: boolean;
  /** Explicit Authorization (e.g. Basic at login). Takes precedence. */
  authorization?: string;
  /** Extra headers (e.g. the file name on binary uploads). */
  extraHeaders?: Record<string, string>;
  /** Enables/disables the 401→refresh retry (default: true). */
  retryOnUnauthorized?: boolean;
  /**
   * On GET, revalidate with `If-None-Match` when an `ETag` is cached for the
   * same URL + `Accept` (default: true). Ignored for other methods.
   */
  conditionalGet?: boolean;
}

/** Typed response: parsed body + pagination metadata + status. */
export interface ApiResponse<T> {
  data: T;
  status: number;
  page: PageLinks;
  /** Location header (201 creations). */
  location: string | null;
  /** Raw header access in case a feature needs it. */
  headers: Headers;
  /** True when the server answered 304 and the body came from the local cache. */
  notModified?: boolean;
}

/** Options of {@link HypermediaClient.postWithProgress}. */
export interface UploadOptions {
  accept: string;
  /** A hand-encoded multipart body: the boundary travels in this Content-Type. */
  contentType: string;
  timeoutMs: number;
  /** Upload percentage; `null` once the request has ended. */
  onProgress?: (percent: number | null) => void;
}

/** API error that keeps the status + ErrorDto for mapping to i18n. */
export class ApiError extends Error {
  readonly status: number;
  readonly code?: string;
  readonly body?: ErrorDto;
  /** Seconds to wait before trying again, from the `Retry-After` of a 429. */
  readonly retryAfterSeconds?: number;

  constructor(status: number, body?: ErrorDto, headers?: Headers) {
    super(body?.message ?? `API error ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.code = body?.code;
    this.body = body;
    this.retryAfterSeconds = parseRetryAfter(headers?.get('Retry-After'));
  }
}

/** Our API sends whole seconds; the HTTP-date form is ignored. */
function parseRetryAfter(value: string | null | undefined): number | undefined {
  return value && /^\d+$/.test(value.trim()) ? Number(value) : undefined;
}

/**
 * Detects FormData even when `instanceof` fails (e.g. another realm / iframe).
 * Without this, a forced Content-Type without a boundary makes Jersey answer a generic 400.
 */
export function isFormDataBody(body: unknown): boolean {
  if (body == null || typeof body !== 'object') return false;
  if (typeof FormData !== 'undefined' && body instanceof FormData) return true;
  return Object.prototype.toString.call(body) === '[object FormData]';
}

// "Neutral" endpoint to authenticate with Basic / renew with the refresh token.
// The API has NO /me or /login; the API descriptor at `/` is the light,
// public endpoint openapi.yaml recommends for this: it returns the tokens in
// headers and the Link rel="authenticated-user".
export const AUTH_PROBE_PATH = '/api';

const REL_AUTHENTICATED_USER = 'authenticated-user';

/**
 * Parses a `Link` header (RFC 5988): `<url>; rel="next", <url>; rel="last"`.
 * Returns a rel -> url map. Tolerates whitespace and optional quotes.
 */
export function parseLinkHeader(headerValue: string | null): Record<string, string> {
  const out: Record<string, string> = {};
  if (!headerValue) return out;

  for (const part of headerValue.split(',')) {
    const segment = part.trim();
    if (!segment) continue;
    const match = segment.match(/^<([^>]*)>\s*;\s*(.+)$/);
    if (!match) continue;
    const url = match[1];
    const relMatch = match[2].match(/rel\s*=\s*"?([^";]+)"?/i);
    if (!relMatch) continue;
    // A single Link may declare several space-separated rels.
    for (const rel of relMatch[1].trim().split(/\s+/)) {
      out[rel.toLowerCase()] = url;
    }
  }
  return out;
}

/** Extracts the pagination links + total from the Link / X-Total-Count headers. */
export function extractPageLinks(headers: Headers): PageLinks {
  const rels = parseLinkHeader(headers.get('Link'));
  const totalRaw = headers.get('X-Total-Count');
  // An empty header ("") would give Number('') === 0 (not NaN) and report 0 results
  // on a non-empty page: treat it as absent.
  const total = totalRaw != null && totalRaw.trim() !== '' ? Number(totalRaw) : undefined;
  return {
    first: rels.first,
    prev: rels.prev,
    next: rels.next,
    last: rels.last,
    total: Number.isNaN(total) ? undefined : total,
  };
}

/**
 * Follows {@code res.page.next} until it has gathered every page of a paginated collection.
 * Useful when the UI needs the whole set (e.g. a car's bounded gallery). {@code opts.query} is for the
 * first page only: the `next` links already carry it.
 */
export async function followAllPages<T>(
  client: Pick<HypermediaClient, 'follow'>,
  startLink: string,
  opts: RequestOptions = {},
): Promise<ApiResponse<T[]>> {
  const all: T[] = [];
  let url: string | undefined = startLink;
  let pageOpts = opts;
  let lastRes!: ApiResponse<T[]>;
  while (url) {
    lastRes = await client.follow<T[]>(url, pageOpts);
    all.push(...(lastRes.data ?? []));
    url = lastRes.page.next;
    pageOpts = { ...opts, query: undefined };
  }
  return { ...lastRes, data: all };
}

interface ConditionalGetCacheEntry {
  etag: string;
  data: unknown;
}

/** Cache key for in-memory conditional GET (resolved URL + negotiated Accept). */
export function conditionalGetCacheKey(resolvedUrl: string, accept?: string): string {
  return `${accept ?? ''}\u0000${resolvedUrl}`;
}

/** Parses a response body: JSON when it is JSON, the raw text otherwise, `undefined` when empty. */
function parseResponseText(text: string): unknown {
  if (!text) return undefined;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/** Response headers of an XMLHttpRequest (`getAllResponseHeaders`) as `Headers`. */
function parseXhrHeaders(raw: string): Headers {
  const headers = new Headers();
  for (const line of raw.trim().split(/[\r\n]+/)) {
    const colon = line.indexOf(':');
    if (colon <= 0) continue;
    headers.append(line.slice(0, colon).trim(), line.slice(colon + 1).trim());
  }
  return headers;
}

export class HypermediaClient {
  /** The request retrying with the refresh token; other 401s wait for it instead of reusing the token. */
  private refreshInFlight: Promise<void> | null = null;
  private readonly conditionalGetCache = new Map<string, ConditionalGetCacheEntry>();

  constructor(private readonly tokens: TokenAccessors) {}

  /** Clears the `If-None-Match` entries (e.g. on logout). */
  clearConditionalGetCache(): void {
    this.conditionalGetCache.clear();
  }

  /**
   * Repeats a request that got a 401 with a renewed session, sharing a single refresh among
   * concurrent requests: the first one retries itself with the refresh token (the response carries
   * the new pair), and the 401s that arrive meanwhile wait for it and repeat with the new access.
   * A refresh token is sent only once, so it can be single-use. When the refresh is rejected as well,
   * the session is dropped and the request goes again without `Authorization`.
   *
   * @param usedAccess the access token the failed request carried
   * @param send repeats the request with the given `Authorization` (and absorbs its auth headers)
   * @return the repeated response, or `null` when there is nothing to retry with
   */
  private async retryUnauthorized<R extends { status: number; headers: Headers }>(
    usedAccess: string | null,
    send: (authorization: string | null) => Promise<R>,
  ): Promise<R | null> {
    if (this.refreshInFlight) {
      await this.refreshInFlight;
    }
    const current = this.tokens.getAccessToken();
    if (current && current !== usedAccess) {
      return send(`Bearer ${current}`);
    }
    const refresh = this.tokens.getRefreshToken();
    if (!refresh) {
      // A refresh that ran meanwhile was rejected: go on as a visitor, like the request that ran it.
      return usedAccess ? send(null) : null;
    }

    let release!: () => void;
    this.refreshInFlight = new Promise<void>((resolve) => {
      release = resolve;
    });
    let retryRes: R;
    try {
      retryRes = await send(`Bearer ${refresh}`);
      // No new pair: the refresh was rejected too. Drop the session before releasing the waiters.
      if (retryRes.status === 401 && !retryRes.headers.has('X-Access-Token')) {
        this.expireSession(refresh);
      }
    } finally {
      this.refreshInFlight = null;
      release();
    }

    if (retryRes.status !== 401) return retryRes;
    if (!retryRes.headers.has('X-Access-Token')) {
      // The server answers a dead token with 401 even on public endpoints: go on as a visitor.
      return send(null);
    }
    // The refresh was accepted but the request itself is a 401 (e.g. a wrong code). If the pair
    // rotated, repeat it once more with the new access; otherwise that 401 is the answer.
    const fresh = this.tokens.getAccessToken();
    return fresh && fresh !== usedAccess ? send(`Bearer ${fresh}`) : retryRes;
  }

  /**
   * Drops a session whose refresh token the server rejected. Skipped when the store already holds
   * another refresh token (a login or a rotation happened meanwhile).
   */
  private expireSession(rejectedRefresh: string): void {
    if (this.tokens.getRefreshToken() !== rejectedRefresh) return;
    this.conditionalGetCache.clear();
    this.tokens.onSessionExpired?.(rejectedRefresh);
  }

  // --- Read the auth headers after ANY response ------------------------------
  private absorbAuthHeaders(headers: Headers): void {
    const access = headers.get('X-Access-Token');
    const refresh = headers.get('X-Refresh-Token');
    if (access && refresh) {
      this.tokens.onTokens(access, refresh);
    }
    const authUser = parseLinkHeader(headers.get('Link'))[REL_AUTHENTICATED_USER];
    if (authUser && this.tokens.onAuthenticatedUser) {
      this.tokens.onAuthenticatedUser(authUser);
    }
  }

  private appendQueryParam(usp: URLSearchParams, key: string, value: string | number | boolean | string[]): void {
    if (Array.isArray(value)) {
      for (const item of value) {
        if (item !== undefined && item !== null && String(item) !== '') {
          usp.append(key, String(item));
        }
      }
      return;
    }
    if (value !== undefined && value !== null) {
      usp.append(key, String(value));
    }
  }

  private buildUrl(path: string, query?: RequestOptions['query']): string {
    if (path.startsWith('http://') || path.startsWith('https://')) {
      const url = new URL(path);
      if (query) {
        for (const [k, v] of Object.entries(query)) {
          if (v === undefined || v === null) continue;
          this.appendQueryParam(url.searchParams, k, v);
        }
      }
      const resolvedBase = resolveApiUrl(`${url.origin}${url.pathname}`);
      const out = new URL(resolvedBase);
      out.search = url.search;
      if (url.hash) out.hash = url.hash;
      return out.toString();
    }
    const absolutePath = resolveApiUrl(path.startsWith('/') ? path : `/${path}`);
    if (!query) return absolutePath;
    const usp = new URLSearchParams();
    for (const [k, v] of Object.entries(query)) {
      if (v === undefined || v === null) continue;
      this.appendQueryParam(usp, k, v);
    }
    const qs = usp.toString();
    return qs ? `${absolutePath}${absolutePath.includes('?') ? '&' : '?'}${qs}` : absolutePath;
  }

  private buildInit(opts: RequestOptions, authorization: string | null): RequestInit {
    const headers = new Headers();
    if (opts.accept) headers.set('Accept', opts.accept);
    // Client-side i18n: the backend negotiates the language through Accept-Language.
    const acceptLanguage = acceptLanguageProvider();
    if (acceptLanguage) headers.set('Accept-Language', acceptLanguage);

    let body: BodyInit | undefined;
    let isFormData = false;
    if (opts.body !== undefined && opts.body !== null) {
      isFormData = isFormDataBody(opts.body);
      if (
        isFormData
        || opts.body instanceof Blob
        || (typeof File !== 'undefined' && opts.body instanceof File)
        || typeof opts.body === 'string'
        || opts.body instanceof ArrayBuffer
        || ArrayBuffer.isView(opts.body)
      ) {
        body = opts.body as BodyInit;
        // FormData: the browser must set multipart + boundary. If we force
        // Content-Type (even multipart/form-data), Jersey answers a generic 400
        // ("HTTP 400 Bad Request", ~68 bytes) because the boundary is missing.
        // Already-serialized bodies (Blob/bytes/string) may carry contentType
        // (e.g. a hand-built multipart with an explicit boundary).
        if (!isFormData && opts.contentType) {
          headers.set('Content-Type', opts.contentType);
        }
      } else {
        body = JSON.stringify(opts.body);
        // JSON writes: vendor MIME type, never application/json.
        headers.set('Content-Type', opts.contentType ?? opts.accept ?? MediaTypes.user);
      }
    }

    if (authorization) headers.set('Authorization', authorization);
    if (opts.extraHeaders) {
      for (const [name, value] of Object.entries(opts.extraHeaders)) {
        headers.set(name, value);
      }
    }
    // Last line of defense: never leave a Content-Type on FormData (not even through extraHeaders).
    if (isFormData) {
      headers.delete('Content-Type');
    }

    return { method: opts.method ?? 'GET', headers, body };
  }

  private async toApiResponse<T>(res: Response): Promise<ApiResponse<T>> {
    let data: unknown = undefined;
    if (res.status !== 204 && res.status !== 205 && res.status !== 304) {
      data = parseResponseText(await res.text());
    }

    if (!res.ok) {
      throw new ApiError(res.status, (data as ErrorDto) ?? undefined, res.headers);
    }

    return {
      data: data as T,
      status: res.status,
      page: extractPageLinks(res.headers),
      location: res.headers.get('Location'),
      headers: res.headers,
    };
  }

  /**
   * Builds the request, adds Authorization, absorbs the response's tokens and, on a 401, repeats it
   * with the renewed session ({@link retryUnauthorized}).
   */
  private async fetchWithRetry(path: string, opts: RequestOptions, method: HttpMethod): Promise<Response> {
    const url = this.buildUrl(path, opts.query);
    const requestOpts = { ...opts, method };
    const send = async (authorization: string | null): Promise<Response> => {
      const res = await fetch(url, this.buildInit(requestOpts, authorization));
      this.absorbAuthHeaders(res.headers);
      return res;
    };

    const explicitAuth = opts.authorization ?? null;
    const usesSession = !explicitAuth && !opts.anonymous;
    if (usesSession && this.refreshInFlight) {
      // The stored access is being replaced: wait instead of sending it and collecting a 401.
      await this.refreshInFlight;
    }
    const access = usesSession ? this.tokens.getAccessToken() : null;
    const res = await send(explicitAuth ?? (access ? `Bearer ${access}` : null));

    if (res.status === 401 && usesSession && opts.retryOnUnauthorized !== false) {
      return (await this.retryUnauthorized(access, send)) ?? res;
    }
    return res;
  }

  /** Client core for JSON/text responses (see {@link fetchWithRetry}). */
  async request<T = unknown>(path: string, opts: RequestOptions = {}): Promise<ApiResponse<T>> {
    const method = opts.method ?? 'GET';
    const useConditionalGet = method === 'GET' && opts.conditionalGet !== false;
    const resolvedUrl = this.buildUrl(path, opts.query);
    const cacheKey = useConditionalGet ? conditionalGetCacheKey(resolvedUrl, opts.accept) : null;
    const cachedEntry = cacheKey ? this.conditionalGetCache.get(cacheKey) : undefined;

    let requestOpts = opts;
    if (cachedEntry?.etag) {
      requestOpts = {
        ...opts,
        extraHeaders: {
          ...opts.extraHeaders,
          'If-None-Match': cachedEntry.etag,
        },
      };
    }

    const res = await this.fetchWithRetry(path, requestOpts, method);

    if (res.status === 304) {
      if (!cachedEntry) {
        throw new ApiError(304);
      }
      return {
        data: cachedEntry.data as T,
        status: 304,
        page: extractPageLinks(res.headers),
        location: null,
        headers: res.headers,
        notModified: true,
      };
    }

    const apiRes = await this.toApiResponse<T>(res);
    if (cacheKey && res.status === 200) {
      const etag = res.headers.get('ETag');
      if (etag) {
        this.conditionalGetCache.set(cacheKey, { etag, data: apiRes.data });
      }
    }
    // Mutations invalidate the whole conditional-GET cache: otherwise a later
    // GET with a stale ETag can 304 and return pre-mutation bodies until logout.
    if (method !== 'GET' && res.status >= 200 && res.status < 300) {
      this.conditionalGetCache.clear();
    }
    return apiRes;
  }

  /**
   * GET of an authenticated binary resource (KYC document, receipt, chat attachment) with the same
   * `Authorization` handling + 401→refresh retry as {@link request}, but returning a `Blob` instead of
   * parsing the body as JSON/text (`toApiResponse` assumes text and would break on binary bytes).
   * Features use it to "open in a new tab" instead of a hand-written `fetch()` with Bearer, which
   * would miss the refresh retry every other request of the central client has.
   * Returns `null` when the response is not 2xx (404, 401 with no refresh available, etc.).
   */
  async getBlob(path: string, opts: RequestOptions = {}): Promise<Blob | null> {
    const download = await this.getBlobDownload(path, opts);
    return download?.blob ?? null;
  }

  /**
   * Same as {@link getBlob}, but keeps the file name suggested by the
   * {@code Content-Disposition} header when the server sends one.
   */
  async getBlobDownload(
    path: string,
    opts: RequestOptions = {},
  ): Promise<{ blob: Blob; fileName?: string } | null> {
    const res = await this.fetchWithRetry(path, opts, 'GET');
    if (!res.ok) return null;
    const blob = await res.blob();
    const fileName = parseContentDispositionFileName(res.headers.get('Content-Disposition'));
    return { blob, fileName };
  }

  /**
   * POST with upload progress, for chat attachments: fetch reports no upload progress, so this one
   * request goes through XMLHttpRequest. Same Authorization, Accept-Language, token absorption,
   * shared 401 → refresh retry and conditional-GET invalidation as {@link request}.
   */
  async postWithProgress<T = unknown>(
    path: string,
    body: Uint8Array,
    opts: UploadOptions,
  ): Promise<ApiResponse<T>> {
    if (this.refreshInFlight) {
      await this.refreshInFlight;
    }
    const access = this.tokens.getAccessToken();
    const send = (authorization: string | null) => this.sendXhr(path, body, opts, authorization);
    let res = await send(access ? `Bearer ${access}` : null);
    if (res.status === 401) {
      res = (await this.retryUnauthorized(access, send)) ?? res;
    }
    if (res.status < 200 || res.status >= 300) {
      throw new ApiError(res.status, (res.data as ErrorDto) ?? undefined, res.headers);
    }
    this.conditionalGetCache.clear();
    return {
      data: res.data as T,
      status: res.status,
      page: extractPageLinks(res.headers),
      location: res.headers.get('Location'),
      headers: res.headers,
    };
  }

  private sendXhr(
    path: string,
    body: Uint8Array,
    opts: UploadOptions,
    authorization: string | null,
  ): Promise<{ status: number; data: unknown; headers: Headers }> {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', this.buildUrl(path), true);
      xhr.timeout = opts.timeoutMs;
      xhr.setRequestHeader('Accept', opts.accept);
      xhr.setRequestHeader('Content-Type', opts.contentType);
      const acceptLanguage = acceptLanguageProvider();
      if (acceptLanguage) xhr.setRequestHeader('Accept-Language', acceptLanguage);
      if (authorization) xhr.setRequestHeader('Authorization', authorization);

      xhr.upload.onprogress = (ev) => {
        if (opts.onProgress && ev.lengthComputable) {
          opts.onProgress((ev.loaded / ev.total) * 100);
        }
      };
      xhr.onload = () => {
        opts.onProgress?.(null);
        const headers = parseXhrHeaders(xhr.getAllResponseHeaders());
        this.absorbAuthHeaders(headers);
        resolve({ status: xhr.status, data: parseResponseText(xhr.responseText), headers });
      };
      xhr.onerror = () => {
        opts.onProgress?.(null);
        reject(new Error('network'));
      };
      xhr.ontimeout = () => {
        opts.onProgress?.(null);
        reject(new Error('timeout'));
      };

      opts.onProgress?.(0);
      // Copy into a plain ArrayBuffer: under the TS DOM libs, Uint8Array.buffer may be a SharedArrayBuffer.
      const payload = new ArrayBuffer(body.byteLength);
      new Uint8Array(payload).set(body);
      xhr.send(payload);
    });
  }

  // --- Per-method helpers ----------------------------------------------------
  get<T = unknown>(path: string, opts: RequestOptions = {}) {
    return this.request<T>(path, { ...opts, method: 'GET' });
  }
  post<T = unknown>(path: string, body?: unknown, opts: RequestOptions = {}) {
    return this.request<T>(path, { ...opts, method: 'POST', body });
  }
  put<T = unknown>(path: string, body?: unknown, opts: RequestOptions = {}) {
    return this.request<T>(path, { ...opts, method: 'PUT', body });
  }
  patch<T = unknown>(path: string, body?: unknown, opts: RequestOptions = {}) {
    return this.request<T>(path, { ...opts, method: 'PATCH', body });
  }
  del<T = unknown>(path: string, opts: RequestOptions = {}) {
    return this.request<T>(path, { ...opts, method: 'DELETE' });
  }

  /** Follows a hyperlink (from a `links` block) without building URLs by hand. */
  follow<T = unknown>(link: string, opts: RequestOptions = {}) {
    return this.request<T>(link, opts);
  }

  /**
   * "Login": sends Authorization: Basic base64(email:password) to the neutral
   * endpoint `/`. The response carries X-Access-Token / X-Refresh-Token (absorbed
   * by absorbAuthHeaders -> onTokens) and the Link rel="authenticated-user"
   * (-> onAuthenticatedUser). There is no /login or /me.
   */
  async loginBasic(email: string, password: string): Promise<void> {
    const basic = `Basic ${encodeBase64(`${email}:${password}`)}`;
    await this.request(AUTH_PROBE_PATH, {
      method: 'GET',
      accept: MediaTypes.api,
      authorization: basic,
      retryOnUnauthorized: false,
    });
  }
}

/** Base64 of a UTF-8 string (browser/jsdom: btoa works on Latin-1, so encode to UTF-8 first). */
export function encodeBase64(value: string): string {
  const utf8 = new TextEncoder().encode(value);
  let binary = '';
  for (const byte of utf8) binary += String.fromCharCode(byte);
  return btoa(binary);
}

export function parseContentDispositionFileName(header: string | null): string | undefined {
  if (!header) return undefined;
  const utf8 = /filename\*=UTF-8''([^;\n]+)/i.exec(header);
  if (utf8?.[1]) {
    try {
      return decodeURIComponent(utf8[1]);
    } catch {
      return utf8[1];
    }
  }
  const quoted = /filename="([^"]+)"/i.exec(header);
  if (quoted?.[1]) return quoted[1];
  const plain = /filename=([^;\n]+)/i.exec(header);
  if (plain?.[1]) return plain[1].trim();
  return undefined;
}
