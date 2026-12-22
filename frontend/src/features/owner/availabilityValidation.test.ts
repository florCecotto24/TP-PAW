import { describe, expect, it } from 'vitest';

import {
  availabilityCheckTimesError,
  availabilityDatesError,
  availabilityNeighborhoodError,
  availabilityNumberError,
  availabilityPriceError,
  availabilityStreetError,
  minAvailabilityStartDateYmd,
} from './availabilityValidation';

const LEAD_HOURS = 24;

describe('availabilityValidation', () => {
  it.each([
    ['the pickup is exactly the lead time away', new Date(2030, 7, 10, 10, 0), '10:00', '2030-08-11'],
    ['the pickup of the next day is too soon', new Date(2030, 7, 10, 10, 1), '10:00', '2030-08-12'],
    ['a later pickup leaves enough time', new Date(2030, 7, 10, 10, 1), '18:00', '2030-08-11'],
    ['the lead time crosses the year', new Date(2030, 11, 31, 9, 0), '10:00', '2031-01-01'],
    ['without a pickup time it is 10:00', new Date(2030, 7, 10, 10, 1), undefined, '2030-08-12'],
  ])('testTheFirstDayToOfferRespectsTheLeadTime_%s', (_case, now, checkIn, expected) => {
    // 1.Arrange / 2.Act
    const first = minAvailabilityStartDateYmd(checkIn, LEAD_HOURS, now);

    // 3.Assert
    expect(first).toBe(expected);
  });

  it.each([
    ['no dates', '', '', 'datesRequired'],
    ['only the first day', '2030-08-10', '', 'datesRequired'],
    ['reversed', '2030-08-10', '2030-08-09', 'invalidDateRange'],
    ['before the first day allowed', '2030-08-04', '2030-08-20', 'riderLeadTime'],
    ['a single day, the first allowed', '2030-08-05', '2030-08-05', null],
  ])('testTheDatesOfAPeriod_%s', (_case, startDate, endDate, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityDatesError({ startDate, endDate }, '2030-08-05')).toBe(expected);
  });

  it('testAPeriodThatKeepsItsFirstDayHasNoLeadTime', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityDatesError({ startDate: '2020-01-01', endDate: '2030-08-05' })).toBeNull();
  });

  it.each([
    [Number.NaN, 'priceInvalid'],
    [0, 'priceInvalid'],
    [-5, 'priceInvalid'],
    [0.001, 'priceBelowMin'],
    [10.555, 'priceDigits'],
    [100000000, 'priceDigits'],
    [99999999.99, null],
    [0.01, null],
  ])('testThePriceOfADay_%d', (price, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityPriceError(price)).toBe(expected);
  });

  it.each([
    ['missing', undefined, 'streetRequired'],
    ['blank', '   ', 'streetRequired'],
    ['one character too long', 'a'.repeat(51), 'streetTooLong'],
    ['as long as allowed', ` ${'a'.repeat(50)} `, null],
  ])('testTheStreet_%s', (_case, street, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityStreetError(street)).toBe(expected);
  });

  it.each([
    ['missing', undefined, null],
    ['digits', '1234', null],
    ['with letters', '12B', 'numberNotDigits'],
    ['too long', '1'.repeat(11), 'numberTooLong'],
  ])('testTheStreetNumber_%s', (_case, number, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityNumberError(number)).toBe(expected);
  });

  it.each([
    [undefined, 'neighborhoodRequired'],
    [' ', 'neighborhoodRequired'],
    ['/neighborhoods/1', null],
  ])('testTheNeighborhood_%s', (uri, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityNeighborhoodError(uri)).toBe(expected);
  });

  it.each([
    ['later', '10:00', '20:00', null],
    ['the same', '10:00', '10:00', 'checkOutNotAfterCheckIn'],
    ['earlier', '10:00', '09:59', 'checkOutNotAfterCheckIn'],
    ['not chosen yet', '10:00', '', null],
  ])('testTheReturnTimeAgainstThePickup_%s', (_case, checkIn, checkOut, expected) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(availabilityCheckTimesError(checkIn, checkOut)).toBe(expected);
  });
});
