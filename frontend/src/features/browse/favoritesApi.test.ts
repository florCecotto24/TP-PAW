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
const OTHER_CAR = '/cars/43';
const FAVORITE_SELF = '/users/5/favorites/42';

/** The cars the fake server keeps as favorites of the user. */
const favoriteCars = new Set<string>();

function response<T>(data: T, status = 200) {
  return { data, status, page: {}, location: null, headers: new Headers() };
}

function rejectUnless(accepted: boolean, status: number) {
  if (!accepted) throw new Error(`the server answers ${status}`);
}

describe('favorites api', () => {
  beforeEach(() => {
    favoriteCars.clear();
    vi.mocked(sessionClient.follow).mockImplementation(async (path, opts) => {
      rejectUnless(path === FAVORITES, 404);
      rejectUnless(opts?.accept === MediaTypes.favoriteList, 406);
      const car = String(opts?.query?.car);
      return response(favoriteCars.has(car) ? [{ links: { self: FAVORITE_SELF, car } }] : []) as never;
    });
    vi.mocked(sessionClient.post).mockImplementation(async (path, body, opts) => {
      rejectUnless(path === FAVORITES, 404);
      rejectUnless(opts?.contentType === MediaTypes.favorite, 415);
      favoriteCars.add((body as { car: string }).car);
      return response(undefined, 201) as never;
    });
    vi.mocked(sessionClient.del).mockImplementation(async (path) => {
      rejectUnless(path === FAVORITE_SELF, 404);
      favoriteCars.delete(CAR);
      return response(undefined, 204) as never;
    });
  });

  it('testFindFavoriteReturnsTheFavoriteOfThatCar', async () => {
    // 1.Arrange
    favoriteCars.add(CAR);
    favoriteCars.add(OTHER_CAR);

    // 2.Act
    const favorite = await findFavorite(FAVORITES, CAR);

    // 3.Assert
    expect(favorite?.links).toEqual({ self: FAVORITE_SELF, car: CAR });
  });

  it('testFindFavoriteReturnsNullWhenTheCarIsNotAFavorite', async () => {
    // 1.Arrange
    favoriteCars.add(OTHER_CAR);

    // 2.Act
    const favorite = await findFavorite(FAVORITES, CAR);

    // 3.Assert
    expect(favorite).toBeNull();
  });

  it('testAddFavoriteKeepsTheCarAsAFavorite', async () => {
    // 1.Arrange — no favorites on the server

    // 2.Act
    await addFavorite(FAVORITES, CAR);

    // 3.Assert
    expect([...favoriteCars]).toEqual([CAR]);
  });

  it('testRemoveFavoriteRemovesOnlyThatCar', async () => {
    // 1.Arrange
    favoriteCars.add(CAR);
    favoriteCars.add(OTHER_CAR);

    // 2.Act
    await removeFavorite(FAVORITES, CAR);

    // 3.Assert
    expect([...favoriteCars]).toEqual([OTHER_CAR]);
  });

  it('testRemoveFavoriteLeavesTheOthersWhenTheCarIsNotAFavorite', async () => {
    // 1.Arrange
    favoriteCars.add(OTHER_CAR);

    // 2.Act
    await removeFavorite(FAVORITES, CAR);

    // 3.Assert
    expect([...favoriteCars]).toEqual([OTHER_CAR]);
  });
});
