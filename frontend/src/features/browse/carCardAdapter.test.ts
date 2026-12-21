import { describe, expect, it } from 'vitest';

import { apiBasePath } from '../../api/uri';
import { isCarFavoritable, isCarOwnedByUser } from './carCardAdapter';
import type { CarSummaryDto } from './types';

function carWithOwner(owner: string | undefined): CarSummaryDto {
  return {
    brandName: 'Fiat',
    modelName: 'Cronos',
    status: 'active',
    minimumRentalDays: 1,
    modelValidated: true,
    links: { self: '/cars/5', owner },
  };
}

describe('carCardAdapter', () => {
  it('testIsCarOwnedByUserMatchesAbsoluteAndRelativeUserUris', () => {
    // 1.Arrange
    const car = carWithOwner(`http://localhost${apiBasePath()}/users/5`);

    // 2.Act / 3.Assert
    expect(isCarOwnedByUser(car, '/users/5')).toBe(true);
  });

  it('testIsCarOwnedByUserRejectsDifferentCollectionWithSameTrailingId', () => {
    // 1.Arrange
    const car = carWithOwner('/users/5');

    // 2.Act / 3.Assert
    expect(isCarOwnedByUser(car, '/cars/5')).toBe(false);
  });

  it('testIsCarOwnedByUserReturnsFalseWhenUriIsMissing', () => {
    // 1.Arrange
    const car = carWithOwner(undefined);

    // 2.Act / 3.Assert
    expect(isCarOwnedByUser(car, '/users/5')).toBe(false);
    expect(isCarOwnedByUser(carWithOwner('/users/5'), null)).toBe(false);
  });

  it('testIsCarFavoritableIsFalseForOwnCarAndTrueForOtherUser', () => {
    // 1.Arrange
    const car = carWithOwner('/users/5');

    // 2.Act / 3.Assert
    expect(isCarFavoritable(car, true, '/users/5')).toBe(false);
    expect(isCarFavoritable(car, true, '/cars/5')).toBe(true);
    expect(isCarFavoritable(car, false, '/users/9')).toBe(false);
  });
});
