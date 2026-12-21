import { afterEach, describe, expect, it } from 'vitest';

import { consumeReturnTo, rememberReturnTo, safeReturnPath } from './returnTo';

const NOW = 1_700_000_000_000;
const THREE_HOURS = 3 * 60 * 60 * 1000;

describe('returnTo', () => {
  afterEach(() => {
    localStorage.clear();
  });

  it('testSafeReturnPathKeepsAppPathWithQuery', () => {
    // 1.Arrange
    const path = '/cars/3/reservation/new?fromDateTime=2027-01-08T10:00';

    // 2.Act
    const safe = safeReturnPath(path);

    // 3.Assert
    expect(safe).toBe(path);
  });

  it('testSafeReturnPathRejectsProtocolRelative', () => {
    // 1.Arrange
    const path = '//evil.com';

    // 2.Act
    const safe = safeReturnPath(path);

    // 3.Assert
    expect(safe).toBeNull();
  });

  it('testSafeReturnPathRejectsAbsoluteUrl', () => {
    // 1.Arrange
    const path = 'https://evil.com/cars';

    // 2.Act
    const safe = safeReturnPath(path);

    // 3.Assert
    expect(safe).toBeNull();
  });

  it('testConsumeReturnToClearsIt', () => {
    // 1.Arrange
    rememberReturnTo('/cars/3', NOW);

    // 2.Act
    const first = consumeReturnTo(NOW);
    const second = consumeReturnTo(NOW);

    // 3.Assert
    expect([first, second]).toEqual(['/cars/3', null]);
  });

  it('testConsumeReturnToIgnoresExpired', () => {
    // 1.Arrange
    rememberReturnTo('/cars/3', NOW);

    // 2.Act
    const path = consumeReturnTo(NOW + THREE_HOURS);

    // 3.Assert
    expect(path).toBeNull();
  });
});
