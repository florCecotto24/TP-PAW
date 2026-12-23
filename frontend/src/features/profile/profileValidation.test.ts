import { describe, expect, it } from 'vitest';

import {
  diffProfilePatch,
  sanitizePhone,
  validateBirthDate,
  validateCbu,
  validatePhone,
} from './profileValidation';
import type { ProfileFormValues, UserDto } from './types';

const BASE_USER: UserDto = {
  forename: 'Ada',
  surname: 'Lovelace',
  phoneNumber: '+5491112345678',
  birthDate: '1990-05-10',
  about: 'Driver',
  cbu: '1234567890123456789012',
  deleted: false,
  memberSince: '2025-01-01',
  links: { self: '/users/1' },
};

describe('profileValidation', () => {
  it('testSanitizePhoneKeepsDigitsAndPlusUpToMaxLength', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(sanitizePhone('+54 (9) 11-abc-9999', 8)).toBe('+5491199');
  });

  it.each([
    ['', 20, null],
    ['+5491112345678', 20, null],
    ['+54 911', 20, 'invalid'],
    ['123456', 5, 'invalid'],
  ])('testValidatePhoneFor_%s_max_%d', (value, maxLength, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePhone(value, maxLength)).toBe(expected);
  });

  it.each([
    ['', '2026-12-21', null],
    ['2020-01-01', '2026-12-21', null],
    ['2026-12-21', '2026-12-21', null],
    ['2026-12-22', '2026-12-21', 'future'],
  ])('testValidateBirthDateFor_%s_today_%s', (value, today, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validateBirthDate(value, today)).toBe(expected);
  });

  it.each([
    ['', 22, null],
    ['1234567890123456789012', 22, null],
    ['12345', 22, 'invalid'],
    ['12345678901234567890123', 22, 'invalid'],
    ['123456789012345678901a', 22, 'invalid'],
  ])('testValidateCbuFor_%s_digits_%d', (value, digits, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validateCbu(value, digits)).toBe(expected);
  });

  it('testDiffProfilePatchReturnsEmptyObjectWhenUnchanged', () => {
    // 1.Arrange
    const form: ProfileFormValues = {
      forename: 'Ada',
      surname: 'Lovelace',
      phoneNumber: '+5491112345678',
      birthDate: '1990-05-10',
      about: 'Driver',
      cbu: '1234567890123456789012',
    };

    // 2.Act / 3.Assert
    expect(diffProfilePatch(BASE_USER, form)).toEqual({});
  });

  it('testDiffProfilePatchIncludesOnlyModifiedFields', () => {
    // 1.Arrange
    const form: ProfileFormValues = {
      forename: 'Ada',
      surname: 'Byron',
      phoneNumber: '+5491112345678',
      birthDate: '1990-05-10',
      about: 'Math pioneer',
      cbu: '1234567890123456789012',
    };

    // 2.Act / 3.Assert
    expect(diffProfilePatch(BASE_USER, form)).toEqual({
      surname: 'Byron',
      about: 'Math pioneer',
    });
  });
});
