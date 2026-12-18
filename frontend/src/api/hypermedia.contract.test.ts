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
  carCoverAssetUrl,
  canonicalApiUserPath,
  collapseDuplicateSlashes,
  hrefToRelativeApiPath,
  joinBaseAndPath,
  profilePictureAssetUrlFromSelf,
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

    it('testParseLinkHeaderReturnsEmptyForNullOrBlank', () => {
      // 2.Act / 3.Assert
      expect(parseLinkHeader(null)).toEqual({});
      expect(parseLinkHeader('')).toEqual({});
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
      const base = apiBasePath();

      // 3.Assert
      expect(apiIndex).toBe('/webapp/api');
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

    it('testProfilePictureAssetUrlFromSelfDoesNotFabricateSubResource', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const url = profilePictureAssetUrlFromSelf('/users/9');

      // 3.Assert
      expect(url).toBeNull();
    });

    it('testCarCoverAssetUrlPrefersLinksCover', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const url = carCoverAssetUrl('/cars/3', '/cars/3/pictures/7');

      // 3.Assert
      expect(url).toBe('/webapp/api/cars/3/pictures/7');
    });

    it('testCarCoverAssetUrlDoesNotFabricatePrimaryPictureEndpoint', () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');

      // 2.Act
      const url = carCoverAssetUrl('/cars/3');

      // 3.Assert
      expect(url).toBeNull();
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
      fetchMock.mockResolvedValueOnce(
        makeResponse(
          200,
          { resources: {} },
          {
            'X-Access-Token': 'a1',
            'X-Refresh-Token': 'r1',
            Link: '</users/42>; rel="authenticated-user"',
          },
        ),
      );

      // 2.Act
      await c.loginBasic('a@b.com', 'secret');

      // 3.Assert
      const init = fetchMock.mock.calls[0][1] as RequestInit;
      expect((init.headers as Headers).get('Authorization')).toMatch(/^Basic /);
      expect(receivedTokens).toEqual({ access: 'a1', refresh: 'r1' });
      expect(authenticatedUser).toBe('/users/42');
    });

    it('testFollowRewritesAuthenticatedUserLinksMissingApiSegment', async () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      stubDevWindow();
      fetchMock.mockResolvedValueOnce(makeResponse(200, { forename: 'Ana' }));

      // 2.Act
      await client.follow(devOriginUrl('/webapp/users/42'), {
        accept: 'application/vnd.paw.user.private.v1+json',
      });

      // 3.Assert
      expect(fetchMock.mock.calls[0][0]).toBe(devOriginUrl('/webapp/api/users/42'));
    });

    it('testFollowUsesAbsolutePaginationLinksWithoutDoublePrefix', async () => {
      // 1.Arrange
      fetchMock.mockResolvedValueOnce(
        makeResponse(200, [{ links: { self: '/cars/1' } }], {
          Link: `<${devOriginUrl('/webapp/api/cars?page=2')}>; rel="next"`,
        }),
      );

      // 2.Act
      await client.follow(devOriginUrl('/webapp/api/cars?page=2'), {
        accept: 'application/vnd.paw.car.v1+json',
      });

      // 3.Assert
      expect(fetchMock.mock.calls[0][0]).toBe(devOriginUrl('/webapp/api/cars?page=2'));
    });

    it('testPostFormDataOmitsContentTypeSoBrowserCanSetBoundary', async () => {
      // 1.Arrange
      fetchMock.mockResolvedValueOnce(makeResponse(201, { plate: 'ABC123' }));
      const fd = new FormData();
      fd.append('car', new Blob(['{}'], { type: 'application/vnd.paw.car.v1+json' }));

      // 2.Act
      await client.post('/cars', fd, {
        accept: 'application/vnd.paw.car.v1+json',
        contentType: 'multipart/form-data',
        extraHeaders: { 'Content-Type': 'multipart/form-data' },
      });

      // 3.Assert
      const init = fetchMock.mock.calls[0][1] as RequestInit;
      expect(init.body).toBe(fd);
      expect((init.headers as Headers).get('Content-Type')).toBeNull();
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
      fetchMock
        .mockResolvedValueOnce(makeResponse(401, { status: 401, code: 'token_expired' }))
        .mockResolvedValueOnce(
          makeResponse(
            200,
            { plate: 'ABC123' },
            { 'X-Access-Token': 'fresh-access', 'X-Refresh-Token': 'fresh-refresh' },
          ),
        );

      // 2.Act
      const res = await c.get('/cars/1', { accept: 'application/vnd.paw.car.v1+json' });

      // 3.Assert — both attempts go to the car itself (HTTP transcript)
      expect(res.data).toEqual({ plate: 'ABC123' });
      const transcript = fetchMock.mock.calls.map((call) => [
        new URL(String(call[0]), 'http://localhost').pathname.replace(/^.*\/api/, ''),
        ((call[1] as RequestInit).headers as Headers).get('Authorization'),
      ]);
      expect(transcript).toEqual([
        ['/cars/1', 'Bearer expired-access'],
        ['/cars/1', 'Bearer refresh-1'],
      ]);
      expect(storedAccess).toBe('fresh-access');
      expect(storedRefresh).toBe('fresh-refresh');
    });

    it('testConditionalGetSendsIfNoneMatchOnRefetch', async () => {
      // 1.Arrange
      vi.stubEnv('BASE_URL', '/webapp/');
      const accept = 'application/vnd.paw.car.v1+json';
      const car = { plate: 'ABC123', links: { self: '/cars/1' } };
      fetchMock
        .mockResolvedValueOnce(
          makeResponse(200, car, { ETag: '"car-1-detail-1700000000000"' }),
        )
        .mockResolvedValueOnce(makeResponse(304, undefined, { ETag: '"car-1-detail-1700000000000"' }));

      // 2.Act
      const first = await client.get('/cars/1', { accept });
      const second = await client.get('/cars/1', { accept });

      // 3.Assert
      expect(first.data).toEqual(car);
      expect(first.notModified).toBeUndefined();
      const firstInit = fetchMock.mock.calls[0][1] as RequestInit;
      expect((firstInit.headers as Headers).get('If-None-Match')).toBeNull();
      const secondInit = fetchMock.mock.calls[1][1] as RequestInit;
      expect((secondInit.headers as Headers).get('If-None-Match')).toBe(
        '"car-1-detail-1700000000000"',
      );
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
      fetchMock
        .mockResolvedValueOnce(
          makeResponse(200, { plate: 'ABC123' }, { ETag: '"car-1-detail-1"' }),
        )
        .mockResolvedValueOnce(makeResponse(200, { plate: 'ABC123' }, { ETag: '"car-1-detail-1"' }));
      await client.get('/cars/1', { accept });
      client.clearConditionalGetCache();
      fetchMock.mockClear();

      // 2.Act
      await client.get('/cars/1', { accept });

      // 3.Assert
      const init = fetchMock.mock.calls[0][1] as RequestInit;
      expect((init.headers as Headers).get('If-None-Match')).toBeNull();
    });
  });
});
