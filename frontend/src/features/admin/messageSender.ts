import { displayedUser } from '../../components/ryden';
import type { UserDto } from '../../api/types';

/** The sender of a chat message as the admin chat shows it: name parts for the avatar and the full name. */
export interface MessageSender {
  forename: string;
  surname: string;
  name: string;
}

/**
 * Who sent a chat message, from the user its `links.sender` answers. A deleted sender keeps placeholder
 * names in the API, so it shows `deletedLabel` instead; a user that could not be read shows `unknownLabel`.
 */
export function messageSender(
  user: UserDto | undefined,
  deletedLabel: string,
  unknownLabel: string,
): MessageSender {
  const shown = displayedUser(user, deletedLabel);
  return { forename: shown.forename, surname: shown.surname, name: shown.name || unknownLabel };
}
