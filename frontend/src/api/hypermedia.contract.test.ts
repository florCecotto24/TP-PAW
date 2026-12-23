import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { devOriginUrl, stubDevWindow } from '../test/devOrigin';
import {
  HypermediaClient,
  parseLinkHeader,
  extractPageLinks,
  parseContentDispositionFileName,
  conditionalGetCacheKey,
  type TokenAccessors,
} from './client';
import {
  apiAssetUrl,
  apiBasePath,
  API_BASE,
  canonicalApiUserPath,
  collapseDuplicateSlashes,
  hrefToRelativeApiPath,
  joinBaseAndPath,
  resolveApiUrl,
  resolveProfilePictureAssetUrl,
} from './uri';

function makeResponse(
  status: number,
  body: unknown,
  headers: Record<string, string> = {},
): Response {
  const h = new Headers(headers);
  if (status === 304) {
    return {
      status: 304,
      ok: true,
      headers: h,
      text: async () => '',
      blob: async () => new Blob(),
    } as unknown as Response;
  }
  const text = body === undefined ? '' : typeof body === 'string' ? body : JSON.stringify(body);
  return new Response(status === 204 ? null : text, { status, headers: h });
}

describe('hypermedia contract (frontend)', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
  });

  describe('Link header pagination (openapi)', () => {
    it('testParseLinkHeaderReadsNextAndLastRels', () => {
      // 1.Arrange
      const header =
        '</cars?page=2&category=suv>; rel="next", </cars?page=5&category=suv>; rel="last"';

      // 2.Act
      const rels = parseLinkHeader(header);

      // 3.Assert
      expect(rels.next).toBe('/cars?page=2&category=suv');
      expect(rels.last).toBe('/cars?page=5&category=suv');
    });

    it('testParseLinkHeaderReadsAllPaginationRels', () => {
      // 1.Arrange
      const header =
        '</cars?page=1>; rel="first", </cars?page=2>; rel="prev", </cars?page=4>; rel="next", </cars?page=9>; rel="last"';

      // 2.Act
      const rels = parseLinkHeader(header);

      // 3.Assert
      expect(rels).toMatchObject({
        first: '/cars?page=1',
        prev: '/cars?page=2',
        next: '/cars?page=4',
        last: '/cars?page=9',
      });
    });

    it('testParseLinkHeaderReadsAuthenticatedUserRel', () => {
      // 1.Arrange
      const header = '</users/42>; rel=authenticated-user';

      // 2.Act
      const rels = parseLinkHeader(header);

      // 3.Assert
      expect(rels['authenticated-user']).toBe('/users/42');
    });

    it.each([null, ''])('testParseLinkHeaderReturnsEmptyFor_%j', (header) => {
      // 2.Act / 3.Assert
      expect(parseLinkHeader(header)).toEqual({});
    });

    it('testExtractPageLinksCombinesLinkWithXTotalCount', () => {
      // 1.Arrange
      const headers = new Headers({
        Link: '</cars?page=2>; rel="next", </cars?page=8>; rel="last"',
        'X-Total-Count': '94',
      });

      // 2.Act
      const page = extractPageLinks(headers);

      // 3.Assert
      expect(page.next).toBe('/cars?page=2');
      expect(page.last).toBe('/cars?page=8');
      expect(page.total).toBe(94);
    });
  });

  describe('URI resolution under /webapp/api (openapi links)', () => {
    it('testResolveApiUrlPrefixesRelativePathsWithApiMount', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const resolved = resolveApiUrl('/cars?page=2');

      // 3.Assert
      expect(resolved).toBe('/webapp/api/cars?page=2');
    });

    it('testResolveApiUrlDoesNotDuplicateApiSegment', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const apiIndex = resolveApiUrl('/api');

      // 3.Assert
      expect(apiIndex).toBe('/webapp/api');
    });

    it('testApiBasePathIsTheApiMountUnderTheContextPath', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const base = apiBasePath();

      // 3.Assert
      expect(base).toBe('/webapp/api');
    });

    it('testHrefToRelativeApiPathStripsApiRootFromAbsoluteIndexHref', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const path = hrefToRelativeApiPath('http://localhost:8080/webapp/api/cars');

      // 3.Assert
      expect(path).toBe('/cars');
    });

    it('testResolveApiUrlKeepsAbsoluteJerseyLinksUntouched', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();
      const link = devOriginUrl('/webapp/api/cars?page=2');

      // 2.Act
      const resolved = resolveApiUrl(link);

      // 3.Assert
      expect(resolved).toBe(link);
    });

    it('testResolveApiUrlTakesTheProtocolOfThePageForALinkToTheSameHost', () => {
      // 1.Arrange — Pampero answers over https, and the API behind it writes its links with http
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow('https://pawserver.example');

      // 2.Act
      const resolved = resolveApiUrl('http://pawserver.example/webapp/api/cars/16/pictures?page=2');

      // 3.Assert
      expect(resolved).toBe('https://pawserver.example/webapp/api/cars/16/pictures?page=2');
    });

    it('testResolveApiUrlKeepsALinkToAnotherHostUntouched', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow('https://pawserver.example');
      const link = 'http://other.example/webapp/api/cars/16';

      // 2.Act
      const resolved = resolveApiUrl(link);

      // 3.Assert
      expect(resolved).toBe(link);
    });

    it('testFollowRequestsAnHttpLinkOverHttpsWhenThePageIsHttps', async () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow('https://pawserver.example');
      const requested: string[] = [];
      const fetchImpl = async (url: RequestInfo | URL) => {
        requested.push(String(url));
        return makeResponse(200, {});
      };
      vi.stubGlobal('fetch', fetchImpl);
      const client = new HypermediaClient({
        getAccessToken: () => null,
        getRefreshToken: () => null,
        onTokens: () => undefined,
      });

      // 2.Act
      await client.follow('http://pawserver.example/webapp/api/cars?page=2&pageSize=8');

      // 3.Assert
      expect(requested).toEqual(['https://pawserver.example/webapp/api/cars?page=2&pageSize=8']);
    });

    it('testApiAssetUrlDoesNotDoublePrefixAbsolutePictureLinks', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      const picture = devOriginUrl('/webapp/api/cars/1/pictures/2');

      // 2.Act
      const src = apiAssetUrl(picture);

      // 3.Assert
      expect(src).toBe(picture);
    });

    it('testResolveApiUrlKeepsContextPrefixedApiPaths', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const resolved = resolveApiUrl('/webapp/api/reservations/1/messages');

      // 3.Assert
      expect(resolved).toBe('/webapp/api/reservations/1/messages');
    });

    it('testResolveApiUrlInsertsApiSegmentForLegacyContextPaths', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const resolved = resolveApiUrl('/webapp/reservations/1/messages');

      // 3.Assert
      expect(resolved).toBe('/webapp/api/reservations/1/messages');
    });

    it('testResolveApiUrlCollapsesDuplicateSlashes', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const resolved = resolveApiUrl('//reservations/1/messages');

      // 3.Assert
      expect(resolved).toBe('/webapp/api/reservations/1/messages');
    });

    it('testResolveApiUrlFixesSameOriginLinksMissingContextPath', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();

      // 2.Act
      const resolved = resolveApiUrl(devOriginUrl('/reservations/1/messages'));

      // 3.Assert
      expect(resolved).toBe(devOriginUrl('/webapp/api/reservations/1/messages'));
    });

    it('testResolveApiUrlCollapsesSlashesInSameOriginAbsoluteLinks', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();

      // 2.Act
      const resolved = resolveApiUrl(devOriginUrl('/webapp//api/reservations/1/messages'));

      // 3.Assert
      expect(resolved).toBe(devOriginUrl('/webapp/api/reservations/1/messages'));
    });

    it('testJoinBaseAndPathMergesContextWithApiPath', () => {
      // 1.Arrange
      const base = '/webapp';
      const path = '/api/reservations/1/messages';

      // 2.Act
      const joined = joinBaseAndPath(base, path);

      // 3.Assert
      expect(joined).toBe('/webapp/api/reservations/1/messages');
    });

    it('testCollapseDuplicateSlashesNormalizesPath', () => {
      // 2.Act / 3.Assert
      expect(collapseDuplicateSlashes('/webapp//api/reservations/1')).toBe(
        '/webapp/api/reservations/1',
      );
    });

    it('testResolveProfilePictureAssetUrlUsesLinksProfilePicture', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const url = resolveProfilePictureAssetUrl({
        self: '/users/5',
        profilePicture: '/users/5/profile-picture',
      });

      // 3.Assert — the link the API gave, asking for the thumb copy (avatars are always small)
      expect(url).toBe('/webapp/api/users/5/profile-picture?size=thumb');
    });

    it('testCanonicalApiUserPathNormalizesAuthenticatedUserLink', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();

      // 2.Act
      const path = canonicalApiUserPath(devOriginUrl('/webapp/users/42'));

      // 3.Assert
      expect(path).toBe('/users/42');
    });

    it('testApiBasePathJoinsContextAndApiMount', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const base = apiBasePath();

      // 3.Assert
      expect(base).toBe('/webapp/api');
    });

    it('testApiBasePathWithoutWarContext', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/');

      // 2.Act
      const base = apiBasePath();

      // 3.Assert
      expect(base).toBe(API_BASE);
    });
  });

  describe('auth and upload headers (openapi)', () => {
    let accessors: TokenAccessors;
    let client: HypermediaClient;
    const fetchMock = vi.fn();

    beforeEach(() => {
      accessors = {
        getAccessToken: () => 'access',
        getRefreshToken: () => 'refresh',
        onTokens: vi.fn(),
      };
      client = new HypermediaClient(accessors);
      vi.stubGlobal('fetch', fetchMock);
      fetchMock.mockReset();
    });

    // Answers only the request the test expects (a Response); any other request fails the call.
    function fakeServer(answer: (url: string, init: RequestInit) => Response | undefined) {
      fetchMock.mockImplementation(async (url: unknown, init: unknown) => {
        const response = answer(String(url), init as RequestInit);
        if (!response) throw new Error(`unexpected request to ${String(url)}`);
        return response;
      });
    }

    const headerOf = (init: RequestInit, name: string) => (init.headers as Headers).get(name);

    it('testLoginAbsorbsAuthenticatedUserLinkAndTokenHeaders', async () => {
      // 1.Arrange
      let receivedTokens: { access: string; refresh: string } | null = null;
      let authenticatedUser: string | null = null;
      const c = new HypermediaClient({
        ...accessors,
        onTokens: (access, refresh) => {
          receivedTokens = { access, refresh };
        },
        onAuthenticatedUser: (uri) => {
          authenticatedUser = uri;
        },
      });
      fakeServer((_url, init) => (
        headerOf(init, 'Authorization') === `Basic ${btoa('a@b.com:secret')}`
          ? makeResponse(
            200,
            { resources: {} },
            {
              'X-Access-Token': 'a1',
              'X-Refresh-Token': 'r1',
              Link: '</users/42>; rel="authenticated-user"',
            },
          )
          : undefined
      ));

      // 2.Act
      await c.loginBasic('a@b.com', 'secret');

      // 3.Assert
      expect(receivedTokens).toEqual({ access: 'a1', refresh: 'r1' });
      expect(authenticatedUser).toBe('/users/42');
    });

    it('testFollowRewritesAuthenticatedUserLinksMissingApiSegment', async () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();
      fakeServer((url) => (
        url === devOriginUrl('/webapp/api/users/42') ? makeResponse(200, { forename: 'Ana' }) : undefined
      ));

      // 2.Act
      const res = await client.follow(devOriginUrl('/webapp/users/42'), {
        accept: 'application/vnd.paw.user.private.v1+json',
      });

      // 3.Assert
      expect(res.data).toEqual({ forename: 'Ana' });
    });

    it('testFollowUsesAbsolutePaginationLinksWithoutDoublePrefix', async () => {
      // 1.Arrange
      fakeServer((url) => (
        url === devOriginUrl('/webapp/api/cars?page=2')
          ? makeResponse(200, [{ links: { self: '/cars/1' } }], {
            Link: `<${devOriginUrl('/webapp/api/cars?page=2')}>; rel="next"`,
          })
          : undefined
      ));

      // 2.Act
      const res = await client.follow(devOriginUrl('/webapp/api/cars?page=2'), {
        accept: 'application/vnd.paw.car.v1+json',
      });

      // 3.Assert
      expect(res.data).toEqual([{ links: { self: '/cars/1' } }]);
    });

    it('testPostFormDataOmitsContentTypeSoBrowserCanSetBoundary', async () => {
      // 1.Arrange
      const fd = new FormData();
      fd.append('car', new Blob(['{}'], { type: 'application/vnd.paw.car.v1+json' }));
      fakeServer((_url, init) => (
        init.body === fd && headerOf(init, 'Content-Type') === null
          ? makeResponse(201, { plate: 'ABC123' })
          : undefined
      ));

      // 2.Act
      const res = await client.post('/cars', fd, {
        accept: 'application/vnd.paw.car.v1+json',
        contentType: 'multipart/form-data',
        extraHeaders: { 'Content-Type': 'multipart/form-data' },
      });

      // 3.Assert
      expect(res.status).toBe(201);
    });

    it('testParseContentDispositionFileNameReadsQuotedFilename', () => {
      // 2.Act / 3.Assert
      expect(parseContentDispositionFileName('inline; filename="insurance.pdf"')).toBe(
        'insurance.pdf',
      );
    });

    it('testExpiredAccessIsRetriedWithTheRefreshOnTheSameRequest', async () => {
      // 1.Arrange — no separate refresh request: the 401 of the real request triggers the retry
      let storedAccess = 'expired-access';
      let storedRefresh = 'refresh-1';
      const c = new HypermediaClient({
        getAccessToken: () => storedAccess,
        getRefreshToken: () => storedRefresh,
        onTokens: (access: string, refresh: string) => {
          storedAccess = access;
          storedRefresh = refresh;
        },
      });
      fakeServer((url, init) => {
        const isTheCar = new URL(url, 'http://localhost').pathname.endsWith('/api/cars/1');
        const authorization = headerOf(init, 'Authorization');
        if (isTheCar && authorization === 'Bearer expired-access') {
          return makeResponse(401, { status: 401, code: 'token_expired' });
        }
        if (isTheCar && authorization === 'Bearer refresh-1') {
          return makeResponse(
            200,
            { plate: 'ABC123' },
            { 'X-Access-Token': 'fresh-access', 'X-Refresh-Token': 'fresh-refresh' },
          );
        }
        return undefined;
      });

      // 2.Act
      const res = await c.get('/cars/1', { accept: 'application/vnd.paw.car.v1+json' });

      // 3.Assert — the server answers the car only to the expired token, then to the refresh token
      expect(res.data).toEqual({ plate: 'ABC123' });
      expect(storedAccess).toBe('fresh-access');
      expect(storedRefresh).toBe('fresh-refresh');
    });

    it('testConditionalGetSendsIfNoneMatchOnRefetch', async () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      const accept = 'application/vnd.paw.car.v1+json';
      const car = { plate: 'ABC123', links: { self: '/cars/1' } };
      const etag = '"car-1-detail-1700000000000"';
      fakeServer((_url, init) => {
        const sent = headerOf(init, 'If-None-Match');
        if (sent === null) return makeResponse(200, car, { ETag: etag });
        return sent === etag ? makeResponse(304, undefined, { ETag: etag }) : undefined;
      });

      // 2.Act
      const first = await client.get('/cars/1', { accept });
      const second = await client.get('/cars/1', { accept });

      // 3.Assert
      expect(first.data).toEqual(car);
      expect(first.notModified).toBeUndefined();
      expect(second.status).toBe(304);
      expect(second.notModified).toBe(true);
      expect(second.data).toEqual(car);
    });

    it('testConditionalGetCacheKeySeparatesAcceptNegotiation', () => {
      // 1.Arrange
      const url = '/webapp/api/cars/1';

      // 2.Act / 3.Assert
      expect(conditionalGetCacheKey(url, 'application/vnd.paw.car.v1+json')).not.toBe(
        conditionalGetCacheKey(url, 'application/vnd.paw.car.summary.v1+json'),
      );
    });

    it('testClearConditionalGetCacheDropsStoredEtag', async () => {
      // 1.Arrange
      const accept = 'application/vnd.paw.car.v1+json';
      fakeServer((_url, init) => (
        headerOf(init, 'If-None-Match') === null
          ? makeResponse(200, { plate: 'ABC123' }, { ETag: '"car-1-detail-1"' })
          : undefined
      ));
      await client.get('/cars/1', { accept });
      client.clearConditionalGetCache();

      // 2.Act
      const res = await client.get('/cars/1', { accept });

      // 3.Assert — the server refuses a conditional request, so a 200 means none was sent
      expect(res.status).toBe(200);
    });
  });
});
