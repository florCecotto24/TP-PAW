import { MediaTypes } from './mediaTypes';
import type { ErrorDto, PageLinks } from './types';
import { resolveApiUrl } from './uri';

// =============================================================================
// Cliente hypermedia de Ryden
// -----------------------------------------------------------------------------
// Capa fina sobre `fetch` que implementa el contrato de la API (LINEAMIENTOS):
//   - §1.7  setea Accept/Content-Type con los vendor MIME `vnd.paw.*`.
//   - §1.8  auth stateless por header Authorization:
//             * "login" = Basic base64(email:password) a un endpoint neutro;
//               la respuesta trae X-Access-Token / X-Refresh-Token y un header
//               Link rel="authenticated-user" con la URN del usuario logueado.
//             * requests normales = Bearer <accessToken>.
//             * ante 401, reintenta UNA vez con Bearer <refreshToken> al MISMO
//               endpoint; la respuesta trae un par nuevo de tokens en headers.
//             * one refresh at a time: the 401s that arrive while it is in flight wait for
//               it and repeat their request with the new access token.
//             * if the refresh is rejected too, the session is gone: the store drops it
//               (onSessionExpired) and the request is repeated without Authorization.
//   - §1.6  paginación SOLO por header `Link` (RFC 5988) + X-Total-Count.
//   - hipervínculos: se navega por los `links` de los DTOs (follow), no se
//     construyen URLs a mano.
//   - GET condicional: si una respuesta previa trajo `ETag`, los refetch envían
//     `If-None-Match` y un `304` reutiliza el cuerpo cacheado en memoria.
//
// El estado de tokens NO vive acá: se inyecta por callbacks (getAccessToken /
// getRefreshToken / onTokens / onAuthenticatedUser) para que el sessionStore
// (zustand) sea la única fuente de verdad y este cliente quede testeable.
// =============================================================================

export interface TokenAccessors {
  getAccessToken: () => string | null;
  getRefreshToken: () => string | null;
  /** Persiste un par de tokens recién emitido (post-Basic o post-refresh). */
  onTokens: (access: string, refresh: string) => void;
  /** Reporta la URN del usuario logueado (Link rel="authenticated-user"). */
  onAuthenticatedUser?: (userUri: string) => void;
  /** The server rejected this refresh token (expired, password changed, account gone): drop the session. */
  onSessionExpired?: (rejectedRefresh: string) => void;
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

// Provider del idioma activo para el header `Accept-Language` (LINEAMIENTOS §3.3). Se inyecta desde
// la capa i18n (setAcceptLanguageProvider) para no acoplar este cliente a i18next; por defecto no
// agrega el header (tests / contexto sin i18n).
let acceptLanguageProvider: () => string | null = () => null;

/** Registra el proveedor del idioma activo usado en `Accept-Language`. */
export function setAcceptLanguageProvider(provider: () => string | null): void {
  acceptLanguageProvider = provider;
}

export interface RequestOptions {
  method?: HttpMethod;
  /** MIME that se manda en `Accept` (lectura). Default: ninguno. */
  accept?: string;
  /** MIME que se manda en `Content-Type` (escritura JSON). */
  contentType?: string;
  /** Cuerpo: objeto (se serializa a JSON) o un BodyInit ya armado (multipart). */
  body?: unknown;
  /** Query params; arrays append repeated keys. */
  query?: Record<string, string | number | boolean | string[] | undefined | null>;
  /** Si true, no agrega Authorization (endpoints anónimos: registro, etc.). */
  anonymous?: boolean;
  /** Authorization explícito (p.ej. Basic en login). Tiene prioridad. */
  authorization?: string;
  /** Headers adicionales (p.ej. nombre de archivo en uploads binarios). */
  extraHeaders?: Record<string, string>;
  /** Habilita/inhabilita el reintento 401→refresh (default: true). */
  retryOnUnauthorized?: boolean;
  /**
   * En GET, revalidar con `If-None-Match` cuando hay un `ETag` cacheado para la
   * misma URL + `Accept` (default: true). Ignorado en otros verbos.
   */
  conditionalGet?: boolean;
}

/** Respuesta tipada: cuerpo parseado + metadata de paginación + status. */
export interface ApiResponse<T> {
  data: T;
  status: number;
  page: PageLinks;
  /** Header Location (creaciones 201). */
  location: string | null;
  /** Acceso crudo a headers por si una feature lo necesita. */
  headers: Headers;
  /** True cuando el server respondió 304 y el cuerpo vino del cache local. */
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

/** Error de API que conserva status + ErrorDto para mapear a i18n. */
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
 * Detecta FormData aunque `instanceof` falle (p.ej. otro realm / iframe).
 * Sin esto, un Content-Type forzado sin boundary hace que Jersey responda 400 genérico.
 */
export function isFormDataBody(body: unknown): boolean {
  if (body == null || typeof body !== 'object') return false;
  if (typeof FormData !== 'undefined' && body instanceof FormData) return true;
  return Object.prototype.toString.call(body) === '[object FormData]';
}

// Endpoint "neutro" para autenticar con Basic / renovar con refresh.
// La API NO tiene /me ni /login; el descriptor de la API en `/` (§1.10) es el
// endpoint liviano y público recomendado por openapi.yaml para esto: devuelve
// los tokens en headers y el Link rel="authenticated-user". Decisión D2.
export const AUTH_PROBE_PATH = '/api';

const REL_AUTHENTICATED_USER = 'authenticated-user';

/**
 * Parsea un header `Link` (RFC 5988): `<url>; rel="next", <url>; rel="last"`.
 * Devuelve un mapa rel -> url. Tolerante a espacios y comillas opcionales.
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
    // Un mismo Link puede declarar varios rels separados por espacio.
    for (const rel of relMatch[1].trim().split(/\s+/)) {
      out[rel.toLowerCase()] = url;
    }
  }
  return out;
}

/** Extrae los links de paginación + total del header Link / X-Total-Count. */
export function extractPageLinks(headers: Headers): PageLinks {
  const rels = parseLinkHeader(headers.get('Link'));
  const totalRaw = headers.get('X-Total-Count');
  // Un header vacío ("") daría Number('') === 0 (no NaN) y reportaría 0 resultados
  // en una página no vacía: lo tratamos como ausente.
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
 * Recorre {@code res.page.next} hasta reunir todas las páginas de una colección paginada.
 * Útil cuando la UI necesita el conjunto completo (p.ej. galería acotada del auto).
 */
export async function followAllPages<T>(
  client: Pick<HypermediaClient, 'follow'>,
  startLink: string,
  opts: RequestOptions = {},
): Promise<ApiResponse<T[]>> {
  const all: T[] = [];
  let url: string | undefined = startLink;
  let lastRes!: ApiResponse<T[]>;
  while (url) {
    lastRes = await client.follow<T[]>(url, opts);
    all.push(...(lastRes.data ?? []));
    url = lastRes.page.next;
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

  /** Limpia entradas `If-None-Match` (p.ej. al cerrar sesión). */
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

  // --- Lectura de headers de auth tras CUALQUIER respuesta -------------------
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
    // i18n client-side: el backend negocia idioma por Accept-Language (LINEAMIENTOS §3.3).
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
        // FormData: el browser debe setear multipart + boundary. Si forzamos
        // Content-Type (aunque sea multipart/form-data) Jersey responde 400
        // genérico ("HTTP 400 Bad Request", ~68 bytes) por falta de boundary.
        // Bodies ya serializados (Blob/bytes/string) sí pueden llevar contentType
        // (p.ej. multipart armado a mano con boundary explícito).
        if (!isFormData && opts.contentType) {
          headers.set('Content-Type', opts.contentType);
        }
      } else {
        body = JSON.stringify(opts.body);
        // Escrituras JSON: vendor MIME, nunca application/json.
        headers.set('Content-Type', opts.contentType ?? opts.accept ?? MediaTypes.user);
      }
    }

    if (authorization) headers.set('Authorization', authorization);
    if (opts.extraHeaders) {
      for (const [name, value] of Object.entries(opts.extraHeaders)) {
        headers.set(name, value);
      }
    }
    // Defensa final: nunca dejar Content-Type en FormData (ni vía extraHeaders).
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
   * Arma el request, agrega Authorization, absorbe tokens de la respuesta y, ante 401, lo repite con
   * la sesión renovada ({@link retryUnauthorized}).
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

  /** Núcleo del cliente para respuestas JSON/texto (ver {@link fetchWithRetry}). */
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
    // Mutations invalidate the whole conditional-GET cache (N-20): otherwise a later
    // GET with a stale ETag can 304 and return pre-mutation bodies until logout.
    if (method !== 'GET' && res.status >= 200 && res.status < 300) {
      this.conditionalGetCache.clear();
    }
    return apiRes;
  }

  /**
   * GET de un recurso binario autenticado (documento KYC, comprobante, adjunto de chat) con el
   * mismo manejo de `Authorization` + reintento 401→refresh que {@link request}, pero devolviendo
   * un `Blob` en vez de intentar parsear el body como JSON/texto (`toApiResponse` asume texto y
   * rompería con bytes binarios). Reemplaza los `fetch()` manuales con Bearer a mano que había
   * repetidos en cada feature (perfil, reservas, admin) para "abrir en pestaña nueva" — quedan sin
   * el reintento de refresh que sí tiene cualquier otro request del cliente central.
   * Devuelve `null` si la respuesta no es 2xx (404, 401 sin refresh disponible, etc.).
   */
  async getBlob(path: string, opts: RequestOptions = {}): Promise<Blob | null> {
    const download = await this.getBlobDownload(path, opts);
    return download?.blob ?? null;
  }

  /**
   * Igual que {@link getBlob}, pero conserva el nombre sugerido del header
   * {@code Content-Disposition} cuando el server lo envía.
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

  // --- Helpers por verbo -----------------------------------------------------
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

  /** Navega un hipervínculo (de un bloque `links`) sin armar URLs a mano. */
  follow<T = unknown>(link: string, opts: RequestOptions = {}) {
    return this.request<T>(link, opts);
  }

  /**
   * "Login": manda Authorization: Basic base64(email:password) al endpoint
   * neutro `/`. La respuesta trae X-Access-Token / X-Refresh-Token (absorbidos
   * por absorbAuthHeaders -> onTokens) y el Link rel="authenticated-user"
   * (-> onAuthenticatedUser). No existe /login ni /me (§1.8, decisión D2).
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

/** base64 de un string UTF-8 (browser/jsdom: btoa opera sobre Latin1, codificamos UTF-8 primero). */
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
