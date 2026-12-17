// Favorites as resources: `/users/{id}/favorites/{carId}`, created with POST to the user's
// `links.favorites` collection (car URN in the body) and removed with DELETE on their `links.self`.
import type { ApiResponse } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import type { Links } from '../../api/types';
import { sessionClient } from '../../session/sessionStore';

export interface FavoriteDto {
  /** Canonical car URN. */
  car: string;
  createdAt?: string;
  links: Links & { car?: string; user?: string };
}

/** The user's favorite for `carSelf` (`GET favorites?car=<URN>`), or `null` when it is not a favorite. */
export async function findFavorite(favoritesLink: string, carSelf: string): Promise<FavoriteDto | null> {
  const res = await sessionClient.follow<FavoriteDto[]>(favoritesLink, {
    accept: MediaTypes.favorite,
    query: { car: carSelf },
  });
  return res.data?.[0] ?? null;
}

/** Adds `carSelf` to the user's favorites (`POST` with the car URN; `201` + `Location`). */
export async function addFavorite(favoritesLink: string, carSelf: string): Promise<void> {
  await sessionClient.post<FavoriteDto>(favoritesLink, { car: carSelf }, {
    accept: MediaTypes.favorite,
    contentType: MediaTypes.favorite,
  });
}

/** Removes `carSelf` from the user's favorites, if it is there. */
export async function removeFavorite(favoritesLink: string, carSelf: string): Promise<void> {
  const favorite = await findFavorite(favoritesLink, carSelf);
  if (favorite?.links.self) {
    await sessionClient.del(favorite.links.self);
  }
}

/** Every favorite of the user, following the collection's `next` pages. */
export async function listAllFavorites(favoritesLink: string): Promise<FavoriteDto[]> {
  const favorites: FavoriteDto[] = [];
  let pageLink: string | undefined = favoritesLink;
  while (pageLink) {
    const res: ApiResponse<FavoriteDto[]> = await sessionClient.follow<FavoriteDto[]>(pageLink, {
      accept: MediaTypes.favorite,
    });
    favorites.push(...(res.data ?? []));
    pageLink = res.page.next ?? undefined;
  }
  return favorites;
}
