import { describe, expect, it } from 'vitest';
import { displayedUser } from './displayedUser';

const DELETED_LABEL = 'Usuario eliminado';

describe('displayedUser', () => {
  it('testDeletedUserShowsTheTranslatedLabelInsteadOfThePlaceholderName', () => {
    // 1.Arrange
    const user = { forename: 'Deleted', surname: 'user', deleted: true, links: { self: '/api/users/13' } };

    // 2.Act
    const shown = displayedUser(user, DELETED_LABEL);

    // 3.Assert
    expect(shown.name).toBe(DELETED_LABEL);
    expect(shown.forename).toBe(DELETED_LABEL);
    expect(shown.surname).toBe('');
  });

  it('testDeletedUserHasNoAvatarEvenIfAPictureLinkIsPresent', () => {
    // 1.Arrange
    const user = {
      forename: 'Deleted',
      surname: 'user',
      deleted: true,
      links: { self: '/api/users/13', profilePicture: '/api/users/13/profile-picture' },
    };

    // 2.Act
    const shown = displayedUser(user, DELETED_LABEL);

    // 3.Assert
    expect(shown.avatarUrl).toBeNull();
  });

  it('testLiveUserShowsItsOwnNameAndPicture', () => {
    // 1.Arrange
    const user = {
      forename: 'Ada',
      surname: 'Lovelace',
      deleted: false,
      links: { self: '/api/users/42', profilePicture: '/api/users/42/profile-picture' },
    };

    // 2.Act
    const shown = displayedUser(user, DELETED_LABEL);

    // 3.Assert
    expect(shown.name).toBe('Ada Lovelace');
    expect(shown.avatarUrl).toContain('/users/42/profile-picture');
  });

  it('testUserWithoutAPictureHasNoAvatarEvenIfThePictureLinkIsPresent', () => {
    // 1.Arrange — the link is there to upload the first one
    const user = {
      forename: 'Ada',
      surname: 'Lovelace',
      deleted: false,
      hasProfilePicture: false,
      links: { self: '/api/users/42', profilePicture: '/api/users/42/profile-picture' },
    };

    // 2.Act
    const shown = displayedUser(user, DELETED_LABEL);

    // 3.Assert
    expect(shown.avatarUrl).toBeNull();
  });

  it('testUserNotYetLoadedShowsNothing', () => {
    // 1.Arrange — no user: the query has not answered yet

    // 2.Act
    const shown = displayedUser(undefined, DELETED_LABEL);

    // 3.Assert
    expect(shown).toEqual({ forename: '', surname: '', name: '', avatarUrl: null });
  });
});
