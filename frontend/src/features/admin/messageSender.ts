import { displayedUser } from '../../components/ryden';
import type { MessageDto } from './types';

/** The sender of a chat message as the admin chat shows it: name parts for the avatar and the full name. */
export interface MessageSender {
  forename: string;
  surname: string;
  name: string;
}

/**
 * Who sent a chat message. A deleted sender keeps placeholder names in the API, so it shows
 * `deletedLabel` instead; a message that carries no sender name shows `unknownLabel`.
 */
export function messageSender(
  message: MessageDto,
  deletedLabel: string,
  unknownLabel: string,
): MessageSender {
  const shown = displayedUser(
    { forename: message.senderForename, surname: message.senderSurname, deleted: message.senderDeleted },
    deletedLabel,
  );
  return { forename: shown.forename, surname: shown.surname, name: shown.name || unknownLabel };
}
