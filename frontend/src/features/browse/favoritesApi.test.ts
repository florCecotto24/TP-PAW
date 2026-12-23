import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { addFavorite, findFavorite, removeFavorite } from './favoritesApi';

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    follow: vi.fn(),
    post: vi.fn(),
    del: vi.fn(),
  },
}));

const FAVORITES = '/users/5/favorites';
const CAR = '/cars/42';
const FAVORITE_SELF = '/users/5/favorites/42';

type Request = { method: string; path: string; body?: unknown; opts?: unknown };
const requests: Request[] = [];
let favoritesOnServer: unknown;

function response<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

describe('favorites api', () => {
  beforeEach(() => {
    requests.length = 0;
    favoritesOnServer = undefined;
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      requests.push({ method: 'GET', path: String(path), opts });
      return response(favoritesOnServer) as never;
    });
    vi.mocked(sessionClient.post).mockImplementation(async (path, body, opts) => {
      requests.push({ method: 'POST', path: String(path), body, opts });
      return response(undefined) as never;
    });
    vi.mocked(sessionClient.del).mockImplementation(async (path) => {
      requests.push({ method: 'DELETE', path: String(path) });
      return response(undefined) as never;
    });
  });

  it('testFindFavoriteAsksTheCollectionFilteredByCarUrn', async () => {
    // 1.Arrange — no favorites on the server
    // 2.Act
    await findFavorite(FAVORITES, CAR);
    // 3.Assert
    expect(requests).toEqual([
      { method: 'GET', path: FAVORITES, opts: { accept: MediaTypes.favoriteList, query: { car: CAR } } },
    ]);
  });

  it('testFindFavoriteReturnsNullWhenTheCarIsNotAFavorite', async () => {
    // 1.Arrange — no favorites on the server
    // 2.Act
    const favorite = await findFavorite(FAVORITES, CAR);
    // 3.Assert
    expect(favorite).toBeNull();
  });

  it('testAddFavoritePostsTheCarUrnToTheCollection', async () => {
    // 1.Arrange — no favorites on the server
    // 2.Act
    await addFavorite(FAVORITES, CAR);
    // 3.Assert
    expect(requests).toEqual([
      {
        method: 'POST',
        path: FAVORITES,
        body: { car: CAR },
        opts: { accept: MediaTypes.favorite, contentType: MediaTypes.favorite },
      },
    ]);
  });

  it('testRemoveFavoriteDeletesTheFavoriteOwnUrn', async () => {
    // 1.Arrange
    favoritesOnServer = [{ links: { self: FAVORITE_SELF, car: CAR } }];
    // 2.Act
    await removeFavorite(FAVORITES, CAR);
    // 3.Assert
    expect(requests.filter((r) => r.method === 'DELETE')).toEqual([{ method: 'DELETE', path: FAVORITE_SELF }]);
  });

  it('testRemoveFavoriteDoesNothingWhenTheCarIsNotAFavorite', async () => {
    // 1.Arrange — no favorites on the server
    // 2.Act
    await removeFavorite(FAVORITES, CAR);
    // 3.Assert
    expect(requests.filter((r) => r.method === 'DELETE')).toEqual([]);
  });
});
