import { describe, expect, it } from 'vitest';
import type { UserDto } from '../../api/types';
import { messageSender } from './messageSender';

const DELETED_LABEL = 'Usuario eliminado';
const UNKNOWN_LABEL = 'Desconocido';

function user(fields: Partial<UserDto>): UserDto {
  return {
    forename: 'Ada',
    surname: 'Lovelace',
    deleted: false,
    licenseValidated: false,
    identityValidated: false,
    links: { self: '/api/users/9' },
    ...fields,
  };
}

describe('messageSender', () => {
  it('testDeletedSenderShowsTheTranslatedLabelInsteadOfThePlaceholderName', () => {
    // 1.Arrange
    const deleted = user({ forename: 'Deleted', surname: 'user', deleted: true });

    // 2.Act
    const sender = messageSender(deleted, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender).toEqual({ forename: DELETED_LABEL, surname: '', name: DELETED_LABEL });
  });

  it('testLiveSenderShowsItsOwnName', () => {
    // 1.Arrange
    const live = user({});

    // 2.Act
    const sender = messageSender(live, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender).toEqual({ forename: 'Ada', surname: 'Lovelace', name: 'Ada Lovelace' });
  });

  it('testSenderThatCannotBeReadShowsTheUnknownLabel', () => {
    // 1.Arrange — the user behind the link did not load

    // 2.Act
    const sender = messageSender(undefined, DELETED_LABEL, UNKNOWN_LABEL);

    // 3.Assert
    expect(sender.name).toBe(UNKNOWN_LABEL);
  });
});
