import { sessionClient } from '../../session/sessionStore';
import { MediaTypes } from '../../api/mediaTypes';
import { rememberPageLinks, resolvePageLink } from '../../api/pageLinksCache';
import { openAuthenticatedBinary } from '../../api/openAuthenticatedBinary';
import { removeFavorite as removeFavoriteResource } from '../browse/favoritesApi';
import type { CarSummaryDto, DocumentType, UserDto, UserPatchDto } from './types';
import type { ReviewDto } from '../browse/types';

// Requests of the profile feature. Every sub-resource is reached through the links of the user.

/**
 * The public view of a user by default. With `{ private: true }`, the private one, which the API gives only to that user and
 * to an admin.
 */
export async function fetchUser(userUri: string, opts?: { private?: boolean }): Promise<UserDto> {
  const accept = opts?.private ? MediaTypes.userPrivate : MediaTypes.user;
  const res = await sessionClient.get<UserDto>(userUri, { accept });
  return res.data;
}

/** Sends only the fields that changed; the answer is the private view. */
export async function patchUser(userUri: string, patch: UserPatchDto): Promise<UserDto> {
  const res = await sessionClient.patch<UserDto>(userUri, patch, {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.user,
  });
  return res.data;
}

/** PUT /users/{id}/profile-picture (raw image/* body). */
export async function uploadProfilePicture(user: UserDto, file: File): Promise<void> {
  const path = user.links?.profilePicture;
  if (!path) throw new Error('profile.picture.missingLink');
  await sessionClient.request(path, {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}

/** DELETE /users/{id}/profile-picture. */
export async function deleteProfilePicture(user: UserDto): Promise<void> {
  const path = user.links?.profilePicture;
  if (!path) throw new Error('profile.picture.missingLink');
  await sessionClient.del(path);
}

/** Link of a document, to upload, delete or open it. */
export function documentPath(user: UserDto, type: DocumentType): string {
  const path = type === 'identity'
    ? user.links?.identityDocument
    : user.links?.licenseDocument;
  if (!path) throw new Error('profile.documents.missingLink');
  return path;
}

/** Uploads the file to the link of the document. */
export async function uploadDocument(
  user: UserDto,
  type: DocumentType,
  file: File,
): Promise<void> {
  await sessionClient.request(documentPath(user, type), {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}

/** Deletes the document. */
export async function deleteDocument(user: UserDto, type: DocumentType): Promise<void> {
  await sessionClient.del(documentPath(user, type));
}

/**
 * Opens a document in a new tab. Its GET needs the `Authorization` header, which a plain `<a href>` does not send, so the
 * bytes are fetched first and opened as a blob URL. `false` when it cannot be opened.
 */
export async function openDocument(user: UserDto, type: DocumentType): Promise<boolean> {
  return openAuthenticatedBinary(documentPath(user, type));
}

/** Link of the favorites of the user. */
export function favoritesPath(user: UserDto): string {
  const path = user.links?.favorites;
  if (!path) throw new Error('profile.favorites.missingLink');
  return path;
}

/** Link to the user's favorite cars with content (`GET /cars?favoriteOf=<user URN>`). */
export function favoriteCarsPath(user: UserDto): string {
  const path = user.links?.['favorite-cars'];
  if (!path) throw new Error('profile.favorites.missingLink');
  return path;
}

/**
 * GET favorite cars (paginated). `pathOrLink` is the `favorite-cars` link or a pagination
 * link (next/prev) that already carries the query params.
 */
export async function fetchFavorites(pathOrLink: string) {
  const res = await sessionClient.follow<CarSummaryDto[]>(pathOrLink, { accept: MediaTypes.carSummaryList });
  return { data: res.data ?? [], page: res.page, status: res.status };
}

/** GET favorite cars by page index (0-based URL, 1-based API), following `Link` headers when cached. */
export async function fetchFavoritesPage(user: UserDto, pageIndex: number, pageSize?: number) {
  const apiPage = pageIndex + 1;
  const baseLink = favoriteCarsPath(user);
  const scopeKey = `profile:favorites:${baseLink}:${pageSize ?? 'default'}`;
  const link = resolvePageLink(scopeKey, apiPage);
  const res = link
    ? await sessionClient.follow<CarSummaryDto[]>(link, { accept: MediaTypes.carSummaryList })
    : await sessionClient.follow<CarSummaryDto[]>(baseLink, {
        accept: MediaTypes.carSummaryList,
        query: { page: apiPage, ...(pageSize != null ? { pageSize } : {}) },
      });
  rememberPageLinks(scopeKey, apiPage, res.page);
  return { data: res.data ?? [], page: res.page, status: res.status };
}

/** Removes a car from the user's favorites (DELETE on the favorite's own URN). */
export async function removeFavorite(user: UserDto, carSelfLink: string): Promise<void> {
  await removeFavoriteResource(favoritesPath(user), carSelfLink);
}

/** Link to a user's active cars (public profile): `GET /cars?owner=<URN>`. */
export function userCarsLink(user: UserDto): string | null {
  return user.links?.cars ?? null;
}

/** GET a user's active cars through `user.links.cars`. */
export async function fetchUserCars(carsLink: string) {
  const res = await sessionClient.get<CarSummaryDto[]>(carsLink, { accept: MediaTypes.carSummaryList });
  return { data: res.data ?? [], page: res.page, status: res.status };
}

/** Link of the reviews the user received. */
export function userReviewsLink(user: UserDto): string | null {
  return user.links?.reviews ?? null;
}

/** A page of the reviews the user received. */
export async function getUserReviews(
  reviewsLink: string,
): Promise<{ data: ReviewDto[]; total: number }> {
  const res = await sessionClient.follow<ReviewDto[]>(reviewsLink, { accept: MediaTypes.reviewList });
  const data = res.data ?? [];
  return { data, total: res.page.total ?? data.length };
}
