import { describe, expect, it } from 'vitest';
import { validatePassword } from './passwordValidation';

describe('validatePassword', () => {
  it('accepts 72 ASCII characters', () => {
    expect(validatePassword('a'.repeat(72))).toBeNull();
  });

  it('rejects a password that takes more than 72 UTF-8 bytes', () => {
    expect(validatePassword('á'.repeat(37))).toBe('tooLong');
  });

  it('accepts 36 accented characters, 72 bytes exactly', () => {
    expect(validatePassword('á'.repeat(36))).toBeNull();
  });

  it('rejects a password of only spaces', () => {
    expect(validatePassword(' '.repeat(10))).toBe('tooShort');
  });
});
