import { describe, expect, it } from 'vitest';
import {
  isMyCarsNavActive,
  isOwnerReservationDetailPath,
  isOwnerReservationsNavActive,
  isRiderReservationsNavActive,
} from './navActive';

describe('navActive', () => {
  describe('isMyCarsNavActive', () => {
    it('testIsMyCarsNavActiveOnFleetList', () => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isMyCarsNavActive('/my-cars')).toBe(true);
    });

    it('testIsMyCarsNavActiveOnCarDetail', () => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isMyCarsNavActive('/my-cars/car/42')).toBe(true);
    });

    it.each(['/my-cars/reservations', '/my-cars/reservations/7'])('testIsMyCarsNavActiveFalseOn_%s', (pathname) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isMyCarsNavActive(pathname)).toBe(false);
    });
  });

  describe('isOwnerReservationsNavActive', () => {
    it.each([
      ['/my-cars/reservations', ''],
      ['/my-cars/reservations/7', ''],
      ['/my-reservations/9', '?role=OWNER'],
      ['/my-reservations/9', '?fromCar=3'],
    ])('testIsOwnerReservationsNavActiveOn_%s%s', (pathname, search) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isOwnerReservationsNavActive(pathname, search)).toBe(true);
    });

    it.each(['/my-cars', '/my-cars/car/42'])('testIsOwnerReservationsNavActiveFalseOn_%s', (pathname) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isOwnerReservationsNavActive(pathname, '')).toBe(false);
    });
  });

  describe('mutual exclusion', () => {
    it.each([
      '/my-cars',
      '/my-cars/car/1',
      '/my-cars/reservations',
      '/my-cars/reservations/1',
    ])('testMyCarsAndOwnerReservationsAreMutuallyExclusiveOn_%s', (pathname) => {
      // 1.Arrange / 2.Act
      const bothActive = isMyCarsNavActive(pathname) && isOwnerReservationsNavActive(pathname, '');

      // 3.Assert
      expect(bothActive).toBe(false);
    });
  });

  describe('isOwnerReservationDetailPath', () => {
    it.each([
      ['/my-reservations/9', '', false],
      ['/my-reservations/9', '?role=OWNER', true],
      ['/my-cars/reservations', '?role=OWNER', false],
    ])('testIsOwnerReservationDetailPathOf_%s%s_is_%s', (pathname, search, expected) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isOwnerReservationDetailPath(pathname, search)).toBe(expected);
    });
  });

  describe('isRiderReservationsNavActive', () => {
    it.each([
      ['/my-reservations', '', true],
      ['/my-reservations/9', '', true],
      ['/my-reservations/9', '?role=OWNER', false],
    ])('testIsRiderReservationsNavActiveOn_%s%s_is_%s', (pathname, search, expected) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(isRiderReservationsNavActive(pathname, search)).toBe(expected);
    });
  });
});
