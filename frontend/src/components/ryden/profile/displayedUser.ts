import { profilePictureAssetUrl } from '../../../api/uri';

/** What a screen shows of a user: the name parts, the full name and the avatar URL. */
export interface DisplayedUser {
  forename: string;
  surname: string;
  name: string;
  avatarUrl: string | null;
}

/** The fields the helper reads, present in `UserDto`, `UserPrivateDto` and `CounterpartyContactDto`. */
export interface DisplayableUser {
  forename?: string | null;
  surname?: string | null;
  deleted?: boolean;
  links?: { profilePicture?: string; [rel: string]: string | undefined } | null;
}

/**
 * Name and avatar of a user as a screen shows them. A deleted account keeps placeholder names in the
 * API, so the screen shows `deletedLabel` instead (translated by the calling feature) and no photo.
 * Until the user is loaded everything is empty.
 */
export function displayedUser(
  user: DisplayableUser | null | undefined,
  deletedLabel: string,
): DisplayedUser {
  if (!user) {
    return { forename: '', surname: '', name: '', avatarUrl: null };
  }
  if (user.deleted) {
    return { forename: deletedLabel, surname: '', name: deletedLabel, avatarUrl: null };
  }
  const forename = user.forename ?? '';
  const surname = user.surname ?? '';
  return {
    forename,
    surname,
    name: `${forename} ${surname}`.trim(),
    avatarUrl: profilePictureAssetUrl(user.links),
  };
}
