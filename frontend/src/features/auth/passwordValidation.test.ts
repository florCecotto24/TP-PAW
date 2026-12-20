import { describe, expect, it } from 'vitest';
import { validatePassword } from './passwordValidation';

describe('validatePassword', () => {
  it('testAcceptsSeventyTwoAsciiCharacters', () => {
    // 1.Arrange
    const password = 'a'.repeat(72);

    // 2.Act / 3.Assert
    expect(validatePassword(password)).toBeNull();
  });

  it('testRejectsAPasswordOverSeventyTwoUtf8Bytes', () => {
    // 1.Arrange — 37 two-byte characters
    const password = 'á'.repeat(37);

    // 2.Act / 3.Assert
    expect(validatePassword(password)).toBe('tooLong');
  });

  it('testAcceptsThirtySixAccentedCharactersOfSeventyTwoBytes', () => {
    // 1.Arrange
    const password = 'á'.repeat(36);

    // 2.Act / 3.Assert
    expect(validatePassword(password)).toBeNull();
  });

  it('testRejectsAPasswordOfOnlySpaces', () => {
    // 1.Arrange
    const password = ' '.repeat(10);

    // 2.Act / 3.Assert
    expect(validatePassword(password)).toBe('tooShort');
  });
});
