import { describe, expect, it } from 'vitest';
import { messageSender } from './messageSender';
import type { MessageDto } from './types';

const DELETED_LABEL = 'Usuario eliminado';
const UNKNOWN_LABEL = 'Desconocido';

function message(fields: Partial<MessageDto>): MessageDto {
  return { body: 'Hola', links: { self: '/api/reservations/1/messages/9' }, ...fields };
}

describe('messageSender', () => {
  it('testDeletedSenderShowsTheTranslatedLabelInsteadOfThePlaceholderName', () => {
    // 1.Arrange
    const msg = message({ senderForename: 'Deleted', senderSurname: 'user', senderDeleted: true });

    // 2.Act
    const sender = messageSender(msg, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender).toEqual({ forename: DELETED_LABEL, surname: '', name: DELETED_LABEL });
  });

  it('testLiveSenderShowsItsOwnName', () => {
    // 1.Arrange
    const msg = message({ senderForename: 'Ada', senderSurname: 'Lovelace', senderDeleted: false });

    // 2.Act
    const sender = messageSender(msg, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender).toEqual({ forename: 'Ada', surname: 'Lovelace', name: 'Ada Lovelace' });
  });

  it('testSenderWithoutNameShowsTheUnknownLabel', () => {
    // 1.Arrange
    const msg = message({});

    // 2.Act
    const sender = messageSender(msg, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender.name).toBe(UNKNOWN_LABEL);
  });
});
